package dev.twonest.app.engine

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * M1 探针：一条链走完，每步产出一行结论。
 *
 *   1 打开站点 → 2 数据源/签名 → 3 取一条视频 id → 4 详情 → 5 推荐流 → 6 评论 → 7 点赞写
 *
 * 每一步都独立记录失败原因，前面挂了后面照样跑（没有 id 就跳过 4/6/7 并写明原因）。
 * 这里不做 UI，报告交给 [ProbeReport] 解释；UI 只看 [ProbeRunner.report]。
 */
class ProbeRunner(
    private val context: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {

    private val hidden = HiddenWeb(context)
    private var job: Job? = null

    val report = kotlinx.coroutines.flow.MutableStateFlow<ProbeReport?>(null)
    val progress = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    val isRunning: Boolean get() = job?.isActive == true

    /** 把隐藏 WebView 挂进界面（1x1），保证它有可见文档的优先级 */
    fun start() {
        if (isRunning) return
        report.value = null
        job = scope.launch {
            val t0 = SystemClock.elapsedRealtime()
            val steps = mutableListOf<ProbeStep>()
            var videoId = ""
            var cookieNames = emptyList<String>()
            var stateRaw: String? = null

            try {
                hidden.load(ProbeAnalyzer.TABS_URL)
                val loaded = hidden.awaitLoaded("douyin.com", 25_000)
                val feed = loaded && hidden.awaitFeed(12_000)
                if (!loaded) {
                    steps += ProbeAnalyzer.failed(
                        "打开站点",
                        "25s 没等到页面结束" + (hidden.lastError?.let { "：$it" } ?: "（无错误回调）"),
                    )
                } else {
                    steps += ProbeStep(
                        "打开站点",
                        true,
                        if (feed) "首页已渲染，视频卡片已出现" else "页面已加载但没有视频卡片（风控页/未登录可能）",
                        hidden.lastUrl,
                    )
                }

                // 2 数据源
                step("数据源")
                stateRaw = runJs(SiteScript.stateScript(), 15_000)
                val stateStep = ProbeAnalyzer.state(stateRaw)
                steps += stateStep
                cookieNames = ProbeAnalyzer.cookieNames(stateRaw)
                    .ifEmpty { hidden.cookieNames() }

                // 3 视频 id
                step("取视频 id")
                val (id, from) = ProbeAnalyzer.pickId(runJs(SiteScript.pickIdScript(), 15_000))
                videoId = id
                steps += if (id.isNotBlank()) {
                    ProbeStep("取视频 id", true, "$id（来源 $from）")
                } else {
                    ProbeAnalyzer.failed("取视频 id", "页面上没有 /video/ 链接，也没在 SSR 数据里找到 awemeId")
                }

                // 签名：从数据源那一步拿到的页面 a_bogus，先直接用
                val pageBogus = signedBogus(stateRaw)

                // 4 详情
                if (videoId.isNotBlank()) {
                    step("视频详情")
                    steps += ProbeAnalyzer.video(runJs(SiteScript.videoScript(videoId, pageBogus), 20_000))
                } else {
                    steps += ProbeAnalyzer.failed("视频详情", "没有视频 id，跳过")
                }

                // 5 推荐流
                step("推荐流")
                steps += ProbeAnalyzer.feed(runJs(SiteScript.feedScript(FEED_URL), 20_000))

                // 6 评论
                if (videoId.isNotBlank()) {
                    step("评论")
                    steps += ProbeAnalyzer.comments(runJs(SiteScript.commentsScript(videoId), 20_000))
                } else {
                    steps += ProbeAnalyzer.failed("评论", "没有视频 id，跳过")
                }

                // 7 写操作
                if (videoId.isNotBlank()) {
                    step("点赞写操作")
                    steps += ProbeAnalyzer.like(runJs(SiteScript.likeScript(videoId, pageBogus), 20_000))
                } else {
                    steps += ProbeAnalyzer.failed("点赞写操作", "没有视频 id，跳过")
                }

                report.value = ProbeReport(
                    startedAt = System.currentTimeMillis(),
                    costMs = SystemClock.elapsedRealtime() - t0,
                    steps = steps,
                    videoId = videoId,
                    cookieNames = cookieNames,
                )
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                report.value = ProbeReport(
                    startedAt = System.currentTimeMillis(),
                    costMs = SystemClock.elapsedRealtime() - t0,
                    steps = steps + ProbeAnalyzer.failed("运行", t.message ?: t::class.java.simpleName),
                    videoId = videoId,
                    cookieNames = cookieNames,
                )
            } finally {
                progress.value = null
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        progress.value = null
    }

    fun dispose() {
        stop()
        hidden.destroy()
        scope.cancel()
    }

    // ------------------------------------------------------------------ 内部

    private val hostHolder = android.widget.FrameLayout(context).apply {
        layoutParams = android.view.ViewGroup.LayoutParams(1, 1)
    }

    /** 界面把容器交给这里：容器只用来挂 1x1 的宿主，不参与任何布局 */
    fun bindHost(container: android.view.ViewGroup) {
        container.removeAllViews()
        (hidden.web.parent as? android.view.ViewGroup)?.removeView(hidden.web)
        hostHolder.addView(hidden.web, android.view.ViewGroup.LayoutParams(1, 1))
        container.addView(hostHolder, android.view.ViewGroup.LayoutParams(1, 1))
        hidden.attach(hostHolder)
    }

    private fun step(name: String) {
        progress.value = name
    }

    private suspend fun runJs(script: String, timeoutMs: Long): String = try {
        withTimeout(timeoutMs) { hidden.eval(script) }
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        ""
    }

    private fun signedBogus(stateRaw: String?): String? {
        val raw = ProbeAnalyzer.json(stateRaw)?.optJSONObject("data")?.optJSONObject("sign")
            ?.optString("raw")?.takeIf { it.isNotBlank() } ?: return null
        return raw
    }

    companion object {
        /** 推荐流候选：换一个就报一个，M1 只看哪个通 */
        const val FEED_URL =
            "https://www.douyin.com/aweme/v1/web/tab/feed/?device_platform=webapp&aid=6383" +
                "&channel=channel_pc_web&count=12&refresh_index=1&aweme_pc_rec_raw_data="
    }
}
