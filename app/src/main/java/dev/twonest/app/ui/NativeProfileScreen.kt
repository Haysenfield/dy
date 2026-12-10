package dev.twonest.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
 * 「我」页：资料头 + 四个 Tab + 作品网格。
 *
 * 整页是一个 LazyVerticalGrid，资料头是跨行 item —— 向上滑时它会跟着滚走，
 * 不会像固定头那样一直占着屏幕。
 */
@Composable
fun NativeProfileScreen(
    onOpenSettings: () -> Unit,
    profileApi: dev.twonest.app.engine.ProfileApi? = null,
    api: dev.twonest.app.engine.Api? = null,
    onOpenPrivate: (() -> Unit)? = null,
) {
    var tab by remember { mutableIntStateOf(0) }
    var profile by remember { mutableStateOf<dev.twonest.app.engine.ProfileApi.Profile?>(null) }
    var posts by remember {
        mutableStateOf<List<dev.twonest.app.engine.ProfileApi.Post>>(emptyList())
    }
    val tabs = listOf("作品", "推荐", "收藏", "喜欢")

    var privateCount by remember { mutableIntStateOf(-1) }

    LaunchedEffect(Unit) {
        profile = runCatching { profileApi?.load() }.getOrNull()
    }

    LaunchedEffect(profile?.secUid) {
        val sec = profile?.secUid.orEmpty()
        if (sec.isNotBlank()) {
            privateCount = runCatching { profileApi?.privatePosts(sec)?.size }
                .getOrNull() ?: 0
        }
    }

    LaunchedEffect(tab, profile?.secUid) {
        val sec = profile?.secUid.orEmpty()
        posts = when {
            tab == 1 -> runCatching { api?.feed(18) }.getOrNull().orEmpty()
                .map { dev.twonest.app.engine.ProfileApi.Post(it.id, it.cover) }
            sec.isBlank() -> emptyList()
            tab == 2 -> runCatching { profileApi?.posts(sec, "collect") }.getOrNull().orEmpty()
            tab == 3 -> runCatching { profileApi?.posts(sec, "favorite") }.getOrNull().orEmpty()
            else -> {
                // 私密作品只在二级页出现：主页按 id 过滤掉
                val list = runCatching { profileApi?.posts(sec, "post") }.getOrNull().orEmpty()
                val priv = runCatching { profileApi?.privatePosts(sec) }.getOrNull()
                    .orEmpty().map { it.id }.toSet()
                list.filter { it.id !in priv }
            }
        }
    }

    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val collapsed by androidx.compose.runtime.derivedStateOf {
        grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > 160
    }

    Box(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = grid,
        modifier = Modifier.fillMaxSize(),
    ) {
        // ---------- 资料头（跨整行，跟着滚动收起）
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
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
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(6.dp),
                    ) {
                        Icon(
                            AppIcons.Settings,
                            contentDescription = "设置",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 20.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        if (!profile?.avatar.isNullOrBlank()) {
                            CoverImage(
                                url = profile!!.avatar,
                                modifier = Modifier.size(84.dp),
                                shape = CircleShape,
                                fallback = MaterialTheme.colorScheme.surfaceContainerHighest,
                            )
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ) {
                                Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                                    Icon(
                                        AppIcons.Profile,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(46.dp),
                                    )
                                }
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
                            val barWidth by animateDpAsState(
                                targetValue = if (tab == i) 28.dp else 6.dp,
                                animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
                                label = "tabBar",
                            )
                            val barColor by animateColorAsState(
                                targetValue = if (tab == i) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    Color.Transparent
                                },
                                label = "tabColor",
                            )
                            Box(
                                Modifier
                                    .width(barWidth)
                                    .height(3.dp)
                                    .background(barColor, CircleShape),
                            )
                        }
                    }
                }

                // 私密作品：只在「作品」页出现，外框照抖音
                if (tab == 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .clickable { onOpenPrivate?.invoke() },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ) {
                                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                    Icon(
                                        AppIcons.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "私密作品",
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            if (privateCount >= 0) {
                                Text(
                                    privateCount.toString(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "›",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // ---------- 作品网格
        items(posts.size) { i ->
            val post = posts[i]
            Box {
                CoverImage(
                    url = post.cover,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.75f)
                        .padding(1.dp),
                    shape = RoundedCornerShape(2.dp),
                )
                if (post.top) {
                    Surface(
                        color = Color(0xFFFFC107),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.padding(6.dp),
                    ) {
                        Text(
                            "置顶",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.Black,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }

        if (posts.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "暂时没有更多了",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp),
                )
            }
        }

        if (posts.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 56.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("这里还没有内容", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "登录后作品、收藏、喜欢会从抖音同步过来。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 40.dp),
                    )
                }
            }
        }
    }

    androidx.compose.animation.AnimatedVisibility(
        visible = collapsed,
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { -it },
        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { -it },
        modifier = Modifier.align(Alignment.TopCenter),
    ) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    profile?.nickname?.ifBlank { "抖音用户" } ?: "抖音用户",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(12.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.weight(1f).height(36.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            AppIcons.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "搜索我的内容",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        AppIcons.Settings,
                        contentDescription = "设置",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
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
