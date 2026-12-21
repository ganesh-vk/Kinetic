package app.kinetic.workout.domain.model.preferences

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** The state transition that produced a plan-adherence record. */
@Serializable
enum class PlanAdherenceEventType {
    PLANNED_COMPLETION,
    SKIPPED_OCCURRENCE,
    /** Legacy: no longer recorded or counted, but old preferences and backups still contain it. */
    RESCHEDULED_OCCURRENCE,
    MANUAL_COMPLETION,
}

/**
 * A compact, local-date event used for adherence reporting.
 *
 * [date] is the date of the action (or completion). Each event is its own
 * occurrence. [occurrenceDate] and [targetDate] exist only on events recorded
 * when workouts had dates; they keep that history in its original month.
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
    val occurrenceDate: String? = null,
    val targetDate: String? = null,
) {
    companion object {
        fun plannedCompletion(
            sessionId: String,
            planId: String,
            planDayIndex: Int,
            date: LocalDate,
            recordedAtEpochMillis: Long,
        ): PlanAdherenceEvent = PlanAdherenceEvent(
            id = "completion:$sessionId",
            type = PlanAdherenceEventType.PLANNED_COMPLETION,
            date = date.toString(),
            recordedAtEpochMillis = recordedAtEpochMillis,
            planId = planId,
            planDayIndex = planDayIndex,
            sessionId = sessionId,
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

        /** A new identity per skip, so the same workout can be skipped repeatedly on one date. */
        @OptIn(ExperimentalUuidApi::class)
        fun skippedWorkout(
            planId: String,
            planDayIndex: Int,
            date: LocalDate,
            recordedAtEpochMillis: Long,
        ): PlanAdherenceEvent = PlanAdherenceEvent(
            id = "skip:${Uuid.random()}",
            type = PlanAdherenceEventType.SKIPPED_OCCURRENCE,
            date = date.toString(),
            recordedAtEpochMillis = recordedAtEpochMillis,
            planId = planId,
            planDayIndex = planDayIndex,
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

@Suppress("CyclomaticComplexMethod")
private fun PlanAdherenceEvent.sanitizedOrNull(): PlanAdherenceEvent? {
    if (recordedAtEpochMillis < 0L) return null
    val safeId = id.trim().take(MAX_EVENT_ID_LENGTH).takeIf { it.isNotBlank() } ?: return null
    val safeDate = canonicalDate(date) ?: return null
    val safeOccurrenceDate = occurrenceDate?.let(::canonicalDate)
    val safeTargetDate = targetDate?.let(::canonicalDate)
    val normalizedPlanId = planId?.trim()?.take(MAX_PROVENANCE_LENGTH)?.takeIf { it.isNotBlank() }
    val normalizedPlanDayIndex = planDayIndex?.takeIf { it in 0..MAX_PLAN_DAY_INDEX }
    val sanitized = copy(
        id = safeId,
        date = safeDate,
        planId = normalizedPlanId,
        planDayIndex = normalizedPlanDayIndex,
        sessionId = sessionId?.trim()?.take(MAX_PROVENANCE_LENGTH)?.takeIf { it.isNotBlank() },
        occurrenceDate = safeOccurrenceDate,
        targetDate = safeTargetDate,
    )
    val hasPlannedWorkout = sanitized.planId != null && sanitized.planDayIndex != null
    return when (sanitized.type) {
        PlanAdherenceEventType.MANUAL_COMPLETION -> sanitized.takeIf {
            it.sessionId != null && it.planId == null && it.planDayIndex == null &&
                it.occurrenceDate == null && it.targetDate == null
        }
        PlanAdherenceEventType.PLANNED_COMPLETION -> sanitized.takeIf {
            hasPlannedWorkout && it.sessionId != null && it.targetDate == null
        }
        PlanAdherenceEventType.SKIPPED_OCCURRENCE -> sanitized.takeIf {
            hasPlannedWorkout && it.sessionId == null && it.targetDate == null
        }
        PlanAdherenceEventType.RESCHEDULED_OCCURRENCE -> sanitized.takeIf {
            hasPlannedWorkout && it.sessionId == null && it.occurrenceDate != null && it.targetDate != null
        }
    }
}

private fun canonicalDate(value: String): String? =
    runCatching { LocalDate.parse(value.trim()).toString() }.getOrNull()
