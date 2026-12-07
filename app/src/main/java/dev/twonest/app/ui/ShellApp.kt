package dev.twonest.app.ui

import android.content.Intent
import android.net.Uri
import android.view.View
import android.webkit.CookieManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.NavigationBarItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.animation.animateColorAsState
import android.widget.Toast
import dev.twonest.app.Prefs
import dev.twonest.app.web.AppProfile
import dev.twonest.app.web.Apps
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
    val chooser = remember { FileChooserBridge() }

    var tabIndex by rememberSaveable { mutableStateOf(0) }
    var themeMode by rememberSaveable { mutableStateOf(prefs.themeMode) }
    var expressive by rememberSaveable { mutableStateOf(prefs.expressiveMotion) }
    var adFilter by rememberSaveable { mutableStateOf(prefs.adFilter) }
    var desktopUa by rememberSaveable { mutableStateOf(prefs.desktopUa(app.id, true)) }
    var sheetOpen by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var canGoBack by remember { mutableStateOf(false) }

    // 每个页面各自记住点赞 / 收藏状态，切换标签不串味
    val liked = remember { mutableStateMapOf<String, Boolean>() }
    val collected = remember { mutableStateMapOf<String, Boolean>() }

    val tab: TabSpec = app.tabs[tabIndex.coerceIn(0, app.tabs.lastIndex)]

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
        tabs.fileChooser = chooser
        tabs.adFilter = adFilter
        chooser.launch = { intent -> filePicker.launch(intent) }
    }

    LaunchedEffect(tab.id, desktopUa) {
        tabs.ensure(tab, desktopUa)
        url = tabs.currentUrl(tab.id, tab.url)
        canGoBack = tabs.view(tab.id)?.canGoBack() == true
    }

    DisposableEffect(Unit) {
        onDispose {
            chooser.cancel()
            CookieManager.getInstance().flush()
            tabs.destroy()
        }
    }

    BackHandler(enabled = canGoBack || showAccount) {
        if (showAccount) showAccount = false else tabs.goBack(tab.id)
    }

    val dark = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }

    TwoNestTheme(darkTheme = dark, expressiveMotion = expressive) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                Column {
                    if (tab.showActions) {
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
                    )
                }
            },
        ) { inner ->
            Box(modifier = Modifier.fillMaxSize().padding(inner)) {
                // 所有建过的 WebView 都留在组合里，靠 visibility 切换：
                // 反复 detach/attach 会重建合成层，滚动位置和视频状态都不稳。
                tabs.views.forEach { (id, view) ->
                    val active = id == tab.id
                    key(id) {
                        AndroidView(
                            factory = { view },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = if (tab.searchable) SEARCH_DOCK_HEIGHT else 0.dp),
                            update = { webView ->
                                webView.visibility = if (active) View.VISIBLE else View.GONE
                                if (active) webView.onResume() else webView.onPause()
                            },
                        )
                    }
                }

                if (tab.searchable) {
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
                        modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 12.dp, vertical = 8.dp),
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
                if (percent < 100) {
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
    }
}

private val SEARCH_DOCK_HEIGHT = 64.dp

@Composable
private fun BottomNav(app: AppProfile, selected: Int, onSelect: (Int) -> Unit) {
    // 普通 M3 底部导航：贴底、满宽、不悬浮
    NavigationBar(
        // 与页面同色，避免内容与底栏之间出现一条浅色缝
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        app.tabs.forEachIndexed { i, item ->
            NavigationBarItem(
                selected = i == selected,
                onClick = { onSelect(i) },
                icon = { Icon(AppIcons.of(item.icon), contentDescription = item.label) },
                label = { Text(item.label, maxLines = 1) },
            )
        }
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
