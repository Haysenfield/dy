package dev.twonest.app.engine

import kotlinx.coroutines.withTimeout
import org.json.JSONObject

/**
 * 登录后的「我」：昵称、抖音号、获赞 / 互关 / 关注 / 粉丝。
 *
 * 走站点自己的 profile 接口；拿不到就退回页面文本解析（账号页 DOM 里也有这些数字）。
 * 只读，不涉及写操作。
 */
class ProfileApi(private val web: HiddenWeb) {

    data class Profile(
        val nickname: String = "",
        val uid: String = "",
        val signature: String = "",
        val likes: Long = 0,
        val friends: Long = 0,
        val following: Long = 0,
        val followers: Long = 0,
    )

    suspend fun load(timeoutMs: Long = 20_000): Profile? {
        if (web.docUrl.isBlank()) return null
        val raw = runCatching {
            withTimeout(timeoutMs) { web.evalAsync(JS) }
        }.getOrNull().orEmpty()
        val o = ProbeAnalyzer.json(raw) ?: return null
        if (!o.optBoolean("ok")) return null

        val api = o.optJSONObject("api")
        if (api != null) {
            val p = Profile(
                nickname = ProbeAnalyzer.txt(api, "nickname"),
                uid = ProbeAnalyzer.txt(api, "uid"),
                signature = ProbeAnalyzer.txt(api, "signature"),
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

    /** 页面里的自检脚本：先打 profile 接口，失败再读 DOM */
    private val JS = """(async function(){
      function num(v){ if(!v) return 0; var s=String(v).replace(/[^\d.万w亿]/g,'');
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
            out.api = {
              nickname: u.nickname || '',
              uid: u.unique_id || u.short_id || '',
              signature: u.signature || '',
              likes: u.total_favorited || (u.statistics && u.statistics.total_favorited) || 0,
              friends: (u.statistics && u.statistics.friend_count) || u.friend_count || 0,
              following: (u.statistics && u.statistics.following_count) || u.following_count || 0,
              followers: (u.statistics && u.statistics.follower_count) || u.follower_count || 0
            };
          }
        }
      } catch (e) {}
      try {
        if (!out.api || !out.api.nickname) {
          var txt = (document.body.innerText || '').replace(/\s+/g,' ');
          var title = document.querySelector('h1');
          var name = title ? (title.innerText || '').trim() : '';
          function pick(label){
            var m = txt.match(new RegExp(label + '\\s*([0-9.]+[万w亿]?)'));
            return m ? num(m[1]) : 0;
          }
          var uidm = txt.match(/抖音号[:：]\s*([A-Za-z0-9_.-]+)/);
          out.dom = {nickname: name, uid: uidm ? uidm[1] : '',
            likes: pick('获赞'), friends: pick('互关'), following: pick('关注'), followers: pick('粉丝')};
        }
      } catch (e) {}
      return JSON.stringify(out);
    })();"""
}
