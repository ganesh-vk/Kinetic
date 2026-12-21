package app.kinetic.workout.data.backup

import app.kinetic.workout.data.local.entity.AnalyticsCacheEntity
import app.kinetic.workout.data.local.entity.BodyweightEntryEntity
import app.kinetic.workout.data.local.entity.ExerciseEntity
import app.kinetic.workout.data.local.entity.MeasurementCheckInEntity
import app.kinetic.workout.data.local.entity.MeasurementDefinitionEntity
import app.kinetic.workout.data.local.entity.MeasurementValueEntity
import app.kinetic.workout.data.local.entity.PlanDayEntity
import app.kinetic.workout.data.local.entity.RecordedSetEntity
import app.kinetic.workout.data.local.entity.SessionExerciseEntity
import app.kinetic.workout.data.local.entity.SessionPlannedSetTargetEntity
import app.kinetic.workout.data.local.entity.SessionSummaryEntity
import app.kinetic.workout.data.local.entity.TemplateExerciseEntity
import app.kinetic.workout.data.local.entity.TemplateSetTargetEntity
import app.kinetic.workout.data.local.entity.UserEntity
import app.kinetic.workout.data.local.entity.WorkoutPlanEntity
import app.kinetic.workout.data.local.entity.WorkoutSessionEntity
import app.kinetic.workout.data.local.entity.WorkoutTemplateEntity
import kotlinx.serialization.Serializable

const val KINETIC_BACKUP_VERSION = 1
internal const val KINETIC_BACKUP_PERIODIC_VERSION = 2
internal const val KINETIC_BACKUP_PHOTO_VERSION = 3
internal const val KINETIC_BACKUP_BODYWEIGHT_VERSION = 4
/** Version 5 backups may carry superset groups. They still restore with the groups discarded; exports never use it. */
internal const val KINETIC_BACKUP_LEGACY_SUPERSET_VERSION = 5

@Serializable
data class KineticBackup(
    val format: String = "kinetic-backup",
    val version: Int = KINETIC_BACKUP_VERSION,
    val users: List<UserEntity>,
    val exercises: List<ExerciseEntity>,
    val workoutTemplates: List<WorkoutTemplateEntity>,
    val templateExercises: List<TemplateExerciseEntity>,
    val templateSetTargets: List<TemplateSetTargetEntity>,
    val bodyweightEntries: List<BodyweightEntryEntity>,
    val measurementDefinitions: List<MeasurementDefinitionEntity> = emptyList(),
    val measurementCheckIns: List<MeasurementCheckInEntity> = emptyList(),
    val measurementValues: List<MeasurementValueEntity> = emptyList(),
    val workoutPlans: List<WorkoutPlanEntity>,
    val planDays: List<PlanDayEntity>,
    val workoutSessions: List<WorkoutSessionEntity>,
    val sessionExercises: List<SessionExerciseEntity>,
    val sessionPlannedSetTargets: List<SessionPlannedSetTargetEntity>,
    val recordedSets: List<RecordedSetEntity>,
    val sessionSummaries: List<SessionSummaryEntity>,
    val analyticsCache: List<AnalyticsCacheEntity>,
)

/** Superset groups were removed; old rows and backups may still hold them. */
internal fun KineticBackup.withoutLegacySupersetGroups(): KineticBackup = copy(
    templateExercises = templateExercises.map { it.copy(supersetGroup = null) },
    sessionExercises = sessionExercises.map { it.copy(supersetGroup = null) },
)

/** Plan days have no template foreign key; a deleted template already reads as an empty day, so export it as one. */
internal fun KineticBackup.withoutDeletedPlanDayTemplates(): KineticBackup {
    val templateIds = workoutTemplates.mapTo(mutableSetOf()) { it.id }
    return copy(
        planDays = planDays.map { day ->
            if (day.templateId != null && day.templateId !in templateIds) day.copy(templateId = null) else day
        },
    )
}
