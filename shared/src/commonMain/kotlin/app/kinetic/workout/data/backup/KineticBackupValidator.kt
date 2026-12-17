package app.kinetic.workout.data.backup

import app.kinetic.workout.data.measurement.BuiltInMeasurements
import app.kinetic.workout.data.local.entity.TemplateExerciseEntity
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.ProgressionType
import app.kinetic.workout.domain.model.validWorkoutPhotos
import app.kinetic.workout.domain.model.validationError
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonPrimitive

internal object KineticBackupValidator {
    private val preferenceJson = Json { ignoreUnknownKeys = true }

    fun isValid(backup: KineticBackup): Boolean = runCatching {
        require(backup.format == "kinetic-backup")
        require(backup.version in KINETIC_BACKUP_VERSION..KINETIC_BACKUP_SUPERSET_VERSION)
        require(backup.users.size == 1)
        validateIdentifiers(backup)
        validateContent(backup)
        validateRelationships(backup)
    }.isSuccess

    private fun validateIdentifiers(backup: KineticBackup) {
        requireUnique(backup.users.map { it.id })
        requireUnique(backup.exercises.map { it.id })
        requireUnique(backup.workoutTemplates.map { it.id })
        requireUnique(backup.workoutTemplates.map { it.name.trim().lowercase() })
        requireUnique(backup.templateExercises.map { it.id })
        requireUnique(backup.templateSetTargets.map { it.id })
        requireUnique(backup.bodyweightEntries.map { it.id })
        requireUnique(backup.measurementDefinitions.map { it.id })
        requireUnique(backup.measurementCheckIns.map { it.id })
        requireUnique(backup.measurementValues.map { it.checkInId to it.definitionId })
        requireUnique(backup.measurementDefinitions.map { it.name.trim().lowercase() })
        requireUnique(backup.workoutPlans.map { it.id })
        requireUnique(backup.workoutPlans.map { it.name.trim().lowercase() })
        requireUnique(backup.planDays.map { it.id })
        requireUnique(backup.workoutSessions.map { it.rowId })
        requireUnique(backup.workoutSessions.map { it.sessionId })
        requireUnique(backup.sessionExercises.map { it.id })
        requireUnique(backup.sessionPlannedSetTargets.map { it.id })
        requireUnique(backup.recordedSets.map { it.id })
        requireUnique(backup.sessionSummaries.map { it.sessionId })
        requireUnique(backup.analyticsCache.map { it.cacheKey })
        requireUnique(backup.templateExercises.map { it.templateId to it.exerciseOrder })
        requireUnique(backup.templateSetTargets.map { Triple(it.templateId, it.exerciseOrder, it.setOrder) })
        requireUnique(backup.planDays.map { it.planId to it.dayNumber })
        requireUnique(backup.sessionExercises.map { it.sessionId to it.exerciseOrder })
        requireUnique(backup.sessionPlannedSetTargets.map { it.sessionExerciseId to it.setOrder })
        requireUnique(backup.recordedSets.map { it.sessionExerciseId to it.setOrder })
    }

    private fun validateRelationships(backup: KineticBackup) {
        val exerciseIds = backup.exercises.mapTo(mutableSetOf()) { it.id }
        val templateIds = backup.workoutTemplates.mapTo(mutableSetOf()) { it.id }
        val planIds = backup.workoutPlans.mapTo(mutableSetOf()) { it.id }
        validateTemplateRelationships(backup, exerciseIds, templateIds, planIds)
        validateSessionRelationships(backup, exerciseIds)
        val definitionIds = backup.measurementDefinitions.mapTo(mutableSetOf()) { it.id }
        val checkInIds = backup.measurementCheckIns.mapTo(mutableSetOf()) { it.id }
        backup.measurementValues.forEach {
            require(it.definitionId in definitionIds && it.checkInId in checkInIds)
        }
        val checkInIdsWithValues = backup.measurementValues.mapTo(mutableSetOf()) { it.checkInId }
        require(
            backup.measurementCheckIns.all { checkIn ->
                checkIn.weightKg != null ||
                    checkIn.id in checkInIdsWithValues ||
                    checkIn.photoUris.lineSequence().any(String::isNotBlank) ||
                    !checkIn.notes.isNullOrBlank()
            },
        )
    }

    private fun validateTemplateRelationships(
        backup: KineticBackup,
        exerciseIds: Set<String>,
        templateIds: Set<String>,
        planIds: Set<String>,
    ) {
        val templateExerciseKeys = backup.templateExercises.mapTo(mutableSetOf()) { it.templateId to it.exerciseOrder }
        backup.templateExercises.forEach {
            require(it.id > 0 && it.templateId in templateIds && it.exerciseId in exerciseIds)
        }
        backup.templateSetTargets.forEach {
            require(it.id > 0 && (it.templateId to it.exerciseOrder) in templateExerciseKeys)
        }
        backup.planDays.forEach {
            require(it.id > 0 && it.planId in planIds && (it.templateId == null || it.templateId in templateIds))
        }
    }

