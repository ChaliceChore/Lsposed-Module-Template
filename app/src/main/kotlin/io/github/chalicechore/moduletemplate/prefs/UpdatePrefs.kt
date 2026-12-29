package io.github.chalicechore.moduletemplate.prefs

import android.content.SharedPreferences
import kotlinx.coroutines.flow.Flow

/** @property rootInstall install updates with root, without Android's confirmation. */
data class UpdateSettings(
    val rootInstall: Boolean = false,
)

/** Update preferences. Not part of backups: they belong to this phone. */
class UpdatePrefs(
    private val preferences: SharedPreferences,
) {
    fun current(): UpdateSettings = UpdateSettings(rootInstall = preferences.getBoolean(ROOT_INSTALL, false))

    fun observe(): Flow<UpdateSettings> = preferences.observe(::current)

    fun setRootInstall(on: Boolean) {
        preferences.edit().putBoolean(ROOT_INSTALL, on).apply()
    }

    companion object {
        const val FILE = "updates"
        private const val ROOT_INSTALL = "root_install"
    }
}
