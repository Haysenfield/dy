package dev.twonest.app.ui

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.twonest.app.engine.Passport
import dev.twonest.app.web.UserAgents
import kotlinx.coroutines.delay

/**
 * 登录页：只剩官方网页这一条路。
 *
 * 用桌面 UA 打开真实站点（移动 UA 会被丢到「下载 APP」页），
 * 页面加载后自动点右上角「登录」，用户在官方页面里扫码或验证码，
 * 检测到 sessionid 就自动收起。没有多余的 tab 和自绘表单。
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoginScreen(onClose: () -> Unit, onLoggedIn: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var progress by remember { mutableIntStateOf(0) }

    val web: WebView = remember {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.WHITE)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                mediaPlaybackRequiresUserGesture = true
                userAgentString = UserAgents.DESKTOP
            }
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    view.evaluateJavascript(CLICK_LOGIN_JS, null)
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    progress = newProgress
                }
            }
            loadUrl("https://www.douyin.com/jingxuan")
        }
    }

    // 登录成功就自动收起
    LaunchedEffect(Unit) {
        while (true) {
            if (Passport.isLoggedIn()) {
                CookieManager.getInstance().flush()
                onLoggedIn()
                return@LaunchedEffect
            }
            delay(1200)
        }
    }

    DisposableEffect(web) {
        onDispose { (web.parent as? ViewGroup)?.removeView(web) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("登录") },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(AppIcons.Back, contentDescription = "返回") }
                },
                actions = {
                    IconButton(onClick = { web.reload() }) {
                        Icon(AppIcons.Refresh, contentDescription = "刷新")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            AndroidView(factory = { web }, modifier = Modifier.fillMaxSize())
            if (progress in 1..99) {
                LinearWavyProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                )
            }
        }
    }
}

/** 桌面站点上找「登录」并点击：SPA 渲染慢，最多重试 16 次 */
private const val CLICK_LOGIN_JS = """
(function(){
  if (window.__twonestLoginTried) return;
  window.__twonestLoginTried = true;
  var n = 0;
  var timer = setInterval(function(){
    n++;
    try {
      var els = document.querySelectorAll('div,span,a,button');
      for (var i = 0; i < els.length; i++) {
        var t = (els[i].innerText || '').trim();
        if (t === '登录' || t === '登录/注册') {
          var r = els[i].getBoundingClientRect();
          if (r.width > 0 && r.height > 0) { els[i].click(); clearInterval(timer); return; }
        }
      }
    } catch (e) {}
    if (n > 16) clearInterval(timer);
  }, 500);
})();
"""
