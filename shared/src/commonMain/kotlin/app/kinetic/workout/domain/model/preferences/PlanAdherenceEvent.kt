package app.kinetic.workout.domain.model.preferences

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/** The state transition that produced a plan-adherence record. */
@Serializable
enum class PlanAdherenceEventType {
    PLANNED_COMPLETION,
    SKIPPED_OCCURRENCE,
    RESCHEDULED_OCCURRENCE,
    MANUAL_COMPLETION,
}

/**
 * A compact, local-date event used for adherence reporting.
 *
 * [date] is the date of the action (or completion). [occurrenceDate] is the
 * original planned slot, when the event belongs to a planned occurrence.
 * Keeping both makes a reschedule across a month boundary reportable without
 * changing the occurrence identity.
 */
@Serializable
data class PlanAdherenceEvent(
    val id: String,
    val type: PlanAdherenceEventType,
    val date: String,
    val recordedAtEpochMillis: Long,
    val planId: String? = null,
    val planDayIndex: Int? = null,
    val sessionId: String? = null,
    val occurrenceId: String? = null,
    val occurrenceDate: String? = null,
    val targetDate: String? = null,
) {
    companion object {
        fun plannedCompletion(
            sessionId: String,
            planId: String,
            planDayIndex: Int,
            date: LocalDate,
            occurrenceDate: LocalDate,
            recordedAtEpochMillis: Long,
        ): PlanAdherenceEvent = PlanAdherenceEvent(
            id = "completion:$sessionId",
            type = PlanAdherenceEventType.PLANNED_COMPLETION,
            date = date.toString(),
            recordedAtEpochMillis = recordedAtEpochMillis,
            planId = planId,
            planDayIndex = planDayIndex,
            sessionId = sessionId,
            occurrenceId = occurrenceKey(planId, planDayIndex, occurrenceDate),
            occurrenceDate = occurrenceDate.toString(),
        )

        fun manualCompletion(
            sessionId: String,
            date: LocalDate,
            recordedAtEpochMillis: Long,
        ): PlanAdherenceEvent = PlanAdherenceEvent(
            id = "completion:$sessionId",
            type = PlanAdherenceEventType.MANUAL_COMPLETION,
            date = date.toString(),
            recordedAtEpochMillis = recordedAtEpochMillis,
            sessionId = sessionId,
        )

        fun skippedOccurrence(
            planId: String,
            planDayIndex: Int,
            occurrenceDate: LocalDate,
            recordedAtEpochMillis: Long,
        ): PlanAdherenceEvent = PlanAdherenceEvent(
            id = "skip:${occurrenceKey(planId, planDayIndex, occurrenceDate)}",
            type = PlanAdherenceEventType.SKIPPED_OCCURRENCE,
            date = occurrenceDate.toString(),
            recordedAtEpochMillis = recordedAtEpochMillis,
            planId = planId,
            planDayIndex = planDayIndex,
            occurrenceId = occurrenceKey(planId, planDayIndex, occurrenceDate),
            occurrenceDate = occurrenceDate.toString(),
        )

        fun rescheduledOccurrence(
            planId: String,
            planDayIndex: Int,
            occurrenceDate: LocalDate,
            targetDate: LocalDate,
            recordedAtEpochMillis: Long,
        ): PlanAdherenceEvent = PlanAdherenceEvent(
            id = "reschedule:${occurrenceKey(planId, planDayIndex, occurrenceDate)}",
            type = PlanAdherenceEventType.RESCHEDULED_OCCURRENCE,
            date = targetDate.toString(),
            recordedAtEpochMillis = recordedAtEpochMillis,
            planId = planId,
            planDayIndex = planDayIndex,
            occurrenceId = occurrenceKey(planId, planDayIndex, occurrenceDate),
            occurrenceDate = occurrenceDate.toString(),
            targetDate = targetDate.toString(),
        )
    }
}

const val MAX_PLAN_ADHERENCE_EVENTS: Int = 512

private const val MAX_EVENT_ID_LENGTH = 160
private const val MAX_PROVENANCE_LENGTH = 120
private const val MAX_PLAN_DAY_INDEX = 6

/**
 * Normalizes imported/legacy preference records before they are used or
 * persisted. Invalid dates and empty identifiers are ignored, while the
 * newest record for an id wins. The cap keeps the serialized user row small.
 */
