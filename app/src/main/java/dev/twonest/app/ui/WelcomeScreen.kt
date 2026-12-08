package dev.twonest.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.interaction.MutableInteractionSource

/**
 * 首次启动的选择页：登录 / 游客。
 *
 * 选择控件用 M3E 的 ButtonGroup + ToggleButton：按下时容器从圆角方形形变成圆形，
 * 两个按钮连成一条（connected 的首尾形状来自 ButtonGroupDefaults）。
 */
@Composable
fun WelcomeScreen(
    onGuest: () -> Unit,
    onLogin: () -> Unit,
) {
    var guest by remember { mutableStateOf(false) }

    // 未选中 = 方形（小圆角），按下 / 选中 = 圆形
    fun shapes() = ToggleButtonShapes(
        shape = RoundedCornerShape(10.dp),
        pressedShape = CircleShape,
        checkedShape = CircleShape,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(120.dp))

        Text(
            "TikTok",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "全原生播放器 · 不套网页",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(56.dp))

        val loginSource = remember { MutableInteractionSource() }
        val guestSource = remember { MutableInteractionSource() }

        ButtonGroup(
            overflowIndicator = {},
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            ToggleButton(
                checked = !guest,
                onCheckedChange = { guest = false },
                modifier = Modifier.weight(1f).animateWidth(loginSource),
                interactionSource = loginSource,
                shapes = shapes(),
                content = {
                    Text(
                        "登录",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                },
            )
            ToggleButton(
                checked = guest,
                onCheckedChange = { guest = true },
                modifier = Modifier.weight(1f).animateWidth(guestSource),
                interactionSource = guestSource,
                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(
                    shape = RoundedCornerShape(10.dp),
                    pressedShape = CircleShape,
                    checkedShape = CircleShape,
                ),
                content = {
                    Text(
                        "游客",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                },
            )
        }

        Spacer(Modifier.height(18.dp))

        Text(
            if (guest) {
                "游客模式只能刷视频。搜索、消息、点赞、评论都要登录后才能用。"
            } else {
                "用抖音官方账号登录，只登录这一次；之后点赞、评论、收藏都由原生界面直接发请求。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(40.dp))

        FilledTonalButton(
            onClick = { if (guest) onGuest() else onLogin() },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(if (guest) "以游客身份进入" else "去登录")
        }

        Spacer(Modifier.weight(1f))

        Text(
            "非官方客户端，与抖音及其公司无关联。登录页由站点自己渲染。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 28.dp),
        )
    }
}

/** 游客点到了需要登录的功能 */
@Composable
fun GuestLock(
    title: String,
    subtitle: String,
    onLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 32.dp),
        ) {
            androidx.compose.material3.Icon(
                AppIcons.Profile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(44.dp),
            )
            Spacer(Modifier.height(14.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            FilledTonalButton(onClick = onLogin) { Text("去登录") }
        }
    }
}
