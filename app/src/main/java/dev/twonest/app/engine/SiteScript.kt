package dev.twonest.app.engine

/**
 * 在 douyin.com 页面上下文里跑的探针脚本。
 *
 * M1 阶段只做「读数」，不做正式接线路由：
 * - 先抓站点自己往页面里灌的数据（RENDER_DATA / SSR_HYDRATED_DATA / 各类 __INITIAL_STATE__）
 * - 再按已知的 web 接口路径便宜地探一次，附带页面里的签名函数（a_bogus 等）与 Cookie
 * - 全部结果打包成一段 JSON 回给原生，由 [Probe] 解释
 *
 * 每个脚本都以 `(async function(){...})()` 包住，返回 JSON 字符串。
 * 任何一步失败都只影响那一段，用 `{ok:false,err:'...'}` 代替，不整体返回 null。
 */
object SiteScript {

    /** 公共前置：js 里用过的小工具，拼在每个脚本前面 */
    private const val COMMON = """
        function trim(v){ return v == null ? '' : String(v).trim(); }
        function num(v){ if (v == null || v === '') return null; var n = typeof v === 'number' ? v : parseFloat(String(v).replace(/[^\d.]/g, '')); return isFinite(n) ? n : null; }
        function str(v){ return typeof v === 'string' ? v.trim() : ''; }
        function first(any){ return Array.isArray(any) ? any[0] : null; }
        function env(rc){ return { code: rc && rc.status_code != null ? rc.status_code : null, msg: rc && rc.status_msg ? rc.status_msg : null, filter: rc && rc.filter_list ? rc.filter_list : null }; }
        async function get(url, opt){
          var r = await fetch(url, {credentials: 'include', headers: {'Accept': 'application/json, text/plain, */*'}});
          var text = await r.text();
          var body = null; try { body = JSON.parse(text); } catch (e) {}
          return {http: r.status, url: url, body: body, text: text.slice(0, 400)};
        }
        // 签名核对：页面带的 a_bogus 直接量、页面里的签名函数名、以及用它们对同一串签名能否一致
        function signInfo(ua){
          var info = {param: trim(ua), raw: '', fn: [], match: null};
          var names = ['signDatas','sign','_sign','acrawler','frontierSign','a_bogus','getABogus','signature'];
          names.forEach(function(n){
            try { if (window[n] && typeof window[n] === 'function') info.fn.push(n); } catch (e) {}
          });
          var ac = window.byted_acrawler;
          if (ac && typeof ac === 'object') {
            Object.keys(ac).forEach(function(k){ try { if (typeof ac[k] === 'function') info.fn.push('byted_acrawler.' + k); } catch (e) {} });
          }
          var ms = window._webmssdk;
          if (ms && typeof ms === 'object') {
            Object.keys(ms).forEach(function(k){ try { if (typeof ms[k] === 'function') info.fn.push('_webmssdk.' + k); } catch (e) {} });
          }
          try {
            if (typeof window.signDatas === 'function') { info.raw = trim(window.signDatas(ua)); info.match = !!info.raw && info.raw === info.param; }
          } catch (e) { info.err = String(e).slice(0, 120); }
          return info;
        }
        function getRid(){
          var rid = trim(window._web_rid);
          if (rid) return rid;
          var pools = [window._webmssdk, window.byted_acrawler, window.bytedance];
          for (var i = 0; i < pools.length; i++) {
            var p = pools[i];
            if (!p) continue;
            try {
              for (var k = 0; k < 2; k++) {
                var v = p.getEncodeParam ? p.getEncodeParam() : (p.getUrlParam ? p.getUrlParam() : '');
                v = trim(v);
                if (!v) continue;
                var m = /(?:^|&)web_rid=([^&]+)/.exec(v);
                if (m) return decodeURIComponent(m[1]);
                if (v.indexOf('=') < 0) return v;
              }
            } catch (e) {}
          }
          return '';
        }
        function getAid(){
          var c = window._aid || (window.byted_acrawler && window.byted_acrawler.aid);
          if (c) return String(c);
          try {
            var a = window._SSR_HYDRATED_DATA ? JSON.stringify(window._SSR_HYDRATED_DATA).slice(0, 200000) : '';
            var m = /"aid":?"?(\d{3,5})/.exec(a);
            if (m) return m[1];
          } catch (e) {}
          return '6383';
        }
        function dig(obj, key){
          var hit = [];
          function walk(v, d){
            if (!v || d > 7 || typeof v !== 'object' || hit.length > 600) return;
            for (var k in v) {
              var x = v[k];
              if (k === '__proto__') continue;
              if (k === key) hit.push(x);
              if (x && typeof x === 'object') walk(x, d + 1);
            }
          }
          try { walk(obj, 0); } catch (e) {}
          return hit;
        }
    """

