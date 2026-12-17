package app.kinetic.workout.domain.model

import kotlin.math.ceil
import kotlin.math.round
import kotlinx.datetime.Instant

/** The recommendation strategy configured for one occurrence in a template. */
enum class ProgressionType {
    NONE,
    DOUBLE_PROGRESSION,
    PERCENTAGE,
}

/** Backwards-friendly name for callers that describe this as a progression mode. */
typealias ProgressionMode = ProgressionType

/**
 * A recommendation-only progression prescription. Loads are always canonical kilograms.
 * Invalid values are ignored by the engine rather than making an imported template unusable.
 */
data class ProgressionRule(
    val type: ProgressionType = ProgressionType.NONE,
    val minReps: Int? = null,
    val maxReps: Int? = null,
    val incrementKg: Double? = null,
    val percentage: Double? = null,
) {
    val isValid: Boolean
        get() = when (type) {
            ProgressionType.NONE -> true
            ProgressionType.DOUBLE_PROGRESSION ->
                minReps != null && minReps > 0 &&
                    maxReps != null && maxReps >= minReps &&
                    incrementKg?.isFinite() == true && incrementKg > 0.0
            ProgressionType.PERCENTAGE ->
                percentage?.isFinite() == true && percentage > 0.0 &&
                    incrementKg?.isFinite() == true && incrementKg > 0.0
        }
}

/** One editable, not-yet-logged target row. */
data class ProgressionDraft(
    val order: Int,
    val setType: SetType,
    val reps: Int,
    val weightKg: Double,
)

/**
 * A recommendation is deliberately separate from a session or template. Applying it only
 * changes the active screen's draft inputs; callers must use the normal logging path to save it.
 */
data class ProgressionRecommendation(
    val type: ProgressionType,
    val drafts: List<ProgressionDraft>,
    val reason: String,
    val isDeload: Boolean = false,
    val incrementKg: Double? = null,
) {
    val weightKg: Double?
        get() = drafts.firstOrNull()?.weightKg

    val reps: Int?
        get() = drafts.firstOrNull()?.reps

    /** Alternate terminology used by the active-workout UI. */
    val targets: List<ProgressionDraft>
        get() = drafts
}

/** Optional final transformation for a deload week. */
data class ProgressionDeloadReduction(
    val loadPercent: Double = DEFAULT_DELOAD_LOAD_PERCENT,
    val setPercent: Double = DEFAULT_DELOAD_SET_PERCENT,
) {
    init {
        require(loadPercent.isFinite() && loadPercent > 0.0)
        require(setPercent.isFinite() && setPercent > 0.0)
    }
}

/**
 * Finds a deterministic recommendation for [exerciseInTemplate]. The latest earlier completed
 * session must use the same template and the same occurrence (list position plus exercise id),
 * so duplicate exercises in a routine do not borrow each other's history.
 */
fun recommendProgression(
    templateId: String,
    exerciseInTemplate: ExerciseInTemplate,
    currentSession: WorkoutSession,
    history: List<WorkoutSession>,
    planPhase: WorkoutPlanPhase? = null,
    deloadReduction: ProgressionDeloadReduction? = null,
): ProgressionRecommendation? {
    val currentOccurrence = currentSession.exercises.indexOfFirst { exercise ->
        exercise.order == exerciseInTemplate.order && exercise.exercise.id == exerciseInTemplate.exercise.id
    }.takeIf { it >= 0 }
        ?: return null
    val previous = history
        .asSequence()
        .filter { it.status == SessionStatus.COMPLETED }
        .filter { it.templateId == templateId && it.startedAt < currentSession.startedAt }
        .sortedWith(compareByDescending<WorkoutSession> { it.startedAt }.thenByDescending { it.sessionId })
        .mapNotNull { session ->
            session.exercises.getOrNull(currentOccurrence)
                ?.takeIf { it.exercise.id == exerciseInTemplate.exercise.id }
                ?.let { session }
        }
        .firstOrNull()
        ?: return null

    return recommendProgression(
        exerciseInTemplate = exerciseInTemplate,
        previousSession = previous,
        planPhase = planPhase,
        deloadReduction = deloadReduction,
    )
}

