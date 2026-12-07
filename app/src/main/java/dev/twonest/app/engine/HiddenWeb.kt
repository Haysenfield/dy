package dev.twonest.app.engine

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * M1：唯一的 WebView。1x1、不可见、不参与布局，只负责两件事：
 * 1. 维持 douyin.com 的登录态（Cookie 由 CookieManager 统一管理）
 * 2. 在站点上下文里执行脚本，生成接口需要的签名参数（a_bogus 等）
 *
 * 所有原生页面都不应该把它挂到界面上。[attach] 只是给它一个宿主，
 * 保证页面被当成「可见文档」跑起来（后台 WebView 会被降频，定时器与渲染都停）。
 */
@SuppressLint("SetJavaScriptEnabled")
class HiddenWeb(context: Context) {

    private val app = context.applicationContext

    /** 当前页面是否已经从 about:blank 走到过任何一次 loading 结束 */
    @Volatile var lastUrl: String = ""
        private set

    @Volatile var lastError: String? = null
        private set

    val web: WebView by lazy { create() }

    private fun create(): WebView = WebView(app).apply {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            // WebView 默认 UA 带 " Version/4.0 ... wv)"，抖音会把你当内嵌浏览器导去下载页。
            // 这里直接给一份干净的移动 Chrome UA，机型用真实 Build 信息。
            userAgentString = mobileUa()
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(web, true)
        }
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                lastUrl = url
                lastError = null
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    lastError = "${request.url} → ${error.errorCode} ${error.description}"
                }
            }
        }
        layoutParams = ViewGroup.LayoutParams(1, 1)
        setOnTouchListener { _, _ -> true }
    }

    /** 给 WebView 一个宿主 + 让它按移动端宽度布局（不设，站点会按 980px 桌面排） */
    fun attach(host: ViewGroup) {
        val lp = ViewGroup.LayoutParams(1, 1)
        if (web.parent == null) host.addView(web, lp)
        val dm: DisplayMetrics = app.resources.displayMetrics
        web.settings.apply {
            useWideViewPort = true
            loadWithOverviewMode = true
            defaultFontSize = 16
        }
        web.layoutParams = ViewGroup.LayoutParams(dm.widthPixels, dm.heightPixels.coerceAtLeast(1))
        web.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY),
        )
        web.layout(0, 0, dm.widthPixels, dm.heightPixels)
    }

    /** 强制给宿主一个尺寸（Activity 的 root 下挂 1x1 也行，但尺寸越接近真机越稳） */
    fun ensureWindow(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        web.layout(0, 0, width, height)
    }

    fun load(url: String) {
        lastUrl = ""
        web.loadUrl(url)
    }

    fun cookie(url: String = SITE): String =
        CookieManager.getInstance().getCookie(url) ?: ""

    fun cookieNames(url: String = SITE): List<String> = cookie(url).split("; ")
        .mapNotNull { it.substringBefore("=").takeIf(String::isNotBlank) }

    fun flush() {
        runCatching { CookieManager.getInstance().flush() }
    }

    /** 在站点上下文执行脚本，返回值已 unquote（或空串） */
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

    }
}
