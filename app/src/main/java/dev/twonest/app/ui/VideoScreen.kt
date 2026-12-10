package dev.twonest.app.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.border
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import dev.twonest.app.engine.Api
import kotlinx.coroutines.launch

/**
 * M3：原生视频页。没有任何可见网页——
 * 数据来自 [Api]（隐藏 WebView 里的站点同源 fetch），画面来自 Media3 ExoPlayer。
 *
 * 一个播放器 + 一个 pager：pager 只画覆盖层（作者/文案/右侧操作栏），
 * 播放器始终在底下，切页时换 MediaItem。这样不会为每页建一个解码器。
 */
private val Accent = Color(0xFFFE2C55)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoScreen(
    api: Api,
    initial: List<Api.Aweme> = emptyList(),
    startId: String? = null,
    onClose: (() -> Unit)? = null,
    onLogin: (() -> Unit)? = null,
    onSheetVisible: ((Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var items by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(initial.isEmpty()) }
    var commentFor by remember { mutableStateOf<Api.Aweme?>(null) }
    var loginPrompt by remember { mutableStateOf(false) }

    // 评论面板：一个高度锚点 + 拖动偏移，视频跟着它一起上移
    val cfg = LocalConfiguration.current
    val density = LocalDensity.current
    val screenPx = with(density) { cfg.screenHeightDp.dp.toPx() }
    val halfPx = screenPx * 0.60f
    val fullPx = screenPx * 0.92f
    val sheetAnchor = remember { Animatable(0f) }
    var sheetDrag by remember { mutableStateOf(0f) }
    var sheetExpanded by remember { mutableStateOf(false) }
    // 只在布局/绘制阶段读：动画时不会每帧重组整页（之前发烫的原因之一）
    val panelHeight = remember {
        androidx.compose.runtime.derivedStateOf {
            (sheetAnchor.value + sheetDrag).coerceIn(0f, fullPx)
        }
    }

    fun openComments(item: Api.Aweme) {
        commentFor = item
        sheetExpanded = false
        sheetDrag = 0f
        onSheetVisible?.invoke(true)
        scope.launch { sheetAnchor.animateTo(halfPx, spring(0.82f, 380f)) }
    }

    fun settleTo(target: Float, expandedFlag: Boolean) {
        scope.launch {
            sheetAnchor.snapTo(panelHeight.value)
            sheetDrag = 0f
            sheetExpanded = expandedFlag
            sheetAnchor.animateTo(target, spring(0.82f, 380f))
        }
    }

    fun closeComments() {
        scope.launch {
            sheetDrag = 0f
            sheetAnchor.animateTo(0f, spring(0.9f, 420f))
            commentFor = null
            sheetExpanded = false
            onSheetVisible?.invoke(false)
        }
    }

    val liked = remember { mutableStateListOf<String>() }

    LaunchedEffect(Unit) {
        if (!api.ensureReady()) {
            error = "douyin.com 没加载完"
            loading = false
            return@LaunchedEffect
        }
        // 从作品/收藏/喜欢点进来：先取这一条，再补推荐流
        val sid = startId
        if (sid != null && items.isEmpty()) {
            runCatching { api.detail(sid) }.getOrNull()
                ?.takeIf { it.playUrl.isNotBlank() }
                ?.let { items = listOf(it) }
        }

        if (items.isEmpty()) {
            runCatching { api.feed(20) }
                .onSuccess { list ->
                    items = list.filter { it.playUrl.isNotBlank() }
                    if (items.isEmpty()) error = "推荐流是空的（未登录或风控）"
                }
                .onFailure { error = it.message ?: it::class.java.simpleName }
            loading = false
        }
    }

    // 播放器：直链 CDN 认 Referer / UA / Cookie（WebView 的 CookieManager 与 ExoPlayer 不共享）
    val player = remember {
        val cookie = android.webkit.CookieManager.getInstance()
            .getCookie("https://www.douyin.com").orEmpty()
        val headers = buildMap {
            put("Referer", "https://www.douyin.com/")
            put("Origin", "https://www.douyin.com")
            put("Accept", "*/*")
            put(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/141.0.0.0 Mobile Safari/537.36",
            )
            if (cookie.isNotBlank()) put("Cookie", cookie)
        }
        // 坏镜像要尽快失败，否则首帧要等一个超时
        val http = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(headers)
            .setConnectTimeoutMs(6000)
            .setReadTimeoutMs(8000)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            // 首帧更快：缓冲门槛调低（默认要 2.5s 才起播）
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(1500, 8000, 500, 1000)
                    .build(),
            )
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_ONE
                playWhenReady = true
            }
    }
    DisposableEffect(Unit) { onDispose { player.release() } }

    // 退到后台立刻停：后台解码是发烫和掉电的主要来源
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> player.pause()
                androidx.lifecycle.Lifecycle.Event.ON_START -> player.play()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var loadingMore by remember { mutableStateOf(false) }
    suspend fun loadMore() {
        if (loadingMore) return
        loadingMore = true
        val next = runCatching { api.feed(20) }.getOrDefault(emptyList())
        val seen = items.map { it.id }.toSet()
        val add = next.filter { it.id !in seen && it.playUrl.isNotBlank() }
        if (add.isNotEmpty()) items = items + add
        loadingMore = false
    }

    var posMs by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var durMs by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var boosted by remember { mutableStateOf(false) }

    var mirror by remember { mutableStateOf(0) }
    val pager = rememberPagerState { items.size.coerceAtLeast(1) }

    // 快到底就续一页（服务端每次回一小批，去重后追加）
    LaunchedEffect(pager.currentPage, items.size) {
        if (items.isNotEmpty() && pager.currentPage >= items.size - 2) loadMore()
    }
    val current = items.getOrNull(pager.currentPage)

    LaunchedEffect(current?.id) {
        while (true) {
            runCatching {
                posMs = player.currentPosition.coerceAtLeast(0L)
                val d = player.duration
                durMs = if (d > 0) d else 0L
            }
            kotlinx.coroutines.delay(300)
        }
    }


    LaunchedEffect(items.size, pager.currentPage) {
        val target = current ?: return@LaunchedEffect
        if (target.playUrl.isBlank()) return@LaunchedEffect
        if (player.currentMediaItem?.mediaId != target.id) {
            mirror = 0
            val urls = target.playUrls.ifEmpty { listOf(target.playUrl) }
            player.setMediaItem(MediaItem.Builder().setUri(urls[0]).setMediaId(target.id).build())
            player.prepare()
        }
        player.play()
    }

    var playError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                playError = error.errorCodeName + ": " + (error.message ?: "")
                // 直链过期或被拒时回源刷新一次
                val target = items.getOrNull(pager.currentPage) ?: return
                // 先换镜像：同一视频通常有 2~6 条不同 CDN 的直链
                val urls = target.playUrls.ifEmpty { listOf(target.playUrl) }
                if (mirror + 1 < urls.size) {
                    mirror += 1
                    player.setMediaItem(
                        MediaItem.Builder().setUri(urls[mirror]).setMediaId(target.id).build(),
                    )
                    player.prepare()
                    player.play()
                    return
                }
                scope.launch {
                    val fresh = runCatching { api.detail(target.id) }.getOrNull() ?: return@launch
                    if (fresh.playUrl.isBlank()) return@launch
                    player.setMediaItem(
                        MediaItem.Builder().setUri(fresh.playUrl).setMediaId(fresh.id).build(),
                    )
                    player.prepare()
                    player.play()
                    playError = null
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }


    Box(Modifier.fillMaxSize().background(Color.Black)) {

        // 视频层整体上移（只失效绘制层，不改 SurfaceView 尺寸）：覆盖层留在原地
        Box(
            Modifier
                .fillMaxSize()
                // 跟手 + 面板让位都用布局位移（不用 graphicsLayer，图层会黑掉 TextureView）
                .layout { measurable, constraints ->
                    val h = constraints.maxHeight
                    val placeable = measurable.measure(
                        Constraints.fixed(constraints.maxWidth, h),
                    )
                    val follow = -(pager.currentPageOffsetFraction * h).toInt()
                    val lift = -(panelHeight.value * 0.30f).toInt()
                    layout(constraints.maxWidth, h) { placeable.place(0, follow + lift) }
                },
        ) {

        // 播放面：始终只有一层。竖屏视频铺满，横屏/方形视频整幅显示，不裁掉画面
        val portrait = current == null || current.height <= 0 || current.height >= current.width
        AndroidView(
            factory = { ctx ->
                // surface_type=texture_view 在 layout XML 里指定：
                // SurfaceView 被 Compose 覆盖层压住时会丢画面，TextureView 不会
                (android.view.LayoutInflater.from(ctx)
                    .inflate(dev.twonest.app.R.layout.player_view, null) as PlayerView).apply {
                    this.player = player
                }
            },
            update = { view ->
                val mode = if (portrait) {
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                } else {
                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
                if (view.resizeMode != mode) view.resizeMode = mode
            },
            modifier = Modifier.fillMaxSize(),
        )

        playError?.let { msg ->
            Text(
                text = msg.take(120),
                color = Color(0xFFFFB4AB),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(12.dp),
            )
        }

        if (loading) {
            CircularProgressIndicator(
                color = Accent,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (error != null && items.isEmpty()) {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(error!!, color = Color.White)
                onClose?.let { TextButton(onClick = it) { Text("返回") } }
            }
        }
        }

        if (items.isNotEmpty()) {
            VerticalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1,
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pager,
                    pagerSnapDistance = PagerSnapDistance.atMost(1),
                ),
            ) { page ->
                val item = items[page]
                PageOverlay(
                    item = item,
                    liked = liked.contains(item.id),
                    onTogglePlay = { if (player.isPlaying) player.pause() else player.play() },
                    onSpeed = { fast ->
                        boosted = fast
                        player.setPlaybackSpeed(if (fast) 2f else 1f)
                    },
                    onLike = {
                        scope.launch {
                            val on = !liked.contains(item.id)
                            when (val r = api.like(item.id, on)) {
                                is Api.WriteResult.Ok ->
                                    if (on) liked.add(item.id) else liked.remove(item.id)
                                is Api.WriteResult.NeedLogin -> loginPrompt = true
                                is Api.WriteResult.Failed ->
                                    Toast.makeText(context, "点赞失败：${r.msg.ifBlank { "code=${r.code}" }}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onComment = { openComments(item) },
                    onCollect = {
                        Toast.makeText(context, "收藏要登录后走网页按钮，M3 先不做", Toast.LENGTH_SHORT).show()
                    },
                    onShare = {
                        runCatching {
                            context.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, "https://www.douyin.com/video/${item.id}")
                                    },
                                    "分享到",
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                )
            }
        }


        // 进度条放在覆盖层之上，才收得到拖动；位置固定，不跟视频/面板移动
        Box(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            VideoSeekBar(
                position = posMs,
                duration = durMs,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
                onSeek = { f -> player.seekTo((f * durMs).toLong()) },
            )
        }

        // 顶栏：独立打开时留一个返回；作为标签页时不占位置（不跟着上移）
        if (onClose != null) {
            Row(
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(AppIcons.Back, contentDescription = "返回", tint = Color.White)
                }
            }
        }
    }

    if (loginPrompt) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { loginPrompt = false },
            title = { Text("需要登录") },
            text = { Text("点赞要站点自己的登录态。登录一次后，点赞、收藏都由原生界面直接发请求。") },
            confirmButton = {
                TextButton(onClick = {
                    loginPrompt = false
                    onLogin?.invoke()
                }) { Text("去登录") }
            },
            dismissButton = {
                TextButton(onClick = { loginPrompt = false }) { Text("再说") }
            },
        )
    }

    // 返回键 / 侧滑返回：先关评论区（API 34+ 有预测性动画，低版本等同于普通返回）
    val panelOpen = commentFor != null
    PredictiveBackHandler(enabled = panelOpen) { progress ->
        try {
            progress.collect { ev ->
                sheetDrag = 0f
                sheetAnchor.snapTo((1f - ev.progress.coerceIn(0f, 1f)) * halfPx)
            }
            closeComments()
        } catch (c: kotlinx.coroutines.CancellationException) {
            sheetAnchor.animateTo(halfPx, spring(0.82f, 380f))
        }
    }

    commentFor?.let { aweme ->
        // 用全屏 Dialog 承载面板：它铺在窗口层，能把底栏一起盖住
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { closeComments() },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            val dialogView = LocalView.current
            LaunchedEffect(Unit) {
                // 不要系统那层半透明遮罩，视频保持原亮度
                (dialogView.parent as? androidx.compose.ui.window.DialogWindowProvider)
                    ?.window?.setDimAmount(0f)
            }
            CommentPanel(
            api = api,
            aweme = aweme,
            loggedIn = api.isLoggedIn(),
            heightPx = { panelHeight.value },
            expanded = sheetExpanded,
            onLogin = { closeComments(); onLogin?.invoke() },
            onDismiss = { closeComments() },
            onDragBy = { dy ->
                sheetDrag = (sheetDrag - dy).coerceIn(-sheetAnchor.value, fullPx - sheetAnchor.value)
            },
            onRequestExpand = { settleTo(fullPx, true) },
            onDragEnd = {
                val h = panelHeight.value
                when {
                    h < halfPx * 0.55f -> closeComments()
                    h > (halfPx + fullPx) / 2f -> settleTo(fullPx, true)
                    else -> settleTo(halfPx, false)
                }
            },
            )
        }
    }
}

