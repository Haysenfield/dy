package dev.twonest.app.web

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Environment
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.runtime.mutableStateMapOf
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature

/**
 * 一个页面（TabSpec）一个常驻 WebView，切页面不重新加载。
 * WebView 只 detach/attach 复用，绝不 destroy —— 除非 Activity 真的结束。
 */
@SuppressLint("SetJavaScriptEnabled")
class BrowserTabs(private val context: Context) {

    val views = mutableStateMapOf<String, WebView>()
    val progress = mutableStateMapOf<String, Int>()

    var fileChooser: FileChooserBridge? = null
    var onUrlChanged: ((String) -> Unit)? = null
    var onHistoryChanged: ((Boolean) -> Unit)? = null
    var onPageFinished: ((String) -> Unit)? = null

    /** 广告过滤开关，运行时可变；改完之后由 UI 调 [reinject] */
    var adFilter: Boolean = true

    private val specs = mutableMapOf<String, TabSpec>()

    fun ensure(tab: TabSpec, desktopUa: Boolean): WebView {
        specs[tab.id] = tab
        return views[tab.id] ?: create(tab, desktopUa).also { views[tab.id] = it }
    }

    fun view(tabId: String): WebView? = views[tabId]

    fun currentUrl(tabId: String, fallback: String): String =
        views[tabId]?.url?.takeIf { it.isNotBlank() } ?: fallback

    fun navigate(tabId: String, url: String) {
        views[tabId]?.loadUrl(url)
    }

    fun reload(tabId: String) {
        views[tabId]?.reload()
    }

    fun goBack(tabId: String): Boolean {
        val web = views[tabId] ?: return false
        if (!web.canGoBack()) return false
        web.goBack()
        return true
    }

    /** 在指定页面的 WebView 里执行一段脚本，并在主线程拿回结果。 */
    fun runJs(tabId: String, script: String, onResult: ((String?) -> Unit)? = null) {
        val web = views[tabId] ?: run {
            onResult?.invoke(null)
            return
        }
        web.evaluateJavascript(script) { value -> onResult?.invoke(value) }
    }

    fun setDesktopUa(tabId: String, desktop: Boolean) {
        val web = views[tabId] ?: return
        web.settings.userAgentString = if (desktop) UserAgents.DESKTOP else UserAgents.MOBILE
        web.reload()
    }

    /** 改了 UA / 广告开关之后，把所有已创建页面的注入重跑一遍 */
    fun reinject() {
        views.forEach { (id, web) ->
            val spec = specs[id] ?: return@forEach
            web.evaluateJavascript(Injector.script(spec.css, spec.js, adFilter), null)
        }
    }

    /**
     * CookieManager 和 WebStorage 都是进程级的，没有按域精确清理的公开 API，
     * 所以这里清的是整个 App 的站点数据。
     */
    fun clearAllSiteData(tabId: String, appName: String) {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        views[tabId]?.apply {
            clearCache(true)
            clearHistory()
            reload()
        }
        Toast.makeText(context, "已清除 Cookie 与缓存，$appName 重新加载", Toast.LENGTH_SHORT).show()
    }

    fun destroy() {
        views.values.forEach { web ->
            runCatching {
                web.stopLoading()
                (web.parent as? ViewGroup)?.removeView(web)
                web.destroy()
            }
        }
        views.clear()
        specs.clear()
    }

    // ---------------------------------------------------------------- internals

    private fun create(tab: TabSpec, desktopUa: Boolean): WebView {
        val web = WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(Color.TRANSPARENT)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(false) // target=_blank 直接在本页打开，不弹新窗口
                loadWithOverviewMode = true
                useWideViewPort = true // 配合 Injector 塞的 viewport meta，得到 1:1 移动视口
                mediaPlaybackRequiresUserGesture = false // 否则抖音自动播放要你点一下
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                builtInZoomControls = false
                displayZoomControls = false
                allowFileAccess = false
                allowContentAccess = true
                userAgentString = if (desktopUa) UserAgents.DESKTOP else UserAgents.MOBILE
            }
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            // 系统深色时让网页自己压暗，避免白底闪瞎眼（抖音外壳本身就是黑的）
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(web.settings, true)
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(web, true) // 登录态要靠第三方 Cookie
        }

        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                inject(view, tab)
                onUrlChanged?.invoke(url)
            }

            override fun onPageFinished(view: WebView, url: String) {
                inject(view, tab) // SPA 换页会重建 <head>，这里补一次
                onUrlChanged?.invoke(url)
                onHistoryChanged?.invoke(view.canGoBack())
                onPageFinished?.invoke(tab.id)
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                onUrlChanged?.invoke(url)
                onHistoryChanged?.invoke(view.canGoBack())
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val uri = request.url
                return when (uri.scheme?.lowercase()) {
                    "http", "https" -> false // 一律留在壳里
                    else -> {
                        // xhslink:// snssdk1128:// bytedance:// intent:// 之类交给系统
                        openExternal(uri)
                        true
                    }
                }
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress[tab.id] = newProgress
            }

            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: WebChromeClient.FileChooserParams,
            ): Boolean = fileChooser?.open(params, callback) ?: false
        }

        web.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            enqueueDownload(url, userAgent, contentDisposition, mimeType, web.url)
        }

        web.loadUrl(tab.url)
        return web
    }

    private fun inject(web: WebView, tab: TabSpec) {
        web.evaluateJavascript(Injector.script(tab.css, tab.js, adFilter), null)
    }

    private fun openExternal(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { Toast.makeText(context, "没有能打开该链接的应用", Toast.LENGTH_SHORT).show() }
    }

    private fun enqueueDownload(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        pageUrl: String?,
    ) {
        // blob: 交给网页自己（DownloadManager 拿不到 blob）
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            Toast.makeText(context, "这个下载由网页自行处理", Toast.LENGTH_SHORT).show()
            return
        }
        val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
        val referer = pageUrl?.let { Uri.parse(it).let { u -> "${u.scheme}://${u.host}/" } }
        val request = DownloadManager.Request(Uri.parse(url)).apply {
            setTitle(fileName)
            setMimeType(mimeType)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            userAgent?.let { addRequestHeader("User-Agent", it) }
            CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
            referer?.let { addRequestHeader("Referer", it) }
        }
        runCatching {
            (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
            Toast.makeText(context, "已加入下载：$fileName", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(context, "下载失败：${it.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
