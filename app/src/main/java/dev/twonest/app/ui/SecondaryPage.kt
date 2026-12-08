package dev.twonest.app.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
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
 * 二级页面容器，转场照 Android 16 的预测性返回：
 * - 打开：从右侧滑入，同时从 0.92 放大到 1、圆角从 28dp 收到 0
 * - 返回手势：页面跟着手指往右退，同步缩小、起圆角，露出下面的页面；
 *   松手取消就弹回去，完成则继续退回
 * - 直接返回（返回键 / 页面里的返回按钮）：走同一段动画，只是没有跟手阶段
 */
@Composable
fun SecondaryPage(
    onClose: () -> Unit,
    content: @Composable (close: () -> Unit) -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val spec = spring<Float>(dampingRatio = 0.9f, stiffness = 480f)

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
                progress.snapTo(1f - ev.progress.coerceIn(0f, 1f))
            }
            progress.animateTo(0f, spec)
            onClose()
        } catch (c: CancellationException) {
            progress.animateTo(1f, spec)
        }
    }

    val cornerPx = with(androidx.compose.ui.platform.LocalDensity.current) { 28.dp.toPx() }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = progress.value
                translationX = (1f - p) * size.width * 0.28f
                val s = 0.92f + 0.08f * p
                scaleX = s
                scaleY = s
                val r = (1f - p) * cornerPx
                shape = RoundedCornerShape(r)
                clip = r > 0.5f
                alpha = 0.65f + 0.35f * p
            },
    ) {
        content { close() }
    }
}
