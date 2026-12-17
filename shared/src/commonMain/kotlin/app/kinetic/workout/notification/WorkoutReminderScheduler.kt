package app.kinetic.workout.notification

import app.kinetic.workout.domain.model.preferences.DayOfWeek

const val DEFAULT_WORKOUT_REMINDER_TIME = "09:00"
val DEFAULT_WORKOUT_REMINDER_DAYS: Set<DayOfWeek> = DayOfWeek.entries.toSet()

data class WorkoutReminderTime(
    val hour: Int,
    val minute: Int,
) {
    override fun toString(): String =
        "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
}

data class WorkoutReminderSchedule(
    val time: WorkoutReminderTime,
    val days: Set<DayOfWeek>,
)

sealed interface WorkoutReminderScheduleResult {
    data object Scheduled : WorkoutReminderScheduleResult
    data object PermissionRequired : WorkoutReminderScheduleResult
    data object InvalidSchedule : WorkoutReminderScheduleResult
    data class Failed(val message: String) : WorkoutReminderScheduleResult
}

interface WorkoutReminderScheduler {
    val isSupported: Boolean

    fun hasNotificationPermission(): Boolean

    fun schedule(time: String, days: Set<DayOfWeek>): WorkoutReminderScheduleResult

    fun cancel()
}

object UnsupportedWorkoutReminderScheduler : WorkoutReminderScheduler {
    override val isSupported: Boolean = false

    override fun hasNotificationPermission(): Boolean = false

    override fun schedule(time: String, days: Set<DayOfWeek>): WorkoutReminderScheduleResult =
        WorkoutReminderScheduleResult.Failed("Workout reminders are not supported on this platform.")

    override fun cancel() = Unit
}

fun parseWorkoutReminderTime(value: String): WorkoutReminderTime? {
    val parts = value.split(":")
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return WorkoutReminderTime(hour, minute)
}

fun normalizeWorkoutReminderTime(value: String): String? = parseWorkoutReminderTime(value)?.toString()

fun effectiveWorkoutReminderDays(days: Set<DayOfWeek>): Set<DayOfWeek> =
    days.ifEmpty { DEFAULT_WORKOUT_REMINDER_DAYS }

fun parseWorkoutReminderSchedule(time: String, days: Set<DayOfWeek>): WorkoutReminderSchedule? {
    if (days.isEmpty()) return null
    return parseWorkoutReminderTime(time)?.let { WorkoutReminderSchedule(it, days) }
}
