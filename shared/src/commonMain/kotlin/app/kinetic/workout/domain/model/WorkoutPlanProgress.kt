package app.kinetic.workout.domain.model

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * The default block length used for newly created plans and backups that predate
 * duration support.
 */
const val DEFAULT_PLAN_DURATION_WEEKS = 8
private const val PERCENT_SCALE = 100L
private const val MAX_PERCENT = 100L

/**
 * A deterministic snapshot of a plan's completed-session progress.
 *
 * Progress is based only on completed sessions explicitly started from this
 * plan. An indefinite plan has no completion threshold and therefore can never
 * be marked complete.
 */
data class WorkoutPlanProgress(
    val completedSessions: Int,
    val expectedSessions: Long?,
    val completionPercent: Int?,
    val isComplete: Boolean,
    val attachedDayCount: Int,
    val durationWeeks: Int?,
    val currentWeek: Int? = null,
    val phase: WorkoutPlanPhase? = null,
    val blockStartedOn: LocalDate? = null,
    val isPastEnd: Boolean = false,
    val isArchived: Boolean = false,
) {
    val isIndefinite: Boolean
        get() = durationWeeks == null
}

/** Deterministic session-count position for a plan's current block. */
data class WorkoutPlanTimeline(
    val currentWeek: Int?,
    val totalWeeks: Int?,
    val phase: WorkoutPlanPhase?,
    val blockStartedOn: LocalDate?,
    val isPastEnd: Boolean,
    val isArchived: Boolean,
)

/**
 * Calculates a timeline using the persisted block start. Plans written before lifecycle
 * fields existed use the first explicitly plan-linked session as a read-only fallback;
 * template names or template IDs alone never start a block.
 *
 * A week only advances once all of its attached days are completed, so missed or late
 * sessions push the schedule (and any deload week) back instead of skipping training.
 * [before] limits the count to sessions started earlier, giving the week a session belongs to.
 */
fun calculateWorkoutPlanTimeline(
    plan: WorkoutPlan,
    plannedSessions: List<PlanSession> = emptyList(),
    today: LocalDate,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
    before: Instant? = null,
): WorkoutPlanTimeline {
    val startDate = plan.blockStartedOn ?: plannedSessions
        .asSequence()
        .filter { session ->
            session.planId == plan.id &&
                session.status != SessionStatus.DISCARDED &&
                session.startedAt >= plan.createdAt
        }
        .map { session -> session.startedAt.toLocalDateTime(timeZone).date }
        .filter { date -> date <= today }
        .minOrNull()
    val totalWeeks = plan.durationWeeks
    val sessionsPerWeek = plan.days.count { it.template != null }
    if (startDate == null || sessionsPerWeek == 0 || (totalWeeks == null && plan.periodicDeloadEveryWeeks == null)) {
        return WorkoutPlanTimeline(
            currentWeek = null,
            totalWeeks = totalWeeks,
            phase = null,
            blockStartedOn = startDate,
            isPastEnd = false,
            isArchived = plan.isArchived,
        )
    }

    val completed = plannedSessions
        .asSequence()
        .filter { session ->
            session.status == SessionStatus.COMPLETED &&
                session.planId == plan.id &&
                session.startedAt >= plan.createdAt &&
                (before == null || session.startedAt < before) &&
                session.startedAt.toLocalDateTime(timeZone).date.let { it >= startDate && it <= today }
        }
        .distinctBy { it.sessionId }
        .count()
    val rawWeek = completed / sessionsPerWeek + 1
    val currentWeek = totalWeeks?.let { rawWeek.coerceIn(1, it) } ?: rawWeek
    return WorkoutPlanTimeline(
        currentWeek = currentWeek,
        totalWeeks = totalWeeks,
        phase = workoutPlanPhase(plan, currentWeek),
        blockStartedOn = startDate,
        isPastEnd = totalWeeks != null && completed.toLong() >= totalWeeks.toLong() * sessionsPerWeek,
        isArchived = plan.isArchived,
    )
}

/**
 * Completed sessions of [plan]'s current block that fell in a deload week, in one sorted pass.
 * Matches [calculateWorkoutPlanTimeline] with `before` set to each session's start.
 */
