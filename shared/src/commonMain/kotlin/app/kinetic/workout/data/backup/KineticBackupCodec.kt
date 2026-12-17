package app.kinetic.workout.data.backup

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal sealed interface KineticBackupDecodeResult {
    data class Success(val backup: KineticBackup) : KineticBackupDecodeResult
    data object UnsupportedVersion : KineticBackupDecodeResult
    data object Invalid : KineticBackupDecodeResult
}

internal object KineticBackupCodec {
    private val json = Json {
        encodeDefaults = true
        explicitNulls = true
        ignoreUnknownKeys = false
    }

    fun encode(backup: KineticBackup): String {
        val export = if (backup.templateExercises.any { it.supersetGroup != null } ||
            backup.sessionExercises.any { it.supersetGroup != null }
        ) {
            backup.copy(version = KINETIC_BACKUP_SUPERSET_VERSION)
        } else if (backup.recordedSets.any { it.bodyweightKg != null }) {
            backup.copy(version = KINETIC_BACKUP_BODYWEIGHT_VERSION)
        } else if (backup.workoutSessions.any { it.photoUris.isNotEmpty() }) {
            backup.copy(version = KINETIC_BACKUP_PHOTO_VERSION)
        } else if (backup.workoutPlans.any { it.deloadWeeksJson.trimStart().startsWith("{") }) {
            backup.copy(version = KINETIC_BACKUP_PERIODIC_VERSION)
        } else backup
        require(KineticBackupValidator.isValid(export))
        return json.encodeToString(export)
    }

    fun decode(contents: String): KineticBackupDecodeResult {
        val version = runCatching {
            json.parseToJsonElement(contents).jsonObject["version"]?.jsonPrimitive?.intOrNull
        }.getOrNull() ?: return KineticBackupDecodeResult.Invalid
        if (version !in KINETIC_BACKUP_VERSION..KINETIC_BACKUP_SUPERSET_VERSION) return KineticBackupDecodeResult.UnsupportedVersion
        val backup = runCatching { json.decodeFromString<KineticBackup>(contents) }.getOrNull()
            ?: return KineticBackupDecodeResult.Invalid
        return if (KineticBackupValidator.isValid(backup)) {
            KineticBackupDecodeResult.Success(backup)
        } else {
            KineticBackupDecodeResult.Invalid
        }
    }
}
