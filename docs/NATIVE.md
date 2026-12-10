# 全原生改造（TikTok 化）——实施计划

目标：所有界面原生 MD3E，任何控件都不打开网页。内容由隐藏 WebView 提供签名与登录态，
原生请求 feed / 视频直链 / 评论 / 写操作，Media3 播放。

## 里程碑

### M1 数据链路（不画界面）
- `engine/HiddenWeb.kt`：1x1 隐藏 WebView，加载 `douyin.com`，注入站点脚本
- `engine/Signer.kt`：调用页面上下文生成 `a_bogus` 等参数；Cookie 从 CookieManager 读取
- `engine/Api.kt`：四个探针
  1. `feed(tab)` → 列表项（id/title/cover/author/统计）
  2. `videoUrl(id)` → 可播放直链 + 过期时间
  3. `comments(id, cursor)` → 评论列表
  4. `like/collect/follow(id)` → 写操作结果
- 验收：四个探针在真机登录态下都返回数据，打印样例

### M2 登录
- `ui/LoginScreen.kt`：原生 M3E 登录引导页，仅此一次打开官方登录 WebView
- 成功后写本地标记，之后不再出现网页

### M3 原生视频页
- Media3 `ExoPlayer` + 原生控制层：进度、暂停、上下滑切视频
- 右侧操作栏、评论 BottomSheet（原生列表）、作者与文案
- 验收：不依赖任何可见网页

### M4 首页 / 搜索 / 消息 / 我
- 首页：原生 feed 网格（沿用 FeedBoard，数据换 Api）
- 搜索：原生结果列表 + 搜索历史
- 消息：原生会话列表（无数据时显示空态，不回退网页）
- 我：原生资料头 + 作品/喜欢/收藏 Tab

### M5 清理
- 移除所有 WebView 可见路径、旧的 ShellApp 逻辑
- 只保留 `engine/HiddenWeb` 一处 WebView

## 风险
- 接口签名与字段随站点更新；隐藏 WebView 的注入脚本是唯一兼容层
- 视频直链短时效，需在播放前实时解析
- 未登录时多数接口为空：UI 一律显示原生登录/空态，不再露出网页

---

## M1 实现说明（engine 骨架）

骨架已按上面的路线落地，代码都在 `engine/`，界面只有一页 `ui/ProbeScreen.kt`：

| 文件 | 职责 |
|---|---|
| `engine/HiddenWeb.kt` | 1x1 隐藏 WebView。挂进界面（有宿主才不被降频）、移动 UA、`suspend eval()` 在站点上下文跑脚本、等 `onPageFinished` / 等信息流渲染 |
| `engine/SiteScript.kt` | 所有注入脚本。每个都返回 JSON 字符串；公共前置 `COMMON` 里有 `fetch` 包装、签名核对（`signDatas` 能否复现页面里的 `a_bogus`）、`web_rid` 提取 |
| `engine/ProbeReport.kt` | 把 JSON 解释成「一行结论 + 证据」；`ProbeReport.text()` 就是要贴回聊天的全文 |
| `engine/ProbeRunner.kt` | 串起 7 步：打开站点 → 数据源/签名 → 取视频 id → 详情 → 推荐流 → 评论 → 点赞写操作。每步独立成败 |
| `ui/ProbeScreen.kt` | 设置 → M1 接口探针。打开即跑，顶部状态徽标、每步卡片、复制全文、看原始 JSON |

### 探到的接口（M1 实测前是假设，先锁死路径）

| 探针 | 请求 |
|---|---|
| 详情 | `GET /aweme/v1/web/aweme/detail/?aweme_id=…&aid=6383&device_platform=webapp[&a_bogus=…][&web_rid=…]` |
| 推荐流 | `GET /aweme/v1/web/tab/feed/?device_platform=webapp&aid=6383&channel=channel_pc_web&count=12` |
| 评论 | `GET /aweme/v1/web/comment/list/?aweme_id=…&cursor=0&count=20&aid=6383` |
| 点赞写 | `POST /aweme/v1/web/commit/item/digg/?aweme_id=…&type=1&aid=6383` |

全部以站点页面自身为 origin（Cookie、`Referer`、`Origin` 自动带上），不手拼 Cookie、不伪造设备。

### 每步怎么判成败