fun List<PlanAdherenceEvent>.sanitizedPlanAdherenceEvents(): List<PlanAdherenceEvent> {
    val byId = linkedMapOf<String, PlanAdherenceEvent>()
    for (raw in this) {
        val event = raw.sanitizedOrNull() ?: continue
        byId[event.id] = event
    }
    return byId.values
        .sortedWith(compareBy<PlanAdherenceEvent> { it.recordedAtEpochMillis }.thenBy { it.id })
        .takeLast(MAX_PLAN_ADHERENCE_EVENTS)
}

/** Appends one event idempotently, replacing an earlier retry of the same id. */
fun WorkoutPreferences.withPlanAdherenceEvent(event: PlanAdherenceEvent): WorkoutPreferences {
    val existing = planAdherenceEvents.filterNot { it.id == event.id }
    return copy(planAdherenceEvents = (existing + event).sanitizedPlanAdherenceEvents())
}

/**
 * Resolves a moved schedule date back to the stable original occurrence identity.
 * This keeps a reschedule and its eventual completion in one adherence denominator slot,
 * including after process recreation when only preferences remain.
 */
fun WorkoutPreferences.originalOccurrenceDate(
    planId: String,
    planDayIndex: Int,
    scheduledDate: LocalDate,
): LocalDate = planAdherenceEvents
    .sanitizedPlanAdherenceEvents()
    .asReversed()
    .firstOrNull { event ->
        event.type == PlanAdherenceEventType.RESCHEDULED_OCCURRENCE &&
            event.planId == planId &&
            event.planDayIndex == planDayIndex &&
            event.targetDate == scheduledDate.toString()
    }
    ?.occurrenceDate
    ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    ?: scheduledDate

private fun occurrenceKey(planId: String, planDayIndex: Int, date: LocalDate): String =
    "$planId:$planDayIndex:$date"

@Suppress("CyclomaticComplexMethod")
private fun PlanAdherenceEvent.sanitizedOrNull(): PlanAdherenceEvent? {
    if (recordedAtEpochMillis < 0L) return null
    val safeId = id.trim().take(MAX_EVENT_ID_LENGTH).takeIf { it.isNotBlank() } ?: return null
    val safeDate = canonicalDate(date) ?: return null
    val safeOccurrenceDate = occurrenceDate?.let(::canonicalDate)
    val safeTargetDate = targetDate?.let(::canonicalDate)
    val normalizedPlanId = planId?.trim()?.take(MAX_PROVENANCE_LENGTH)?.takeIf { it.isNotBlank() }
    val normalizedPlanDayIndex = planDayIndex?.takeIf { it in 0..MAX_PLAN_DAY_INDEX }
    val canonicalOccurrenceId = if (
        type != PlanAdherenceEventType.MANUAL_COMPLETION &&
        normalizedPlanId != null && normalizedPlanDayIndex != null && safeOccurrenceDate != null
    ) {
        "$normalizedPlanId:$normalizedPlanDayIndex:$safeOccurrenceDate"
    } else {
        null
    }
    val sanitized = copy(
        id = safeId,
        date = safeDate,
        planId = normalizedPlanId,
        planDayIndex = normalizedPlanDayIndex,
        sessionId = sessionId?.trim()?.take(MAX_PROVENANCE_LENGTH)?.takeIf { it.isNotBlank() },
        occurrenceId = canonicalOccurrenceId,
        occurrenceDate = safeOccurrenceDate,
        targetDate = safeTargetDate,
    )
    val hasPlannedOccurrence = sanitized.planId != null &&
        sanitized.planDayIndex != null &&
        sanitized.occurrenceDate != null
    return when (sanitized.type) {
        PlanAdherenceEventType.MANUAL_COMPLETION -> sanitized.takeIf {
            it.sessionId != null && it.planId == null && it.planDayIndex == null &&
                it.occurrenceId == null && it.occurrenceDate == null && it.targetDate == null
        }
        PlanAdherenceEventType.PLANNED_COMPLETION -> sanitized.takeIf {
            hasPlannedOccurrence && it.sessionId != null && it.targetDate == null
        }
        PlanAdherenceEventType.SKIPPED_OCCURRENCE -> sanitized.takeIf {
            hasPlannedOccurrence && it.sessionId == null && it.targetDate == null
        }
        PlanAdherenceEventType.RESCHEDULED_OCCURRENCE -> sanitized.takeIf {
            hasPlannedOccurrence && it.sessionId == null && it.targetDate != null
        }
    }
}

private fun canonicalDate(value: String): String? =
    runCatching { LocalDate.parse(value.trim()).toString() }.getOrNull()
