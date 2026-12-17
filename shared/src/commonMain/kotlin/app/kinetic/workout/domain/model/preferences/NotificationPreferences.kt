package app.kinetic.workout.domain.model.preferences

import kotlinx.serialization.Serializable

@Serializable
data class NotificationPreferences(
    val enabled: Boolean = true,
    val workoutReminders: Boolean = false,
    val workoutReminderTime: String = "09:00",
    val workoutReminderDays: Set<DayOfWeek> = emptySet(),
    val restTimerNotifications: Boolean = true,
    val prCelebrationNotifications: Boolean = true,
    val weeklyProgressNotifications: Boolean = false,
    val streakReminders: Boolean = false,
    val backupReminders: Boolean = true,
    val backupReminderFrequencyDays: Int = 7,
)

@Serializable
enum class DayOfWeek {
    MONDAY,
    TUESDAY,
    WEDNESDAY,
    THURSDAY,
    FRIDAY,
    SATURDAY,
    SUNDAY,
}
