package dev.twonest.app.ui

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.twonest.app.R
import dev.twonest.app.engine.Passport
import dev.twonest.app.web.UserAgents
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 登录页：短信 / 账号密码 / 扫码 / Web。
 *
 * 前三种的接口被抖音风控封死，暂时只留界面：点登录统一提示「网络错误」，
 * 等以后能用了再放开。真正能登录的只有 Web 那一页——它打开官方页面，
 * 用户在官方页面里完成扫码或验证码，成功后本页自动收起。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(
    onClose: () -> Unit,
    onLoggedIn: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableIntStateOf(0) } // 0 短信 1 账号密码 2 扫码 3 Web
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var mobile by remember { mutableStateOf("") }
    var smsCode by remember { mutableStateOf("") }
    var counting by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(counting) {
        if (counting > 0) {
            delay(1000)
            counting -= 1
        }
    }

    // Web 登录：官方页面自己完成，轮询 Cookie 判断成功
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
                userAgentString = UserAgents.DESKTOP
            }
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    // 桌面站点把登录收在右上角，替用户点一下入口；找不到就算了
                    view.evaluateJavascript(CLICK_LOGIN_JS, null)
                }
            }
            webChromeClient = object : WebChromeClient() {}
            loadUrl("https://www.douyin.com/jingxuan")
        }
    }

    LaunchedEffect(mode) {
        if (mode != 3) return@LaunchedEffect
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
                title = {},
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(AppIcons.Back, contentDescription = "返回") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(8.dp))
            Text("TikTok", style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(22.dp))

            ButtonGroup(overflowIndicator = {}, modifier = Modifier.fillMaxWidth()) {
                toggleableItem(
                    checked = mode == 0,
                    label = "短信",
                    onCheckedChange = { if (it) mode = 0 },
                    weight = 1f,
                )
                toggleableItem(
                    checked = mode == 1,
                    label = "账号密码",
                    onCheckedChange = { if (it) mode = 1 },
                    weight = 1f,
                )
                toggleableItem(
                    checked = mode == 2,
                    label = "扫码",
                    onCheckedChange = { if (it) mode = 2 },
                    weight = 1f,
                )
                toggleableItem(
                    checked = mode == 3,
                    label = "Web",
                    onCheckedChange = { if (it) mode = 3 },
                    weight = 1f,
                )
            }

            Spacer(Modifier.height(18.dp))

            when (mode) {
                3 -> {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            Text(
                                "这里打开的是抖音真实站点（桌面版）。点右上角「登录」，扫码或验证码都在官方页面里完成，成功后自动返回。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                            AndroidView(
                                factory = { web },
                                modifier = Modifier.fillMaxWidth().height(460.dp),
                            )
                        }
                    }
                }

                else -> {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(20.dp)) {
                            when (mode) {
                                0 -> {
                                    FieldRow(
                                        icon = AppIcons.Profile,
                                        value = mobile,
                                        onValueChange = {
                                            mobile = it.filter { ch -> ch.isDigit() }.take(11)
                                        },
                                        placeholder = "手机号",
                                        imeAction = ImeAction.Next,
                                        numeric = true,
                                    )
                                    DividerLine()
                                    FieldRow(
                                        icon = AppIcons.Key,
                                        value = smsCode,
                                        onValueChange = {
                                            smsCode = it.filter { ch -> ch.isDigit() }.take(6)
                                        },
                                        placeholder = "验证码",
                                        imeAction = ImeAction.Done,
                                        numeric = true,
                                        trailing = {
                                            TextButton(
                                                enabled = counting == 0 && mobile.length == 11 && !busy,
                                                onClick = {
                                                    counting = 60
                                                    error = "网络错误"
                                                },
                                            ) {
                                                Text(if (counting > 0) "${counting}s" else "获取验证码")
                                            }
                                        },
                                        onDone = { error = "网络错误" },
                                    )
                                    DividerLine()
                                }

                                1 -> {
                                    FieldRow(
                                        icon = AppIcons.Profile,
                                        value = user,
                                        onValueChange = { user = it },
                                        placeholder = "用户名",
                                        imeAction = ImeAction.Next,
                                    )
                                    DividerLine()
                                    FieldRow(
                                        icon = AppIcons.Key,
                                        value = pass,
                                        onValueChange = { pass = it },
                                        placeholder = "密码",
                                        imeAction = ImeAction.Done,
                                        visualTransformation = if (visible) {
                                            VisualTransformation.None
                                        } else {
                                            PasswordVisualTransformation()
                                        },
                                        trailing = {
                                            IconButton(onClick = { visible = !visible }) {
                                                Icon(
                                                    if (visible) AppIcons.EyeOff else AppIcons.Eye,
                                                    contentDescription = if (visible) "隐藏密码" else "显示密码",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        },
                                        onDone = { error = "网络错误" },
                                    )
                                    DividerLine()
                                }

                                else -> {
                                    // 扫码：这里放的是一张彩蛋二维码
                                    Column(
                                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Surface(shape = RoundedCornerShape(16.dp), color = androidx.compose.ui.graphics.Color.White) {
                                            Image(
                                                painter = painterResource(R.drawable.rick_qr),
                                                contentDescription = "二维码",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.size(200.dp).padding(10.dp),
                                            )
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        Text(
                                            "扫一下试试",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = {
                                    // 前三种通道接口被封，统一提示网络错误；以后放开
                                    error = "网络错误"
                                },
                                enabled = !busy,
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                            ) {
                                if (busy) {
                                    LoadingIndicator(
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                } else {
                                    Text("登录")
                                }
                            }
                        }
                    }

                    if (error != null) {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            error!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            Spacer(Modifier.height(36.dp))
            Text(
                "该 App 与抖音 App 无任何关联",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
            )
        }
    }
}

@Composable
private fun DividerLine() {
    Spacer(Modifier.height(6.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun FieldRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    imeAction: ImeAction,
    numeric: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
    onDone: () -> Unit = {},
) {
    // 占位符和输入文字共用同一个 style，避免字号 / 字体不一致
    val style = MaterialTheme.typography.bodyLarge

    androidx.compose.foundation.layout.Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(14.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            textStyle = style.copy(color = MaterialTheme.colorScheme.onSurface),
            singleLine = true,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            visualTransformation = visualTransformation,
            keyboardOptions = KeyboardOptions(
                imeAction = imeAction,
                keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth()) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = style,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    inner()
                }
            },
        )
        if (trailing != null) {
            Spacer(Modifier.width(4.dp))
            trailing()
        }
    }
}

/** 桌面站点上找「登录」按钮并点击：SPA 渲染慢，最多重试 16 次（8 秒） */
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