@Composable
private fun PageOverlay(
    item: Api.Aweme,
    liked: Boolean,
    onTogglePlay: () -> Unit,
    onSpeed: (Boolean) -> Unit,
    onLike: () -> Unit,
    onComment: () -> Unit,
    onCollect: () -> Unit,
    onShare: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    // 长按 2 倍速；松手恢复（和抖音一致）
                    onPress = {
                        tryAwaitRelease()
                        onSpeed(false)
                    },
                    onLongPress = { onSpeed(true) },
                    onTap = { onTogglePlay() },
                )
            },
    ) {
        // 底部压暗，白字才读得出来
        Box(
            Modifier
                .fillMaxWidth()
                .height(220.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, end = 88.dp, bottom = 28.dp)
                .navigationBarsPadding(),
        ) {
            Text(
                "@${item.author.ifBlank { "抖音用户" }}",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                item.desc,
                color = Color.White.copy(alpha = 0.92f),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "${formatDuration(item.durationMs)} · ${formatCount(item.like)} 赞",
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelSmall,
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 8.dp, bottom = 28.dp)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 头像；关注要登录，先只显示
            if (item.authorAvatar.isNotBlank()) {
                CoverImage(
                    url = item.authorAvatar,
                    modifier = Modifier
                        .size(46.dp)
                        .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                    shape = CircleShape,
                    fallback = Color.DarkGray,
                )
            }
            RailButton(
                icon = if (liked) AppIcons.HeartFilled else AppIcons.Heart,
                label = formatCount(item.like),
                tint = if (liked) Accent else Color.White,
                onClick = onLike,
            )
            RailButton(AppIcons.Comment, formatCount(item.comment), Color.White, onComment)
            RailButton(AppIcons.Star, formatCount(item.collect), Color.White, onCollect)
            RailButton(AppIcons.Share, formatCount(item.share), Color.White, onShare)
        }
    }
}

