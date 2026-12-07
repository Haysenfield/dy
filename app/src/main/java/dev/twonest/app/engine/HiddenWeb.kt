package dev.twonest.app.engine

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * M1：唯一的 WebView。1x1、不可见、不参与布局，只负责两件事：
 * 1. 维持 douyin.com 的登录态（Cookie 由 CookieManager 统一管理）
 * 2. 在站点上下文里执行脚本，生成接口需要的签名参数（a_bogus 等）
 *
 * 所有原生页面都不应该把它挂到界面上。
 */
@SuppressLint("SetJavaScriptEnabled")
class HiddenWeb(context: Context) {

    val web: WebView = WebView(context.applicationContext).apply {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            userAgentString =
                "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/141.0.0.0 Mobile Safari/537.36"
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webViewClient = WebViewClient()
        loadUrl("https://www.douyin.com/")
    }

    fun cookie(): String = CookieManager.getInstance().getCookie("https://www.douyin.com") ?: ""

    fun eval(script: String, onResult: (String) -> Unit) {
        web.evaluateJavascript(script) { onResult(it ?: "") }
    }

    fun destroy() {
        runCatching {
            web.stopLoading()
            web.destroy()
        }
    }
}