    /** 抓页面里挂着的各种数据源，逐个报「在不在 + 多大 + 顶层键」 */
    const val STATE = """(async function(){
      $COMMON
      var out = {};
      ['RENDER_DATA','__INITIAL_STATE__','__SSR_HYDRATED_DATA','_SSR_HYDRATED_DATA','_SSR_DATA','__NUXT__','__DATA__','_ROUTER_DATA'].forEach(function(k){
        var v;
        try { v = window[k]; } catch (e) { return; }
        if (v == null) return;
        var desc = {type: typeof v, size: -1, top: []};
        try { desc.size = JSON.stringify(v).length; } catch (e) { desc.unserializable = true; }
        try { desc.top = Object.keys(v).slice(0, 40); } catch (e) {}
        out[k] = desc;
      });
      out['cookies'] = (document.cookie || '').split('; ').filter(Boolean).map(function(s){ return s.split('=')[0]; });
      out['path'] = location.pathname;
      out['hasAcrawler'] = !!(window.byted_acrawler || window._webmssdk);
      out['rid'] = getRid();
      out['uifid'] = /(?:^|; )UIFID=/.test(document.cookie || '');
      out['sign'] = signInfo(getAid() + '&device_platform=webapp&aid=6383');
      out['login'] = (function(){
        try { return {avatar: !!document.querySelector('[data-e2e="user-avatar"]')}; }
        catch (e) { return null; }
      })();
      return JSON.stringify({ok: true, data: out});
    })();"""

    /**
     * video/{id} 的 web 接口。路径是站点 web 端未带 sig 的简写，
     * 关键是看：要不要签名、签名函数在不在页面里、返回结构长什么样。
     */
    const val VIDEO = """(async function(){
      $COMMON
      var id = /*ID*/, a = /*A_BOGUS*/;
      var q = 'aweme_id=' + id + '&aid=6383&device_platform=webapp';
      if (a) q += '&a_bogus=' + encodeURIComponent(a);
      var rid = getRid();
      if (rid) q += '&web_rid=' + encodeURIComponent(rid);
      var r = await get('/aweme/v1/web/aweme/detail/?' + q);
      var d = r.body && r.body.aweme_detail;
      var item = d ? {
        id: str(d.aweme_id),
        desc: str(d.desc),
        author: d.author ? {
          uid: str(d.author.uid), sec: str(d.author.sec_uid), name: str(d.author.nickname),
          avatar: first(d.author.avatar_thumb && d.author.avatar_thumb.url_list)
        } : null,
        cover: first(d.video && d.video.cover && d.video.cover.url_list),
        duration: d.video ? d.video.duration : null,
        w: d.video ? d.video.width : 0,
        h: d.video ? d.video.height : 0,
        stats: d.statistics ? {
          like: d.statistics.digg_count, comment: d.statistics.comment_count,
          collect: d.statistics.collect_count, share: d.statistics.share_count,
          play: d.statistics.play_count
        } : null,
        urls: d.video ? (function(){
          var list = [];
          function take(u){ if (typeof u === 'string' && u.indexOf('http') === 0) list.push(u); }
          var b = d.video.play_addr;
          if (b && b.url_list) b.url_list.forEach(take);
          if (d.video.bit_rate) d.video.bit_rate.forEach(function(br){ if (br.play_addr && br.play_addr.url_list) br.play_addr.url_list.forEach(take); });
          return list;
        })() : []
      } : null;
      return JSON.stringify({ok: true, req: {http: r.http, env: env(r.body), sample: r.body ? null : r.text},
        sign: signInfo(a), url: r.url, item: item});
    })();"""

