package dev.twonest.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.twonest.app.engine.ProbeReport
import dev.twonest.app.engine.ProbeRunner
import dev.twonest.app.engine.ProbeStep

/**
 * M1 探针页：一条链跑完四个接口，每步一行结论，复制全文贴回聊天。
 * 打开即跑。隐藏 WebView 由 [ProbeRunner] 挂到 decorView（全屏、透明、不截触摸）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProbeScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    if (activity == null) {
        Scaffold { inner ->
            Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) {
                Text("拿不到 Activity，探针跑不了")
            }
        }
        return
    }
    val runner = remember(activity) { ProbeRunner(activity) }
    val report by runner.report.collectAsStateWithLifecycle()
    val progress by runner.progress.collectAsStateWithLifecycle()
    var showRaw by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(runner) { runner.start() }
    DisposableEffect(runner) {
        onDispose { runner.dispose() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("M1 探针") },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(AppIcons.Back, "返回") }
                },
                actions = {
                    IconButton(onClick = {
                        runner.start()
                        showRaw = false
                    }) { Icon(AppIcons.Refresh, "重跑") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { inner ->
        Box(modifier = Modifier.fillMaxSize().padding(inner)) {
            // 隐藏 WebView 由 runner 挂到 decorView（全屏、透明、不吃触摸），这里不用占位
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SectionSpeed()
                Text(
                    "打开 douyin.com → 数据源与签名 → 取一条视频 id → 详情 / 推荐流 / 评论 / 点赞。\n" +
                        "每步独立计成败；前面挂了后面照样跑，写清原因。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (progress != null && report == null) {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text("正在跑：$progress", style = MaterialTheme.typography.labelLarge)
                }

                report?.let { r ->
                    Headline(r)
                    if (r.videoId.isNotBlank()) {
                        Text(
                            "探针视频 ${r.videoId}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    r.steps.forEach { s -> StepRow(s) }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilledTonalButton(onClick = {
                            copy(context, r.text())
                            copied = true
                        }) { Text(if (copied) "已复制" else "复制全文") }
                        FilledTonalButton(onClick = { showRaw = !showRaw }) {
                            Text(if (showRaw) "收起原始" else "看原始 JSON")
                        }
                    }

                    if (showRaw) {
                        r.steps.filter { it.raw.isNotBlank() }.forEach { s ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(
                                        s.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        pretty(s.raw),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
                if (report == null && progress == null) {
                    // 还没开跑（首帧）
                    Spacer(Modifier.height(24.dp))
                }
                Spacer(Modifier.height(48.dp))
            }
        }
    }
}

@Composable
private fun SectionSpeed() {
    val scheme = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("1 数据源", "2 详情", "3 推荐流", "4 评论", "5 点赞").forEach { label ->
            Surface(
                shape = CircleShape,
                color = scheme.surfaceContainerHigh,
                contentColor = scheme.onSurfaceVariant,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun Headline(r: ProbeReport) {
    val all = r.passed == r.total
    // 浅色下用深绿 / 深赭，深色下用亮一档的，保证对比度
    val dark = isSystemInDarkTheme()
    val tint = when {
        all && dark -> Color(0xFF9BE79F)
        all -> Color(0xFF2E7D32)
        dark -> Color(0xFFFFB596)
        else -> Color(0xFF8C3A1E)
    }
    val login = probeLoginHint(r.cookieNames)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            if (all) "全部通过 ${r.passed}/${r.total}" else "通过 ${r.passed}/${r.total}",
            style = MaterialTheme.typography.headlineSmall,
            color = tint,
        )
        Text(
            "${r.costMs} ms · $login",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (r.cookieNames.isNotEmpty()) {
            Text(
                r.cookieNames.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StepRow(s: ProbeStep) {
    val dark = isSystemInDarkTheme()
    val tint = when {
        s.ok && dark -> Color(0xFF9BE79F)
        s.ok -> Color(0xFF2E7D32)
        else -> MaterialTheme.colorScheme.error
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = tint.copy(alpha = 0.14f)) {
                    Text(
                        if (s.ok) "✓" else "✗",
                        color = tint,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
                    )
                }
                Spacer(Modifier.size(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        s.verdict,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (s.detail.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    s.detail,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun copy(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("M1 探针", text))
    Toast.makeText(context, "报告已复制", Toast.LENGTH_SHORT).show()
}

private fun pretty(raw: String): String = runCatching {
    org.json.JSONObject(raw).toString(2)
}.getOrElse { raw }

/** 有没有登录态：Cookie 里那几个 session 有没有出现 */
private fun probeLoginHint(names: List<String>): String {
    val keys = listOf("sessionid", "sessionid_ss", "sid_tt", "sid_guard", "passport_csrf_token", "odin_tt")
    val hit = keys.filter { k -> names.any { it.equals(k, ignoreCase = true) } }
    return if (hit.isEmpty()) "未登录（Cookie 里没有 sessionid/sid_tt）" else "已登录迹象：${hit.joinToString(", ")}"
}

/** Compose 的 LocalContext 可能是 ContextWrapper，往上找真正的 Activity */
private fun android.content.Context.findActivity(): android.app.Activity? {
    var c: android.content.Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return c as? android.app.Activity
}
