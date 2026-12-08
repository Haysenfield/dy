package dev.twonest.app

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * 只有三样东西需要记：主题模式、动效风格、每个站点是否用桌面 UA。
 * 用 SharedPreferences 就够了，不引 DataStore 省一个依赖。
 */
class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("twonest", Context.MODE_PRIVATE)

    /** 0 = 跟随系统，1 = 浅色，2 = 深色 */
    var themeMode: Int
        get() = sp.getInt(KEY_THEME, 0)
        set(value) = sp.edit { putInt(KEY_THEME, value) }

    var expressiveMotion: Boolean
        get() = sp.getBoolean(KEY_MOTION, true)
        set(value) = sp.edit { putBoolean(KEY_MOTION, value) }

    /**
     * 首次启动的使用模式：0 = 还没选，1 = 登录用户，2 = 游客。
     * 游客只能刷视频，其余入口一律引导登录。
     */
    var mode: Int
        get() = sp.getInt(KEY_MODE, MODE_UNSET)
        set(value) = sp.edit { putInt(KEY_MODE, value) }

    var adFilter: Boolean
        get() = sp.getBoolean(KEY_AD_FILTER, true)
        set(value) = sp.edit { putBoolean(KEY_AD_FILTER, value) }

    /** 搜索历史：最近 12 条，新的在最前 */
    fun searchHistory(): List<String> =
        sp.getString(KEY_SEARCH, "").orEmpty().split("\n").filter { it.isNotBlank() }

    fun addSearch(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        val next = (listOf(q) + searchHistory()).distinct().take(12)
        sp.edit { putString(KEY_SEARCH, next.joinToString("\n")) }
    }

    fun clearSearch() = sp.edit { remove(KEY_SEARCH) }

    fun desktopUa(siteId: String, fallback: Boolean): Boolean =
        sp.getBoolean(KEY_UA_PREFIX + siteId, fallback)

    fun setDesktopUa(siteId: String, desktop: Boolean) =
        sp.edit { putBoolean(KEY_UA_PREFIX + siteId, desktop) }

    companion object {
        const val MODE_UNSET = 0
        const val MODE_USER = 1
        const val MODE_GUEST = 2

        private const val KEY_MODE = "usage_mode"
        private const val KEY_SEARCH = "search_history"
        private const val KEY_THEME = "theme_mode"
        const val KEY_MOTION = "expressive_motion"
        const val KEY_AD_FILTER = "ad_filter"
        const val KEY_UA_PREFIX = "ua_"
    }
}