@Composable
private fun RailButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.28f)) {
            IconButton(onClick = onClick, modifier = Modifier.size(46.dp)) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(28.dp))
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}

/**
 * 原生评论面板。高度由父级动画驱动（半屏 52% / 全屏 92%）。
 * 拖小横条切换高度，往下拖过头关闭；点上方视频区域也能关。
 */
@Composable
private fun CommentPanel(
    api: Api,
    aweme: Api.Aweme,
    loggedIn: Boolean,
    heightPx: () -> Float,
    expanded: Boolean,
    onLogin: () -> Unit,
    onDismiss: () -> Unit,
    onDragBy: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onRequestExpand: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val list = remember(aweme.id) { mutableStateListOf<Api.Comment>() }
    val repliesMap = remember(aweme.id) {
        androidx.compose.runtime.mutableStateMapOf<String, List<Api.Comment>>()
    }
    val openReplies = remember(aweme.id) {
        androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
    }
    var cursor by remember(aweme.id) { mutableStateOf(0L) }
    var hasMore by remember(aweme.id) { mutableStateOf(true) }
    var loading by remember(aweme.id) { mutableStateOf(false) }
    // 服务端分页靠 insert_ids（上一页的评论 id），不带就只给第一页
    var lastIds by remember(aweme.id) { mutableStateOf(emptyList<String>()) }

    suspend fun load() {
        if (loading) return
        loading = true
        val page = runCatching { api.comments(aweme.id, cursor, 20, lastIds) }.getOrNull()
        if (page != null && page.items.isNotEmpty()) {
            val seen = list.map { it.id }.toSet()
            val add = page.items.filter { it.id !in seen }
            list.addAll(add)
            lastIds = page.items.takeLast(20).map { it.id }
            cursor = page.cursor
            hasMore = page.hasMore || add.isNotEmpty()
        } else {
            hasMore = false
        }
        loading = false
    }

    LaunchedEffect(aweme.id) { if (list.isEmpty()) load() }

    var draft by remember(aweme.id) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }

    fun send() {
        val text = draft.trim()
        if (text.isEmpty() || sending) return
        sending = true
        scope.launch {
            val (result, posted) = api.publishComment(aweme.id, text)
            when (result) {
                is Api.WriteResult.Ok -> {
                    draft = ""
                    list.add(
                        0,
                        posted ?: Api.Comment(
                            id = "local-" + System.currentTimeMillis(),
                            text = text,
                            user = "我",
                            avatar = "",
                            like = 0,
                            replies = 0,
                            time = System.currentTimeMillis() / 1000,
                        ),
                    )
                }
                is Api.WriteResult.NeedLogin -> { onDismiss(); onLogin() }
                is Api.WriteResult.Failed -> Toast.makeText(
                    context,
                    "发送失败：" + result.msg.ifBlank { "code=" + result.code },
                    Toast.LENGTH_SHORT,
                ).show()
            }
            sending = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        // 上方视频区域：点一下就关（不压暗，画面保持原亮度）
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val h = heightPx().toInt().coerceAtLeast(0)
                    val placeable = measurable.measure(
                        Constraints.fixed(constraints.maxWidth, h),
                    )
                    layout(constraints.maxWidth, h) { placeable.place(0, 0) }
                }
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(MaterialTheme.colorScheme.surface)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // 小横条：上下拖切换半屏 / 全屏，拖过头关闭
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .pointerInput(expanded) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, dy ->
                                change.consume()
                                onDragBy(dy)
                            },
                            onDragEnd = { onDragEnd() },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .width(40.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)),
                )
            }

            // 标题行：计数在左，X 在右，和横条贴得近但不重叠
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${aweme.comment} 条评论",
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                    Icon(
                        AppIcons.Close,
                        contentDescription = "关闭",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp)) {
                items(list, key = { it.id }) { c ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                        CoverImage(c.avatar, Modifier.size(38.dp), CircleShape)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                c.user.ifBlank { "抖音用户" },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(c.text, style = MaterialTheme.typography.bodyMedium)

                            // 展开回复：按需拉一次，之后本地缓存
                            if (c.replies > 0) {
                                val open = openReplies[c.id] == true
                                TextButton(
                                    onClick = {
                                        if (open) {
                                            openReplies[c.id] = false
                                        } else {
                                            scope.launch {
                                                val page = runCatching {
                                                    api.replies(aweme.id, c.id)
                                                }.getOrNull()
                                                repliesMap[c.id] = page?.items.orEmpty()
                                                openReplies[c.id] = true
                                            }
                                        }
                                    },
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                                    modifier = Modifier.height(30.dp),
                                ) {
                                    Text(
                                        if (open) "收起回复" else "展开 ${c.replies} 条回复",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                if (open) {
                                    repliesMap[c.id].orEmpty().forEach { r ->
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
                                        ) {
                                            CoverImage(r.avatar, Modifier.size(26.dp), CircleShape)
                                            Spacer(Modifier.width(8.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    r.user.ifBlank { "抖音用户" },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                                Text(
                                                    r.text,
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (list.isEmpty() && !loading) {
                    item {
                        Text(
                            "没有拉到评论（可能是页面还没拿到 UIFID）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 18.dp),
                        )
                    }
                }
                if (hasMore) {
                    item {
                        TextButton(
                            onClick = { scope.launch { load() } },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (loading) "加载中…" else "加载更多")
                        }
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }

            if (loggedIn) {
                // 输入框照抖音的样子：一条灰色胶囊，左边提示语，右边表情
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .height(46.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 18.dp, end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.weight(1f).onFocusChanged {
                                if (it.isFocused) onRequestExpand()
                            },
                            maxLines = 2,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { send() }),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (draft.isEmpty()) {
                                        Text(
                                            "发条友善的评论",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                        Spacer(Modifier.width(8.dp))
                        SmileyIcon(
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "登录后才能评论",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { onDismiss(); onLogin() }) { Text("去登录") }
                }
            }
        }
    }
}

/** 输入框右侧那个笑脸：画出来比塞一个 emoji 更稳 */
@Composable
private fun SmileyIcon(tint: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = size.minDimension * 0.075f
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = sw)
        drawCircle(
            color = tint,
            radius = (size.minDimension - sw) / 2f,
            style = stroke,
        )
        drawCircle(color = tint, radius = sw * 0.9f, center = androidx.compose.ui.geometry.Offset(w * 0.34f, h * 0.40f))
        drawCircle(color = tint, radius = sw * 0.9f, center = androidx.compose.ui.geometry.Offset(w * 0.66f, h * 0.40f))
        drawArc(
            color = tint,
            startAngle = 25f,
            sweepAngle = 130f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(w * 0.30f, h * 0.34f),
            size = androidx.compose.ui.geometry.Size(w * 0.40f, h * 0.34f),
            style = stroke,
        )
    }
}

/** 底部进度条：细线 + 圆点，可拖可点 */
@Composable
private fun VideoSeekBar(
    position: Long,
    duration: Long,
    modifier: Modifier = Modifier,
    onSeek: (Float) -> Unit,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableStateOf(0f) }
    val progress = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val shown = if (dragging) dragFraction else progress

    androidx.compose.foundation.Canvas(
        modifier
            .height(26.dp)
            .pointerInput(duration) {
                detectTapGestures { off ->
                    if (size.width > 0) onSeek((off.x / size.width).coerceIn(0f, 1f))
                }
            }
            .pointerInput(duration) {
                detectHorizontalDragGestures(
                    onDragStart = { off ->
                        dragging = true
                        dragFraction = (off.x / size.width).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        dragging = false
                        onSeek(dragFraction)
                    },
                    onDragCancel = { dragging = false },
                )
            },
    ) {
        val cy = size.height / 2f
        val stroke = 3.dp.toPx()
        drawLine(
            color = Color.White.copy(alpha = 0.30f),
            start = androidx.compose.ui.geometry.Offset(0f, cy),
            end = androidx.compose.ui.geometry.Offset(size.width, cy),
            strokeWidth = stroke,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color = Color.White,
            start = androidx.compose.ui.geometry.Offset(0f, cy),
            end = androidx.compose.ui.geometry.Offset(size.width * shown, cy),
            strokeWidth = stroke,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawCircle(
            color = Color.White,
            radius = 6.dp.toPx(),
            center = androidx.compose.ui.geometry.Offset(size.width * shown, cy),
        )
    }
}

private fun formatCount(n: Long): String = when {
    n >= 100_000_000 -> String.format("%.1f亿", n / 100_000_000.0)
    n >= 10_000 -> String.format("%.1fw", n / 10_000.0)
    n >= 0 -> n.toString()
    else -> "0"
}

private fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}