package dev.twonest.app.engine

import org.json.JSONObject
import org.json.JSONTokener

/**
 * 把 SiteScript 回传的 JSON 变成人话：
 * 每个探针一行「结论 + 关键证据」，全量报告另存 [raw] 给复制/查看。
 *
 * 解释逻辑集中在 [ProbeReport]，只读，不改界面 —— M1 的产出就是这个。
 */
data class ProbeStep(
    val name: String,
    val ok: Boolean,
    /** 一句话结论，直接显示 */
    val verdict: String,
    /** 补充证据：字段路径、条数、头几个值 */
    val detail: String = "",
    /** 原始 JSON（已 unquote） */
    val raw: String = "",
)

data class ProbeReport(
    val startedAt: Long,
    val costMs: Long,
    val steps: List<ProbeStep>,
    val videoId: String = "",
    val cookieNames: List<String> = emptyList(),
) {
    val passed: Int get() = steps.count { it.ok }
    val total: Int get() = steps.size

    /** 给人看的整段文本，复制到聊天里就够用 */
    fun text(): String = buildString {
        append("M1 探针 ").append(if (steps.isNotEmpty() && passed == total) "全部通过" else "部分通过")
        append("（").append(passed).append('/').append(total).append("，").append(costMs).append("ms）\n")
        steps.forEach { s ->
            append(if (s.ok) "✓ " else "✗ ").append(s.name).append(" — ").append(s.verdict).append('\n')
            if (s.detail.isNotBlank()) append("    ").append(s.detail.replace("\n", "\n    ")).append('\n')
        }
        if (cookieNames.isNotEmpty()) {
            append("Cookie：").append(cookieNames.joinToString(", ")).append('\n')
        }
        append("\n--- 原始 ---\n")
        steps.forEach { s -> if (s.raw.isNotBlank()) append("[").append(s.name).append("]\n").append(s.raw).append('\n') }
    }
}

/** 探针 JSON 的解析与解释。名字避开 ProbeReport，否则和报告数据类重名 */
object ProbeAnalyzer {

    const val TABS_URL = "https://www.douyin.com/discover"

    /** 站点脚本返回的 JSON 一律是字符串字面量，先还原 */
    fun decode(raw: String?): String {
        val t = raw?.trim().orEmpty()
        if (t.length < 2 || !t.startsWith("\"") || !t.endsWith("\"")) return t
        return runCatching { (JSONTokener(t).nextValue() as? String) ?: t }.getOrDefault(t)
    }

    fun json(raw: String?): JSONObject? {
        val t = decode(raw)
        if (t.isBlank() || t == "null") return null
        return runCatching { JSONObject(t) }.getOrNull()
    }

    /** 公开版：给 Api 层解析用（optString 会把 JSON null 变成 "null"） */
    fun txt(o: JSONObject?, key: String): String = s(o, key)

    /** optString 在 Android 上会把 JSON null 变成字符串 "null"，这里统一清掉 */
    private fun s(o: JSONObject?, key: String): String {
        if (o == null) return ""
        val v = o.optString(key)
        return if (v == "null") "" else v
    }

    /** 脚本本身没跑起来（超时 / 语法错 / 页面没加载完）时的统一文案 */
    private fun scriptFail(o: JSONObject?): String {
        val err = o?.let { s(it, "err") }.orEmpty()
        return if (err.isNotBlank()) "脚本没跑完：$err" else "脚本没有返回结果（页面没加载完或脚本被拦）"
    }

    /** 1. 页面数据源：哪些全局对象在、多大、顶层键 */
    fun state(raw: String?): ProbeStep {
        val o = json(raw)
        if (o == null || !o.optBoolean("ok")) {
            return ProbeStep("页面数据源", false, scriptFail(o), raw = raw.orEmpty())
        }
        val d = o.optJSONObject("data") ?: return ProbeStep("页面数据源", false, "返回里没有 data")
        val sources = d.keys().asSequence()
            .filter { it != "cookies" && it != "path" && it != "hasAcrawler" && it != "sign" && it != "rid" && it != "login" && it != "uifid" }
            .toList()
        val cookies = d.optJSONArray("cookies")
        val names = buildList {
            if (cookies != null) for (i in 0 until cookies.length()) add(cookies.optString(i))
        }
        val sign = d.optJSONObject("sign")
        val fns = sign?.optJSONArray("fn")?.let { arr ->
            (0 until minOf(arr.length(), 6)).joinToString(",") { arr.optString(it) }
        }.orEmpty()
        val signOk = sign != null && s(sign, "raw").isNotBlank() && sign.optBoolean("match", false)
        val hasUifid = d.optBoolean("uifid")
        val detail = buildList {
            sources.forEach { kk ->
                val src = d.optJSONObject(kk) ?: return@forEach
                val top = src.optJSONArray("top")
                val keys = buildList { if (top != null) for (i in 0 until minOf(top.length(), 8)) add(top.optString(i)) }
                add("$kk  ${src.optInt("size")}B  [${keys.joinToString(",")}]")
            }
            add("路径 ${s(d, "path")}  web_rid=${s(d, "rid").ifBlank { "空" }}  UIFID=${if (hasUifid) "有" else "无"}")
            add("签名：signDatas=${if (fns.contains("signDatas")) "有" else "无"}  可复现=${if (signOk) "是" else "否"}  fn=[$fns]")
            if (s(sign, "raw").isNotBlank()) {
                add("页面 a_bogus=${s(sign, "raw").take(24)}…  signData=${s(sign, "param").take(24)}…")
            }
        }.joinToString("\n")
        val ok = sources.isNotEmpty() || fns.isNotBlank() || s(sign, "raw").isNotBlank()
        val verdict = when {
            ok -> "拿到 ${sources.size} 个数据源；UIFID=${if (hasUifid) "有" else "无"}，签名函数=${fns.ifBlank { "无" }}"
            hasUifid -> "只有 UIFID，页面没暴露 SSR 数据与签名函数"
            else -> "一个数据都没抓到"
        }
        return ProbeStep("页面数据源", ok, verdict, detail, decode(raw))
    }