- **数据源**：`RENDER_DATA` / `__INITIAL_STATE__` / `_SSR_HYDRATED_DATA` 之类在不在、多大、顶层键；顺便报 `web_rid` 和 `signDatas` 能不能复现页面带的 `a_bogus`
- **视频详情**：有 `aweme_detail` 就算通；`code=0` 但空列表单独提示（风控 / 未登录）；字段里报封面、直链条数、时长、四个计数
- **推荐流 / 评论**：列表长度 > 0 算通，空的话带上 `status_code`
- **点赞写**：`status_code=0` 算路由可达。探针会把当前赞态取反一次（默认 `type=1` 单击），点两下就还原

### 离线自测

`tools/probe-smoke.js` 用 Node 桩掉 `fetch`/`document`/`window`，把 `SiteScript.kt` 里的每段 JS 渲染出来跑一遍，
检查不抛错、字段对得上、请求 URL 长什么样——改脚本先跑它，别每次等真机：

```bash
node tools/probe-smoke.js
```

### M1 跑完要拿到的东西

1. 四个探针里哪几个通、各自的 `status_code`
2. 详情接口到底要不要求 `a_bogus`（对比带/不带，看 `status_code` 与 `filter_list`）
3. `aweme_detail.video.play_addr` 是否是可直连的 mp4（M3 的 ExoPlayer 直接吃）
4. 推荐流哪条路由能稳定回列表（`tab/feed` 是首选，失败就换 `feed` 带 `aweme_pc_rec_raw_data`）

---

## M1 实测结论（2026-12-07，浏览器同源验证）

在 `www.douyin.com` 页面上下文里直接 fetch（匿名、无签名），逐条结果：

| 接口 | 结果 | 说明 |
|---|---|---|
| `GET /aweme/v1/web/tab/feed/?device_platform=webapp&aid=6383&channel=channel_pc_web&count=12` | **200，190–250 KB** | `aweme_list` 每项含 `desc` / `author.nickname+sec_uid` / `video.cover.url_list` / `video.play_addr.url_list` / `video.bit_rate[]`（1080p、720p 各一条）/ `video.duration` / `statistics.{digg,comment,collect,share}`。**不需要 a_bogus** |
| `GET /aweme/v1/web/aweme/detail/?aweme_id=…` | **403** `Blocked by ArgusSecurityPlugin Uifid Not Found` | 需要页面里 webmssdk 写下的 `UIFID` Cookie + 签名 |
| `GET /aweme/v1/web/comment/list/?aweme_id=…` | **200 但空正文** | 被签名校验静默拒绝（不是 4xx，靠正文为空判断） |
| `POST /aweme/v1/web/commit/item/digg/` | **403** `blocked` | 写接口必须签名 + 登录态 |

直接推论（M2/M3 按这个走）：

1. **原生首页/视频页的数据全部来自 `tab/feed`**：封面、文案、作者、四个计数、时长、直链一次到位，
   不需要 `aweme/detail`，也就绕开了 UIFID 这一关。
2. **播放**：`video.play_addr.url_list[0]` 就是 mp4（约 2 小时过期），ExoPlayer 可直接播；
   不稳时按 `bit_rate[]` 从高到低挑。请求带 `Referer: https://www.douyin.com/` 更保险。
3. **评论**：必须拿到签名。判定点在「页面里 webmssdk 有没有 boot 起来」——
   M1 的数据源探针会报 `UIFID=有/无` 与 `signDatas` 是否可复现；
   只有这两样都在，评论/点赞才可能通。真机上登录后进入 `/discover` 时通常就有。
4. **落地页也能打接口**：即使站点只给「下载 App」页（本次浏览器就是），
   只要文档 origin 是 douyin.com，`tab/feed` 依然 200。探针的「打开站点」步骤因此只判 origin 与加载完成。
5. 顺序上把 **推荐流** 提到详情之前：它先跑通，还能顺便给出 probe 用的视频 id（`aweme_list[0].aweme_id`）。

## M1 真机结果（`v0.6.4-m1`，Pixel，非登录态）

```
✓ 打开站点     /jingxuan 已加载，DOM 没有 /video/ 链接，接口仍可打
✓ 页面数据源    UIFID=有；签名函数 byted_acrawler.*（没有 signDatas）
✓ 推荐流       http=200 status_code=0，2 条，字段完整
✓ 视频详情     http=200 status_code=0，id/cover/stats/urls 4/4，直链 63 条
✓ 评论         http=200 status_code=0，20 条，cursor=20
✗ 点赞写操作    http=200 status_code=8「用户未登录」
```

**这修正了浏览器阶段的判断**：详情与评论并不是「必须签名」，而是**必须 UIFID**。
页面里 webmssdk 把 `UIFID` 写进 Cookie 之后：

