# 抖音 · MD3E WebView 壳

一个独立的 Android App：**布局照抖音官方，控件和视觉用完整 Material 3 Expressive**。
内容全部由 `www.douyin.com` 自己渲染——不碰签名、不解析接口、不存任何凭据，另外把网页版的广告容器清掉。

## 长什么样

底部四项，顺序同官方：**刷视频 · 搜索 · 消息 · 我**

| 页面 | 加载 |
|---|---|
| 刷视频 | 原生 MD3E 视频流：精选 / 关注 / 推荐，可切单栏 / 双栏 |
| 搜索 | 顶部胶囊搜索框 → `/search/<关键词>` |
| 消息 | `/chat`（实测有内容的真实路由） |
| 我 | `/user/self`，兜底去点站内「我的」入口 |

刷视频页是深色：底栏、状态栏图标、视频页和评论区都跟着压暗；点卡片进入网页视频后，右侧是官方样式的
操作栏（点赞 / 收藏 / 评论 / 分享）。其余页面保持浅色，刷新 / 后退 / 设置收在右上角一颗
`HorizontalFloatingToolbar` 里。

视频流的卡片不是接口数据：先让网页正常加载，再从 DOM 里把 `a[href*="/video/"]` 的封面 / 文案读出来，
渲染成原生网格。网页没渲染出来时会显示「没有拿到视频列表」并给一个网页版入口。

## 账号

设置面板 → 「登录 / 账号」进入账号页：内嵌站点自己的登录页，登录后收藏、关注、历史都由站点同步；
「退出」清掉本机 Cookie。壳不接触账号密码，也不调任何私有接口。

## 页面用的 MD3E

- `MaterialExpressiveTheme` + `MotionScheme.expressive()`
- `LargeFlexibleTopAppBar`（账号页）、贴底 `NavigationBar`
- 贴底操作栏：点赞 / 收藏 / 评论 / 分享
- 主题切换：图标 + 文字的胶囊分段（选中填色）
- `LinearWavyProgressIndicator`、`ModalBottomSheet`、自适应图标

## 点赞 / 收藏 / 评论 / 分享

底部导航上方多一条贴底操作栏（点赞 · 收藏 · 评论 · 分享），点的是**网页自己的按钮**：

- 先用站点稳定选择器（抖音 `data-e2e`、小红书 `*-wrapper`）
- 找不到再按 `aria-label` / 可见文案兜底
- 点完读 `aria-pressed` 或 class 判断状态，图标跟着点亮
- 找不到按钮时弹一条 Toast，不会假装成功；分享还会退回系统分享

登录态、计数、二次确认都由网页处理，壳不碰接口也不存凭据。

## 上下滑换视频

网页版首页是信息流网格，真正的上下滑在视频页。`Apps.kt` 的 `SWIPE_JS` 把竖直触摸滑动翻译成 `WheelEvent`（抖音网页版支持滚轮切视频），所以视频页能上下换，但没有预加载和全屏沉浸那种手感——那需要调私有 playurl 接口，本项目故意不做。

## MD3E 用在哪

- `MaterialExpressiveTheme` + `MotionScheme.expressive()`：全部组件选 expressive 默认形态
- 配色：Android 12+ 壁纸取色，低版本 `expressiveLightColorScheme()` / `darkColorScheme()`
- 底部：`NavigationBar`（贴底满宽，不悬浮）
- 工具：`HorizontalFloatingToolbar`
- 进度：`LinearWavyProgressIndicator`
- 设置：`ModalBottomSheet` + `SegmentedButton`

## 构建

需要 JDK 17+、Android SDK 37（AGP 9.1 / Gradle 9.3.1）。

```bash
./gradlew :app:assembleDebug
# app/build/outputs/apk/debug/app-debug.apk
```

- 包名 `dev.twonest.dy`，应用名「抖音」，可以和小红书壳同时安装
- AGP 8.13.2 / Kotlin 2.3.21 / Compose BOM 2026.12.00（material3 1.5.0 —— 必须 ≥1.5.0，1.4.0 上 Expressive API 还是 internal）

## 关键实现

