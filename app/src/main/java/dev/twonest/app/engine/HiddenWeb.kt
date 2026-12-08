package dev.twonest.app.engine

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * M1：唯一的 WebView。1x1、不可见、不参与布局，只负责两件事：
 * 1. 维持 douyin.com 的登录态（Cookie 由 CookieManager 统一管理）
 * 2. 在站点上下文里执行脚本，生成接口需要的签名参数（a_bogus 等）
 *
 * 它必须挂在真实的窗口层级里（[attachTo] 挂到 decorView，全屏尺寸、alpha 0、不吃触摸），
 * 否则会被当成后台页面降频，定时器、监控与 DOM 渲染都不按时跑。
 */
@SuppressLint("SetJavaScriptEnabled")
class HiddenWeb(context: Context) {

    private val app = context.applicationContext

    /** 主文档已经提交（onPageStarted 报的地址）：同源 fetch 这时候就能打了，不用等整页跑完 */
    @Volatile var docUrl: String = ""
        private set

    /** 主文档一次 loading 结束 */
    @Volatile var lastUrl: String = ""
        private set

    @Volatile var lastError: String? = null
        private set

    val web: WebView by lazy { create() }

    /**
     * evaluateJavascript 拿到的是表达式求值结果；`(async function(){…})()` 求值出的是 Promise，
     * WebView 会把它序列化成 `{}`。所以异步脚本必须走这个桥：Promise 落定后由 JS 侧回调过来。
     */
    private val pending = ConcurrentHashMap<String, (String) -> Unit>()
    private val seq = AtomicInteger(0)

    inner class Bridge {
        @JavascriptInterface
        fun resolve(id: String, value: String) {
            pending.remove(id)?.invoke(value)
        }
    }

    /** 不吃触摸的 WebView：dispatchTouchEvent 返回 false，事件回落到下面的 Compose 内容 */
    private class PassiveWebView(context: Context) : WebView(context) {
        override fun dispatchTouchEvent(ev: MotionEvent?): Boolean = false
    }