- `aweme/detail` 不带 `a_bogus` 也是 200，`play_addr` 只有 63 条直链、`bit_rate` 各档齐全
- `comment/list` 匿名也能读 20 条，`cursor/has_more` 正常
- `commit/item/digg` 路由与鉴权都过了，只差登录态（code=8）

浏览器那边之所以 403，是因为落地页没 boot webmssdk，`UIFID` 根本没生成。
所以引擎的判断标准只有一条：**页面加载完，看 Cookie 里有没有 UIFID**——
探针的「数据源」步骤已经把它作为结论的一部分报出来了。

数据层的落地形态见 `engine/Api.kt`：`feed / detail / comments / like` 四个 suspend 函数，
M3 直接拿 `Aweme.playUrl` 喂 ExoPlayer，拿 `CommentPage` 渲染评论面板。

### 还剩的未知
- 推荐流一次只回 2 条（`count=20` 也一样）。M3 需要下拉加载：换 `refresh_index` 或翻页参数，
  或者用 `aweme_pc_rec_raw_data` 回传上一批的原始数据（服务端推荐流通常靠这个续页）。

## M3 第一版（`v0.8.1-m3`）

入口：设置 → **M3 原生视频**（和 M1 探针并排）。整页没有可见网页。

- 播放：Media3 `ExoPlayer` + `PlayerView`（`RESIZE_MODE_ZOOM`、`repeatMode=ONE`、无控制器），
  请求头补 `Referer` / 移动 UA / **CookieManager 里的站点 Cookie**（ExoPlayer 和 WebView 不共享 Cookie）
- 翻页：`VerticalPager`；播放器只有一层，切页只换 `MediaItem`，不为每页建解码器
- 覆盖层：右侧 赞/评论/收藏/分享（计数来自 feed），底部 @作者 + 文案 + 时长/点赞
- 评论：`ModalBottomSheet` + 原生 `LazyColumn`，走 `Api.comments`，支持「加载更多」
- 点赞：`Api.like`；未登录时服务端 `status_code=8`，界面直接提示「需要登录后才能点赞」，不假装成功

### 推荐流分页（实测）
同一 `tab/feed` 连续调用三次：每次 2 条、彼此 **零重合**，响应里有 `has_more=1`。
所以续页不需要任何游标参数——再调一次、按 `aweme_id` 去重追加即可。
`VideoScreen` 在滑到倒数第二条时自动续页。

### 还没做
- 收藏：需要页面按钮或登录态，M3 只提示
- 关注、作者页、搜索：M4/M5
- 直链过期（约 2 小时）后要回源刷新：目前靠重新打开页面时重拉 feed

## M3.1 性能与适配（`v0.11.0-m3`）

真机反馈：首播慢、评论区空、发烫、横屏视频被裁。逐条对应：

| 现象 | 原因 | 处理 |
|---|---|---|
| 首播要等很久 | 启动时把 4 个标签页的 WebView 全建了一遍，加上隐藏页，5 个抖音页面同时跑；`ensureReady` 还在等 `onPageFinished`（SPA 跑完要十几秒） | 刷视频标签不再建网页；其余标签按需创建；改成**主文档提交即可用**（`onPageStarted`），首帧后直接打接口，失败再重试两次 |
| 发烫 | 隐藏页 `mediaPlaybackRequiresUserGesture=false`，抖音首页在自己放视频；后台还在解码 | 隐藏页禁止自动播放；播放器跟 Fragment 生命周期绑定，`ON_STOP` 立即暂停 |
| 评论区空 | 评论靠 `UIFID`，页面刚提交时这个 Cookie 还没写下来，第一次请求 200 但空正文 | `Api.comments` 空结果时等 UIFID 再试，最多 3 次；界面给「重试」而不是空白 |
| 横屏视频被裁 | `RESIZE_MODE_ZOOM` 一律铺满 | 竖屏 `ZOOM`，横屏/方形 `FIT`（留黑边，不裁画面），比例取自 `video.width/height` |

## M2 登录 / 游客（`v0.12.1-m2`）

首次启动（`Prefs.mode == 0`）显示欢迎页：

- 选择控件是 M3E 的 **ButtonGroup + `toggleableItem`**：未选中是圆角方形，按下 / 选中时形变成圆形；
  两个按钮连成一条（connected）
- 「登录」→ 官方登录页；「游客」→ 直接进 App
- 游客：只有刷视频可用。搜索 / 消息 / 我 一律显示原生锁定页 + 「去登录」
- 登录成功判定：CookieManager 里出现 `sessionid` / `sid_tt`，**不调任何账号接口**；
  轮询到就自动收起登录页并把模式切成用户