| 文件 | 干什么 |
|---|---|
| `web/Apps.kt` | 四个页面的地址、图标、注入的 CSS/JS |
| `web/Injector.kt` | viewport meta + 站点 CSS + 广告清扫器 |
| `web/BrowserTabs.kt` | 每页一个常驻 WebView、Cookie、下载、外链 |
| `ui/ShellApp.kt` | 底部四页 / 搜索框 / 悬浮工具栏 |
| `ui/Theme.kt` | M3E 主题入口 |

三件必须做对的事：

1. **UA** 去掉 `; wv)`，用干净桌面 Chrome UA，否则会被导到下载落地页
2. **视口** 注入 `width=device-width, initial-scale=1`，否则桌面站退成 980px 缩成蚂蚁字
3. **返回键** WebView 历史栈接管系统返回


## 没有电脑怎么构建

三条路，按省事程度排：

1. **GitHub Actions**（推荐，免费、不占手机资源）
   把整个工程（或本压缩包）传到 GitHub 仓库，`.github/workflows/build-apk.yml` 会自动跑：
   Actions 页面 → 最新一次 run → Artifacts → `apk` 下载。仓库里只有 zip 也行，工作流会自己解压。
2. **AndroidIDE**（在手机上直接编译）
   GitHub 上装 `AndroidIDE-AI/AndroidIDE`，导入本工程，SDK 里装 Android 15/16 平台后 Build。
   需要 3GB+ 内存和 4GB+ 可用空间；AGP 版本过新的话，把 `gradle/libs.versions.toml` 里的 `agp` 降到 AndroidIDE 支持的那一版（≥ 8.6 都能编）。
3. **Termux + proot Debian**（折腾向）
   `pkg install openjdk-21` + Android cmdline-tools + Gradle，然后 `./gradlew assembleDebug`。

## 长期维护

- **签名固定**：`keystore/twonest.p12`（口令 `twonest123`，别名 `twonest`，PKCS12）。CI 每次都用这一把签，新包能直接覆盖旧包，不用卸载。
  ⚠️ **别把仓库设成公开** —— 任何人拿到这把密钥，都能给同包名的 App 签一个"更新"。
- **改版本号**：`app/build.gradle.kts` 里 `versionCode` 每次加 1，`versionName` 随便写。签名和包名不变就能覆盖安装，但 `versionCode` 不涨时系统有时不提示更新。
- **改页面**：`web/Apps.kt`，一个 `TabSpec` 就是一页，增删都在这。
- **改选择器**：`Apps.kt` 顶部的 `AD_CSS`（去广告）、抖音那份的 `FULL_BLEED_CSS`（全屏）、`CLICK_ME_JS`（点「我」入口）。
- **CI 缓存**：`gradle/actions/setup-gradle` 会缓存依赖，第一次约 8 分钟，之后 3-4 分钟。

## 已知限制

- 隐藏广告/横幅的选择器基于当前网页版结构，改版会失效（失效只是不生效，不会白屏）。改 `Apps.kt` 里的 `AD_CSS`
- 「我」靠文本匹配点站内入口，登录后才稳定
- 未登录时页面会跳登录页，这是网页版行为
- Cookie 清理是进程级的（`CookieManager` 没有按域清理的公开 API）
- 图标是近似重绘，不是官方素材；应用名用了「抖音」——**自用可以，对外分发必须换名字换图标**

非官方项目，与抖音（字节跳动）无任何关联。

## M1 接口探针

设置 → **M1 接口探针**。隐藏 WebView（decorView 里全屏透明、不截触摸）打开 `douyin.com`，
在站点上下文里依次跑：推荐流 → 取视频 id → 详情 → 评论 → 点赞写。
每步一行结论（✓/✗ + 服务端原话 + 证据），「复制全文」直接贴回聊天。

真机实测（非登录态）：推荐流、详情、评论全通，点赞返回 `status_code=8 用户未登录`。
关键不是签名而是 **UIFID**——页面里 webmssdk 写出这个 Cookie 后，详情和评论不带 `a_bogus` 也能读。
数据层在 `engine/Api.kt`（feed / detail / comments / like）。细节见 `docs/NATIVE.md`。
