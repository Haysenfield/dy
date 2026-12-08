package dev.twonest.app.ui

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.twonest.app.web.UserAgents
import kotlinx.coroutines.delay

/**
 * 登录页：登录只能用站点自己的登录流程（验证码 / 扫码都在官方页面里），
 * 所以这里必须露出一块网页；能做的只是把它包得像个原生页面：
 * 自己的顶栏、圆角容器、加载时的形状形变指示器，登录成功立刻自动关闭。
 *
 * 登录成功的判据是站点写的 sessionid / sid_tt Cookie，不调任何账号接口。
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoginScreen(onClose: () -> Unit, onLoggedIn: () -> Unit) {
    val context = LocalContext.current
    var progress by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableStateOf(false) }

    fun loggedIn(): Boolean {
        val c = CookieManager.getInstance().getCookie("https://www.douyin.com").orEmpty()
        return c.split("; ").any { it.startsWith("sessionid=") || it.startsWith("sid_tt=") }
    }

    val web: WebView = remember {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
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
                userAgentString = UserAgents.MOBILE
            }
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    loaded = true
                    // 站点首页把登录收在弹层里，这里替用户点一下入口；找不到就算了
                    view.evaluateJavascript(OPEN_LOGIN_JS, null)
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    progress = newProgress
                }
            }
            loadUrl("https://www.douyin.com/")
        }
    }

    // 轮询登录态：登录一成功就自动收起来
    LaunchedEffect(Unit) {
        while (true) {
            if (loggedIn()) {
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
                    IconButton(onClick = onClose) { Icon(AppIcons.Back, "返回") }
                },
                actions = {
                    TextButton(onClick = {
                        if (loggedIn()) onLoggedIn() else web.reload()
                    }) { Text("重新加载") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "登录由抖音官方页面完成，本应用不接触账号密码。登录成功后会自动返回。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            )
            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                Box(Modifier.fillMaxSize()) {
                    AndroidView(factory = { web }, modifier = Modifier.fillMaxSize())
                    if (!loaded || (progress in 1..99)) {
                        // Shape-morphing 的加载指示器，不是转圈
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            LoadingIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(56.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val OPEN_LOGIN_JS = """
(function(){
  try {
    var hits = document.querySelectorAll('div,span,button,a');
    for (var i = 0; i < hits.length; i++) {
      var t = (hits[i].innerText || '').trim();
      if (t === '登录' || t === '登录/注册' || t === '立即登录') {
        var r = hits[i].getBoundingClientRect();
        if (r.width > 0 && r.width < 200 && r.height > 0) { hits[i].click(); return 'clicked'; }
      }
    }
  } catch (e) {}
  return 'noop';
})();
"""
