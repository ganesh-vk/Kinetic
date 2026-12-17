package app.kinetic.workout.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import app.kinetic.workout.data.local.database.DatabaseFactory
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.domain.model.preferences.DayOfWeek
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class WorkoutReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            var database: app.kinetic.workout.data.local.database.KineticDatabase? = null
            try {
                if (intent.action == ACTION_WORKOUT_REMINDER) {
                    showNotification(
                        context = appContext,
                        day = intent.getIntExtra(EXTRA_DAY, 0).coerceIn(0, DayOfWeek.entries.lastIndex),
                    )
                }
                val createdDatabase = DatabaseFactory(appContext).create()
                database = createdDatabase
                val notifications = createdDatabase.userDao().getUser()?.toDomain()?.preferences?.notifications
                val scheduler = AndroidWorkoutReminderScheduler(appContext)
                if (notifications?.workoutReminders == true) {
                    scheduler.schedule(
                        time = notifications.workoutReminderTime,
                        days = effectiveWorkoutReminderDays(notifications.workoutReminderDays),
                    )
                } else {
                    scheduler.cancel()
                }
            } catch (_: Exception) {
                if (intent.action == ACTION_WORKOUT_REMINDER) {
                    val day = DayOfWeek.entries[
                        intent.getIntExtra(EXTRA_DAY, 0).coerceIn(0, DayOfWeek.entries.lastIndex)
                    ]
                    val time = intent.getStringExtra(EXTRA_TIME) ?: DEFAULT_WORKOUT_REMINDER_TIME
                    AndroidWorkoutReminderScheduler(appContext).scheduleDay(time, day)
                }
            } finally {
                database?.close()
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_WORKOUT_REMINDER = "app.kinetic.workout.action.WORKOUT_REMINDER"
        const val EXTRA_DAY = "day"
        const val EXTRA_TIME = "time"

        fun createNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val channel = NotificationChannel(
                WORKOUT_REMINDER_CHANNEL_ID,
                "Workout reminders",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Scheduled reminders to start a workout"
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        private fun showNotification(context: Context, day: Int) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!AndroidWorkoutReminderScheduler(context).hasNotificationPermission()) return
            createNotificationChannel(context)

            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val contentIntent = launchIntent?.let {
                PendingIntent.getActivity(
                    context,
                    WORKOUT_REMINDER_NOTIFICATION_ID_BASE,
                    it,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
            val notification = Notification.Builder(context, WORKOUT_REMINDER_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Workout reminder")
                .setContentText("A short workout keeps your momentum moving.")
                .setAutoCancel(true)
                .apply {
                    if (contentIntent != null) setContentIntent(contentIntent)
                }
                .build()
            manager.notify(WORKOUT_REMINDER_NOTIFICATION_ID_BASE + day, notification)
        }
    }
}
