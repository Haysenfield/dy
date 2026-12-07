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
