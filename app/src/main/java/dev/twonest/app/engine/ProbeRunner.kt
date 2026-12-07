package dev.twonest.app.engine

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    private val activity: android.app.Activity,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {

    private val hidden = HiddenWeb(activity)
    private var job: Job? = null

    val report = kotlinx.coroutines.flow.MutableStateFlow<ProbeReport?>(null)
    val progress = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    val isRunning: Boolean get() = job?.isActive == true

    /** 跑一整条链；正在跑的时候再来一次就是重跑 */
    fun start() {
        job?.cancel()
        report.value = null
        job = scope.launch {
            val t0 = SystemClock.elapsedRealtime()
            val steps = mutableListOf<ProbeStep>()
            var videoId = ""
            var cookieNames = emptyList<String>()
            var stateRaw: String? = null

            try {
                withContext(Dispatchers.Main.immediate) { hidden.attachTo(activity) }
                hidden.load(ProbeAnalyzer.TABS_URL)
                val loaded = hidden.awaitLoaded("douyin.com", 25_000)
                if (!loaded) {
                    steps += ProbeAnalyzer.failed(
                        "打开站点",
                        "25s 没等到页面结束" + (hidden.lastError?.let { "：$it" } ?: "（无错误回调）"),
                    )
                } else {
                    // 页面可能只是「下载 App」落地页：只要 origin 是 douyin.com，接口照样能打
                    val cards = hidden.awaitFeed(6_000)
                    val path = hidden.lastUrl.substringAfter("douyin.com", "").ifBlank { "/" }
                    steps += ProbeStep(
                        "打开站点",
                        true,
                        if (cards) "DOM 里看到视频卡片" else "$path 已加载，DOM 没有 /video/ 链接，接口仍可打",
                        hidden.lastUrl,
                    )
                }

                // 2 数据源与签名
                step("数据源")
                stateRaw = runJs(SiteScript.stateScript(), 15_000)
                steps += ProbeAnalyzer.state(stateRaw)
                cookieNames = ProbeAnalyzer.cookieNames(stateRaw)
                    .ifEmpty { hidden.cookieNames() }
                val pageBogus = signedBogus(stateRaw)

                // 3 推荐流：实测这是唯一不需要签名的接口，也是原生首页的主数据源
                step("推荐流")
                val feedRaw = runJs(SiteScript.feedScript(FEED_URL), 20_000)
                steps += ProbeAnalyzer.feed(feedRaw)

                // 4 视频 id：优先用推荐流第一条，拿不到再抓 DOM
                videoId = ProbeAnalyzer.firstId(feedRaw)
                if (videoId.isBlank()) {
                    step("取视频 id")
                    val (id, from) = ProbeAnalyzer.pickId(runJs(SiteScript.pickIdScript(), 15_000))
                    videoId = id
                    steps += if (id.isNotBlank()) {
                        ProbeStep("取视频 id", true, "$id（来源 $from）")
                    } else {
                        ProbeAnalyzer.failed("取视频 id", "推荐流为空、DOM 里也没有 /video/ 链接")
                    }
                }

                // 5 详情（需要 UIFID/签名，通常就是这里挂）
                if (videoId.isNotBlank()) {
                    step("视频详情")
                    steps += ProbeAnalyzer.video(runJs(SiteScript.videoScript(videoId, pageBogus), 20_000))
                } else {
                    steps += ProbeAnalyzer.failed("视频详情", "没有视频 id，跳过")
                }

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

    private fun step(name: String) {
        progress.value = name
    }

    /** 探针脚本全是 async IIFE，必须走 evalAsync（同步 eval 只会拿到 Promise 的 {}） */
    private suspend fun runJs(script: String, timeoutMs: Long): String = try {
        withTimeout(timeoutMs) { hidden.evalAsync(script) }
    } catch (t: TimeoutCancellationException) {
        "{\"ok\":false,\"err\":\"超时 " + timeoutMs + "ms\"}"
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        // 其它异常也要让报告能说出来，而不是变成一句「没有返回结果」
        "{\"ok\":false,\"err\":\"" + (t.message ?: t::class.java.simpleName).replace("\"", "'") + "\"}"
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
