package dev.twonest.app.web

import org.json.JSONObject

/** 网页里可以替用户点的动作。 */
enum class WebAction(val key: String, val label: String) {
    Like("like", "点赞"),
    Collect("collect", "收藏"),
    Comment("comment", "评论"),
    Share("share", "分享"),
}

data class WebActionResult(
    val ok: Boolean,
    val on: Boolean,
    val reason: String? = null,
)

/**
 * 站点自己的按钮在网页里，原生壳没法直接调接口（那要签名，也不该做）。
 * 这里用「找按钮 + 真的点它」的方式复用网页已登录的会话：
 *  - 先用站点稳定选择器（抖音 data-e2e、小红书 wrapper class）
 *  - 再退回 aria-label / 文案匹配
 *  - 点完读 aria-pressed 或 class 判断当前状态
 */
object WebActions {

    fun script(action: WebAction, appId: String): String {
        val js = """
            (function(){
              var mode='${action.key}';
              var app='$appId';
              var SPEC={
                dy:{
                  like:['[data-e2e="like-icon"]','[data-e2e="video-like"]','[aria-label*="点赞"]','[aria-label*="赞"]'],
                  collect:['[data-e2e="collect-icon"]','[data-e2e="video-collect"]','[aria-label*="收藏"]'],
                  comment:['[data-e2e="comment-icon"]','[aria-label*="评论"]'],
                  share:['[data-e2e="share-icon"]','[aria-label*="分享"]']
                },
                xhs:{
                  like:['.like-wrapper','[class*="like-wrapper"]','[aria-label*="赞"]'],
                  collect:['.collect-wrapper','[class*="collect-wrapper"]','[aria-label*="收藏"]'],
                  comment:['.chat-wrapper','[class*="chat-wrapper"]','[aria-label*="评论"]'],
                  share:['.share-wrapper','[class*="share-wrapper"]','[aria-label*="分享"]']
                }
              };
              function vis(el){
                try{
                  var r=el.getBoundingClientRect(), s=getComputedStyle(el);
                  return r.width>4 && r.height>4 && s.display!=='none' && s.visibility!=='hidden' && s.opacity!=='0';
                }catch(e){ return false; }
              }
              function pick(list){
                for(var i=0;i<list.length;i++){
                  var els=document.querySelectorAll(list[i]);
                  for(var j=0;j<els.length;j++){ if(vis(els[j])) return els[j]; }
                }
                var words={like:['点赞','赞'],collect:['收藏'],comment:['评论'],share:['分享']}[mode]||[];
                var pool=document.querySelectorAll('button,[role="button"],a,span,div');
                for(var k=0;k<pool.length;k++){
                  var e=pool[k];
                  if(!vis(e)) continue;
                  var t=(e.innerText||e.getAttribute('aria-label')||'').trim();
                  if(!t || t.length>6) continue;
                  for(var w=0;w<words.length;w++){ if(t.indexOf(words[w])>=0) return e; }
                }
                return null;
              }
              var el=pick((SPEC[app]||{})[mode]||[]);
              if(!el) return JSON.stringify({ok:false,reason:'not_found'});
              var node=el, on=false;
              for(var d=0;node && d<4;d++){
                var cl=node.classList;
                if(cl && (cl.contains('liked')||cl.contains('collected')||cl.contains('active')||cl.contains('selected'))){ on=true; break; }
                if(node.getAttribute && node.getAttribute('aria-pressed')==='true'){ on=true; break; }
                node=node.parentElement;
              }
              var target=(el.closest ? el.closest('button,[role="button"],a') : null) || el;
              try{ target.click(); }catch(e){ try{ el.click(); }catch(e2){} }
              return JSON.stringify({ok:true,on:!on});
            })();
        """.trimIndent()
        return js
    }

    fun parse(raw: String?): WebActionResult {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text == "null") {
            return WebActionResult(ok = false, on = false, reason = "empty")
        }
        return runCatching {
            val obj = JSONObject(unquote(text))
            WebActionResult(
                ok = obj.optBoolean("ok", false),
                on = obj.optBoolean("on", false),
                reason = obj.optString("reason").takeIf { it.isNotBlank() },
            )
        }.getOrDefault(WebActionResult(ok = false, on = false, reason = "parse"))
    }

    /** evaluateJavascript 回传的是 JSON 字符串字面量，去掉外层引号并还原转义。 */
    private fun unquote(text: String): String =
        if (text.length >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
            runCatching { JSONObject("{\"v\":$text}").optString("v") }.getOrDefault(text)
        } else {
            text
        }
}
