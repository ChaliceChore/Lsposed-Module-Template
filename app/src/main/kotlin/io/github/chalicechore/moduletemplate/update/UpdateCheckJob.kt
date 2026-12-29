package io.github.chalicechore.moduletemplate.update

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import io.github.chalicechore.moduletemplate.BuildConfig
import io.github.chalicechore.moduletemplate.MainActivity
import io.github.chalicechore.moduletemplate.ModuleApp
import io.github.chalicechore.moduletemplate.R
import io.github.chalicechore.moduletemplate.net.GitHub
import io.github.chalicechore.moduletemplate.net.isNewerVersion
import io.github.chalicechore.moduletemplate.prefs.UpdateFrequency
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Background update check ("Check for updates": daily, weekly or monthly). Asks GitHub for the
 * latest release while online and posts one notification per new version. Downloading and
 * installing only start from the dialog, after a tap.
 */
class UpdateCheckJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            runCatching { check() }.onFailure { Log.w(TAG, "update check failed", it) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        scope.coroutineContext.cancelChildren()
        return true
    }

    private suspend fun check() {
        val prefs = (applicationContext as ModuleApp).updatePrefs
        val release = GitHub.latestRelease()
        if (!isNewerVersion(release.version, BuildConfig.VERSION_NAME)) return
        if (prefs.current().lastNotified == release.version) return
        if (notify(this, release.version)) prefs.setLastNotified(release.version)
    }

    companion object {
        private const val TAG = "ModuleTemplate"
        private const val JOB_ID = 4_201
        const val CHANNEL = "updates"
        private const val NOTIFICATION = 2

        /** Schedules, reschedules or cancels the job to match [frequency]. Cheap to call often. */
        fun sync(
            context: Context,
            frequency: UpdateFrequency,
        ) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (BuildConfig.UPDATE_REPO.isEmpty() || frequency == UpdateFrequency.OFF) {
                scheduler.cancel(JOB_ID)
                return
            }
            val interval = TimeUnit.DAYS.toMillis(frequency.days)
            if (scheduler.getPendingJob(JOB_ID)?.intervalMillis == interval) return
            val job =
                JobInfo
                    .Builder(JOB_ID, ComponentName(context, UpdateCheckJob::class.java))
                    .setPeriodic(interval, interval / 4)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build()
            runCatching { scheduler.schedule(job) }.onFailure { Log.w(TAG, "couldn't schedule the update check", it) }
        }

        /** Posts "v1.3.0 is available"; false if notifications aren't allowed. */
        fun notify(
            context: Context,
            version: String,
        ): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.update_channel), NotificationManager.IMPORTANCE_DEFAULT),
            )
            val open =
                PendingIntent.getActivity(
                    context,
                    NOTIFICATION,
                    Intent(context, MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_OPEN_UPDATE, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            val notification =
                Notification
                    .Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(context.getString(R.string.update_notification_title, context.getString(R.string.app_name), "v$version"))
                    .setContentText(context.getString(R.string.update_notification_body))
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
            manager.notify(NOTIFICATION, notification)
            return true
        }
    }
}
