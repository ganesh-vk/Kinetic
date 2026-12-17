package app.kinetic.workout.domain.stats

import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.PlanAdherenceEvent
import app.kinetic.workout.domain.model.preferences.PlanAdherenceEventType
import app.kinetic.workout.domain.model.preferences.sanitizedPlanAdherenceEvents
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private const val PERCENT_SCALE = 100.0
private val COMPLETION_TYPES = setOf(PlanAdherenceEventType.PLANNED_COMPLETION, PlanAdherenceEventType.MANUAL_COMPLETION)

data class PlanAdherencePeriod(
    val startDate: LocalDate,
    val endDateInclusive: LocalDate,
) {
    init {
        require(startDate <= endDateInclusive)
    }

    operator fun contains(date: LocalDate): Boolean = date in startDate..endDateInclusive
}

data class PlanAdherenceReport(
    val period: PlanAdherencePeriod,
    val plannedCompletions: Int,
    val skippedOccurrences: Int,
    val rescheduledOccurrences: Int,
    val manualCompletions: Int,
    val plannedOccurrences: Int,
) {
    val completedWorkouts: Int get() = plannedCompletions + manualCompletions
    val completionPercent: Int? get() = adherencePercent?.toInt()
    val adherencePercent: Double?
        get() = plannedOccurrences.takeIf { it > 0 }?.let {
            plannedCompletions * PERCENT_SCALE / it
        }
    val hasTrackedPlan: Boolean get() = plannedOccurrences > 0
    val hasAnyData: Boolean get() = hasTrackedPlan || manualCompletions > 0

    val plannedCount: Int get() = plannedCompletions
    val skippedCount: Int get() = skippedOccurrences
    val rescheduledCount: Int get() = rescheduledOccurrences
    val manualCount: Int get() = manualCompletions

    companion object {
        fun empty(period: PlanAdherencePeriod): PlanAdherenceReport = PlanAdherenceReport(
            period = period,
            plannedCompletions = 0,
            skippedOccurrences = 0,
            rescheduledOccurrences = 0,
            manualCompletions = 0,
            plannedOccurrences = 0,
        )
    }
}

/**
 * Calculates adherence from occurrence events rather than inferring intent
 * from workout names or templates. A planned occurrence is counted once even
 * if a retry writes the same event more than once; rescheduling never creates
 * a second occurrence. Completed sessions are an optional compatibility
 * source for history created before adherence events existed.
 */
object PlanAdherenceCalculator {
    fun calculate(
        events: List<PlanAdherenceEvent>,
        period: PlanAdherencePeriod,
    ): PlanAdherenceReport = calculateNormalized(events, period)

    fun calculate(
        events: List<PlanAdherenceEvent>,
        completedSessions: List<WorkoutSession>,
        period: PlanAdherencePeriod,
        timeZone: TimeZone = TimeZone.UTC,
    ): PlanAdherenceReport {
        val completedIds = completedSessions.filter { it.status == SessionStatus.COMPLETED }.mapTo(hashSetOf()) { it.sessionId }
        // Deleting a workout leaves its completion event in preferences; it no longer counts.
        val persisted = events.sanitizedPlanAdherenceEvents().filter { event ->
            event.sessionId == null || event.sessionId in completedIds || event.type !in COMPLETION_TYPES
        }
        val knownSessionIds = persisted.mapNotNullTo(hashSetOf()) { it.sessionId }
        val compatibilityEvents = completedSessions
            .asSequence()
            .filter { it.status == SessionStatus.COMPLETED && it.sessionId !in knownSessionIds }
            .map { session ->
                val date = session.startedAt.toLocalDateTime(timeZone).date
                val planId = session.planId
                if (planId == null) {
                    PlanAdherenceEvent.manualCompletion(
                        sessionId = session.sessionId,
                        date = date,
                        recordedAtEpochMillis = session.startedAt.toEpochMilliseconds(),
                    )
                } else {
                    PlanAdherenceEvent.plannedCompletion(
                        sessionId = session.sessionId,
                        planId = planId,
                        planDayIndex = 0,
                        date = date,
                        occurrenceDate = date,
                        recordedAtEpochMillis = session.startedAt.toEpochMilliseconds(),
                    ).copy(occurrenceId = "legacy:${session.sessionId}")
                }
            }
            .toList()
        return calculateNormalized(persisted + compatibilityEvents, period)
    }

    fun calculate(
        events: List<PlanAdherenceEvent>,
        startDate: LocalDate,
        endDateInclusive: LocalDate,
    ): PlanAdherenceReport = calculate(events, PlanAdherencePeriod(startDate, endDateInclusive))

    private fun calculateNormalized(
        events: List<PlanAdherenceEvent>,
        period: PlanAdherencePeriod,
    ): PlanAdherenceReport {
        val normalized = events.sanitizedPlanAdherenceEvents()
        val inPeriod = normalized.filter { event ->
            val date = when (event.type) {
                PlanAdherenceEventType.MANUAL_COMPLETION -> event.date
                else -> event.occurrenceDate ?: event.date
            }.toLocalDateOrNull()
            date != null && date in period
        }

        val plannedCompletionOccurrences = inPeriod
            .filter { it.type == PlanAdherenceEventType.PLANNED_COMPLETION }
            .mapTo(hashSetOf()) { it.occurrenceKey() }
        val skippedOccurrences = inPeriod
            .filter { it.type == PlanAdherenceEventType.SKIPPED_OCCURRENCE }
            .mapTo(hashSetOf()) { it.occurrenceKey() }
        val rescheduledOccurrences = inPeriod
            .filter { it.type == PlanAdherenceEventType.RESCHEDULED_OCCURRENCE }
            .mapTo(hashSetOf()) { it.occurrenceKey() }
        val manualCompletions = inPeriod
            .filter { it.type == PlanAdherenceEventType.MANUAL_COMPLETION }
            .mapTo(hashSetOf()) { it.sessionId ?: it.id }

        val plannedOccurrences = buildSet {
            addAll(plannedCompletionOccurrences)
            addAll(skippedOccurrences)
            addAll(rescheduledOccurrences)
        }
        return PlanAdherenceReport(
            period = period,
            plannedCompletions = plannedCompletionOccurrences.size,
            skippedOccurrences = skippedOccurrences.size,
            rescheduledOccurrences = rescheduledOccurrences.size,
            manualCompletions = manualCompletions.size,
            plannedOccurrences = plannedOccurrences.size,
        )
    }

    private fun PlanAdherenceEvent.occurrenceKey(): String =
        occurrenceId ?: listOf(planId, planDayIndex, occurrenceDate ?: date, type.name).joinToString(":")

    private fun String.toLocalDateOrNull(): LocalDate? =
        runCatching { LocalDate.parse(this) }.getOrNull()
}