    /** 2. video detail：接口通不通、带不带签名、结构对不对 */
    fun video(raw: String?): ProbeStep {
        val o = json(raw)
        if (o == null || !o.optBoolean("ok")) return ProbeStep("视频详情", false, scriptFail(o), raw = raw.orEmpty())
        val req = o.optJSONObject("req")
        val env = req?.optJSONObject("env")
        val code = env?.optInt("code", -1) ?: -1
        val item = o.optJSONObject("item")
        val sign = o.optJSONObject("sign")
        val detail = buildList {
            add("http=${req?.optInt("http")}  status_code=$code  msg=${s(env, "msg").ifBlank { "-" }}")
            if (s(req, "sample").isNotBlank()) add("正文片段 ${s(req, "sample").take(120)}")
            if (sign != null) add("本请求 a_bogus=${s(sign, "param").take(20).ifBlank { "空（没拿到）" }}…")
            if (item != null) {
                val author = item.optJSONObject("author")
                val stats = item.optJSONObject("stats")
                val urls = item.optJSONArray("urls")
                add("id=${s(item, "id")}  作者=${s(author, "name")}  时长=${item.optLong("duration")}ms")
                add("文案=${s(item, "desc").take(40)}")
                add("封面=${s(item, "cover").take(48).ifBlank { "无" }}")
                add("直链 ${urls?.length() ?: 0} 条${if (urls != null && urls.length() > 0) "，首条 " + urls.optString(0).take(60) + "…" else ""}")
                add("点赞=${stats?.optLong("like", -1)}  评论=${stats?.optLong("comment", -1)}  收藏=${stats?.optLong("collect", -1)}")
            }
        }.joinToString("\n")
        val sample = s(req, "sample")
        val verdict = when {
            item != null -> {
                val fields = listOf("id", "cover", "stats", "urls").filter { item.has(it) }
                "接口可用，${fields.size}/4 项字段（${fields.joinToString(",")}）"
            }
            req?.optInt("http") == 403 -> "403 被拦：${sample.take(60).ifBlank { "无正文" }}（页面里 webmssdk 没写出 UIFID）"
            code == 0 -> "code=0 但没有 aweme_detail（可能被过滤或需要登录）"
            req?.optInt("http") == 200 && sample.isBlank() -> "空响应（签名校验静默拒绝）"
            req?.optInt("http") == 200 -> "http 200 但无数据（status_code=$code）"
            else -> "请求被拒：http=${req?.optInt("http")} code=$code"
        }
        return ProbeStep("视频详情", item != null, verdict, detail, decode(raw))
    }

    /** 3. feed：换地址试一个列表接口 */
    fun feed(raw: String?): ProbeStep {
        val o = json(raw)
        if (o == null || !o.optBoolean("ok")) return ProbeStep("推荐流", false, scriptFail(o), raw = raw.orEmpty())
        val req = o.optJSONObject("req")
        val env = req?.optJSONObject("env")
        val count = o.optInt("count", -1)
        val items = o.optJSONArray("items")
        val detail = buildList {
            add("http=${req?.optInt("http")}  status_code=${env?.optInt("code", -1)}  msg=${s(env, "msg").ifBlank { "-" }}")
            if (s(req, "sample").isNotBlank()) add("正文片段 ${s(req, "sample").take(120)}")
            add("列表长度 $count")
            if (items != null) for (i in 0 until minOf(items.length(), 3)) {
                val it = items.optJSONObject(i) ?: continue
                add("· ${s(it, "id")} 赞${it.optLong("like", -1)} ${s(it, "desc").take(30)}")
            }
        }.joinToString("\n")
        val sample = s(req, "sample")
        val verdict = when {
            count > 0 -> "拿到 $count 条，字段完整可直接渲染原生信息流"
            req?.optInt("http") == 403 -> "403 被拦：${sample.take(60)}"
            sample.isNotBlank() -> "正文不是 JSON：${sample.take(60)}"
            else -> "空列表（code=${env?.optInt("code", -1)}）"
        }
        return ProbeStep("推荐流", count > 0, verdict, detail, decode(raw))
    }

