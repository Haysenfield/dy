package dev.twonest.app.web

import org.json.JSONArray
import org.json.JSONTokener

data class FeedCard(
    val id: String,
    val url: String,
    val cover: String,
    val title: String,
    val like: String,
)

/**
 * 从抖音网页的信息流里把视频卡片抠出来，渲染成原生网格。
 * 不碰接口，只读已经渲染好的 DOM；拿不到就回退到网页。
 */
object FeedScript {

    /** 精选 / 关注 / 推荐 */
    val TABS = listOf(
        FeedTab("精选", "https://www.douyin.com/discover"),
        FeedTab("关注", "https://www.douyin.com/follow"),
        FeedTab("推荐", "https://www.douyin.com/?recommend=1"),
    )

    data class FeedTab(val label: String, val url: String)

    const val EXTRACT = """
        (function(){
          var out=[],seen={};
          var nodes=document.querySelectorAll('a[href*="/video/"]');
          for(var i=0;i<nodes.length;i++){
            var a=nodes[i];
            var href=a.getAttribute('href')||'';
            var m=href.match(/\/video\/([0-9]+)/);
            if(!m) continue;
            var id=m[1];
            if(seen[id]) continue; seen[id]=1;
            var img=a.querySelector('img');
            var cover='';
            if(img){
              cover=img.currentSrc||img.getAttribute('src')||img.getAttribute('data-src')||'';
            }
            var text=(a.innerText||'').replace(/\s+/g,' ').trim();
            var like='';
            var lm=text.match(/([0-9.]+[wm万]?)\s*$/);
            if(lm) like=lm[1];
            out.push({id:id,url:href,cover:cover,text:text.slice(0,120),like:like});
          }
          return JSON.stringify(out.slice(0,40));
        })();
    """

    /** 把网页压暗，至少让评论区和视频页背景跟着底栏一起深色。 */
    const val DARK_CSS = """
        (function(){
          var id='twonest-feed-dark';
          var el=document.getElementById(id);
          if(!el){el=document.createElement('style');el.id=id;(document.head||document.documentElement).appendChild(el);}
          el.textContent='html,body{background:#0b0b0f !important;}'+
            '[data-e2e*="comment"],[class*="comment"],[class*="Comment"]{background:#111116 !important;color:#e9e9ee !important;}'+
            '[data-e2e*="comment"] div,[class*="comment"] div,[class*="comment"] span{color:#e9e9ee !important;}';
        })();
    """

    fun parse(raw: String?): List<FeedCard> {
        val text = unquote(raw)
        if (text.isBlank() || text == "null") return emptyList()
        val array = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isBlank()) continue
                add(
                    FeedCard(
                        id = id,
                        url = o.optString("url"),
                        cover = o.optString("cover"),
                        title = o.optString("text"),
                        like = o.optString("like"),
                    )
                )
            }
        }
    }

    private fun unquote(raw: String?): String {
        val t = raw?.trim().orEmpty()
        if (t.length < 2 || !t.startsWith("\"") || !t.endsWith("\"")) return t
        return runCatching { (JSONTokener(t).nextValue() as? String) ?: t }.getOrDefault(t)
    }
}
