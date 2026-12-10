package dev.twonest.app.engine

import kotlinx.coroutines.withTimeout
import org.json.JSONObject

/**
 * 登录后的「我」：昵称、抖音号、头像、获赞 / 互关 / 关注 / 粉丝，以及作品封面。
 *
 * 先走站点自己的 profile 接口；拿不到就换到账号页读 DOM。
 * 结果会在内存里缓存一份，切标签回来不会闪成「未登录」。
 */
class ProfileApi(private val web: HiddenWeb) {

    data class Profile(
        val nickname: String = "",
        val uid: String = "",
        val signature: String = "",
        val avatar: String = "",
        val secUid: String = "",
        val likes: Long = 0,
        val friends: Long = 0,
        val following: Long = 0,
        val followers: Long = 0,
    )

    data class Post(val id: String, val cover: String, val top: Boolean = false)

    @Volatile
    private var cache: Profile? = null

    fun invalidate() {
        cache = null
    }

    suspend fun load(force: Boolean = false, timeoutMs: Long = 20_000): Profile? {
        if (!force) cache?.let { return it }

        if (web.docUrl.isBlank()) {
            runCatching {
                web.load(HOME)
                web.awaitDocument("douyin.com", 10_000)
            }
        }

        var profile = fetchOnce(timeoutMs)
        if (profile == null) {
            runCatching {
                web.load(SELF)
                web.awaitDocument("douyin.com", 10_000)
            }
            profile = fetchOnce(timeoutMs)
        }
        if (profile != null) cache = profile
        return profile
    }

