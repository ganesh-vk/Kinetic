package app.kinetic.workout.domain.model.preferences

import kotlinx.serialization.Serializable

@Serializable
data class BackupPreferences(
    val autoBackupEnabled: Boolean = false,
    val backupFrequencyDays: Int = 7,
    val backupLocation: BackupLocation = BackupLocation.LOCAL,
    val backupPath: String? = null,
    val googleDriveSyncEnabled: Boolean = false,
    val googleDriveAccountId: String? = null,
    val includeImagesInBackup: Boolean = false,
    val lastBackupTimestamp: Long? = null,
    val encryptBackups: Boolean = false,
    val maxBackupCount: Int = 10,
)

@Serializable
enum class BackupLocation {
    LOCAL,
    GOOGLE_DRIVE,
    CUSTOM,
}
