package dev.twonest.app.web

import java.net.URLEncoder

/** 底部导航的一个页面 */
data class TabSpec(
    val id: String,
    val label: String,
    val url: String,
    val icon: TabIcon,
    val css: String = "",
    /** 页面加载完后追加执行的 JS（独立 IIFE，出错不影响别的） */
    val js: String = "",
    /** 这个页面顶部要不要原生搜索框 */
    val searchable: Boolean = false,
    val searchUrl: ((String) -> String)? = null,
    /** 这个页面要不要浮动操作条（点赞 / 收藏 / 评论 / 分享） */
    val showActions: Boolean = false,
)

enum class TabIcon { Home, Play, Search, Message, Profile }

data class AppProfile(
    val id: String,
    val name: String,
    val tabs: List<TabSpec>,
    /** 账号页地址：登录入口，登录后能同步收藏/书架 */
    val accountUrl: String = "",
)

object UserAgents {
    /**
     * 干净的桌面 Chrome UA。
     * 不要出现 "; wv)" 和 "Version/4.0 Chrome/xx Mobile Safari" 这两种 WebView 指纹，
     * 否则小红书一直弹「打开 App」、抖音把你导到下载落地页。
     */
    const val DESKTOP =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"

    const val MOBILE =
        "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/141.0.0.0 Mobile Safari/537.36"
}

private fun encode(text: String): String = URLEncoder.encode(text, "UTF-8")

object Apps {

    /** 广告容器。选择器失效只是「没隐藏」，不会误伤正文 */
    private const val AD_CSS = """
        [data-ad], [data-ad-slot], [class*="advert"], [class*="sponsor"],
        [class*="AdCard"], [aria-label="广告"], [aria-label="赞助"] {
            display: none !important;
        }
    """

    /** 抖音首页是信息流网格，把站点自己的头/侧栏压掉，视频区才占满屏 */
    private const val FULL_BLEED_CSS = """
        html, body { overflow-x: hidden !important; background: #000 !important; }
        header, div[class*="douyin-header"], div[class*="side-bar"],
        div[class*="sidebar"], nav[class*="nav"] { display: none !important; }
    """

    /**
     * 抖音视频页本身支持滚轮上下切视频，但手机上只有触摸事件。
     * 把竖直滑动翻译成 wheel 事件，才有「上下滑换视频」的手感。
     */
    private const val SWIPE_JS = """
        (function(){
          if (window.__twonestSwipe) return;
          window.__twonestSwipe = true;
          var sy = 0, sx = 0, t0 = 0;
          document.addEventListener('touchstart', function(e){
            if (e.touches.length !== 1) return;
            sy = e.touches[0].clientY; sx = e.touches[0].clientX; t0 = Date.now();
          }, {passive:true, capture:true});
          document.addEventListener('touchend', function(e){
            if (!e.changedTouches.length) return;
            var dy = sy - e.changedTouches[0].clientY;
            var dx = sx - e.changedTouches[0].clientX;
            if (Math.abs(dy) < 60 || Math.abs(dy) < Math.abs(dx)) return;
            if (Date.now() - t0 > 900) return;
            var target = document.elementFromPoint(window.innerWidth / 2, window.innerHeight / 2) || document.body;
            target.dispatchEvent(new WheelEvent('wheel', {
              deltaY: dy > 0 ? 240 : -240, bubbles: true, cancelable: true
            }));
          }, {passive:true, capture:true});
        })();
    """

    /**
     * 「我」这个页面网页版没有稳定的独立 URL（小红书要 user id，抖音要 sec_uid），
     * 所以登录后靠点站点自己的入口进去：先找侧栏/导航里那个「我」「我的」。
     */
    private const val CLICK_ME_JS = """
        (function(){
          setTimeout(function(){
            try{
              var wanted = ['我','我的','个人主页'];
              var scopes = ['[class*="side"]','nav','[class*="menu"]','[class*="nav"]'];
              var all = [];
              scopes.forEach(function(sel){
                document.querySelectorAll(sel).forEach(function(n){ all.push(n); });
              });
              if (!all.length) all = [document.body];
              for (var i = 0; i < all.length; i++) {
                var els = all[i].querySelectorAll('a,div,span,li');
                for (var j = 0; j < els.length; j++) {
                  var e = els[j];
                  if (e.offsetParent === null) continue;
                  if (e.children.length > 2) continue;
                  var t = (e.textContent || '').trim();
                  if (wanted.indexOf(t) === -1) continue;
                  var r = e.getBoundingClientRect();
                  if (r.width > 180 || r.height > 90) continue;
                  (e.closest('a') || e).click();
                  return;
                }
              }
            }catch(e){}
          }, 2200);
        })();
    """

    val Douyin = AppProfile(
        id = "dy",
        name = "TikTok",
        accountUrl = "https://www.douyin.com/user/self",
        tabs = listOf(
            TabSpec(
                id = "dy_feed",
                label = "刷视频",
                url = "https://www.douyin.com/?recommend=1",
                icon = TabIcon.Play,
                css = AD_CSS + FULL_BLEED_CSS,
                js = SWIPE_JS,
                showActions = true,
            ),
            TabSpec(
                id = "dy_search",
                label = "搜索",
                url = "https://www.douyin.com/",
                icon = TabIcon.Search,
                css = AD_CSS,
                searchable = true,
                searchUrl = { q -> "https://www.douyin.com/search/" + encode(q) },
                showActions = true,
            ),
            TabSpec(
                id = "dy_msg",
                label = "消息",
                url = "https://www.douyin.com/chat",
                icon = TabIcon.Message,
                css = AD_CSS,
            ),
            TabSpec(
                id = "dy_me",
                label = "我",
                url = "https://www.douyin.com/user/self",
                icon = TabIcon.Profile,
                css = AD_CSS,
                js = CLICK_ME_JS,
            ),
        ),
    )

    val current: AppProfile
        get() = Douyin
}
