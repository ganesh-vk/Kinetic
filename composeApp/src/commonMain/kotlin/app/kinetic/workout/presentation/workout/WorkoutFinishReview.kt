package app.kinetic.workout.presentation.workout

import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.defaultSetTargets
import app.kinetic.workout.domain.model.withNormalizedSupersets
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

data class WorkoutFinishReview(
    val name: String,
    val notes: String,
    val durationSeconds: Long,
    val templateChoiceRequired: Boolean = false,
    val template: WorkoutTemplate? = null,
    val preciseDuration: Duration = durationSeconds.seconds,
    val editedDuration: ReviewDurationInput? = null,
) {
    internal val validDuration get() = durationSeconds in 1..MAX_REVIEW_DURATION_SECONDS
}

data class ReviewDurationInput(val hours: String, val minutes: String) {
    constructor(seconds: Long) : this(
        (seconds / WORKOUT_SECONDS_PER_HOUR).toString(),
        (seconds / WORKOUT_SECONDS_PER_MINUTE % WORKOUT_SECONDS_PER_MINUTE).toString(),
    )

    internal val seconds get() = workoutDurationSeconds(hours, minutes) ?: 0L
}

data class WorkoutSetStructure(val order: Int, val type: SetType)

/** Unchecked rows count as intent; missing logs do not imply removed planned rows. */
internal fun reviewedTemplateStructure(
    session: WorkoutSession,
    template: WorkoutTemplate,
    rows: Map<Long, List<WorkoutSetStructure>>,
    originalOrders: Map<Long, Int> = emptyMap(),
): WorkoutTemplate {
    val remaining = template.exercises.toMutableList()
    val exercises = session.exercises.sortedBy { it.order }.mapIndexed { index, occurrence ->
        val originalIndex = originalOrders[occurrence.sessionExerciseId]?.let { order ->
            remaining.indexOfFirst { it.order == order && it.exercise.id == occurrence.exercise.id }
        } ?: remaining.indexOfFirst { it.order !in originalOrders.values &&
            it.exercise.id == occurrence.exercise.id && it.setTargets == occurrence.plannedSetTargets }
            .takeIf { it >= 0 } ?: remaining.indexOfFirst { it.order !in originalOrders.values && it.exercise.id == occurrence.exercise.id }
        val original = if (originalIndex >= 0) remaining.removeAt(originalIndex) else null
        val planned = occurrence.plannedSetTargets.ifEmpty { defaultSetTargets(occurrence.targetSets, occurrence.targetReps) }
        val structure = rows[occurrence.sessionExerciseId] ?: (planned.map { target ->
            WorkoutSetStructure(target.order, occurrence.sets.firstOrNull { it.id == target.order }?.setType ?: target.setType)
        } +
            occurrence.sets.filter { set -> planned.none { it.order == set.id } }.map { WorkoutSetStructure(it.id, it.setType) })
        val targets = structure.sortedBy { it.order }.mapIndexed { setIndex, row ->
            val old = original?.setTargets?.firstOrNull { it.order == row.order }
            if (old != null) old.copy(order = setIndex + 1, setType = row.type) else
                TemplateSetTarget(setIndex + 1, row.type, original?.targetReps ?: occurrence.targetReps)
        }
        (original ?: ExerciseInTemplate(exercise = occurrence.exercise, order = index,
            targetReps = occurrence.targetReps, targetWeightKg = occurrence.targetWeightKg,
            restBetweenSets = occurrence.restBetweenSets)).copy(order = index,
            targetSets = targets.size, setTargets = targets, supersetGroup = occurrence.supersetGroup)
    }
    return template.copy(exercises = exercises.withNormalizedSupersets())
}

internal fun WorkoutTemplate.hasSameStructure(other: WorkoutTemplate): Boolean = structure() == other.structure()

private fun WorkoutTemplate.structure() = exercises.sortedBy { it.order }.withNormalizedSupersets().map {
    Triple(it.exercise.id, it.setTargets.sortedBy { target -> target.order }.map { target -> target.setType }, it.supersetGroup)
}
