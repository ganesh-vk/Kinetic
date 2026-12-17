package app.kinetic.workout.domain.model.preferences

import kotlinx.serialization.Serializable

@Serializable
data class KineticPreferences(
    val version: Int = 1,
    val ui: UiPreferences = UiPreferences(),
    val workout: WorkoutPreferences = WorkoutPreferences(),
    val timer: TimerPreferences = TimerPreferences(),
    val notifications: NotificationPreferences = NotificationPreferences(),
    val backup: BackupPreferences = BackupPreferences(),
    val developer: DeveloperPreferences = DeveloperPreferences(),
    val user: UserPreferences = UserPreferences(), // MERGED: was orphaned
)
