package io.github.chalicechore.moduletemplate

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import io.github.chalicechore.moduletemplate.prefs.FeatureCategory
import io.github.chalicechore.moduletemplate.ui.tour.TourScroll
import io.github.chalicechore.moduletemplate.ui.tour.TourStep
import io.github.chalicechore.moduletemplate.ui.tour.TourTarget

/** The Home screen's Features section: one row per category, or a two-column card grid. */
enum class HomeLayout {
    LIST,
    GRID,
}

/**
 * The "Try it" button on Home: opens the target screen the module changes.
 *
 * @property labelRes button text. The default is "Try it".
 * @property intent builds the intent to start. Return null if there's nothing to open.
 */
class TryItAction(
    @param:StringRes val labelRes: Int = R.string.try_it,
    val intent: (Context) -> Intent?,
)

/** How a module's changes reach the hooked code (ModuleConfig.RESTART). */
enum class RestartMode {
    /** Force-stop the target with root; it loads the new settings when opened again. */
    ROOT,

    /** Reboot the phone with root, for hooks in system_server or other boot-time processes. */
    REBOOT,

    /** No restart step: every setting applies live, so the apply sheet never offers a restart. */
    NONE,
}

/**
 * TEMPLATE: per-module switches for the template's optional parts. The template turns everything
 * on so every part can be tested; most modules turn some of them off.
 *
 * Text-only settings that belong in gradle.properties instead: `module.translate` (the Weblate
 * URL for "Help translate"; empty hides the row).
 */
object ModuleConfig {
    /**
     * The Features section on Home. Not a switch: it is on when the module defines categories.
     * A module where everything is always on deletes every FeatureCategory (and FeatureSwitch),
     * which also hides what only settings need: Search, Reset and the Features tour step.
     * ALWAYS_ON must then be on, or Home would be empty.
     */
    val FEATURES: Boolean get() = FeatureCategory.entries.isNotEmpty()

    /** Search field on Home. Worth it only for modules with many settings. */
    const val SEARCH = true

    /**
     * The "Always on" section on Home: read-only rows for what the module always does. Turn it
     * off for modules where everything is a setting.
     */
    const val ALWAYS_ON = true

    /**
     * Debug builds only: long-press the status side of the Home status card to step through
     * every state, for checking their look. Turn it off in a real module.
     */
    const val STATUS_PREVIEW = true

    /**
     * Feature health: the Help row, its screen, the alert notification and the tappable
     * "features failed" status. The hook still reports, for the status card.
     */
    const val HEALTH = true

    /** "Debug logging" in Help, and the hook's verbose log lines. */
    const val DEBUG_LOG = true

    /** How changes reach the hooked code. See [RestartMode]. */
    val RESTART = RestartMode.ROOT

    /** "Show in launcher" in Appearance. Off for modules opened only from LSPosed. */
    const val LAUNCHER_ICON = true

    /** The Changelog row in About. Off for repos without a CHANGELOG.md. */
    const val CHANGELOG = true

    /** "Back up and restore" in About. */
    const val BACKUP_RESTORE = true

    /** "Reset to defaults" in each category's menu, and "Reset all settings" in About. */
    const val RESET = true

    /**
     * The "Components" demo category that shows every optional component. Delete it (and
     * FeatureCategory.COMPONENTS) in a real module.
     */
    const val DEMO_COMPONENTS = true

    /**
     * The first-launch tour of Home, shown once and again from Help. Empty turns it off.
     * Steps for optional parts are left out when those parts are off.
     */
    val tour: List<TourStep> by lazy {
        buildList {
            add(TourStep(null, R.string.tour_welcome_title, R.string.tour_welcome_body))
            add(
                TourStep(
                    TourTarget.STATUS,
                    R.string.tour_status_title,
                    R.string.tour_status_body,
                    bodyInactiveRes = R.string.tour_status_body_inactive,
                    scroll = TourScroll.TOP,
                ),
            )
            if (FEATURES) add(TourStep(TourTarget.FEATURES, R.string.tour_features_title, R.string.tour_features_body, scroll = TourScroll.TOP))
            if (SEARCH && FEATURES) add(TourStep(TourTarget.SEARCH, R.string.tour_search_title, R.string.tour_search_body))
            if (tryIt != null) add(TourStep(TourTarget.TRY_IT, R.string.tour_try_title, R.string.tour_try_body))
            add(TourStep(TourTarget.APP, R.string.tour_app_title, R.string.tour_app_body, scroll = TourScroll.BOTTOM))
            add(TourStep(TourTarget.SHEET, R.string.tour_sheet_title, restartRes(R.string.tour_sheet_body)))
            add(TourStep(null, R.string.tour_done_title, R.string.tour_done_body))
        }
    }

    /** Home layout used until the user picks one in Appearance. */
    val defaultHomeLayout = HomeLayout.LIST

    /**
     * "Try it" button, or null for modules with no direct way to try them.
     * For a specific screen, build that intent here (DualDial: Intent.ACTION_DIAL to the Dialer).
     */
    val tryIt: TryItAction? =
        TryItAction { context ->
            context.packageManager.getLaunchIntentForPackage(BuildConfig.TARGET_PACKAGE)
        }
}

/** With [RestartMode.REBOOT], the "reboot the phone" version of a "restart the target" string. */
@StringRes
fun restartRes(
    @StringRes id: Int,
): Int {
    if (ModuleConfig.RESTART != RestartMode.REBOOT) return id
    return when (id) {
        R.string.status_step_restarting -> R.string.status_step_rebooting
        R.string.status_pending_body -> R.string.status_pending_body_reboot
        R.string.status_not_loaded_body -> R.string.status_not_loaded_body_reboot
        R.string.status_outdated_body -> R.string.status_outdated_body_reboot
        R.string.apply_and_restart -> R.string.apply_and_reboot
        R.string.restart_to_load_title -> R.string.reboot_to_load_title
        R.string.restart_to_load_update_title -> R.string.reboot_to_load_update_title
        R.string.restart_target -> R.string.reboot_phone
        R.string.apply_restart_failed_title -> R.string.apply_reboot_failed_title
        R.string.apply_restart_failed_body -> R.string.apply_reboot_failed_body
        R.string.tour_sheet_body -> R.string.tour_sheet_body_reboot
        else -> id
    }
}