登录页为什么必须露网页：扫码、验证码、短信校验全在抖音自己的页面里，客户端拿不到合法登录态。
能做的是把它包得像原生：自己的顶栏、圆角容器、加载时的 **Shape-Morphing LoadingIndicator**、
成功后自动关闭。页面加载完会尝试替用户点一下「登录」入口。

## M3.2 评论与切页动画（`v0.12.1-m2`）

- 评论面板自绘两种高度：**半屏 52% / 全屏 92%**，按住顶部小横条上下拖切换；
  往下拖过半屏再松手 = 关闭。高度用 spring（damping 0.82）过渡
- 登录后底部有输入框，直接 POST `/aweme/v1/web/comment/publish/`（表单字段照站点自己的拼法）；
  成功把服务端返回的评论插到列表头，`status_code=8` 走登录引导
- 切页动画：`VerticalPager` 用 `PagerSnapDistance.atMost(1)`（一次只翻一条），
  拖动时整块画面 `scale 1→0.95`、`alpha 1→0.78`，换页不再是硬切

## M3.3 评论区手感（`v0.13.0-m3`）

按真机反馈重做，全部是交互层：

| 反馈 | 做法 |
|---|---|
| 打开时有突兀的「从底部弹出」 | 面板高度改成 `Animatable` 从 0 → 52%，视频层用 `derivedStateOf` 跟随上移 30%（只失效绘制层，不整页重组），两者同一个 spring |
| 打开时还露着底栏 | `commentSheetOpen` 上报给 ShellApp，底栏用 `AnimatedVisibility` 下移淡出；关掉面板再滑回来 |
| 「上滑看全屏 / 下滑回半屏」提示 | 删掉 |
| 「关闭」按钮 | 换成 X（`AppIcons.Close`），40dp 点击区、22dp 图标；横条 20dp、标题行上下各 2dp，不重叠也不疏远 |
| 视频不动 | 播放器 + 覆盖层整体 `translationY = -sheetHeight * 0.30`，顶栏返回键留在原地 |
| 关闭方式 | 点上方视频区域 / 侧滑返回（`PredictiveBackHandler`，API 34+ 有跟手动画，低版本等同返回）/ X |
| 输入框 | 灰色胶囊 `Surface(CircleShape)`：左「发条友善的评论」、右笑脸（Canvas 画的，不依赖 emoji 字体），无边框，发送走输入法的「发送」键 |

输入框获得焦点时面板自动升到全屏，避免被键盘挡住。

## M3.4 布局与登录改造（`v0.14.0-m2`）

- 评论面板改成**布局让位**：视频区在 Column 里 `weight(1f)`，面板高度用 Spacer 占住，
  面板长高视频区就变矮（画面按比例裁切），和参考视频一致；去掉了位移与滑动缩放
- 欢迎页：删掉副标题/说明段/页脚后半句，控件间距收紧，`ButtonGroup(expandedRatio = 0f)` 去掉按压横向扩张
- 登录页改为**纯原生 MD3E 表单**（参考图版式）：返回箭头 + 大标题 + 描边卡片（用户名/密码 + 显示密码 + 胶囊登录）

### 原生登录的硬阻塞（实测）
```
GET /passport/web/get_rsa_key/   → {"description":"该应用无权限","error_code":16}
GET sso.douyin.com/passport/*    → 403 路由已封禁
GET /passport/web/get_qrcode/    → {"description":"非法应用","error_code":22}
```
换成 `aid=1128 / app_name=aweme / device_platform=web|android` 都一样。
也就是说：**没有应用签名，passport 系列接口一律拒绝**。
原生表单能提交，但拿不到公钥，登录必然失败；要真正登录，仍只能走站点自己的页面。

## M4 四个标签原生化 + 设置页（`v0.16.1-m2`）

- 「刷视频」改名 **推荐**；游客锁定页文案改为「请登录使用 / 游客模式只能刷视频」
- **搜索**：胶囊搜索框 + 最近搜索（本地存 12 条）+ 可清空的标签流；站点搜索接口匿名不可用，所以不做结果页
- **消息**：原生结构（互动消息一行 + 空态）；私信要登录态长连接，暂无数据源，不编造会话
- **我**：封面 / 头像 / 四项统计 / 作品·推荐·收藏·喜欢 四个 Tab；右上角按需求把三条杠换成齿轮 → 设置
- **设置**（新的二级页）：深浅色 Connected button group（保留按压扩张的弹性）+ 现有设置项
- **评论区**：改用全屏 `Dialog` 承载，直接盖住底栏（不再隐藏底栏），并把系统遮罩设为透明
- **二级页统一动画**：`SecondaryPage` 包一层——打开右侧滑入，关闭退回，返回手势走 `PredictiveBackHandler` 跟手
- 旧的网页搜索/消息/我分支与贴底操作栏不再使用；此后不再创建任何可见 WebView

