package dev.twonest.app.engine

import org.json.JSONObject
import kotlinx.coroutines.withTimeout

/**
 * M1 验证过的数据链路，封装成 M3/M4 直接调用的 API。
 *
 * 实测（真机 WebView、页面里 webmssdk 写过 UIFID）：
 * - 推荐流 `tab/feed` 200，字段完整，**不需要签名**
 * - 详情 `aweme/detail` 200，**有 UIFID 就能读**，不需要 a_bogus
 * - 评论 `comment/list` 200，同样只靠 UIFID
 * - 点赞 `commit/item/digg` 路由可达，**只差登录态**（status_code=8 用户未登录）
 *
 * 所以这里不做签名，全部走站点同源 fetch；登录由 HiddenWeb 的 Cookie 负责。
 */
class Api(private val web: HiddenWeb) {

    data class Aweme(
        val id: String,
        val desc: String,
        val author: String,
        val authorSec: String,
        val authorAvatar: String,
        val cover: String,
        val durationMs: Long,
        /** play_addr 的首个直链（约 2 小时过期） */
        val playUrl: String,
        val qualities: Int,
        val like: Long,
        val comment: Long,
        val collect: Long,
        val share: Long,
    ) {
        val isPlayable: Boolean get() = playUrl.isNotBlank()
    }

    data class Comment(
        val id: String,
        val text: String,
        val user: String,
        val avatar: String,
        val like: Long,
        val replies: Long,
        val time: Long,
    )

    data class CommentPage(
        val items: List<Comment>,
        val cursor: Long,
        val hasMore: Boolean,
    )

    /** 打开站点并等它加载完；重复调用无副作用 */
    suspend fun ensureReady(url: String = HOME, timeoutMs: Long = 25_000): Boolean {
        if (web.lastUrl.isNotBlank()) return true
        web.load(url)
        return web.awaitLoaded("douyin.com", timeoutMs)
    }

    /** 推荐流。count 只是请求参数，服务端可能少给（实测冷启动只回 2 条） */
    suspend fun feed(count: Int = 20, timeoutMs: Long = 20_000): List<Aweme> = withTimeout(timeoutMs) {
        val raw = web.evalAsync(SiteScript.feedScript(FEED_URL, count))
        val o = ProbeAnalyzer.json(raw) ?: return@withTimeout emptyList()
        val arr = o.optJSONArray("items") ?: return@withTimeout emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(parseAweme(it)) }
            }
        }
    }

    /** 单条详情；拿它刷新将要过期的直链 */
    suspend fun detail(id: String, timeoutMs: Long = 15_000): Aweme? = withTimeout(timeoutMs) {
        val raw = web.evalAsync(SiteScript.videoScript(id, null))
        val item = ProbeAnalyzer.json(raw)?.optJSONObject("item") ?: return@withTimeout null
        val urls = item.optJSONArray("urls")
        val stats = item.optJSONObject("stats")
        val author = item.optJSONObject("author")
        Aweme(
            id = ProbeAnalyzer.txt(item, "id"),
            desc = ProbeAnalyzer.txt(item, "desc"),
            author = ProbeAnalyzer.txt(author, "name"),
            authorSec = ProbeAnalyzer.txt(author, "sec"),
            authorAvatar = ProbeAnalyzer.txt(author, "avatar"),
            cover = ProbeAnalyzer.txt(item, "cover"),
            durationMs = item.optLong("duration"),
            playUrl = if (urls != null && urls.length() > 0) urls.optString(0) else "",
            qualities = urls?.length() ?: 0,
            like = stats?.optLong("like") ?: 0,
            comment = stats?.optLong("comment") ?: 0,
            collect = stats?.optLong("collect") ?: 0,
            share = stats?.optLong("share") ?: 0,
        )
    }

    suspend fun comments(
        id: String,
        cursor: Long = 0,
        count: Int = 50,
        insertIds: List<String> = emptyList(),
        timeoutMs: Long = 15_000,
    ): CommentPage =
        withTimeout(timeoutMs) {
            val raw = web.evalAsync(SiteScript.commentsScript(id, cursor, count, insertIds))
            val o = ProbeAnalyzer.json(raw) ?: return@withTimeout CommentPage(emptyList(), 0, false)
            val arr = o.optJSONArray("items") ?: return@withTimeout CommentPage(emptyList(), 0, false)
            val items = buildList {
                for (i in 0 until arr.length()) {
                    val c = arr.optJSONObject(i) ?: continue
                    add(
                        Comment(
                            id = ProbeAnalyzer.txt(c, "id"),
                            text = ProbeAnalyzer.txt(c, "text"),
                            user = ProbeAnalyzer.txt(c, "user"),
                            avatar = ProbeAnalyzer.txt(c, "avatar"),
                            like = c.optLong("like"),
                            replies = c.optLong("reply"),
                            time = c.optLong("time"),
                        ),
                    )
                }
            }
            CommentPage(
                items = items,
                cursor = o.optLong("cursor"),
                hasMore = o.optBoolean("hasMore"),
            )
        }

    /** 写操作的结果：够界面区分「没登录」和「真失败」，不用猜 */
    sealed interface WriteResult {
        data object Ok : WriteResult
        data object NeedLogin : WriteResult
        data class Failed(val code: Int, val msg: String) : WriteResult
    }

    /**
     * 点赞 / 取消。服务端 `status_code=8` 就是未登录——单独分出来，
     * 界面据此引导登录，而不是弹一句「失败」。
     */
    suspend fun like(id: String, on: Boolean = true, timeoutMs: Long = 12_000): WriteResult =
        withTimeout(timeoutMs) {
            val raw = web.evalAsync(SiteScript.likeScript(id, null, on))
            val o = ProbeAnalyzer.json(raw) ?: return@withTimeout WriteResult.Failed(-1, "脚本没返回")
            val env = o.optJSONObject("req")?.optJSONObject("env")
            when (val code = env?.optInt("code", -1) ?: -1) {
                0 -> WriteResult.Ok
                8 -> WriteResult.NeedLogin
                else -> WriteResult.Failed(code, ProbeAnalyzer.txt(env, "msg"))
            }
        }

    private fun parseAweme(o: JSONObject): Aweme = Aweme(
        id = ProbeAnalyzer.txt(o, "id"),
        desc = ProbeAnalyzer.txt(o, "desc"),
        author = ProbeAnalyzer.txt(o, "author"),
        authorSec = ProbeAnalyzer.txt(o, "sec"),
        authorAvatar = ProbeAnalyzer.txt(o, "avatar"),
        cover = ProbeAnalyzer.txt(o, "cover"),
        durationMs = o.optLong("duration"),
        playUrl = ProbeAnalyzer.txt(o, "play"),
        qualities = o.optInt("qualities"),
        like = o.optLong("like"),
        comment = o.optLong("comment"),
        collect = o.optLong("collect"),
        share = o.optLong("share"),
    )

    companion object {
        const val HOME = "https://www.douyin.com/discover"
        const val FEED_URL =
            "https://www.douyin.com/aweme/v1/web/tab/feed/?device_platform=webapp&aid=6383" +
                "&channel=channel_pc_web&count=20&refresh_index=1&aweme_pc_rec_raw_data="
    }
}