    private fun validateSessionRelationships(backup: KineticBackup, exerciseIds: Set<String>) {
        val sessionIds = backup.workoutSessions.mapTo(mutableSetOf()) { it.sessionId }
        val sessionExerciseIds = backup.sessionExercises.mapTo(mutableSetOf()) { it.id }
        val sessionsById = backup.workoutSessions.associateBy { it.sessionId }
        backup.sessionExercises.forEach {
            require(it.id > 0 && it.sessionId in sessionIds && it.exerciseId in exerciseIds)
        }
        backup.sessionPlannedSetTargets.forEach { require(it.id > 0 && it.sessionExerciseId in sessionExerciseIds) }
        backup.recordedSets.forEach {
            require(it.bodyweightKg == null || backup.version >= KINETIC_BACKUP_BODYWEIGHT_VERSION)
            require(it.id > 0 && it.sessionExerciseId in sessionExerciseIds)
        }
        backup.sessionSummaries.forEach {
            val session = requireNotNull(sessionsById[it.sessionId])
            require(session.status == SessionStatus.COMPLETED.name)
            require(it.totalVolumeKg.isFinite() && it.completedAt >= it.startedAt)
            require(it.startedAt == session.startedAt && it.completedAt == session.endedAt)
        }
    }

    private fun validateContent(backup: KineticBackup) {
        validateProfileAndCatalogContent(backup)
        validateWorkoutContent(backup)
    }

    private fun validateProfileAndCatalogContent(backup: KineticBackup) {
        backup.users.forEach {
            require(it.id.isNotBlank() && it.displayName.isNotBlank())
            require(it.bodyWeightKg?.isFinite() != false && it.heightCm?.isFinite() != false)
            val preferences = preferenceJson.decodeFromString<KineticPreferences>(it.preferencesJson)
            require(preferences.ui.theme.isValid())
            require(preferences.workout.defaultBarWeightKg.isFinite())
            require(preferences.workout.defaultPlateDenominations.all { value -> value.isFinite() })
        }
        backup.exercises.forEach {
            require(it.id.isNotBlank() && it.name.isNotBlank())
            requireStringArray(it.aliasesJson)
            requireStringArray(it.secondaryMuscleGroupsJson)
            requireStringArray(it.equipmentJson)
            it.weightUnitOverride?.let { raw ->
                require(runCatching { WeightUnit.valueOf(raw.uppercase()) }.isSuccess)
            }
            require(runCatching { ExerciseTrackingType.valueOf(it.trackingType.uppercase()) }.isSuccess)
        }
        backup.workoutTemplates.forEach { require(it.id.isNotBlank() && it.name.isNotBlank()) }
        backup.workoutPlans.forEach {
            require(it.id.isNotBlank() && it.name.isNotBlank())
            require(it.durationWeeks == null || it.durationWeeks > 0)
            val schedule = app.kinetic.workout.data.mapper.decodePlanDeloadSchedule(it.deloadWeeksJson, it.durationWeeks)
            require(schedule.second == null || backup.version >= KINETIC_BACKUP_PERIODIC_VERSION)
        }
        backup.workoutSessions.forEach { session ->
            val photos = session.photoUris.lines().filter { it.isNotBlank() }
            require(validWorkoutPhotos(photos))
            require(photos.isEmpty() || backup.version >= KINETIC_BACKUP_PHOTO_VERSION)
            require(session.planId?.isNotBlank() != false)
        }
        backup.bodyweightEntries.forEach {
            require(it.id.isNotBlank() && it.weightKg.isFinite() && it.weightKg > 0.0)
        }
        validateMeasurementContent(backup)
    }

    private fun validateMeasurementContent(backup: KineticBackup) {
        val hasMeasurementData = backup.measurementDefinitions.isNotEmpty() ||
            backup.measurementCheckIns.isNotEmpty() || backup.measurementValues.isNotEmpty()
        if (hasMeasurementData) {
            val expectedBuiltIns = BuiltInMeasurements.definitions.associateBy { it.id }
            val actualBuiltIns = backup.measurementDefinitions.filter { it.isBuiltIn }.associateBy { it.id }
            require(actualBuiltIns == expectedBuiltIns)
        }
        backup.measurementDefinitions.forEach {
            require(
                it.id.isNotBlank() && it.name.isNotBlank() && it.displayOrder >= 0 &&
                    (!it.isBuiltIn || !it.isArchived),
            )
        }
        backup.measurementCheckIns.forEach {
            require(it.id.isNotBlank())
            it.weightKg?.let { weight -> require(weight.isFinite() && weight > 0.0) }
        }
        backup.measurementValues.forEach { require(it.valueCm.isFinite() && it.valueCm > 0.0) }
    }