/** Convenience overload used by pure tests and callers that already resolved history. */
@Suppress("ReturnCount")
fun recommendProgression(
    exerciseInTemplate: ExerciseInTemplate,
    previousSession: WorkoutSession?,
    planPhase: WorkoutPlanPhase? = null,
    deloadReduction: ProgressionDeloadReduction? = null,
): ProgressionRecommendation? {
    val rule = exerciseInTemplate.progressionRule
    if (
        exerciseInTemplate.exercise.load == ExerciseLoad.BODYWEIGHT ||
        rule.type == ProgressionType.NONE ||
        !rule.isValid ||
        previousSession?.status != SessionStatus.COMPLETED
    ) return null

    val configuredTargets = exerciseInTemplate.workingSetTargets()
    if (configuredTargets.isEmpty()) return null
    val previousExercise = previousSession.exercises
        .firstOrNull { it.order == exerciseInTemplate.order && it.exercise.id == exerciseInTemplate.exercise.id }
        ?: return null
    val eligibleSets = previousExercise.sets.map {
        it.copy(weightKg = it.entryWeightKg(previousExercise.exercise), bodyweightKg = null)
    }.filter(::isEligibleProgressionSet)
    val lastLoad = eligibleSets.lastOrNull()?.weightKg ?: return null

    val base = when (rule.type) {
        ProgressionType.NONE -> return null
        ProgressionType.DOUBLE_PROGRESSION -> doubleProgression(
            targets = configuredTargets,
            eligibleSets = eligibleSets,
            lastLoad = lastLoad,
            rule = rule,
        )
        ProgressionType.PERCENTAGE -> percentageProgression(
            targets = configuredTargets,
            fallbackReps = exerciseInTemplate.targetReps,
            lastLoad = lastLoad,
            rule = rule,
        )
    } ?: return null

    val shouldDeload = planPhase == WorkoutPlanPhase.DELOAD && deloadReduction != null
    return if (shouldDeload) {
        applyDeloadReduction(base, requireNotNull(deloadReduction))
    } else {
        base
    }
}

/** Pure final deload transform; progression calculations run before this function. */
fun applyDeloadReduction(
    recommendation: ProgressionRecommendation,
    reduction: ProgressionDeloadReduction,
): ProgressionRecommendation {
    val loadFactor = reduction.loadPercent / PERCENT_SCALE
    val transformedLoad = recommendation.weightKg
        ?.times(loadFactor)
        ?.let { load ->
            recommendation.incrementKg?.let { increment -> roundToIncrement(load, increment) } ?: load
        }
        ?.takeIf { it.isFinite() && it >= 0.0 }
        ?: return recommendation
    val setCount = ceil(recommendation.drafts.size * reduction.setPercent / PERCENT_SCALE)
        .toInt()
        .coerceIn(1, recommendation.drafts.size)
    val drafts = recommendation.drafts.take(setCount).map { draft ->
        draft.copy(weightKg = transformedLoad)
    }
    return recommendation.copy(
        drafts = drafts,
        reason = "${recommendation.reason} Deload week: reduced load and sets.",
        isDeload = true,
    )
}

/** Deload rows for a new session: warm-ups stay; working sets drop to the reduced count (at least one). */
fun List<TemplateSetTarget>.deloadSetTargets(reduction: ProgressionDeloadReduction): List<TemplateSetTarget> {
    val working = filter { it.setType != SetType.Warmup }
    if (working.isEmpty()) return this
    val keep = ceil(working.size * reduction.setPercent / PERCENT_SCALE).toInt().coerceIn(1, working.size)
    val dropped = working.drop(keep).map { it.order }.toSet()
    return filterNot { it.order in dropped }
}

/** Applies [deloadSetTargets] to every planned exercise of a not-yet-logged session. */
fun WorkoutSession.withDeloadSetTargets(reduction: ProgressionDeloadReduction): WorkoutSession =
    copy(exercises = exercises.map { exercise ->
        val targets = exercise.plannedSetTargets.deloadSetTargets(reduction)
        exercise.copy(plannedSetTargets = targets, targetSets = targets.size)
    })

/** A deload working load rounded to [stepKg], or null when the load is not a positive finite value. */
fun deloadLoadKg(loadKg: Double, reduction: ProgressionDeloadReduction, stepKg: Double): Double? =
    loadKg.takeIf { it.isFinite() && it > 0.0 }
        ?.let { load ->
            val reduced = load * reduction.loadPercent / PERCENT_SCALE
            roundToIncrement(reduced, stepKg)?.takeIf { it > 0.0 } ?: reduced
        }

