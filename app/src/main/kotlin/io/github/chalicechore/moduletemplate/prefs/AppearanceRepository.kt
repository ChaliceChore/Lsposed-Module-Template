package io.github.chalicechore.moduletemplate.prefs

import android.content.SharedPreferences
import io.github.chalicechore.moduletemplate.HomeLayout
import io.github.chalicechore.moduletemplate.ModuleConfig
import kotlinx.coroutines.flow.Flow

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

data class Appearance(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val pureBlack: Boolean = false,
    // Reduce animations in this app even when Android's "Remove animations" is off.
    val reduceMotion: Boolean = false,
    val homeLayout: HomeLayout = ModuleConfig.defaultHomeLayout,
)

class AppearanceRepository(
    private val preferences: SharedPreferences,
) {
    fun appearance(): Appearance =
        Appearance(
            themeMode =
                ThemeMode.entries.firstOrNull { it.name == preferences.getString(THEME_MODE, null) }
                    ?: ThemeMode.SYSTEM,
            dynamicColor = preferences.getBoolean(DYNAMIC_COLOR, true),
            pureBlack = preferences.getBoolean(PURE_BLACK, false),
            reduceMotion = preferences.getBoolean(REDUCE_MOTION, false),
            homeLayout =
                HomeLayout.entries
                    .firstOrNull { it.name == preferences.getString(HOME_LAYOUT, null) }
                    // The layout choice is hidden with two or fewer categories.
                    ?.takeIf { FeatureCategory.entries.size > 2 }
                    ?: ModuleConfig.defaultHomeLayout,
        )

    fun observe(): Flow<Appearance> = preferences.observe(::appearance)

    fun setThemeMode(mode: ThemeMode) {
        preferences.edit().putString(THEME_MODE, mode.name).apply()
    }

    fun setDynamicColor(enabled: Boolean) {
        preferences.edit().putBoolean(DYNAMIC_COLOR, enabled).apply()
    }

    fun setPureBlack(enabled: Boolean) {
        preferences.edit().putBoolean(PURE_BLACK, enabled).apply()
    }

    fun setReduceMotion(enabled: Boolean) {
        preferences.edit().putBoolean(REDUCE_MOTION, enabled).apply()
    }

    fun setHomeLayout(layout: HomeLayout) {
        preferences.edit().putString(HOME_LAYOUT, layout.name).apply()
    }

    /** Whether the first-launch tour was finished or skipped. Not part of backups. */
    fun tourSeen(): Boolean = preferences.getBoolean(TOUR_SEEN, false)

    fun setTourSeen() {
        preferences.edit().putBoolean(TOUR_SEEN, true).apply()
    }

    companion object {
        const val FILE = "appearance"
        private const val THEME_MODE = "theme_mode"
        private const val DYNAMIC_COLOR = "dynamic_color"
        private const val PURE_BLACK = "pure_black"
        private const val REDUCE_MOTION = "reduce_motion"
        private const val HOME_LAYOUT = "home_layout"
        private const val TOUR_SEEN = "tour_seen"
    }
}
