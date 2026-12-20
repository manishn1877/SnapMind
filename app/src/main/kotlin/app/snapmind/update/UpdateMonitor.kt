package app.snapmind.update

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.snapmind.R
import app.snapmind.app
import app.snapmind.core.UpdateCheck
import app.snapmind.data.Prefs
import app.snapmind.processing.Notifications
import app.snapmind.ui.MainActivity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/** Coordinates manual and background checks and keeps the in-app notice across restarts. */
object UpdateMonitor {
    private val lock = Mutex()

    fun availableVersion(context: Context, prefs: Prefs): String? =
        prefs.availableVersion.takeIf {
            UpdateCheck.isNewer(Updater.installedVersion(context), it, prefs.includePrerelease)
        }

    suspend fun check(context: Context, includePrerelease: Boolean): UpdateResult = lock.withLock {
        checkLocked(context, includePrerelease, notify = false)
    }

    suspend fun checkAutomatically(context: Context, onlyIfDue: Boolean): UpdateResult? = lock.withLock {
        val prefs = context.app.settings.current
        if (!prefs.autoUpdateCheck) return@withLock null
        val elapsed = System.currentTimeMillis() - prefs.lastUpdateCheck
        if (onlyIfDue && elapsed in 0 until TimeUnit.HOURS.toMillis(24)) return@withLock null
        checkLocked(context, prefs.includePrerelease, notify = true)
    }

    private suspend fun checkLocked(context: Context, prerelease: Boolean, notify: Boolean): UpdateResult {
        val result = Updater.check(context, prerelease)
        val settings = context.app.settings
        settings.update {
            it.copy(
                lastUpdateCheck = System.currentTimeMillis(),
                availableVersion = when (result) {
                    is UpdateResult.Available -> result.info.version
                    is UpdateResult.UpToDate -> ""
                    is UpdateResult.Failed -> it.availableVersion
                },
            )
        }
        if (notify && result is UpdateResult.Available &&
            settings.current.autoUpdateCheck && settings.current.notifiedVersion != result.info.version &&
            postNotification(context, result.info.version)
        ) settings.update { it.copy(notifiedVersion = result.info.version) }
        return result
    }

    fun notificationsAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.getNotificationChannel(Notifications.UPDATES)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun postNotification(context: Context, version: String): Boolean {
        if (!notificationsAllowed(context)) return false
        val open = PendingIntent.getActivity(
            context, 7, Intent(context, MainActivity::class.java).putExtra("route", "updates")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, Notifications.UPDATES)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle("SnapMind $version is available")
            .setContentText("Tap to read what changed and review the update.")
            .setContentIntent(open).setAutoCancel(true).build()
        return try {
            context.getSystemService(NotificationManager::class.java).notify(7001, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
