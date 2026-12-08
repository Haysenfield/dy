package dev.twonest.app.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 二级页面的统一容器：右侧滑入 + 淡入，关闭时原路退回。
 *
 * 返回手势走 PredictiveBackHandler —— API 34+ 拖动时页面跟着手指退，
 * 松手取消就弹回去；低版本等同普通返回。内容通过 [content] 拿到 close 回调，
 * 这样页面里的返回按钮也能走同一段动画。
 */
@Composable
fun SecondaryPage(
    onClose: () -> Unit,
    content: @Composable (close: () -> Unit) -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val spec = spring<Float>(dampingRatio = 0.92f, stiffness = 420f)

    fun close() {
        scope.launch {
            progress.animateTo(0f, spec)
            onClose()
        }
    }

    LaunchedEffect(Unit) { progress.animateTo(1f, spec) }

    PredictiveBackHandler(enabled = true) { events ->
        try {
            events.collect { ev ->
                // 手指往回拉多少，页面就退多少（至少保留 35% 可见，避免整页消失）
                progress.snapTo(0.35f + 0.65f * (1f - ev.progress.coerceIn(0f, 1f)))
            }
            progress.animateTo(0f, spec)
            onClose()
        } catch (c: CancellationException) {
            progress.animateTo(1f, spec)
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationX = (1f - progress.value) * 96.dp.toPx()
                alpha = progress.value
            },
    ) {
        Box(Modifier.fillMaxSize()) {
            content { close() }
        }
    }
}