    const val FEED = """(async function(){
      $COMMON
      var r = await get(/*FEED*/);
      var list = r.body && (r.body.aweme_list || r.body.data || r.body.recommend_list || r.body.aweme_list_v2);
      if (Array.isArray(list)) {
        list = list.filter(function(d){
          if (!d) return false;
          if (d.is_ads === true || d.is_ad === true || d.is_ad === 1) return false;
          if (d.ad_candidates && d.ad_candidates.length) return false;
          if (d.commerce_info && d.commerce_info.ad_id) return false;
          if (d.ad_aweme_source) return false;
          return true;
        });
      }
      var items = Array.isArray(list) ? list.slice(0, /*LIMIT*/).map(function(d){
        var v = d.video || {};
        var st = d.statistics || {};
        var br = v.bit_rate && v.bit_rate.length ? v.bit_rate[0] : null;
        return {
          id: str(d.aweme_id),
          top: d.is_top === true || d.is_top === 1,
          desc: str(d.desc).slice(0, 120),
          author: str(d.author && d.author.nickname),
          sec: str(d.author && d.author.sec_uid),
          avatar: first(d.author && d.author.avatar_thumb && d.author.avatar_thumb.url_list),
          cover: first(v.cover && v.cover.url_list),
          duration: v.duration || 0,
          w: v.width || 0, h: v.height || 0,
          qualities: v.bit_rate ? v.bit_rate.length : 0,
          play: first(v.play_addr && v.play_addr.url_list) || (br ? first(br.play_addr && br.play_addr.url_list) : ''),
          plays: (function(){
            var out = [];
            function take(u){ if (typeof u === 'string' && u.indexOf('http') === 0 && out.indexOf(u) < 0) out.push(u); }
            if (v.play_addr && v.play_addr.url_list) v.play_addr.url_list.forEach(take);
            if (br && br.play_addr && br.play_addr.url_list) br.play_addr.url_list.forEach(take);
            var h264 = null;
            if (v.bit_rate && v.bit_rate.length) {
              for (var i = 0; i < v.bit_rate.length; i++) {
                var b = v.bit_rate[i];
                if (b.play_addr && b.play_addr.url_list) {
                  if (!h264 && String(b.gear_name || '').indexOf('h264') >= 0) { h264 = b; break; }
                }
              }
            }
            if (h264) h264.play_addr.url_list.forEach(take);
            return out.slice(0, 6);
          })(),
          like: st.digg_count, comment: st.comment_count, collect: st.collect_count, share: st.share_count
        };
      }) : [];
      return JSON.stringify({ok: true, req: {http: r.http, env: env(r.body), sample: r.body ? null : r.text},
        count: Array.isArray(list) ? list.length : -1, items: items});
    })();"""

    const val COMMENTS = """(async function(){
      $COMMON
      var q = '/aweme/v1/web/comment/list/?aweme_id=' + /*ID*/ + '&cursor=' + /*CURSOR*/ +
        '&count=' + /*COUNT*/ + '&item_type=0&aid=6383&device_platform=webapp';
      var ins = /*INSERT*/;
      if (ins) q += '&insert_ids=' + encodeURIComponent(ins);
      var r = await get(q);
      var list = r.body && r.body.comments;
      var items = Array.isArray(list) ? list.map(function(c){
        return {id: str(c.cid), text: str(c.text).slice(0, 300),
          user: str(c.user && c.user.nickname), avatar: first(c.user && c.user.avatar_thumb && c.user.avatar_thumb.url_list),
          like: c.digg_count, reply: c.reply_comment_total,
          time: c.create_time || 0};
      }) : [];
      return JSON.stringify({ok: true, req: {http: r.http, env: env(r.body), sample: r.body ? null : r.text},
        cursor: r.body ? r.body.cursor : null, hasMore: r.body ? r.body.has_more : null,
        count: Array.isArray(list) ? list.length : -1, items: items});
    })();"""

    /** 某条评论的回复 */
    const val REPLIES = """(async function(){
      $COMMON
      var q = '/aweme/v1/web/comment/list/reply/?item_id=' + /*ID*/ + '&comment_id=' + /*CID*/ +
        '&cursor=' + /*CURSOR*/ + '&count=' + /*COUNT*/ + '&aid=6383&device_platform=webapp';
      var r = await get(q);
      var list = r.body && r.body.comments;
      var items = Array.isArray(list) ? list.map(function(c){
        return {id: str(c.cid), text: str(c.text).slice(0, 300),
          user: str(c.user && c.user.nickname),
          avatar: first(c.user && c.user.avatar_thumb && c.user.avatar_thumb.url_list),
          like: c.digg_count, reply: c.reply_comment_total, time: c.create_time || 0};
      }) : [];
      return JSON.stringify({ok:true, req:{http:r.http, env: env(r.body)},
        cursor: r.body ? r.body.cursor : null, hasMore: r.body ? r.body.has_more : null,
        count: Array.isArray(list) ? list.length : -1, items: items});
    })();"""

