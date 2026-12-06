package app.snapmind.processing

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.snapmind.R
import app.snapmind.app
import app.snapmind.data.Reminder
import app.snapmind.data.Screenshot
import app.snapmind.overlay.BubbleService
import app.snapmind.ui.MainActivity
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

object Notifications {
    const val DETECTED = "detected"
    const val REMINDERS = "reminders"
    const val BUBBLE = "bubble"
    const val UPDATES = "updates"

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(DETECTED, "New screenshots", NotificationManager.IMPORTANCE_DEFAULT))
        manager.createNotificationChannel(NotificationChannel(REMINDERS, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        manager.createNotificationChannel(NotificationChannel(BUBBLE, "Floating bubble", NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel(UPDATES, "App updates", NotificationManager.IMPORTANCE_LOW))
    }

    private fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun open(context: Context, shotId: Long, action: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(action)
            .putExtra(MainActivity.EXTRA_SHOT, shotId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, (shotId.toString() + action).hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Android shows at most three actions. Tapping the notification opens the viewer with the rest. */
    fun detected(context: Context, shot: Screenshot) {
        if (!allowed(context)) return
        val builder = NotificationCompat.Builder(context, DETECTED)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("New screenshot")
            .setContentText("Tap to open")
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(open(context, shot.id, MainActivity.ACTION_OPEN))
            .addAction(0, "Crop / edit", open(context, shot.id, MainActivity.ACTION_EDIT))
            .addAction(0, "Make note", open(context, shot.id, MainActivity.ACTION_NOTE))
        if (context.app.settings.current.bubbleAction && Settings.canDrawOverlays(context)) {
            val bubble = Intent(context, BubbleService::class.java).putExtra(MainActivity.EXTRA_SHOT, shot.id)
            builder.addAction(0, "Bubble", PendingIntent.getForegroundService(context, shot.id.toInt(), bubble, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            builder.addAction(0, "Share", open(context, shot.id, MainActivity.ACTION_SHARE))
        }
        context.getSystemService(NotificationManager::class.java).notify("shot", shot.id.toInt(), builder.build())
    }

    /** The title is shown only inside the unlocked notification; the lock screen gets a generic line. */
    fun reminder(context: Context, r: Reminder) {
        if (!allowed(context)) return
        fun action(name: String) = PendingIntent.getBroadcast(
            context, (r.id.toString() + name).hashCode(),
            Intent(context, ReminderActionReceiver::class.java).setAction(name).putExtra("id", r.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val public: Notification = NotificationCompat.Builder(context, REMINDERS).setSmallIcon(R.drawable.ic_stat).setContentTitle("SnapMind reminder").build()
        val builder = NotificationCompat.Builder(context, REMINDERS)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Reminder")
            .setContentText(r.title)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setAutoCancel(true)
            .setContentIntent(open(context, r.screenshotId ?: -1, if (r.screenshotId != null) MainActivity.ACTION_OPEN else MainActivity.ACTION_REMINDERS))
            .addAction(0, "Done", action(ReminderActionReceiver.DONE))
            .addAction(0, "In 1 hour", action(ReminderActionReceiver.SNOOZE))
        context.getSystemService(NotificationManager::class.java).notify("reminder", r.id.toInt(), builder.build())
    }
}

object Reminders {
    private fun name(id: Long) = "reminder-$id"

    suspend fun add(context: Context, reminder: Reminder) {
        val id = context.app.repository.misc.insert(reminder)
        schedule(context, reminder.copy(id = id))
    }

    suspend fun update(context: Context, reminder: Reminder) {
        context.app.repository.misc.update(reminder)
        if (reminder.done) cancel(context, reminder.id) else schedule(context, reminder)
    }

    suspend fun delete(context: Context, reminder: Reminder) {
        context.app.repository.misc.delete(reminder)
        cancel(context, reminder.id)
    }

    /** Delivery is approximate: Android may delay background work, especially in battery saver. */
    fun schedule(context: Context, r: Reminder) {
        val delay = (r.dueAt - System.currentTimeMillis()).coerceAtLeast(0)
        WorkManager.getInstance(context).enqueueUniqueWork(
            name(r.id), ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setInputData(Data.Builder().putLong("id", r.id).build()).build(),
        )
    }

    private fun cancel(context: Context, id: Long) {
        WorkManager.getInstance(context).cancelUniqueWork(name(id))
        context.getSystemService(NotificationManager::class.java).cancel("reminder", id.toInt())
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val r = applicationContext.app.repository.misc.reminder(inputData.getLong("id", -1)) ?: return Result.success()
        if (!r.done) Notifications.reminder(applicationContext, r)
        return Result.success()
    }
}

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("id", -1)
        val pending = goAsync()
        context.app.scope.launch {
            try {
                val r = context.app.repository.misc.reminder(id) ?: return@launch
                context.getSystemService(NotificationManager::class.java).cancel("reminder", id.toInt())
                when (intent.action) {
                    DONE -> Reminders.update(context, r.copy(done = true))
                    SNOOZE -> Reminders.update(context, r.copy(dueAt = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(1), done = false))
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val DONE = "app.snapmind.DONE"
        const val SNOOZE = "app.snapmind.SNOOZE"
    }
}
