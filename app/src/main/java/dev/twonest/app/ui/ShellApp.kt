package dev.twonest.app.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.View
import android.webkit.CookieManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.animation.animateColorAsState
import android.widget.Toast
import dev.twonest.app.Prefs
import dev.twonest.app.engine.Api
import dev.twonest.app.engine.HiddenWeb
import dev.twonest.app.web.AppProfile
import androidx.core.view.WindowCompat
import dev.twonest.app.web.Apps
import dev.twonest.app.web.FeedCard
import dev.twonest.app.web.FeedScript
import dev.twonest.app.web.VideoMeta
import dev.twonest.app.web.BrowserTabs
import dev.twonest.app.web.FileChooserBridge
import dev.twonest.app.web.TabSpec
import dev.twonest.app.web.WebAction
import dev.twonest.app.web.WebActions

/**
 * 外壳本体：底部四个页面 + 无顶栏（原 App 也没有），内容区 100% 留给网页。
 * 搜索页额外给一条原生搜索框，因为网页版的搜索结果页需要一个 keyword 才能打开。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ShellApp() {
    val context = LocalContext.current
    val app: AppProfile = remember { Apps.current }
    val prefs = remember { Prefs(context) }
    val tabs = remember { BrowserTabs(context) }
    // 全原生：唯一的隐藏 WebView 挂在 decorView 上，四个原生页面共用这一份登录态
    val hiddenWeb = remember { HiddenWeb(context) }
    val api = remember { Api(hiddenWeb) }
    val chooser = remember { FileChooserBridge() }

    var tabIndex by rememberSaveable { mutableStateOf(0) }
    var themeMode by rememberSaveable { mutableStateOf(prefs.themeMode) }
    var expressive by rememberSaveable { mutableStateOf(prefs.expressiveMotion) }
    var adFilter by rememberSaveable { mutableStateOf(prefs.adFilter) }
    var desktopUa by rememberSaveable { mutableStateOf(prefs.desktopUa(app.id, true)) }
    var sheetOpen by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    var showProbe by remember { mutableStateOf(false) }
    var showVideo by remember { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(prefs.mode) }
    var showLogin by remember { mutableStateOf(false) }
    var commentSheetOpen by remember { mutableStateOf(false) }
    val isGuest = mode == Prefs.MODE_GUEST
    var feedMode by rememberSaveable { mutableStateOf(false) } // 刷视频：false=原生流，true=网页
    var feedItems by remember { mutableStateOf<List<FeedCard>>(emptyList()) }
    var feedLoading by remember { mutableStateOf(false) }
    var feedTabIndex by rememberSaveable { mutableStateOf(2) } // 默认「推荐」
    var dual by rememberSaveable { mutableStateOf(true) }
    var videoMeta by remember { mutableStateOf<VideoMeta?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var canGoBack by remember { mutableStateOf(false) }

    // 每个页面各自记住点赞 / 收藏状态，切换标签不串味
    val liked = remember { mutableStateMapOf<String, Boolean>() }
    val collected = remember { mutableStateMapOf<String, Boolean>() }

    val tab: TabSpec = app.tabs[tabIndex.coerceIn(0, app.tabs.lastIndex)]
    val isFeedTab = tab.id == "dy_feed"

    fun extractFeed() {
        feedLoading = true
        tabs.runJs("dy_feed", FeedScript.EXTRACT) { raw ->
            val cards = FeedScript.parse(raw)
            if (cards.isNotEmpty()) feedItems = cards
            feedLoading = false
        }
    }

    fun extractMeta() {
        tabs.runJs("dy_feed", FeedScript.META) { raw ->
            FeedScript.parseMeta(raw)?.let { videoMeta = it }
        }
    }

    fun selectFeedTab(index: Int) {
        feedTabIndex = index
        feedMode = false
        feedLoading = true
        tabs.navigate("dy_feed", FeedScript.TABS[index].url)
        // SPA 切板块不一定触发 onPageFinished，补一次延时提取
        tabs.view("dy_feed")?.postDelayed({ extractFeed() }, 2600)
    }

    val activity = LocalContext.current as? Activity
    val rootView = LocalView.current

    fun shareUrl(target: String) {
        runCatching {
            context.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, target)
                    },
                    "分享到",
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun perform(action: WebAction) {
        tabs.runJs(tab.id, WebActions.script(action, app.id)) { raw ->
            val result = WebActions.parse(raw)
            when {
                !result.ok -> {
                    if (action == WebAction.Share) {
                        // 网页没有分享按钮时，退回系统分享
                        shareUrl(tabs.currentUrl(tab.id, tab.url))
                    } else {
                        Toast.makeText(
                            context,
                            "当前页面没有${action.label}按钮",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }

                action == WebAction.Like -> {
                    liked[tab.id] = result.on
                    Toast.makeText(
                        context,
                        if (result.on) "已点赞" else "已取消点赞",
                        Toast.LENGTH_SHORT,
                    ).show()
                }

                action == WebAction.Collect -> {
                    collected[tab.id] = result.on
                    Toast.makeText(
                        context,
                        if (result.on) "已收藏" else "已取消收藏",
                        Toast.LENGTH_SHORT,
                    ).show()
                }

                action == WebAction.Comment -> Unit // 网页自己弹评论面板
                else -> Unit
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result -> chooser.deliver(result.resultCode, result.data) }

    SideEffect {
        tabs.onUrlChanged = { url = it }
        tabs.onHistoryChanged = { canGoBack = it }
        tabs.onPageFinished = { id ->
            if (id == "dy_feed") {
                extractFeed()
                tabs.runJs("dy_feed", FeedScript.DARK_CSS)
                if (feedMode) extractMeta()
            }
        }
        tabs.fileChooser = chooser
        tabs.adFilter = adFilter
        chooser.launch = { intent -> filePicker.launch(intent) }
    }

    LaunchedEffect(tab.id, desktopUa, mode) {
        // 刷视频已经是全原生，不再为它创建网页；其余标签按需创建（一次只活一个页面）
        // mode 也在 key 里：游客登录后，当前标签要能立刻把网页建起来
        if (tab.id != "dy_feed" && !isGuest) tabs.ensure(tab, desktopUa)
        url = tabs.currentUrl(tab.id, tab.url)
        canGoBack = tabs.view(tab.id)?.canGoBack() == true
    }

    LaunchedEffect(Unit) {
        val act = activity ?: return@LaunchedEffect
        hiddenWeb.attachTo(act)
    }

    DisposableEffect(Unit) {
        onDispose {
            hiddenWeb.destroy()
            chooser.cancel()
            CookieManager.getInstance().flush()
            tabs.destroy()
        }
    }

    BackHandler(enabled = canGoBack || showAccount || showProbe || showVideo || (isFeedTab && feedMode)) {
        when {
            showVideo -> showVideo = false
            showProbe -> showProbe = false
            showAccount -> showAccount = false
            isFeedTab && feedMode -> feedMode = false
            else -> tabs.goBack(tab.id)
        }
    }

    val dark = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }

    LaunchedEffect(tab.id, dark) {
        // 刷视频页 / 深色主题下，状态栏与导航栏图标反过来
        val window = activity?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, rootView).apply {
            isAppearanceLightStatusBars = !(isFeedTab || dark)
            isAppearanceLightNavigationBars = !(isFeedTab || dark)
        }
    }

    TwoNestTheme(darkTheme = dark, expressiveMotion = expressive) {
        if (mode == Prefs.MODE_UNSET) {
            WelcomeScreen(
                onGuest = {
                    mode = Prefs.MODE_GUEST
                    prefs.mode = Prefs.MODE_GUEST
                    tabIndex = 0
                },
                onLogin = { showLogin = true },
            )
        } else {
        Scaffold(
            containerColor = if (isFeedTab) Color(0xFF0B0B0F) else MaterialTheme.colorScheme.background,
            bottomBar = {
                // 评论区打开时底栏整条收起（下移淡出），不和面板叠在一起
                androidx.compose.animation.AnimatedVisibility(
                    visible = !commentSheetOpen,
                    enter = androidx.compose.animation.slideInVertically { it } +
                        androidx.compose.animation.fadeIn(),
                    exit = androidx.compose.animation.slideOutVertically { it } +
                        androidx.compose.animation.fadeOut(),
                ) {
                Column {
                    if (tab.showActions && !isFeedTab) {
                        ActionBar(
                            liked = liked[tab.id] == true,
                            collected = collected[tab.id] == true,
                            onAction = { perform(it) },
                        )
                    }
                    BottomNav(
                        app = app,
                        selected = tabIndex.coerceIn(0, app.tabs.lastIndex),
                        onSelect = { tabIndex = it },
                        dark = isFeedTab,
                    )
                }
                }
            },
        ) { inner ->
            Box(modifier = Modifier.fillMaxSize().padding(inner)) {
                // 所有建过的 WebView 都留在组合里，靠 visibility 切换：
                // 反复 detach/attach 会重建合成层，滚动位置和视频状态都不稳。
                tabs.views.forEach { (id, view) ->
                    val active = id == tab.id && !(isFeedTab && !feedMode)
                    key(id) {
                        AndroidView(
                            factory = { view },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = when {
                                    tab.searchable -> SEARCH_DOCK_HEIGHT + SEARCH_TOP_BAR
                                    tab.id == "dy_msg" || tab.id == "dy_me" ->
                                        TopAppBarDefaults.MediumFlexibleAppBarWithSubtitleExpandedHeight
                                    else -> 0.dp
                                }),
                            update = { webView ->
                                webView.visibility = if (active) View.VISIBLE else View.GONE
                                // 刷视频的原生流下面藏着同一个 WebView，保持 resume 才能继续加载/提取
                                if (id == tab.id) webView.onResume() else webView.onPause()
                            },
                        )
                    }
                }

                if (isGuest && !isFeedTab) {
                    GuestLock(
                        title = "${tab.label}要登录",
                        subtitle = "游客模式只能刷视频。登录一次，搜索、消息、主页、点赞和评论都能用。",
                        onLogin = { showLogin = true },
                    )
                } else if (isFeedTab && !feedMode) {
                    // M3：原生视频流。旧的网页网格保留在 feedMode 里，随时能切回去对照
                    VideoScreen(
                        api = api,
                        onLogin = { showLogin = true },
                        onSheetVisible = { commentSheetOpen = it },
                    )
                } else if (isFeedTab) {
                    if (feedMode) {
                        VideoOverlay(
                            meta = videoMeta,
                            selectedTab = feedTabIndex,
                            liked = liked[tab.id] == true,
                            collected = collected[tab.id] == true,
                            onTab = { selectFeedTab(it) },
                            onBack = { feedMode = false },
                            onSearch = {
                                feedMode = false
                                tabIndex = 1
                            },
                            onMore = { sheetOpen = true },
                            onAction = { perform(it) },
                        )
                    } else {
                        FeedBoard(
                            items = feedItems,
                            loading = feedLoading,
                            dual = dual,
                            selectedTab = feedTabIndex,
                            onTab = { selectFeedTab(it) },
                            onToggleDual = { dual = !dual },
                            onRefresh = { tabs.reload("dy_feed") },
                            onOpen = { card ->
                                feedMode = true
                                tabs.navigate("dy_feed", card.url)
                            },
                            onOpenWeb = {
                                feedMode = true
                                tabs.navigate("dy_feed", FeedScript.TABS[feedTabIndex].url)
                            },
                        )
                    }
                } else if (tab.searchable) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth(),
                    ) {
                        TopAppBar(
                            title = { Text("搜索") },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                            ),
                        )
                        SearchDock(
                            query = query,
                            onQuery = { query = it },
                            onSubmit = {
                                val q = query.trim()
                                if (q.isNotEmpty()) {
                                    tab.searchUrl?.invoke(q)?.let { tabs.navigate(tab.id, it) }
                                }
                            },
                            onMore = { sheetOpen = true },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                } else if (tab.id == "dy_msg" || tab.id == "dy_me") {
                    MediumFlexibleTopAppBar(
                        title = { Text(if (tab.id == "dy_msg") "消息" else "我") },
                        subtitle = {
                            Text(if (tab.id == "dy_msg") "私信与通知" else "主页、喜欢与收藏")
                        },
                        actions = {
                            IconButton(onClick = { sheetOpen = true }) {
                                Icon(AppIcons.More, contentDescription = "设置")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                        ),
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                } else {
                    FloatingTools(
                        onRefresh = { tabs.reload(tab.id) },
                        onBack = { tabs.goBack(tab.id) },
                        onMore = { sheetOpen = true },
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                    )
                }

                val percent = tabs.progress[tab.id] ?: 0
                if (percent < 100 && !(isFeedTab && !feedMode) && !(isGuest && !isFeedTab)) {
                    LinearWavyProgressIndicator(
                        progress = { percent / 100f },
                        modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    )
                }
            }
        }

        if (sheetOpen) {
            SettingsSheet(
                onOpenAccount = {
                    sheetOpen = false
                    showAccount = true
                },
                onOpenProbe = {
                    sheetOpen = false
                    showProbe = true
                },
                onOpenVideo = {
                    sheetOpen = false
                    showVideo = true
                },
                app = app,
                themeMode = themeMode,
                onThemeMode = { themeMode = it; prefs.themeMode = it },
                expressive = expressive,
                onExpressive = { expressive = it; prefs.expressiveMotion = it },
                adFilter = adFilter,
                onAdFilter = {
                    adFilter = it
                    prefs.adFilter = it
                    tabs.adFilter = it
                    tabs.reinject()
                },
                desktopUa = desktopUa,
                onDesktopUa = { value ->
                    desktopUa = value
                    prefs.setDesktopUa(app.id, value)
                    tabs.setDesktopUa(tab.id, value)
                },
                onOpenInBrowser = {
                    val target = tabs.currentUrl(tab.id, tab.url)
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(target))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                },
                onClearSite = { tabs.clearAllSiteData(tab.id, app.name) },
                onDismiss = { sheetOpen = false },
            )
        }

        if (showAccount) {
            AccountScreen(
                app = app,
                desktopUa = desktopUa,
                onClose = { showAccount = false },
            )
        }

        if (showProbe) {
            ProbeScreen(onClose = { showProbe = false })
        }
        }

        if (showLogin) {
            LoginScreen(
                api = api,
                onClose = { showLogin = false },
                onLoggedIn = {
                    showLogin = false
                    mode = Prefs.MODE_USER
                    prefs.mode = Prefs.MODE_USER
                },
            )
        }

        if (showVideo) {
            VideoScreen(
                api = api,
                onClose = { showVideo = false },
                onLogin = {
                    showVideo = false
                    showAccount = true
                },
            )
        }
    }
}

private val SEARCH_DOCK_HEIGHT = 64.dp
private val SEARCH_TOP_BAR = 64.dp

@Composable
private fun BottomNav(
    app: AppProfile,
    selected: Int,
    onSelect: (Int) -> Unit,
    dark: Boolean = false,
) {
    // 普通 M3 底部导航：贴底、满宽、不悬浮；刷视频页切深色
    NavigationBar(
        containerColor = if (dark) Color(0xFF0B0B0F) else MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
    ) {
        app.tabs.forEachIndexed { i, item ->
            NavigationBarItem(
                selected = i == selected,
                onClick = { onSelect(i) },
                icon = { Icon(AppIcons.of(item.icon), contentDescription = item.label) },
                label = { Text(item.label, maxLines = 1) },
                colors = if (dark) {
                    NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.White,
                        selectedTextColor = Color.White,
                        indicatorColor = Color(0x33FE2C55),
                        unselectedIconColor = Color(0xFF8A8A93),
                        unselectedTextColor = Color(0xFF8A8A93),
                    )
                } else {
                    NavigationBarItemDefaults.colors()
                },
            )
        }
    }
}

/** 视频页的原生层：顶部频道、右侧操作栏、底部作者与文案。 */
@Composable
private fun VideoOverlay(
    meta: VideoMeta?,
    selectedTab: Int,
    liked: Boolean,
    collected: Boolean,
    onTab: (Int) -> Unit,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onMore: () -> Unit,
    onAction: (WebAction) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(AppIcons.Back, contentDescription = "回到视频流", tint = Color.White)
            }
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FeedScript.TABS.forEachIndexed { index, item ->
                    Text(
                        text = item.label,
                        color = if (index == selectedTab) Color.White else Color(0xB3FFFFFF),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (index == selectedTab) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .clickable { onTab(index) }
                            .padding(vertical = 8.dp),
                    )
                }
            }
            IconButton(onClick = onSearch) {
                Icon(AppIcons.Search, contentDescription = "搜索", tint = Color.White)
            }
            IconButton(onClick = onMore) {
                Icon(AppIcons.More, contentDescription = "更多", tint = Color.White)
            }
        }

        if (meta != null && (meta.author.isNotBlank() || meta.desc.isNotBlank())) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, end = 88.dp, bottom = 18.dp),
            ) {
                if (meta.author.isNotBlank()) {
                    Text(
                        text = "@${meta.author}",
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (meta.desc.isNotBlank()) {
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = meta.desc,
                        color = Color(0xE6FFFFFF),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        SideRail(
            liked = liked,
            collected = collected,
            meta = meta,
            onAction = onAction,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 8.dp, bottom = 84.dp),
        )
    }
}

/** 官方样式的右侧操作栏：头像 / 点赞 / 评论 / 收藏 / 分享。 */
@Composable
private fun SideRail(
    liked: Boolean,
    collected: Boolean,
    meta: VideoMeta?,
    onAction: (WebAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Surface(
                shape = CircleShape,
                color = Color(0x4DFFFFFF),
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = meta?.author?.take(1)?.ifBlank { "抖" } ?: "抖",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            Surface(
                shape = CircleShape,
                color = Color(0xFFFE2C55),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = 7.dp)
                    .size(18.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        AppIcons.Add,
                        contentDescription = "关注",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
        Spacer(Modifier.size(8.dp))
        RailAction(
            icon = if (liked) AppIcons.HeartFilled else AppIcons.Heart,
            label = "点赞",
            count = meta?.like,
            active = liked,
            activeTint = Color(0xFFFF2D55),
        ) { onAction(WebAction.Like) }
        RailAction(
            icon = AppIcons.Comment,
            label = "评论",
            count = meta?.comment,
        ) { onAction(WebAction.Comment) }
        RailAction(
            icon = if (collected) AppIcons.StarFilled else AppIcons.Star,
            label = "收藏",
            count = meta?.collect,
            active = collected,
            activeTint = Color(0xFFFFC83D),
        ) { onAction(WebAction.Collect) }
        RailAction(
            icon = AppIcons.Share,
            label = "分享",
            count = meta?.share,
        ) { onAction(WebAction.Share) }
    }
}

@Composable
private fun RailAction(
    icon: ImageVector,
    label: String,
    count: String? = null,
    active: Boolean = false,
    activeTint: Color? = null,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (active && activeTint != null) activeTint else Color.White,
            modifier = Modifier.size(34.dp),
        )
        Spacer(Modifier.size(3.dp))
        Text(
            text = count?.takeIf { it.isNotBlank() } ?: label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
        )
    }
}

/**
 * 点赞 / 收藏 / 评论 / 分享。
 * 贴底一条操作栏（在导航栏上方，参与布局），不悬浮、不盖住网页内容；
 * 点的是网页自己的按钮，所以登录态、计数、二次确认都由站点处理。
 */
@Composable
private fun ActionBar(
    liked: Boolean,
    collected: Boolean,
    onAction: (WebAction) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionItem(
                icon = if (liked) AppIcons.HeartFilled else AppIcons.Heart,
                label = "点赞",
                active = liked,
                activeTint = Color(0xFFFF4D6A),
            ) { onAction(WebAction.Like) }
            ActionItem(
                icon = if (collected) AppIcons.StarFilled else AppIcons.Star,
                label = "收藏",
                active = collected,
                activeTint = Color(0xFFFFB300),
            ) { onAction(WebAction.Collect) }
            ActionItem(AppIcons.Comment, "评论") { onAction(WebAction.Comment) }
            ActionItem(AppIcons.Share, "分享") { onAction(WebAction.Share) }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.ActionItem(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    activeTint: Color? = null,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tint by animateColorAsState(
        targetValue = if (active && activeTint != null) activeTint else scheme.onSurfaceVariant,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "actionTint",
    )
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchDock(
    query: String,
    onQuery: (String) -> Unit,
    onSubmit: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        color = scheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        ) {
            Icon(
                AppIcons.Search,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                modifier = Modifier.weight(1f),
                shape = CircleShape,
                singleLine = true,
                placeholder = { Text("搜点什么") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                ),
            )
            IconButton(onClick = onSubmit) {
                Icon(AppIcons.Search, contentDescription = "搜索", tint = scheme.primary)
            }
            IconButton(onClick = onMore) {
                Icon(AppIcons.More, contentDescription = "更多", tint = scheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * 原 App 没有顶栏，所以刷新 / 后退 / 设置收进一颗 M3E 悬浮工具栏
 * （HorizontalFloatingToolbar：弹性展开、胶囊容器形状都来自 M3E 默认值）。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingTools(
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier,
        content = {
            IconButton(onClick = onBack) {
                Icon(AppIcons.Back, contentDescription = "后退")
            }
            IconButton(onClick = onRefresh) {
                Icon(AppIcons.Refresh, contentDescription = "刷新")
            }
            IconButton(onClick = onMore) {
                Icon(AppIcons.More, contentDescription = "设置")
            }
        },
    )
}
