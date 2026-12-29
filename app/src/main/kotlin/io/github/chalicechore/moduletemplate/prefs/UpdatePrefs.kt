package io.github.chalicechore.moduletemplate.prefs

import android.content.SharedPreferences
import kotlinx.coroutines.flow.Flow

/** How often the background job checks GitHub for a new release. */
enum class UpdateFrequency(
    val days: Long,
) {
    OFF(0),
    DAILY(1),
    WEEKLY(7),
    MONTHLY(30),
}

/**
 * @property rootInstall install updates with root, without Android's confirmation.
 * @property frequency background update check.
 * @property lastNotified version the last notification was about, so each is shown once.
 */
data class UpdateSettings(
    val rootInstall: Boolean = false,
    val frequency: UpdateFrequency = UpdateFrequency.WEEKLY,
    val lastNotified: String? = null,
)

/** Update preferences. Not part of backups: they belong to this phone. */
class UpdatePrefs(
    private val preferences: SharedPreferences,
) {
    fun current(): UpdateSettings =
        UpdateSettings(
            rootInstall = preferences.getBoolean(ROOT_INSTALL, false),
            frequency =
                UpdateFrequency.entries.firstOrNull { it.name == preferences.getString(FREQUENCY, null) }
                    ?: UpdateFrequency.WEEKLY,
            lastNotified = preferences.getString(LAST_NOTIFIED, null),
        )

    fun setFrequency(frequency: UpdateFrequency) {
        preferences.edit().putString(FREQUENCY, frequency.name).apply()
    }

    fun setLastNotified(version: String) {
        preferences.edit().putString(LAST_NOTIFIED, version).apply()
    }

    fun observe(): Flow<UpdateSettings> = preferences.observe(::current)

    fun setRootInstall(on: Boolean) {
        preferences.edit().putBoolean(ROOT_INSTALL, on).apply()
    }

    companion object {
        const val FILE = "updates"
        private const val ROOT_INSTALL = "root_install"
        private const val FREQUENCY = "frequency"
        private const val LAST_NOTIFIED = "last_notified"
    }
}
