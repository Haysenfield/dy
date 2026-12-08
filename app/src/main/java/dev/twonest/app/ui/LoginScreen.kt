package dev.twonest.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.twonest.app.engine.Passport
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 登录页：纯原生，没有任何 WebView。三种通道：
 * 账号密码 / 短信验证码 / 扫码（界面里生成官方二维码）。
 *
 * 版式照参考图：返回箭头 + 大标题 + 描边卡片 + 胶囊按钮；三种方式用 Connected button group 切换。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoginScreen(
    api: dev.twonest.app.engine.Api? = null,
    onClose: () -> Unit,
    onLoggedIn: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(0) } // 0 短信 1 账号密码 2 扫码

    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    var mobile by remember { mutableStateOf("") }
    var smsCode by remember { mutableStateOf("") }
    var counting by remember { mutableStateOf(0) }

    var qrUrl by remember { mutableStateOf("") }
    var qrToken by remember { mutableStateOf("") }

    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var probe by remember { mutableStateOf<String?>(null) }
    var probing by remember { mutableStateOf(false) }

    fun submit(block: suspend () -> Passport.Result) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            val r = block()
            busy = false
            if (r.ok) onLoggedIn() else error = r.message
        }
    }

    // 验证码倒计时
    LaunchedEffect(counting) {
        if (counting > 0) {
            delay(1000)
            counting -= 1
        }
    }

    // 扫码轮询：生成了二维码就一直等
    LaunchedEffect(qrToken) {
        if (qrToken.isBlank()) return@LaunchedEffect
        repeat(60) {
            delay(2000)
            val r = Passport.checkQr(qrToken)
            if (r.ok) {
                onLoggedIn()
                return@LaunchedEffect
            }
            if (!r.message.contains("等待")) error = r.message
        }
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
            Spacer(Modifier.height(10.dp))
            Text("TikTok", style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(26.dp))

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
            }

            Spacer(Modifier.height(20.dp))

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
                                onValueChange = { mobile = it.filter { ch -> ch.isDigit() }.take(11) },
                                placeholder = "手机号",
                                imeAction = ImeAction.Next,
                                numeric = true,
                            )
                            Divider()
                            FieldRow(
                                icon = AppIcons.Key,
                                value = smsCode,
                                onValueChange = { smsCode = it.filter { ch -> ch.isDigit() }.take(6) },
                                placeholder = "验证码",
                                imeAction = ImeAction.Done,
                                numeric = true,
                                trailing = {
                                    TextButton(
                                        enabled = counting == 0 && mobile.length == 11 && !busy,
                                        onClick = {
                                            scope.launch {
                                                val r = Passport.sendSms(mobile)
                                                if (r.ok) counting = 60 else error = r.message
                                            }
                                        },
                                    ) {
                                        Text(if (counting > 0) "${counting}s" else "获取验证码")
                                    }
                                },
                                onDone = {
                                    if (mobile.length == 11 && smsCode.isNotBlank()) {
                                        submit { Passport.loginWithSms(mobile, smsCode) }
                                    }
                                },
                            )
                            Divider()
                        }

                        1 -> {
                            FieldRow(
                                icon = AppIcons.Profile,
                                value = user,
                                onValueChange = { user = it },
                                placeholder = "用户名",
                                imeAction = ImeAction.Next,
                            )
                            Divider()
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
                                onDone = {
                                    if (user.isNotBlank() && pass.isNotBlank()) {
                                        submit { Passport.login(user.trim(), pass) }
                                    }
                                },
                            )
                            Divider()
                        }

                        else -> {
                            if (qrUrl.isBlank()) {
                                Text(
                                    "生成二维码后用抖音 App 扫码确认，登录态会写回本机。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 10.dp),
                                )
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    CoverImage(
                                        url = qrUrl,
                                        modifier = Modifier.size(190.dp),
                                        shape = RoundedCornerShape(16.dp),
                                        referer = "https://www.douyin.com/",
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            when (mode) {
                                0 -> submit { Passport.loginWithSms(mobile, smsCode) }
                                1 -> submit { Passport.login(user.trim(), pass) }
                                else -> if (qrUrl.isBlank()) {
                                    busy = true
                                    error = null
                                    scope.launch {
                                        val qr = Passport.createQr()
                                        busy = false
                                        if (qr.ok) {
                                            qrUrl = qr.imageUrl
                                            qrToken = qr.token
                                        } else {
                                            error = qr.message
                                        }
                                    }
                                }
                            }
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
                            Text(
                                when (mode) {
                                    0 -> "登录"
                                    1 -> "登录"
                                    else -> if (qrUrl.isBlank()) "生成二维码" else "重新生成"
                                },
                            )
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

            if (api != null) {
                val client = api
                TextButton(
                    enabled = !probing,
                    onClick = {
                        probing = true
                        scope.launch {
                            probe = runCatching { client.loginProbe() }
                                .getOrElse { "自检失败：" + (it.message ?: it::class.java.simpleName) }
                            probing = false
                        }
                    },
                ) {
                    Text(if (probing) "正在自检登录通道…" else "登录通道自检")
                }
            }

            Spacer(Modifier.height(40.dp))
            Text(
                "非官方客户端，与抖音及其公司无关联。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }

    if (probe != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { probe = null },
            title = { Text("登录通道自检") },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(probe!!, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { probe = null }) { Text("关闭") }
            },
        )
    }
}

@Composable
private fun Divider() {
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
    Row(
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
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                visualTransformation = visualTransformation,
                keyboardOptions = KeyboardOptions(
                    imeAction = imeAction,
                    keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
                ),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(4.dp))
            trailing()
        }
    }
}