    /** 4. comments */
    fun comments(raw: String?): ProbeStep {
        val o = json(raw)
        if (o == null || !o.optBoolean("ok")) return ProbeStep("评论", false, scriptFail(o), raw = raw.orEmpty())
        val req = o.optJSONObject("req")
        val env = req?.optJSONObject("env")
        val count = o.optInt("count", -1)
        val items = o.optJSONArray("items")
        val detail = buildList {
            add("http=${req?.optInt("http")}  status_code=${env?.optInt("code", -1)}  cursor=${o.optLong("cursor", -1)}  has_more=${o.optBoolean("hasMore")}")
            if (s(req, "sample").isNotBlank()) add("正文片段 ${s(req, "sample").take(120)}")
            if (items != null) for (i in 0 until minOf(items.length(), 3)) {
                val it = items.optJSONObject(i) ?: continue
                add("· ${s(it, "user")}：${s(it, "text").take(30)}（赞${it.optLong("like", -1)}）")
            }
        }.joinToString("\n")
        val sample = s(req, "sample")
        val verdict = when {
            count > 0 -> "拿到 $count 条"
            req?.optInt("http") == 200 && sample.isBlank() -> "空响应：页面里没拿到 UIFID（webmssdk 未 boot）"
            req?.optInt("http") == 403 -> "403 被拦：${sample.take(60)}"
            else -> "空（code=${env?.optInt("code", -1)}）"
        }
        return ProbeStep("评论", count > 0, verdict, detail, decode(raw))
    }

    /** 5. 写操作：只验证路由与鉴权，结果按服务端原话解释 */
    fun like(raw: String?): ProbeStep {
        val o = json(raw)
        if (o == null || !o.optBoolean("ok")) return ProbeStep("点赞写操作", false, scriptFail(o), raw = raw.orEmpty())
        val req = o.optJSONObject("req")
        val env = req?.optJSONObject("env")
        val code = env?.optInt("code", -1) ?: -1
        val msg = s(env, "msg")
        val sign = o.optJSONObject("sign")
        val detail = buildList {
            add("http=${req?.optInt("http")}  status_code=$code  msg=${msg.ifBlank { "-" }}")
            if (s(req, "sample").isNotBlank()) add("正文片段 ${s(req, "sample").take(120)}")
            if (sign != null) add("a_bogus=${s(sign, "param").take(20).ifBlank { "空" }}…")
        }.joinToString("\n")
        val ok = code == 0
        val sample = s(req, "sample")
        val verdict = when {
            ok -> "路由可达，服务端接受（再点一次会还原点赞）"
            code == 8 -> "路由可达，但服务端说未登录：登录后这条就能点"
            req?.optInt("http") == 403 -> "403 被拦：${sample.take(60).ifBlank { "无正文" }}（页面里没有 UIFID）"
            msg.isNotBlank() -> "服务端拒绝：$msg"
            req?.optInt("http") == 200 && sample.isBlank() -> "空响应（签名校验静默拒绝）"
            req?.optInt("http") == 200 -> "http 200 但 code=$code"
            else -> "被拒：http=${req?.optInt("http")}"
        }
        return ProbeStep("点赞写操作", ok, verdict, detail, decode(raw))
    }

    /** 还没跑到视频详情就断了：把断点变成一个明确的失败步骤 */
    fun failed(name: String, verdict: String, raw: String? = null): ProbeStep =
        ProbeStep(name, false, verdict, raw = if (raw.isNullOrBlank()) "" else decode(raw))

    /** 推荐流里第一条的 id：详情/评论探针都用它，省一次 DOM 抓取 */
    fun firstId(raw: String?): String =
        s(json(raw)?.optJSONArray("items")?.optJSONObject(0), "id")

    fun pickId(raw: String?): Pair<String, String> {
        val o = json(raw) ?: return "" to ""
        return s(o, "id") to s(o, "from")
    }

    /** 从状态脚本里挖 cookie 名，报告表头要用 */
    fun cookieNames(raw: String?): List<String> {
        val d = json(raw)?.optJSONObject("data") ?: return emptyList()
        val arr = d.optJSONArray("cookies") ?: return emptyList()
        return buildList { for (i in 0 until arr.length()) add(arr.optString(i)) }
    }


}