    private fun validateWorkoutContent(backup: KineticBackup) {
        backup.templateExercises.forEach { validateTemplateExercise(it, backup.version) }
        backup.templateSetTargets.forEach { require(it.setType.uppercase() in SET_TYPES) }
        backup.workoutSessions.forEach {
            val status = SessionStatus.valueOf(it.status)
            require(it.rowId > 0 && it.sessionId.isNotBlank() && it.name.isNotBlank())
            require(it.endedAt == null || it.endedAt >= it.startedAt)
            require(status == SessionStatus.IN_PROGRESS || it.endedAt != null)
        }
        require(backup.workoutSessions.count { it.status == SessionStatus.IN_PROGRESS.name } <= 1)
        backup.sessionExercises.forEach {
            require(it.targetWeightKg?.isFinite() != false)
            requireSupersetGroup(it.supersetGroup, backup.version)
        }
        backup.sessionPlannedSetTargets.forEach { require(it.setType.uppercase() in SET_TYPES) }
        val trackingTypesBySessionExerciseId = backup.sessionExercises.associate { sessionExercise ->
            sessionExercise.id to backup.exercises
                .first { exercise -> exercise.id == sessionExercise.exerciseId }
                .trackingType
        }
        backup.recordedSets.forEach {
            require(it.setType.uppercase() in SET_TYPES)
            val trackingType = runCatching {
                ExerciseTrackingType.valueOf(trackingTypesBySessionExerciseId.getValue(it.sessionExerciseId).uppercase())
            }.getOrDefault(ExerciseTrackingType.WEIGHT_REPS)
            require(it.toDomain().validationError(trackingType, requireCompleteValues = false) == null)
        }
        backup.analyticsCache.forEach { require(it.cacheKey.isNotBlank()) }
        validateSessionVolumes(backup)
    }

    private fun validateSessionVolumes(backup: KineticBackup) {
        val sessionIds = backup.sessionExercises.associate { it.id to it.sessionId }
        backup.recordedSets.groupBy { sessionIds.getValue(it.sessionExerciseId) }.values.forEach { sets ->
            require(sets.sumOf { (it.weightKg ?: 0.0) * it.reps }.isFinite())
        }
    }

    @Suppress("CyclomaticComplexMethod")
    private fun validateTemplateExercise(exercise: TemplateExerciseEntity, version: Int) {
        require(exercise.targetWeightKg?.isFinite() != false)
        requireSupersetGroup(exercise.supersetGroup, version)
        val progressionType = runCatching { ProgressionType.valueOf(exercise.progressionType.uppercase()) }.getOrNull()
        require(progressionType != null)
        require(exercise.progressionIncrementKg?.let { value -> value.isFinite() } != false)
        require(exercise.progressionPercentage?.let { value -> value.isFinite() } != false)
        when (progressionType) {
            ProgressionType.NONE -> require(
                exercise.progressionMinReps == null && exercise.progressionMaxReps == null &&
                    exercise.progressionIncrementKg == null && exercise.progressionPercentage == null,
            )
            ProgressionType.DOUBLE_PROGRESSION -> require(
                exercise.progressionMinReps != null && exercise.progressionMinReps > 0 &&
                    exercise.progressionMaxReps != null && exercise.progressionMaxReps >= exercise.progressionMinReps &&
                    exercise.progressionIncrementKg != null && exercise.progressionIncrementKg > 0.0 &&
                    exercise.progressionPercentage == null,
            )
            ProgressionType.PERCENTAGE -> require(
                exercise.progressionPercentage != null && exercise.progressionPercentage > 0.0 &&
                    exercise.progressionIncrementKg != null && exercise.progressionIncrementKg > 0.0 &&
                    exercise.progressionMinReps == null && exercise.progressionMaxReps == null,
            )
        }
    }

    private fun requireSupersetGroup(group: Int?, version: Int) {
        require(group == null || (group > 0 && version >= KINETIC_BACKUP_SUPERSET_VERSION))
    }

    private fun requireStringArray(contents: String) {
        val array = preferenceJson.parseToJsonElement(contents) as? JsonArray ?: error("Expected array")
        require(array.all { element -> element.jsonPrimitive.isString })
    }

    private fun <T> requireUnique(values: List<T>) {
        require(values.size == values.toSet().size)
    }

    private val SET_TYPES = setOf("NORMAL", "WARMUP", "DROP", "FAILURE", "PR")
}