### 构建事故记录
`LoginScreen.kt` 漏了 `androidx.compose.material3.TextButton` 的 import，导致 62/63 两次构建失败；
GitHub 从某次起对匿名访问隐藏 Actions 日志，只能靠用户贴 `e:` 行定位。

## 二级页改用 Navigation（`v0.18.1-m2`）

- 新增 `navigation-compose 2.10.2`，登录/设置/账号/探针/M3 视频变成 NavHost 目的地；
  预测性返回用官方实现（NavHost 的 `SeekableTransitionState`），自绘的 `SecondaryPage` 退场
- 转场：进入 `slideInHorizontally { it } + fadeIn`，退出 `fadeOut + scaleOut(0.94)`；
  返回 `slideOutHorizontally { it } + fadeOut`
- 评论区：视频区单独按布局让位（`Modifier.layout`），覆盖层保持整屏不动；面板高度 60%；
  高度改到布局阶段计算，动画时不再整页重组（发热）
- 登录页三种方式顺序：短信 → 账号密码 → 扫码

### 构建事故记录（第二次）
`Modifier.layout` 的 import 在回滚重建文件时丢失，导致 `maxWidth/measure` 一连串连带错误。
CI 现在会在失败时把 `e:` 行写进 job summary。

## 体积与登录收尾（`v0.20.0-m2`）

- **出包改成 release**：CI 跑 `assembleRelease`，`isMinifyEnabled + isShrinkResources`，R8 后 APK **2.6 MB**（之前 debug 17 MB）。
  ProGuard 保住 WebView 的 `@JavascriptInterface` 与 `HiddenWeb$Bridge`，其余交给各库的 consumer rules。
- **登录页**：
  - Web 通道改指向 `https://sso.douyin.com/login/`（官方登录页，不是下载落地页）
  - 账号/短信输入行重写：占位符与输入文字共用一个 `TextStyle`，靠 `decorationBox` 重叠，解决字号不一致与错位
  - 前三个通道按钮统一提示「网络错误」，等接口可用再放开
  - 彩蛋二维码（444×444 PNG，res/drawable-nodpi/rick_qr.png）
- **返回动画**：NavHost 的 enter/popExit 收敛成「1/4 宽度滑动 + 淡入淡出」，底层目的地不参与动画（`ExitTransition.None` / `EnterTransition.None`）
- 删掉不再使用的 `SecondaryPage.kt`

### 视频播放（已知问题，暂缓）
`VideoScreen` 现在仍然不能稳定播放。原因排查方向：`PlayerView` 所在的层被 `graphicsLayer` 位移后，
SurfaceView 在某些设备上会失去画面输出。下一步计划（M6）：
1. 不再用 SurfaceView 做覆盖层动画，改用 TextureView（`PlayerView.setSurfaceType`）或 `media3-ui-compose`
2. 播放器独立成 `PlayerHost`，视频页只做布局，避免每帧改动视图树
3. 直链过期（约 2h）时用 `Api.detail(id)` 回源刷新，失败则跳过该条

## 登录定位记录（2026-12-10）

- **移动 UA → 下载落地页**（`/home`，只有「下载APP」）；**桌面 UA → 真实站点**（`/jingxuan`，右上角有「登录」）。
  这是登录一直进不去的真正原因，不是 URL 写错。登录 WebView 已改为 `UserAgents.DESKTOP` + 自动点登录。
- `sso.douyin.com/login/` 在浏览器里会自动跳到 `www.douyin.com`，单独用它不可靠。
- 扫码登录协议（来自开源仓库 `yijianguanzhu/douyin-qrcode-login`）：
  - `GET https://sso.douyin.com/get_qrcode/?need_logo=true` → `{data:{qrcode, qrcode_index_url, token}}`
  - `GET https://sso.douyin.com/check_qrconnect/?token=…` → `status`：1 未扫 / 2 已扫待确认 / 3 确认 / 4 取消 / 5 过期
  - 成功后 GET `redirect_url`（带 ticket）拿到最终 Cookie
  - 这两个接口直接 curl 会返回 JSVM 风控页，必须在同源页面里跑（WebView 已经过了挑战）
