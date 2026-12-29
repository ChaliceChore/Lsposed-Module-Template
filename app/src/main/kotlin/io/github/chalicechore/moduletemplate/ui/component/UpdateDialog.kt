package io.github.chalicechore.moduletemplate.ui.component

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.chalicechore.moduletemplate.ModuleApp
import io.github.chalicechore.moduletemplate.R
import io.github.chalicechore.moduletemplate.net.LatestRelease
import io.github.chalicechore.moduletemplate.prefs.UpdateSettings
import io.github.chalicechore.moduletemplate.update.UpdateFailure
import io.github.chalicechore.moduletemplate.update.UpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * "Update to v1.3.0": release notes and size, then download, check and install inside the app.
 * Closing the dialog during a download keeps it going; Cancel stops it.
 */
@Composable
fun UpdateDialog(
    release: LatestRelease,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as ModuleApp
    val updater = app.updater
    val state by updater.state.collectAsStateWithLifecycle()
    val settings by app.updatePrefs.observe().collectAsStateWithLifecycle(UpdateSettings())
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { updater.reset() }
    val busy = state is UpdateState.Downloading || state is UpdateState.Verifying || state is UpdateState.Installing
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.update_dialog_title, "v${release.version}")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (val s = state) {
                    is UpdateState.Downloading -> {
                        Text(stringResource(R.string.update_downloading, (s.progress * 100).toInt()))
                        LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                    }

                    UpdateState.Verifying -> {
                        Text(stringResource(R.string.update_verifying))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    UpdateState.Installing -> {
                        Text(stringResource(R.string.update_installing))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    UpdateState.NeedsPermission -> {
                        Text(stringResource(R.string.update_permission_body, stringResource(R.string.app_name)))
                    }

                    is UpdateState.Failed -> {
                        Text(
                            failureText(s.reason, s.detail),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    UpdateState.Idle -> {
                        release.apk?.let {
                            Text(
                                stringResource(R.string.update_size, Formatter.formatShortFileSize(context, it.size)),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            release.notes.trim().ifEmpty { stringResource(R.string.update_notes_empty) },
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.update_root_title), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    stringResource(R.string.update_root_summary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = settings.rootInstall,
                                onCheckedChange = { on -> scope.launch(Dispatchers.IO) { app.updatePrefs.setRootInstall(on) } },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (val s = state) {
                UpdateState.Idle -> {
                    if (release.apk != null) {
                        TextButton(onClick = { updater.start(release, settings.rootInstall) }) {
                            Text(stringResource(R.string.update_action))
                        }
                    } else {
                        TextButton(onClick = { onOpenUrl(release.url) }) { Text(stringResource(R.string.update_release_page)) }
                    }
                }

                UpdateState.NeedsPermission -> {
                    TextButton(onClick = {
                        updater.reset()
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.fromParts("package", context.packageName, null),
                                ),
                            )
                        }
                    }) { Text(stringResource(R.string.update_permission_open)) }
                }

                is UpdateState.Failed -> {
                    if (s.reason == UpdateFailure.KEY || s.reason == UpdateFailure.NO_APK) {
                        TextButton(onClick = { onOpenUrl(release.url) }) { Text(stringResource(R.string.update_release_page)) }
                    } else {
                        TextButton(onClick = {
                            updater.reset()
                            updater.start(release, settings.rootInstall)
                        }) { Text(stringResource(R.string.update_try_again)) }
                    }
                }

                is UpdateState.Downloading -> {
                    TextButton(onClick = updater::cancel) { Text(stringResource(R.string.dialog_cancel)) }
                }

                else -> {}
            }
        },
        dismissButton = {
            if (!busy) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.update_later)) }
            }
        },
    )
}

@Composable
private fun failureText(
    reason: UpdateFailure,
    detail: String?,
): String =
    when (reason) {
        UpdateFailure.NO_APK -> stringResource(R.string.update_failed_no_apk)
        UpdateFailure.DOWNLOAD -> stringResource(R.string.update_failed_download)
        UpdateFailure.CHECKSUM -> stringResource(R.string.update_failed_checksum)
        UpdateFailure.PACKAGE -> stringResource(R.string.update_failed_package)
        UpdateFailure.OLDER -> stringResource(R.string.update_failed_older)
        UpdateFailure.KEY -> stringResource(R.string.update_failed_key)
        UpdateFailure.INSTALL -> stringResource(R.string.update_failed_install, detail.orEmpty())
    }
