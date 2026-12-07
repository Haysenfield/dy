package dev.twonest.app.web

/**
 * 往页面里注入四样东西，顺序固定：
 * 1. 强制 `<meta name="viewport" content="width=device-width, initial-scale=1">`
 *    —— 桌面站没这个 meta，WebView 会退成 980px 布局宽度，整页缩成蚂蚁字。
 * 2. 页面自己的 CSS（隐藏「打开 App」横幅、广告容器、压掉站点头栏）
 * 3. 页面自己的 JS（滑动切视频、「我」入口点击）
 * 4. 广告清扫器（关掉设置里的开关就不注入）
 *
 * 在 onPageStarted 和 onPageFinished 各跑一次：前者让首屏就正确，后者兜住 SPA 换页重建 <head>。
 */
object Injector {

    fun script(css: String, js: String, adFilter: Boolean): String = buildString {
        append("(function(){try{")
        append(
            "var m=document.querySelector('meta[name=\"viewport\"]');" +
                "if(!m){m=document.createElement('meta');m.setAttribute('name','viewport');" +
                "(document.head||document.documentElement).appendChild(m);}" +
                "m.setAttribute('content','width=device-width, initial-scale=1, maximum-scale=1, viewport-fit=cover');",
        )
        append(
            "var s=document.getElementById('twonest-style');" +
                "if(!s){s=document.createElement('style');s.id='twonest-style';" +
                "(document.head||document.documentElement).appendChild(s);}",
        )
        append("s.textContent=").append(literal(css)).append(';')
        append("}catch(e){}})();")

        // 后面是独立的 IIFE，前一段抛错也不会连累它们
        if (js.isNotBlank()) append(js)
        if (adFilter) append(AD_SWEEPER)
    }

    /**
     * 广告清扫：先按类名/属性隐藏，再扫文本节点上的「广告 / 赞助 / 推广」，往上找 3 层容器藏掉。
     * 用 MutationObserver + 600ms 防抖跟着 SPA 走，滚动时也补一次。
     */
    private const val AD_SWEEPER = """
        (function(){
          if (window.__twonestAd) return;
          window.__twonestAd = true;
          var MARKERS = ['广告','赞助','推广','Promoted','Sponsored'];
          var timer = null;
          function hide(el){ if(el && el.style) el.style.setProperty('display','none','important'); }
          function sweep(){
            try{
              document.querySelectorAll('[data-ad],[data-ad-slot],[class*="advert"],[class*="sponsor"],[class*="AdCard"]').forEach(hide);
              var nodes = document.querySelectorAll('span,div,p');
              var budget = 500;
              for (var i = 0; i < nodes.length && budget > 0; i++, budget--) {
                var el = nodes[i];
                if (el.children.length) continue;
                var t = (el.textContent || '').trim();
                if (MARKERS.indexOf(t) === -1) continue;
                var box = el;
                for (var d = 0; d < 3 && box.parentElement; d++) box = box.parentElement;
                hide(box);
              }
            }catch(e){}
          }
          function later(ms){
            if (timer) return;
            timer = setTimeout(function(){ timer = null; sweep(); }, ms);
          }
          new MutationObserver(function(){ later(600); })
            .observe(document.documentElement, {childList:true, subtree:true});
          window.addEventListener('scroll', function(){ later(400); }, {passive:true});
          setTimeout(sweep, 700);
          setTimeout(sweep, 2200);
        })();
    """

    /** 把任意字符串变成合法的 JS 双引号字面量，省得手写转义 */
    private fun literal(value: String): String = buildString {
        append('"')
        for (c in value) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(c)
            }
        }
        append('"')
    }
}
