package io.github.chalicechore.moduletemplate.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.util.Log
import io.github.chalicechore.moduletemplate.net.GitHub
import io.github.chalicechore.moduletemplate.net.LatestRelease
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Why an update didn't install. */
enum class UpdateFailure {
    /** The release has no .apk file. */
    NO_APK,
    DOWNLOAD,

    /** The file doesn't match the checksum GitHub lists. */
    CHECKSUM,

    /** Another app's APK, or not a readable APK. */
    PACKAGE,

    /** Not newer than the installed version. */
    OLDER,

    /** Signed with another key, so Android won't install it over this app. */
    KEY,
    INSTALL,
}

sealed interface UpdateState {
    data object Idle : UpdateState

    data class Downloading(
        val progress: Float,
    ) : UpdateState

    data object Verifying : UpdateState

    /** Handed to Android (or root); Android shows its own prompt when it needs one. */
    data object Installing : UpdateState

    /** "Install unknown apps" isn't allowed for this app yet. */
    data object NeedsPermission : UpdateState

    data class Failed(
        val reason: UpdateFailure,
        val detail: String? = null,
    ) : UpdateState
}

/**
 * Downloads a release's APK, checks it, and installs it over this app. One per app process
 * (ModuleApp.updater), so a download keeps going when the dialog closes.
 *
 * Checks before installing: the checksum (when GitHub lists one), same package, higher version
 * code, and a signing key Android will accept as an update. Android checks the key again itself;
 * checking first gives a clear message instead of a generic "App not installed".
 */
class Updater(
    private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = mutableState.asStateFlow()
    private var job: Job? = null

    /** Set when the "update available" notification is tapped; About picks it up. */
    val openRequested = MutableStateFlow(false)

    private val apkFile get() = File(context.cacheDir, "update/update.apk")

    fun start(
        release: LatestRelease,
        useRoot: Boolean,
    ) {
        if (job?.isActive == true) return
        val apk = release.apk
        if (apk == null) {
            mutableState.value = UpdateState.Failed(UpdateFailure.NO_APK)
            return
        }
        if (!useRoot && !context.packageManager.canRequestPackageInstalls()) {
            mutableState.value = UpdateState.NeedsPermission
            return
        }
        job =
            scope.launch {
                val file = apkFile
                try {
                    mutableState.value = UpdateState.Downloading(0f)
                    val sha256 = GitHub.download(apk.url, file, apk.size) { mutableState.value = UpdateState.Downloading(it) }
                    mutableState.value = UpdateState.Verifying
                    val problem =
                        if (apk.sha256 != null && apk.sha256 != sha256) UpdateFailure.CHECKSUM else withContext(Dispatchers.IO) { check(file) }
                    if (problem != null) {
                        file.delete()
                        mutableState.value = UpdateState.Failed(problem)
                        return@launch
                    }
                    mutableState.value = UpdateState.Installing
                    if (useRoot) {
                        val error = withContext(Dispatchers.IO) { rootInstall(file) }
                        // On success the system replaces this app and ends its process.
                        if (error != null) mutableState.value = UpdateState.Failed(UpdateFailure.INSTALL, error)
                    } else {
                        withContext(Dispatchers.IO) { sessionInstall(file) }
                    }
                } catch (cancelled: CancellationException) {
                    file.delete()
                    mutableState.value = UpdateState.Idle
                    throw cancelled
                } catch (t: Throwable) {
                    Log.w(TAG, "update failed", t)
                    file.delete()
                    mutableState.value = UpdateState.Failed(UpdateFailure.DOWNLOAD, t.message)
                }
            }
    }

    fun cancel() {
        job?.cancel()
        mutableState.value = UpdateState.Idle
    }

    /** Clears a finished or failed state, so the dialog starts fresh next time. */
    fun reset() {
        if (job?.isActive != true && mutableState.value !is UpdateState.Installing) mutableState.value = UpdateState.Idle
    }

    /** Result from Android's installer (InstallReceiver). */
    internal fun onInstallResult(
        status: Int,
        message: String?,
    ) {
        mutableState.value =
            when (status) {
                PackageInstaller.STATUS_SUCCESS -> UpdateState.Idle
                PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateState.Idle
                else -> UpdateState.Failed(UpdateFailure.INSTALL, message)
            }
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) apkFile.delete()
    }

    private fun check(file: File): UpdateFailure? {
        val pm = context.packageManager
        val update = archiveInfo(pm, file.path) ?: return UpdateFailure.PACKAGE
        if (update.packageName != context.packageName) return UpdateFailure.PACKAGE
        val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        if (update.longVersionCode <= installed.longVersionCode) return UpdateFailure.OLDER
        val installedSigners = installed.signingInfo?.apkContentsSigners.orEmpty().toSet()
        val updateSigners =
            update.signingInfo
                ?.let { it.apkContentsSigners.orEmpty().toSet() + it.signingCertificateHistory.orEmpty().toSet() }
                .orEmpty()
        // Key rotation keeps the old key in the new APK's history, so a subset is enough.
        if (installedSigners.isEmpty() || !updateSigners.containsAll(installedSigners)) return UpdateFailure.KEY
        return null
    }

    @Suppress("DEPRECATION")
    private fun archiveInfo(
        pm: PackageManager,
        path: String,
    ): PackageInfo? {
        val info =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
            } else {
                pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
            }
        info?.applicationInfo?.let {
            it.sourceDir = path
            it.publicSourceDir = path
        }
        return info
    }

    private fun sessionInstall(file: File) {
        val installer = context.packageManager.packageInstaller
        val params =
            PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(file.length())
                // Skips Android's prompt only where it allows that (this app installed itself
                // before); otherwise Android asks as usual.
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("update.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val callback =
                PendingIntent.getBroadcast(
                    context,
                    id,
                    Intent(context, InstallReceiver::class.java).setPackage(context.packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
            session.commit(callback.intentSender)
        }
    }

    /** Installs with root, without Android's prompt. Returns null on success, else the error. */
    private fun rootInstall(file: File): String? =
        try {
            // Without a user, a root install puts the app in every profile, clone profiles included.
            val user = Process.myUid() / PER_USER_RANGE
            val process =
                ProcessBuilder("su", "-c", "pm install --user $user -r \"${file.path}\"").redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText().trim()
            if (process.waitFor(ROOT_TIMEOUT_SECONDS, TimeUnit.SECONDS) && process.exitValue() == 0) null else output.ifEmpty { "pm install failed" }
        } catch (exception: IOException) {
            exception.message ?: "no root"
        }

    private companion object {
        const val TAG = "ModuleTemplate"
        const val ROOT_TIMEOUT_SECONDS = 120L

        // Android gives each user a block of 100000 uids; uid / 100000 is the user id.
        const val PER_USER_RANGE = 100_000
    }
}
