package dev.twonest.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.twonest.app.web.FeedCard
import dev.twonest.app.web.FeedScript

private val FeedBg = Color(0xFF0B0B0F)
private val FeedSurface = Color(0xFF17171C)
private val FeedText = Color(0xFFF2F2F5)
private val FeedMuted = Color(0xFF9A9AA3)
private val FeedAccent = Color(0xFFFE2C55)

/**
 * 刷视频页的原生 MD3E 视频流：
 * 顶部 精选 / 关注 / 推荐，可切单栏 / 双栏；卡片数据来自已经渲染好的网页。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FeedBoard(
    items: List<FeedCard>,
    loading: Boolean,
    dual: Boolean,
    selectedTab: Int,
    onTab: (Int) -> Unit,
    onToggleDual: () -> Unit,
    onRefresh: () -> Unit,
    onOpen: (FeedCard) -> Unit,
    onOpenWeb: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().background(FeedBg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 8.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "抖音",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = FeedText,
            )
            Spacer(Modifier.weight(1f))
            FeedPill(
                label = if (dual) "双栏" else "单栏",
                selected = false,
                icon = if (dual) AppIcons.Grid else AppIcons.Stream,
                onClick = onToggleDual,
            )
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onRefresh) {
                Icon(AppIcons.Refresh, contentDescription = "刷新", tint = FeedMuted)
            }
        }

        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FeedScript.TABS.forEachIndexed { index, tab ->
                FeedPill(
                    label = tab.label,
                    selected = index == selectedTab,
                    onClick = { onTab(index) },
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading && items.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) { LoadingIndicator(color = FeedAccent) }

                items.isEmpty() -> Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "没有拿到视频列表",
                        style = MaterialTheme.typography.titleMedium,
                        color = FeedText,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "抖音这次没把卡片渲染出来，可以先看网页版。",
                        style = MaterialTheme.typography.bodySmall,
                        color = FeedMuted,
                    )
                    Spacer(Modifier.size(18.dp))
                    FilledTonalButton(onClick = onOpenWeb) { Text("打开网页版") }
                }

                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(if (dual) 2 else 1),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items, key = { it.id }) { card ->
                        FeedCardView(card, dual) { onOpen(card) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedCardView(card: FeedCard, dual: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(if (dual) 18.dp else 22.dp))
            .background(FeedSurface)
            .clickable(onClick = onClick),
    ) {
        CoverImage(
            url = card.cover,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            shape = RoundedCornerShape(
                topStart = if (dual) 18.dp else 22.dp,
                topEnd = if (dual) 18.dp else 22.dp,
                bottomStart = 0.dp,
                bottomEnd = 0.dp,
            ),
            fallback = Color(0xFF232329),
        )
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Text(
                text = card.title.ifBlank { "抖音视频" },
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = if (dual) 13.sp else 15.sp,
                ),
                color = FeedText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    AppIcons.Heart,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = FeedMuted,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = card.like.ifBlank { "点赞" },
                    style = MaterialTheme.typography.labelSmall,
                    color = FeedMuted,
                )
            }
        }
    }
}

@Composable
private fun FeedPill(
    label: String,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) FeedAccent else FeedSurface,
        contentColor = if (selected) Color.White else FeedMuted,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            )
        }
    }
}
