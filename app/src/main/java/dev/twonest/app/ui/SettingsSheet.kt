package dev.twonest.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.twonest.app.web.AppProfile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    app: AppProfile,
    themeMode: Int,
    onThemeMode: (Int) -> Unit,
    expressive: Boolean,
    onExpressive: (Boolean) -> Unit,
    adFilter: Boolean,
    onAdFilter: (Boolean) -> Unit,
    desktopUa: Boolean,
    onDesktopUa: (Boolean) -> Unit,
    onOpenAccount: () -> Unit,
    onOpenProbe: () -> Unit,
    onOpenVideo: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onClearSite: () -> Unit,
    onDismiss: () -> Unit,
) {
    val themeLabels = listOf("跟随系统", "浅色", "深色")

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = app.name,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onOpenInBrowser) {
                    Icon(AppIcons.OpenInBrowser, contentDescription = "用浏览器打开")
                }
            }

            ThemePills(selected = themeMode, onSelect = onThemeMode)

            SwitchRow(
                title = "表现力动效",
                subtitle = "MotionScheme.expressive()；关掉退回标准动效",
                checked = expressive,
                onCheckedChange = onExpressive,
            )

            HorizontalDivider()

            SwitchRow(
                title = "去广告",
                subtitle = "按广告容器和「广告 / 赞助」角标清扫，跟着页面滚动持续生效",
                checked = adFilter,
                onCheckedChange = onAdFilter,
            )

            SwitchRow(
                title = "桌面版 UA",
                subtitle = "去掉 wv 标识的桌面 Chrome + 1:1 视口；关掉用移动 UA",
                checked = desktopUa,
                onCheckedChange = onDesktopUa,
            )

            HorizontalDivider()

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = onOpenAccount, modifier = Modifier.weight(1f)) {
                    Text("登录 / 账号")
                }
                FilledTonalButton(onClick = onClearSite) {
                    Text("清除 Cookie")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = onOpenProbe, modifier = Modifier.weight(1f)) {
                    Text("M1 接口探针")
                }
                FilledTonalButton(onClick = onOpenVideo, modifier = Modifier.weight(1f)) {
                    Text("M3 原生视频")
                }
            }
            Text(
                text = "隐藏 WebView 里跑四个接口，打印每步成败与字段样例；原生改造从这里起步",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                text = "双栖 0.2.0 · 只做外壳，内容全部由官网渲染 · 非官方应用，与" +
                    "小红书、抖音及各自公司无任何关联",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** MD3E 胶囊：图标在上、文字在下，选中填色。 */
@Composable
private fun ThemePills(selected: Int, onSelect: (Int) -> Unit) {
    val items = listOf(
        "跟随系统" to AppIcons.Auto,
        "浅色" to AppIcons.Sun,
        "深色" to AppIcons.Moon,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEachIndexed { i, (label, icon) ->
            val active = selected == i
            Surface(
                onClick = { onSelect(i) },
                shape = RoundedCornerShape(50),
                color = if (active) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (active) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.weight(1f),
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.height(4.dp))
                    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}
