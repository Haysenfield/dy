package dev.twonest.app.ui

import android.os.Build
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * 主题入口走 [MaterialExpressiveTheme]，颜色交给系统 / M3E 基线，不锁品牌色。
 *
 * 用 expressive 入口而不是 MaterialTheme 的收益不是「更好看」，是两件实际的事：
 * 1. 它会置上 LocalUsingExpressiveTheme，组件据此选 expressive 的默认形态
 *    （按钮形变、导航项指示器、悬浮工具栏容器形状），不用每个调用点自己传 shapes。
 * 2. 它要求必须给 MotionScheme：动效从此只有一个来源，
 *    而不是各处手写 tween(300) 导致同一个展开动作在两个页面快慢不一。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TwoNestTheme(
    darkTheme: Boolean,
    expressiveMotion: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        // Android 12+ 直接吃壁纸取色，这是最「Material 3」的一档
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        darkTheme -> darkColorScheme()
        // M3E 自带的浅色基线（onXContainer 换成 M3E 调的色）
        else -> expressiveLightColorScheme()
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = if (expressiveMotion) MotionScheme.expressive() else MotionScheme.standard(),
        content = content,
    )
}