    /**
     * 写操作只探「路由是否可达 + 服务端怎么说」。
     * 默认 action=like、类型=1，对已经点过赞的号等于取消再点，能看出鉴权与签名要求。
     */
    const val LIKE = """(async function(){
      $COMMON
      var p = '/aweme/v1/web/commit/item/digg/?aweme_id=' + /*ID*/ + '&type=' + /*TYPE*/ + '&aid=6383&device_platform=webapp';
      var a = /*A_BOGUS*/;
      if (a) p += '&a_bogus=' + encodeURIComponent(a);
      var r = await fetch(p, {method: 'POST', credentials: 'include'});
      var text = await r.text();
      var body = null; try { body = JSON.parse(text); } catch (e) {}
      return JSON.stringify({ok: true, req: {http: r.status, env: env(body), sample: body ? null : text.slice(0, 400)}, sign: signInfo(a)});
    })();"""

    /** 发评论。字段照站点自己的表单拼，服务端一句话就能看出行不行 */
    const val PUBLISH = """(async function(){
      $COMMON
      var id = /*ID*/;
      var body = 'aweme_id=' + encodeURIComponent(id) +
        '&text=' + encodeURIComponent(/*TEXT*/) +
        '&text_extra=%5B%5D&reply_id=&aweme_type=0';
      var r = await fetch('/aweme/v1/web/comment/publish/?aid=6383&device_platform=webapp&aweme_id=' + encodeURIComponent(id), {
        method: 'POST', credentials: 'include',
        headers: {'Content-Type': 'application/x-www-form-urlencoded'},
        body: body
      });
      var text = await r.text();
      var b = null; try { b = JSON.parse(text); } catch (e) {}
      var c = b && b.comment;
      return JSON.stringify({
        ok: true,
        req: {http: r.status, env: env(b), sample: b ? null : text.slice(0, 200)},
        comment: c ? {id: str(c.cid), text: str(c.text), user: str(c.user && c.user.nickname)} : null
      });
    })();"""

    /**
     * 登录通道自检：在站点页面里点「登录」，把登录框的结构摸清楚。
     * 目的不是登录，而是看清它用的是什么（同源弹层 / iframe / 跳转），
     * 以及输入框的 name 与提交按钮长什么样。
     */
    const val LOGIN_PROBE = """(async function(){
      function visible(e){
        try { var r = e.getBoundingClientRect(); return r.width > 0 && r.height > 0; } catch (x) { return false; }
      }
      var clicked = '';
      var all = document.querySelectorAll('div,span,button,a');
      for (var i = 0; i < all.length; i++) {
        var t = (all[i].innerText || '').trim();
        if (t === '登录' || t === '登录/注册' || t === '立即登录') {
          if (visible(all[i])) {
            try { all[i].click(); clicked = t; break; } catch (e) {}
          }
        }
      }
      await new Promise(function(r){ setTimeout(r, 2200); });
      var inputs = [];
      var ins = document.querySelectorAll('input');
      for (var j = 0; j < ins.length && j < 12; j++) {
        inputs.push({type: ins[j].type, name: ins[j].name, ph: ins[j].placeholder || '',
          cls: String(ins[j].className || '').slice(0, 40)});
      }
      var iframes = [];
      var fs = document.querySelectorAll('iframe');
      for (var k = 0; k < fs.length && k < 6; k++) { if (fs[k].src) iframes.push(fs[k].src.slice(0, 120)); }
      var boxes = [];
      var cands = document.querySelectorAll('[role="dialog"],[class*="login"],[class*="Login"]');
      for (var m = 0; m < cands.length && m < 6; m++) {
        if (!visible(cands[m])) continue;
        boxes.push({cls: String(cands[m].className || '').slice(0, 60),
          text: (cands[m].innerText || '').replace(/\s+/g, ' ').slice(0, 100)});
      }
      return JSON.stringify({ok: true, clicked: clicked, url: location.href,
        inputs: inputs, iframes: iframes, boxes: boxes,
        body: (document.body.innerText || '').replace(/\s+/g, ' ').slice(0, 140)});
    })();"""

