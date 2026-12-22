package app.kinetic.workout.domain.model

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

private const val MAX_PLAN_DAYS = 7
private const val MIN_DAY_NUMBER = 1

/**
 * A single workout slot within a workout plan.
 */
data class WorkoutPlanDay(
    val dayNumber: Int,
    val label: String? = null,
    val template: WorkoutTemplate? = null,
)

/**
 * An ordered list of workouts, max 7.
 */
data class WorkoutPlan(
    val id: String,
    val name: String,
    val description: String? = null,
    val days: List<WorkoutPlanDay> = emptyList(),
    val createdAt: Instant = Clock.System.now(),
    val updatedAt: Instant = Clock.System.now(),
    val version: Long = 0,
    /** Positive block length in weeks, or null for an explicit indefinite plan. */
    val durationWeeks: Int? = DEFAULT_PLAN_DURATION_WEEKS,
    /** Local date on which the current block began. [createdAt] remains immutable. */
    val blockStartedOn: LocalDate? = null,
    /** Selected one-based weeks in a finite block. */
    val deloadWeeks: Set<Int> = emptySet(),
    /** Deload every Nth week from the block start; null selects fixed weeks instead. */
    val periodicDeloadEveryWeeks: Int? = null,
    /** Non-null when the plan was explicitly archived by the user. */
    val archivedAt: Instant? = null,
) {
    init {
        require(durationWeeks == null || durationWeeks > 0) {
            "WorkoutPlan duration must be a positive week count or indefinite"
        }
    }
    init {
        require(days.size <= MAX_PLAN_DAYS) {
            "WorkoutPlan can have at most $MAX_PLAN_DAYS workouts, got ${days.size}"
        }
        require(days.map { it.dayNumber } == days.indices.map { it + MIN_DAY_NUMBER }) {
            "Workout numbers must be contiguous and start at $MIN_DAY_NUMBER"
        }
    }
    init {
        require(deloadWeeks.size == deloadWeeks.distinct().size) {
            "WorkoutPlan deload weeks must be unique"
        }
        require(deloadWeeks.all { week -> week > 0 && (durationWeeks == null || week <= durationWeeks) }) {
            "WorkoutPlan deload weeks must be positive and fit within the plan duration"
        }
        require(periodicDeloadEveryWeeks == null || periodicDeloadEveryWeeks > 0) {
            "WorkoutPlan periodic deload interval must be positive"
        }
        require(periodicDeloadEveryWeeks == null || deloadWeeks.isEmpty()) {
            "WorkoutPlan deload schedule must be fixed or periodic"
        }
    }

    val isArchived: Boolean
        get() = archivedAt != null
}

/** A calendar week within a finite block, or the currently active phase. */
@Serializable
enum class WorkoutPlanPhase {
    TRAINING,
    DELOAD,
}

/** Assigns legal day numbers by list order without changing labels or templates. */
fun List<WorkoutPlanDay>.renumberContiguously(): List<WorkoutPlanDay> =
    mapIndexed { index, day -> day.copy(dayNumber = index + MIN_DAY_NUMBER) }