fun deloadSessionIds(plan: WorkoutPlan, sessions: List<WorkoutSession>, timeZone: TimeZone): Set<String> {
    val sessionsPerWeek = plan.days.count { it.template != null }
    if (sessionsPerWeek == 0 || (plan.deloadWeeks.isEmpty() && plan.periodicDeloadEveryWeeks == null)) return emptySet()
    val planSessions = sessions.filter { it.planId == plan.id && it.startedAt >= plan.createdAt }
    val startDate = plan.blockStartedOn ?: planSessions
        .filter { it.status != SessionStatus.DISCARDED }
        .minOfOrNull { it.startedAt.toLocalDateTime(timeZone).date }
        ?: return emptySet()
    if (plan.durationWeeks == null && plan.periodicDeloadEveryWeeks == null) return emptySet()
    return planSessions
        .asSequence()
        .filter { it.status == SessionStatus.COMPLETED && it.startedAt.toLocalDateTime(timeZone).date >= startDate }
        .distinctBy { it.sessionId }
        .sortedWith(compareBy<WorkoutSession> { it.startedAt }.thenBy { it.sessionId })
        .filterIndexed { index, _ ->
            val week = (index / sessionsPerWeek + 1).let { week -> plan.durationWeeks?.let { week.coerceAtMost(it) } ?: week }
            workoutPlanPhase(plan, week) == WorkoutPlanPhase.DELOAD
        }
        .mapTo(mutableSetOf()) { it.sessionId }
}

/** Deload sessions across every plan, so comparisons can leave them out. */
fun deloadSessionIds(plans: List<WorkoutPlan>, sessions: List<WorkoutSession>, timeZone: TimeZone): Set<String> =
    plans.flatMapTo(mutableSetOf()) { deloadSessionIds(it, sessions, timeZone) }

/** The phase of a one-based block week under the plan's fixed or periodic deload schedule. */
fun workoutPlanPhase(plan: WorkoutPlan, week: Int): WorkoutPlanPhase =
    if (plan.periodicDeloadEveryWeeks?.let { week % it == 0 } == true || week in plan.deloadWeeks) {
        WorkoutPlanPhase.DELOAD
    } else {
        WorkoutPlanPhase.TRAINING
    }

fun calculateWorkoutPlanProgress(
    plan: WorkoutPlan,
    completedSessions: List<PlanSession>,
    now: Instant = Clock.System.now(),
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): WorkoutPlanProgress {
    val today = now.toLocalDateTime(timeZone).date
    val timeline = calculateWorkoutPlanTimeline(plan, completedSessions, today, timeZone)
    val blockStart = timeline.blockStartedOn
    val completedPlannedSessions = completedSessions
        .asSequence()
        .filter { session ->
            session.status == SessionStatus.COMPLETED &&
                session.planId == plan.id &&
                session.startedAt >= plan.createdAt &&
                session.startedAt <= now &&
                (blockStart == null || session.startedAt.toLocalDateTime(timeZone).date >= blockStart)
        }
        .distinctBy { it.sessionId }
        .count()
    val attachedDayCount = plan.days.count { it.template != null }
    val expectedSessions = plan.durationWeeks
        ?.takeIf { attachedDayCount > 0 }
        ?.let { weeks -> weeks.toLong() * attachedDayCount.toLong() }
    val completionPercent = expectedSessions
        ?.takeIf { it > 0L }
        ?.let { expected ->
            ((completedPlannedSessions.toLong() * PERCENT_SCALE) / expected)
                .coerceIn(0L, MAX_PERCENT)
                .toInt()
        }
    return WorkoutPlanProgress(
        completedSessions = completedPlannedSessions,
        expectedSessions = expectedSessions,
        completionPercent = completionPercent,
        isComplete = !plan.isArchived && expectedSessions != null && expectedSessions > 0L &&
            (completedPlannedSessions.toLong() >= expectedSessions ||
                (plan.blockStartedOn != null && timeline.isPastEnd)),
        attachedDayCount = attachedDayCount,
        durationWeeks = plan.durationWeeks,
        currentWeek = timeline.currentWeek,
        phase = timeline.phase,
        blockStartedOn = timeline.blockStartedOn,
        isPastEnd = timeline.isPastEnd,
        isArchived = timeline.isArchived,
    )
}
