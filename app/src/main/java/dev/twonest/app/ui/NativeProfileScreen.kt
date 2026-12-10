package dev.twonest.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * 「我」页：原生资料头 + 作品 Tab。
 *
 * 资料（昵称、抖音号、获赞/粉丝）要登录态下的私有接口，现在还没有，
 * 所以数字先留 0、昵称留占位；右上角只保留设置入口（原来的三条杠按需求换成齿轮）。
 */
@Composable
fun NativeProfileScreen(
    onOpenSettings: () -> Unit,
    profileApi: dev.twonest.app.engine.ProfileApi? = null,
) {
    var tab by remember { mutableIntStateOf(0) }
    var profile by remember { mutableStateOf<dev.twonest.app.engine.ProfileApi.Profile?>(null) }

    LaunchedEffect(Unit) {
        profile = runCatching { profileApi?.load() }.getOrNull()
    }
    val tabs = listOf("作品", "推荐", "收藏", "喜欢")

    Column(Modifier.fillMaxSize()) {
        // 封面 + 头像 + 资料
        Box(Modifier.fillMaxWidth().height(190.dp)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.surfaceContainer,
                            ),
                        ),
                    ),
            )
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(6.dp),
            ) {
                Icon(
                    AppIcons.Settings,
                    contentDescription = "设置",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }

            Row(
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 14.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            AppIcons.Profile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(46.dp),
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.padding(bottom = 6.dp)) {
                    Text(
                        profile?.nickname?.ifBlank { "抖音用户" } ?: "抖音用户",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "抖音号：" + (profile?.uid?.ifBlank { "未获取" } ?: "未获取"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 统计
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Stat("获赞", formatStat(profile?.likes ?: 0))
            Stat("互关", formatStat(profile?.friends ?: 0))
            Stat("关注", formatStat(profile?.following ?: 0))
            Stat("粉丝", formatStat(profile?.followers ?: 0))
            Spacer(Modifier.weight(1f))
            FilledTonalButton(onClick = {}, enabled = false) { Text("编辑主页") }
        }

        // 作品 / 推荐 / 收藏 / 喜欢
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            tabs.forEachIndexed { i, label ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { tab = i },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (tab == i) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                    Box(
                        Modifier
                            .width(28.dp)
                            .height(3.dp)
                            .background(
                                if (tab == i) MaterialTheme.colorScheme.primary else Color.Transparent,
                                CircleShape,
                            ),
                    )
                }
            }
        }

        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.padding(top = 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "这里还没有内容",
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "作品、收藏、喜欢都要登录后从抖音同步；登录通了之后这一页会直接填上。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 40.dp),
                )
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatStat(n: Long): String = when {
    n >= 100_000_000 -> String.format("%.1f亿", n / 100_000_000.0)
    n >= 10_000 -> String.format("%.1fw", n / 10_000.0)
    else -> n.toString()
}