private fun doubleProgression(
    targets: List<TemplateSetTarget>,
    eligibleSets: List<RecordedSet>,
    lastLoad: Double,
    rule: ProgressionRule,
): ProgressionRecommendation? {
    val minReps = requireNotNull(rule.minReps)
    val maxReps = requireNotNull(rule.maxReps)
    val incrementKg = requireNotNull(rule.incrementKg)
    val allSetsReachedMax = eligibleSets.size >= targets.size &&
        eligibleSets.take(targets.size).all { it.reps >= maxReps }
    val load = if (allSetsReachedMax) {
        roundToIncrement(lastLoad + incrementKg, incrementKg)
    } else {
        roundToIncrement(lastLoad, incrementKg)
    }
    if (load == null) return null
    val drafts = targets.mapIndexed { index, target ->
        val previousReps = eligibleSets.getOrNull(index)?.reps
        ProgressionDraft(
            order = target.order,
            setType = target.setType,
            reps = if (allSetsReachedMax) {
                minReps
            } else {
                ((previousReps ?: (minReps - 1)) + 1).coerceIn(minReps, maxReps)
            },
            weightKg = load,
        )
    }
    val reason = if (allSetsReachedMax) {
        "All ${targets.size} working sets reached $maxReps reps; increase load by ${formatIncrement(incrementKg)} kg."
    } else {
        "Keep ${formatIncrement(load)} kg and repeat attainable reps until all working sets reach $maxReps."
    }
    return ProgressionRecommendation(
        type = ProgressionType.DOUBLE_PROGRESSION,
        drafts = drafts,
        reason = reason,
        incrementKg = incrementKg,
    )
}

private fun percentageProgression(
    targets: List<TemplateSetTarget>,
    fallbackReps: Int?,
    lastLoad: Double,
    rule: ProgressionRule,
): ProgressionRecommendation? {
    val percentage = requireNotNull(rule.percentage)
    val incrementKg = requireNotNull(rule.incrementKg)
    val load = roundToIncrement(lastLoad * (1.0 + percentage / PERCENT_SCALE), incrementKg) ?: return null
    val drafts = targets.map { target ->
        ProgressionDraft(
            order = target.order,
            setType = target.setType,
            reps = target.targetReps ?: fallbackReps ?: 0,
            weightKg = load,
        )
    }
    if (drafts.any { it.reps <= 0 }) return null
    return ProgressionRecommendation(
        type = ProgressionType.PERCENTAGE,
        drafts = drafts,
        reason = "Increase the last eligible load by ${formatIncrement(percentage)}%; keep routine rep targets.",
        incrementKg = incrementKg,
    )
}

private fun ExerciseInTemplate.workingSetTargets(): List<TemplateSetTarget> {
    val configured = setTargets.filter { it.setType != SetType.Warmup }
    return configured.ifEmpty {
        List(targetSets.coerceAtLeast(1)) { index ->
            TemplateSetTarget(order = index + 1, setType = SetType.Normal, targetReps = targetReps)
        }
    }
}

private fun isEligibleProgressionSet(set: RecordedSet): Boolean =
    set.setType != SetType.Warmup &&
        set.reps > 0 &&
        set.weightKg?.let { it.isFinite() && it >= 0.0 } == true

private fun roundToIncrement(valueKg: Double, incrementKg: Double): Double? {
    if (!valueKg.isFinite() || valueKg < 0.0 || !incrementKg.isFinite() || incrementKg <= 0.0) return null
    val rounded = round(valueKg / incrementKg) * incrementKg
    return rounded.takeIf { it.isFinite() && it >= 0.0 }
}

private fun formatIncrement(value: Double): String {
    val rounded = round(value * PERCENT_DECIMAL_SCALE) / PERCENT_DECIMAL_SCALE
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
}

private const val PERCENT_SCALE = 100.0
private const val PERCENT_DECIMAL_SCALE = 100.0
private const val DEFAULT_DELOAD_LOAD_PERCENT = 60.0
private const val DEFAULT_DELOAD_SET_PERCENT = 60.0
