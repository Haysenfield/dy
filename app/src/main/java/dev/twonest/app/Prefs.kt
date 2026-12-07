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

    var adFilter: Boolean
        get() = sp.getBoolean(KEY_AD_FILTER, true)
        set(value) = sp.edit { putBoolean(KEY_AD_FILTER, value) }

    fun desktopUa(siteId: String, fallback: Boolean): Boolean =
        sp.getBoolean(KEY_UA_PREFIX + siteId, fallback)

    fun setDesktopUa(siteId: String, desktop: Boolean) =
        sp.edit { putBoolean(KEY_UA_PREFIX + siteId, desktop) }

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_MOTION = "expressive_motion"
        const val KEY_AD_FILTER = "ad_filter"
        const val KEY_UA_PREFIX = "ua_"
    }
}
