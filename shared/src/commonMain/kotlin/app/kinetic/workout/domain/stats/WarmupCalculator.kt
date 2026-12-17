package app.kinetic.workout.domain.stats

import app.kinetic.workout.core.display.displayWeightToKg
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.entryWeightKg
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlin.math.round
import kotlinx.datetime.Instant

/**
 * A small, explainable warm-up prescription derived from completed history.
 * All loads in this type are canonical kilograms.
 */
data class WarmupReference(
    val sessionId: String,
    val startedAt: Instant,
    val loadKg: Double,
    val reps: Int,
)

data class WarmupSuggestion(
    val percentage: Int,
    val weightKg: Double,
    val reps: Int,
)

data class WarmupPlan(
    val reference: WarmupReference,
    val suggestions: List<WarmupSuggestion>,
)

object WarmupCalculator {
    private const val ROUNDING_KG = 1.25
    private const val ROUNDING_LB = 5.0
    private const val PERCENT_SCALE = 100.0

    private data class LadderStep(val percentage: Int, val reps: Int)

    private val ladder = listOf(
        LadderStep(percentage = 40, reps = 8),
        LadderStep(percentage = 60, reps = 5),
        LadderStep(percentage = 75, reps = 3),
    )

    fun sortHistoryNewestFirst(history: List<WorkoutSession>): List<WorkoutSession> =
        history
            .asSequence()
            .filter { it.status == SessionStatus.COMPLETED }
            .sortedWith(compareByDescending<WorkoutSession> { it.startedAt }.thenByDescending { it.sessionId })
            .toList()

    /**
     * Finds the latest strictly earlier completed session containing a valid
     * working-set load for [exerciseId], including all matching rows when an
     * imported workout contains duplicate exercise identities. Suggestions
     * round to 5 lb when [weightUnit] is pounds, otherwise to 1.25 kg.
     */
    fun calculate(
        exerciseId: String,
        currentStartedAt: Instant,
        history: List<WorkoutSession>,
        weightUnit: WeightUnit = WeightUnit.KG,
    ): WarmupPlan? = calculateFromSortedHistory(
        exerciseId = exerciseId,
        currentStartedAt = currentStartedAt,
        sortedHistory = sortHistoryNewestFirst(history),
        weightUnit = weightUnit,
    )

    fun calculateFromSortedHistory(
        exerciseId: String,
        currentStartedAt: Instant,
        sortedHistory: List<WorkoutSession>,
        weightUnit: WeightUnit = WeightUnit.KG,
    ): WarmupPlan? {
        val referenceSession = sortedHistory
            .asSequence()
            .filter { it.status == SessionStatus.COMPLETED }
            .filter { it.startedAt < currentStartedAt }
            .mapNotNull { session ->
                val topSet = session.exercises
                    .asSequence()
                    .filter { it.exercise.id == exerciseId }
                    .flatMap { occurrence -> occurrence.sets.asSequence().map {
                        it.copy(weightKg = it.entryWeightKg(occurrence.exercise), bodyweightKg = null)
                    } }
                    .filter(::isEligibleWorkingSet)
                    .sortedWith(compareByDescending<RecordedSet> { it.weightKg!! }.thenByDescending { it.reps })
                    .firstOrNull()
                topSet?.let { session to it }
            }
            .firstOrNull()
            ?: return null

        val (session, topSet) = referenceSession
        val reference = WarmupReference(
            sessionId = session.sessionId,
            startedAt = session.startedAt,
            loadKg = topSet.weightKg!!,
            reps = topSet.reps,
        )
        val incrementKg = if (weightUnit == WeightUnit.LBS) ROUNDING_LB.displayWeightToKg(WeightUnit.LBS) else ROUNDING_KG
        val suggestions = ladder.mapNotNull { step ->
            val roundedKg = roundToPlateIncrementKg(reference.loadKg * step.percentage / PERCENT_SCALE, incrementKg)
            roundedKg.takeIf { it > 0.0 }?.let {
                WarmupSuggestion(step.percentage, it, step.reps)
            }
        }.distinctBy { it.weightKg }

        return suggestions.takeIf { it.isNotEmpty() }?.let { WarmupPlan(reference, it) }
    }

    private fun isEligibleWorkingSet(set: RecordedSet): Boolean =
        set.setType != SetType.Warmup &&
            set.reps > 0 &&
            set.weightKg?.let { it.isFinite() && it > 0.0 } == true

    private fun roundToPlateIncrementKg(valueKg: Double, incrementKg: Double): Double =
        (round(valueKg / incrementKg) * incrementKg).takeIf { it.isFinite() && it > 0.0 } ?: 0.0
}
