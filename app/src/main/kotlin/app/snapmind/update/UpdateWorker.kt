package app.snapmind.update

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.snapmind.R
import app.snapmind.app
import app.snapmind.processing.Notifications
import app.snapmind.ui.MainActivity
import java.util.concurrent.TimeUnit

/** Optional daily check. It only notifies; downloading and installing always need the user. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.app.settings.current
        if (!prefs.autoUpdateCheck) return Result.success()
        val result = Updater.check(applicationContext, prefs.includePrerelease)
        applicationContext.app.settings.update { it.copy(lastUpdateCheck = System.currentTimeMillis()) }
        if (result is UpdateResult.Available && result.info.version != prefs.notifiedVersion) {
            notify(result.info)
            applicationContext.app.settings.update { it.copy(notifiedVersion = result.info.version) }
        }
        return if (result is UpdateResult.Failed) Result.retry() else Result.success()
    }

    private fun notify(info: UpdateInfo) {
        val c = applicationContext
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(c, 7, Intent(c, MainActivity::class.java).putExtra("route", "updates").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, Notifications.UPDATES)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle("SnapMind ${info.version} is available")
            .setContentText("Tap to read what changed. Nothing is downloaded until you choose.").setContentIntent(open).setAutoCancel(true).build()
        c.getSystemService(android.app.NotificationManager::class.java).notify(7001, n)
    }

    companion object {
        private const val NAME = "update-check"
        fun apply(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) { wm.cancelUniqueWork(NAME); return }
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<UpdateWorker>(24, TimeUnit.HOURS).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
        }
    }
}