    private fun create(): WebView {
        // 注意：这里不能引用 web 属性（lazy 正在初始化它），只能用局部变量
        val view = PassiveWebView(app)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            // 隐藏页只负责跑站点 JS 与维持 Cookie，绝不允许它自己放视频
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            // WebView 默认 UA 带 " Version/4.0 ... wv)"，抖音会把你当内嵌浏览器导去下载页。
            // 这里直接给一份干净的移动 Chrome UA，机型用真实 Build 信息。
            userAgentString = mobileUa()
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(view, true)
        }
        view.webViewClient = object : WebViewClient() {
            override fun onPageStarted(w: WebView, url: String, icon: android.graphics.Bitmap?) {
                if (url.startsWith("http")) docUrl = url
            }

            override fun onPageFinished(w: WebView, url: String) {
                lastUrl = url
                lastError = null
            }

            override fun onReceivedError(
                w: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
            ) {
                if (request.isForMainFrame) {
                    lastError = "${request.url} → ${error.errorCode} ${error.description}"
                }
            }
        }
        view.addJavascriptInterface(Bridge(), BRIDGE)
        view.layoutParams = ViewGroup.LayoutParams(1, 1)
        return view
    }

    /**
     * 挂到窗口上：全屏尺寸（站点按 device-width 排版，尺寸太小时它不渲染列表）、
     * alpha 0（看不见）、PassiveWebView（不截触摸）。
     */
    fun attachTo(activity: Activity) {
        val decor = activity.window?.decorView as? ViewGroup ?: return
        if (web.parent === decor) return
        (web.parent as? ViewGroup)?.removeView(web)
        web.settings.apply {
            useWideViewPort = true
            loadWithOverviewMode = true
            defaultFontSize = 16
        }
        web.alpha = 0f
        web.isFocusable = false
        web.isFocusableInTouchMode = false
        val dm = activity.resources.displayMetrics
        decor.addView(
            web,
            FrameLayout.LayoutParams(dm.widthPixels, dm.heightPixels),
        )
    }

    fun load(url: String) {
        lastUrl = ""
        docUrl = ""
        web.loadUrl(url)
    }

    fun cookie(url: String = SITE): String =
        CookieManager.getInstance().getCookie(url) ?: ""

    fun cookieNames(url: String = SITE): List<String> = cookie(url).split("; ")
        .mapNotNull { it.substringBefore("=").takeIf(String::isNotBlank) }

    /** 页面里 webmssdk 有没有把某个 Cookie 写下来（UIFID 是评论/详情的门槛） */
    fun hasCookie(name: String): Boolean =
        cookie().split("; ").any { it.startsWith("$name=") }

    fun flush() {
        runCatching { CookieManager.getInstance().flush() }
    }

    /** 同步表达式：求值结果直接回来（不要传 async IIFE） */
    suspend fun eval(script: String): String {
        if (destroyed) return ""
        val raw = suspendCancellableCoroutine<String?> { cont ->
            try {
                web.evaluateJavascript(script) { value ->
                    if (cont.isActive) cont.resume(value)
                }
            } catch (t: Throwable) {
                if (cont.isActive) cont.resume(null)
            }
        }
        return ProbeAnalyzer.decode(raw)
    }

    /**
     * 异步脚本：把表达式（通常是 `(async function(){…})()`）的 Promise 结果等回来。
     * 表达式本身要返回字符串（我们的脚本都是 JSON.stringify）。
     */
    suspend fun evalAsync(script: String): String {
        if (destroyed) return ""
        val id = "p" + seq.incrementAndGet()
        // 脚本以 `})();` 结尾，直接塞进 Promise.resolve(...) 会变成非法语法，先去掉尾分号
        val expr = script.trim().trimEnd(';')
        val raw = suspendCancellableCoroutine<String?> { cont ->
            pending[id] = { value -> if (cont.isActive) cont.resume(value) }
            val wrapped = buildString {
                append("(function(){try{")
                append("Promise.resolve(").append(expr).append(").then(")
                append("function(v){").append(BRIDGE).append(".resolve(").append(jsString(id))
                append(", v == null ? '' : String(v));},")
                append("function(e){").append(BRIDGE).append(".resolve(").append(jsString(id))
                append(", JSON.stringify({ok:false,err:String((e && e.message) || e)}));}")
                append(");}catch(e){").append(BRIDGE).append(".resolve(").append(jsString(id))
                append(", JSON.stringify({ok:false,err:String(e)}));}})();")
            }
            try {
                web.evaluateJavascript(wrapped, null)
            } catch (t: Throwable) {
                pending.remove(id)
                if (cont.isActive) cont.resume(null)
            }
            cont.invokeOnCancellation { pending.remove(id) }
        }
        pending.remove(id)
        return ProbeAnalyzer.decode(raw)
    }

    /** 等主文档提交即可（比 onPageFinished 早很多），同源接口这时已经能打 */
    suspend fun awaitDocument(urlHint: String = "douyin.com", timeoutMs: Long = 15_000): Boolean {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            val d = docUrl
            if (d.isNotBlank() && (urlHint.isBlank() || d.contains(urlHint))) return true
            kotlinx.coroutines.delay(120)
        }
        return false
    }

    /** 等到页面 onPageFinished，或者超时 */
    suspend fun awaitLoaded(urlHint: String = "", timeoutMs: Long = 20_000): Boolean {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            val u = lastUrl
            if (u.isNotBlank() && u != "about:blank" && (urlHint.isBlank() || u.contains(urlHint))) return true
            kotlinx.coroutines.delay(250)
        }
        return false
    }

    /** 等页面自己把信息流渲染出来（SPA，onPageFinished 之后还要几百毫秒） */
    suspend fun awaitFeed(timeoutMs: Long = 12_000): Boolean {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            val r = eval(
                "(function(){return JSON.stringify({n:document.querySelectorAll('a[href*=\"/video/\"]').length," +
                    "r:document.readyState});})()",
            )
            val n = runCatching { org.json.JSONObject(r).optInt("n") }.getOrDefault(0)
            if (n > 0) return true
            kotlinx.coroutines.delay(600)
        }
        return false
    }

    private var destroyed = false

    fun destroy() {
        if (destroyed) return
        destroyed = true
        runCatching {
            (web.parent as? ViewGroup)?.removeView(web)
            web.stopLoading()
            web.destroy()
        }
    }

    private fun mobileUa(): String {
        val rel = Build.VERSION.RELEASE.takeIf { it.isNotBlank() } ?: "15"
        val model = Build.MODEL?.takeIf { it.isNotBlank() && it.length < 24 } ?: "Pixel 9"
        return "Mozilla/5.0 (Linux; Android $rel; $model) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/141.0.0.0 Mobile Safari/537.36"
    }

    companion object {
        const val SITE = "https://www.douyin.com"
        private const val BRIDGE = "__minisBridge"

        private fun jsString(v: String): String =
            "'" + v.replace("\\", "\\\\").replace("'", "\\'") + "'"
    }
}
