package app.kinetic.workout.notification

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import app.kinetic.workout.domain.model.preferences.DayOfWeek
import java.time.ZonedDateTime

class AndroidWorkoutReminderScheduler(context: Context) : WorkoutReminderScheduler {
    private val context = context.applicationContext
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    override val isSupported: Boolean = true

    override fun hasNotificationPermission(): Boolean {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }

    override fun schedule(time: String, days: Set<DayOfWeek>): WorkoutReminderScheduleResult {
        val schedule = parseWorkoutReminderSchedule(time, days)
            ?: return WorkoutReminderScheduleResult.InvalidSchedule
        if (!hasNotificationPermission()) {
            cancel()
            return WorkoutReminderScheduleResult.PermissionRequired
        }

        return runCatching {
            WorkoutReminderReceiver.createNotificationChannel(context)
            schedule.days.forEach { day ->
                scheduleDay(schedule, day)
            }
            (DayOfWeek.entries.toSet() - schedule.days).forEach(::cancel)
        }.fold(
            onSuccess = { WorkoutReminderScheduleResult.Scheduled },
            onFailure = {
                runCatching { cancel() }
                WorkoutReminderScheduleResult.Failed("The workout reminders could not be scheduled.")
            },
        )
    }

    override fun cancel() {
        DayOfWeek.entries.forEach(::cancel)
    }

    private fun cancel(day: DayOfWeek) {
        pendingIntent(day).let { intent ->
            alarmManager.cancel(intent)
            intent.cancel()
        }
        context.getSystemService(NotificationManager::class.java)
            .cancel(WORKOUT_REMINDER_NOTIFICATION_ID_BASE + day.ordinal)
    }

    internal fun scheduleDay(time: String, day: DayOfWeek): Boolean {
        val parsedTime = parseWorkoutReminderTime(time) ?: return false
        return runCatching {
            WorkoutReminderReceiver.createNotificationChannel(context)
            scheduleDay(WorkoutReminderSchedule(parsedTime, setOf(day)), day)
        }.isSuccess
    }

    private fun scheduleDay(schedule: WorkoutReminderSchedule, day: DayOfWeek) {
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            nextWorkoutReminderTriggerAt(schedule.time, day, ZonedDateTime.now()),
            pendingIntent(day, schedule.time.toString()),
        )
    }

    private fun pendingIntent(day: DayOfWeek, time: String? = null): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE_BASE + day.ordinal,
        Intent(context, WorkoutReminderReceiver::class.java).apply {
            action = WorkoutReminderReceiver.ACTION_WORKOUT_REMINDER
            putExtra(WorkoutReminderReceiver.EXTRA_DAY, day.ordinal)
            time?.let { putExtra(WorkoutReminderReceiver.EXTRA_TIME, it) }
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        const val REQUEST_CODE_BASE = 29_000
    }
}

/**
 * Builds the trigger from the target day's local wall time, so a time shifted by a DST gap on
 * one day (e.g. 02:30 on a spring-forward day) does not carry over to the other days.
 */
internal fun nextWorkoutReminderTriggerAt(time: WorkoutReminderTime, day: DayOfWeek, now: ZonedDateTime): Long {
    val javaDay = java.time.DayOfWeek.of(day.ordinal + 1)
    val daysUntil = (javaDay.value - now.dayOfWeek.value + DAYS_PER_WEEK) % DAYS_PER_WEEK
    fun triggerAfterDays(days: Int) = now.toLocalDate().plusDays(days.toLong())
        .atTime(time.hour, time.minute)
        .atZone(now.zone)
    var candidate = triggerAfterDays(daysUntil)
    if (!candidate.isAfter(now)) candidate = triggerAfterDays(daysUntil + DAYS_PER_WEEK)
    return candidate.toInstant().toEpochMilli()
}

private const val DAYS_PER_WEEK = 7
internal const val WORKOUT_REMINDER_CHANNEL_ID = "workout_reminders"
internal const val WORKOUT_REMINDER_NOTIFICATION_ID_BASE = 29_000