    /** 作品列表：/aweme/v1/web/aweme/post/，失败返回空 */
    /** kind: post=作品 collect=收藏 favorite=喜欢 */
    suspend fun posts(
        secUid: String,
        kind: String = "post",
        count: Int = 18,
        extraQuery: String = "",
        timeoutMs: Long = 20_000,
    ): List<Post> {
        val sid = secUid.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
        if (sid.isBlank()) return emptyList()
        val path = when (kind) {
            "collect" -> "/aweme/v1/web/aweme/collect/"
            "favorite" -> "/aweme/v1/web/aweme/favorite/"
            else -> "/aweme/v1/web/aweme/post/"
        }
        val script = POSTS_JS
            .replace("__PATH__", path)
            .replace("__SEC__", sid)
            .replace("__COUNT__", count.toString())
            .replace("__EXTRA__", extraQuery)
        val raw = runCatching {
            withTimeout(timeoutMs) { web.evalAsync(script) }
        }.getOrNull().orEmpty()
        val o = ProbeAnalyzer.json(raw) ?: return emptyList()
        val arr = o.optJSONArray("items") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val it = arr.optJSONObject(i) ?: continue
                val id = ProbeAnalyzer.txt(it, "id")
                if (id.isNotBlank()) {
                    add(Post(id, ProbeAnalyzer.txt(it, "cover"), it.optBoolean("top")))
                }
            }
        }
    }

    /**
     * 私密作品。抖音会忽略 `private=1` 这类未知参数、原样返回公开列表，
     * 所以只有「公开列表里没有的 id」才算私密；否则一律当没有。
     */
    suspend fun privatePosts(secUid: String, timeoutMs: Long = 20_000): List<Post> {
        val publicIds = runCatching { posts(secUid, "post", 20, "", timeoutMs) }
            .getOrNull().orEmpty().map { it.id }.toSet()
        if (publicIds.isEmpty()) return emptyList()
        val variants = listOf("&private=1", "&is_private=1", "&filter_private=1", "&private_scope=1")
        for (q in variants) {
            val list = runCatching { posts(secUid, "post", 20, q, timeoutMs) }.getOrNull().orEmpty()
            val onlyPrivate = list.filter { it.id !in publicIds }
            if (onlyPrivate.isNotEmpty()) return onlyPrivate
        }
        return emptyList()
    }

    /**
     * 从网页 DOM 取某个页签的作品（推荐/收藏/喜欢这些接口没有公开文档，
     * 但页面本身是渲染好的）。切页签 → 等一拍 → 读 /video/ 链接与封面。
     */
    suspend fun domWorks(tab: String, timeoutMs: Long = 25_000): List<Post> {
        runCatching {
            web.load(SELF)
            web.awaitDocument("douyin.com", 10_000)
        }
        val script = DOM_TAB_JS.replace("__TAB__", tab)
        val raw = runCatching {
            withTimeout(timeoutMs) { web.evalAsync(script) }
        }.getOrNull().orEmpty()
        val o = ProbeAnalyzer.json(raw) ?: return emptyList()
        val arr = o.optJSONArray("items") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val it = arr.optJSONObject(i) ?: continue
                val id = ProbeAnalyzer.txt(it, "id")
                if (id.isNotBlank()) add(Post(id, ProbeAnalyzer.txt(it, "cover")))
            }
        }
    }

    // ------------------------------------------------------------------ 内部

    private suspend fun fetchOnce(timeoutMs: Long): Profile? {
        val raw = runCatching {
            withTimeout(timeoutMs) { web.evalAsync(JS) }
        }.getOrNull().orEmpty()
        val o = ProbeAnalyzer.json(raw) ?: return null
        if (!o.optBoolean("ok")) return null

        o.optJSONObject("api")?.let { api ->
            val p = Profile(
                nickname = ProbeAnalyzer.txt(api, "nickname"),
                uid = ProbeAnalyzer.txt(api, "uid"),
                signature = ProbeAnalyzer.txt(api, "signature"),
                avatar = ProbeAnalyzer.txt(api, "avatar"),
                secUid = ProbeAnalyzer.txt(api, "sec"),
                likes = api.optLong("likes"),
                friends = api.optLong("friends"),
                following = api.optLong("following"),
                followers = api.optLong("followers"),
            )
            if (p.nickname.isNotBlank()) return p
        }

        val dom = o.optJSONObject("dom") ?: return null
        return Profile(
            nickname = ProbeAnalyzer.txt(dom, "nickname"),
            uid = ProbeAnalyzer.txt(dom, "uid"),
            likes = dom.optLong("likes"),
            friends = dom.optLong("friends"),
            following = dom.optLong("following"),
            followers = dom.optLong("followers"),
        ).takeIf { it.nickname.isNotBlank() }
    }

    private val JS = """(async function(){
      function num(v){ if(!v) return 0; var s=String(v).replace(/[^\d.]/g,'');
        var m=parseFloat(s); if(!isFinite(m)) return 0;
        if(/万|w/i.test(v)) return Math.round(m*10000);
        if(/亿/i.test(v)) return Math.round(m*100000000);
        return Math.round(m); }
      var out = {ok:true};
      try {
        var r = await fetch('/aweme/v1/web/user/profile/self/?aid=6383&device_platform=webapp', {credentials:'include'});
        var t = await r.text();
        if (t && t.charAt(0) === '{') {
          var j = JSON.parse(t);
          var u = j.user || (j.data && j.data.user);
          if (u) {
            var st = u.statistics || {};
            out.api = {
              nickname: u.nickname || '',
              uid: u.unique_id || u.short_id || '',
              signature: u.signature || '',
              avatar: (u.avatar_thumb && u.avatar_thumb.url_list && u.avatar_thumb.url_list[0]) || '',
              sec: u.sec_uid || '',
              likes: u.total_favorited || st.total_favorited || 0,
              friends: st.friend_count || u.friend_count || 0,
              following: st.following_count || u.following_count || 0,
              followers: st.follower_count || u.follower_count || 0
            };
          }
        }
      } catch (e) {}
      try {
        if (!out.api || !out.api.nickname) {
          var txt = (document.body.innerText || '').replace(/\s+/g,' ');
          var h = document.querySelector('h1');
          function pick(label){
            var m = txt.match(new RegExp(label + '\\s*([0-9.]+[万w亿]?)'));
            return m ? num(m[1]) : 0;
          }
          var uidm = txt.match(/抖音号[:：]\s*([A-Za-z0-9_.-]+)/);
          out.dom = {nickname: h ? (h.innerText || '').trim() : '', uid: uidm ? uidm[1] : '',
            likes: pick('获赞'), friends: pick('互关'), following: pick('关注'), followers: pick('粉丝')};
        }
      } catch (e) {}
      return JSON.stringify(out);
    })();"""

    private val POSTS_JS = """(async function(){
      try {
        var u = '__PATH__?sec_user_id=__SEC__&max_cursor=0&count=__COUNT__&aid=6383&device_platform=webapp__EXTRA__';
        var r = await fetch(u, {credentials:'include'});
        var t = await r.text();
        if (!t || t.charAt(0) !== '{') return JSON.stringify({ok:false});
        var j = JSON.parse(t);
        var list = j.aweme_list || [];
        var out = [];
        for (var i = 0; i < list.length; i++) {
          var a = list[i], v = a.video || {};
          out.push({id: String(a.aweme_id || ''),
            top: a.is_top === true || a.is_top === 1,
            cover: (v.cover && v.cover.url_list && v.cover.url_list[0]) || ''});
        }
        return JSON.stringify({ok:true, items:out});
      } catch (e) { return JSON.stringify({ok:false}); }
    })();"""

    private companion object {
        const val HOME = "https://www.douyin.com/jingxuan"
        const val SELF = "https://www.douyin.com/user/self"
    }

    private val DOM_TAB_JS = """(async function(){
      function clickTab(label){
        var els = document.querySelectorAll('div,span,a,li');
        for (var i = 0; i < els.length; i++) {
          var t = (els[i].innerText || '').trim();
          if (t === label) {
            var r = els[i].getBoundingClientRect();
            if (r.width > 0 && r.height > 0) { els[i].click(); return true; }
          }
        }
        return false;
      }
      var clicked = clickTab('__TAB__');
      await new Promise(function(r){ setTimeout(r, 1800); });
      var out = [], seen = {};
      var as = document.querySelectorAll('a[href*="/video/"]');
      for (var i = 0; i < as.length; i++) {
        var m = /\/video\/(\d+)/.exec(as[i].getAttribute('href') || '');
        if (!m) continue;
        var id = m[1];
        if (seen[id]) continue;
        seen[id] = 1;
        var img = as[i].querySelector('img');
        out.push({id: id, cover: img ? (img.currentSrc || img.getAttribute('src') || '') : ''});
      }
      return JSON.stringify({ok:true, clicked:clicked, items:out});
    })();"""
}
