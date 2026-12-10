package dev.twonest.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 设置页（二级页面）。按需求只放两样：
 * 1. 深色 / 浅色切换（Connected button group，按压时保留那点弹性）
 * 2. 目前已有的设置项
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    dark: Boolean,
    onDarkChange: (Boolean) -> Unit,
    adFilter: Boolean,
    onAdFilter: (Boolean) -> Unit,
    desktopUa: Boolean,
    onDesktopUa: (Boolean) -> Unit,
    onOpenAccount: () -> Unit,
    onResetMode: () -> Unit,
    onClearSite: () -> Unit,
    onOpenProbe: () -> Unit,
    onOpenVideo: () -> Unit,
    onClose: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(AppIcons.Back, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "外观",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
            )

            ButtonGroup(
                overflowIndicator = {},
                modifier = Modifier.fillMaxWidth(),
            ) {
                toggleableItem(
                    checked = !dark,
                    label = "浅色",
                    onCheckedChange = { if (it) onDarkChange(false) },
                    weight = 1f,
                )
                toggleableItem(
                    checked = dark,
                    label = "深色",
                    onCheckedChange = { if (it) onDarkChange(true) },
                    weight = 1f,
                )
            }

            Spacer(Modifier.height(10.dp))
            SettingSwitch(
                title = "去广告",
                subtitle = "按广告容器与「广告 / 赞助」角标清扫网页内容",
                checked = adFilter,
                onCheckedChange = onAdFilter,
            )
            SettingSwitch(
                title = "桌面版 UA",
                subtitle = "网页标签用桌面 Chrome 标识",
                checked = desktopUa,
                onCheckedChange = onDesktopUa,
            )

            Spacer(Modifier.height(10.dp))
            Text(
                "账号与数据",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            SettingRow("登录 / 账号", "打开登录页（短信 / 密码 / 扫码 / Web）") { onOpenAccount() }
            SettingRow("重新选择登录或游客", "回到首次启动的选择页") { onResetMode() }
            SettingRow("清除 Cookie", "退出登录并清掉站点数据") { onClearSite() }

            Spacer(Modifier.height(10.dp))
            Text(
                "开发者",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            SettingRow("M1 接口探针", "在隐藏 WebView 里跑一遍数据链路自检") { onOpenProbe() }
            SettingRow("M3 原生视频", "独立打开原生播放器页面") { onOpenVideo() }

            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun SettingRow(title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
