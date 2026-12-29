package io.github.chalicechore.moduletemplate

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import io.github.chalicechore.moduletemplate.ui.MainViewModel
import io.github.chalicechore.moduletemplate.ui.SettingsApp
import io.github.chalicechore.moduletemplate.ui.UiState

/** AppCompatActivity for per-app languages on Android 12 (AppCompatDelegate.setApplicationLocales). */
class MainActivity : AppCompatActivity() {
    private val viewModel: MainViewModel by viewModels { MainViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { viewModel.uiState.value is UiState.Loading }
        setContent { SettingsApp(viewModel) }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** The "update available" notification opens About and its update dialog. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_UPDATE, false) != true) return
        intent.removeExtra(EXTRA_OPEN_UPDATE)
        (application as ModuleApp).updater.openRequested.value = true
    }

    companion object {
        const val EXTRA_OPEN_UPDATE = "open_update"
    }
}