    /** 拿某条随机视频页，从可见 DOM 里抠一个 video id 回来（探针的入口） */
    const val PICK_ID = """(async function(){
      function pick(){
        var seen = {};
        var as = document.querySelectorAll('a[href*="/video/"]');
        for (var i = 0; i < as.length; i++) {
          var m = /\/video\/(\d+)/.exec(as[i].getAttribute('href') || '');
          if (m && !seen[m[1]]) return m[1];
        }
        for (var k = 0; k < 2; k++) {
          try {
            var keys = ['RENDER_DATA','__INITIAL_STATE__','_SSR_HYDRATED_DATA','__SSR_HYDRATED_DATA'];
            for (var j = 0; j < keys.length; j++) {
              var v = window[keys[j]];
              if (!v) continue;
              var m2 = /"awemeId":\s*"?(\d{15,22})/.exec(JSON.stringify(v).slice(0, 300000));
              if (m2) return m2[1];
            }
          } catch (e) {}
        }
        return '';
      }
      if (location.pathname.indexOf('/video/') >= 0) {
        var m = /\/video\/(\d+)/.exec(location.pathname);
        if (m) return JSON.stringify({ok: true, id: m[1], from: 'self'});
      }
      var id = pick();
      if (id) return JSON.stringify({ok: true, id: id, from: 'feed'});
      await new Promise(function(r){ setTimeout(r, 1500); });
      id = pick();
      return JSON.stringify({ok: true, id: id, from: 'late'});
    })();"""

    fun stateScript(): String = wrap(STATE)

    fun videoScript(id: String, aBogus: String?): String =
        wrap(VIDEO.replace("/*ID*/", jsString(id)).replace("/*A_BOGUS*/", jsString(aBogus.orEmpty())))

    fun feedScript(url: String, limit: Int = 20): String =
        wrap(FEED.replace("/*FEED*/", jsString(url)).replace("/*LIMIT*/", limit.toString()))

    /**
     * insert_ids 是上一页的评论 id（逗号分隔）。抖音的评论分页靠它，
     * 不带的时候第一页之后 has_more 会直接变 false。
     */
    fun commentsScript(
        id: String,
        cursor: Long = 0,
        count: Int = 50,
        insertIds: List<String> = emptyList(),
    ): String = wrap(
        COMMENTS.replace("/*ID*/", jsString(id))
            .replace("/*CURSOR*/", cursor.toString())
            .replace("/*COUNT*/", count.toString())
            .replace("/*INSERT*/", jsString(insertIds.joinToString(","))),
    )

    fun likeScript(id: String, aBogus: String?, on: Boolean = true): String =
        wrap(
            LIKE.replace("/*ID*/", jsString(id))
                .replace("/*TYPE*/", if (on) "1" else "0")
                .replace("/*A_BOGUS*/", jsString(aBogus.orEmpty())),
        )

    fun pickIdScript(): String = wrap(PICK_ID)

    fun loginProbeScript(): String = wrap(LOGIN_PROBE)

    fun repliesScript(id: String, commentId: String, cursor: Long = 0, count: Int = 20): String = wrap(
        REPLIES.replace("/*ID*/", jsString(id))
            .replace("/*CID*/", jsString(commentId))
            .replace("/*CURSOR*/", cursor.toString())
            .replace("/*COUNT*/", count.toString()),
    )

    fun publishScript(id: String, text: String): String =
        wrap(PUBLISH.replace("/*ID*/", jsString(id)).replace("/*TEXT*/", jsString(text)))

    /** 缩进对齐 + 塞入公共前置（用 replace 而不是模板插值，避免 $ 被 Kotlin 解释） */
    private fun wrap(body: String): String =
        body.trimIndent().replace("\$COMMON", COMMON.trimIndent())

    private fun jsString(value: String): String = buildString {
        append('\'')
        for (c in value) {
            when (c) {
                '\'' -> append("\\'")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> if (c < ' ') append(' ') else append(c)
            }
        }
        append('\'')
    }
}
