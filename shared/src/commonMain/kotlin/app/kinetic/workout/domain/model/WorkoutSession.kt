package app.kinetic.workout.domain.model

import kotlin.time.Duration
import kotlin.time.Duration.Companion.ZERO
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable

/**
 * An exercise as it appears within a workout session,
 * combining the exercise definition with recorded sets.
 */
data class ExerciseInSession(
    val sessionExerciseId: Long = 0,
    val exercise: Exercise,
    val order: Int,
    val targetSets: Int = 3,
    val targetReps: Int? = null,
    val targetWeightKg: Double? = null,
    val restBetweenSets: Duration = ZERO,
    val notes: String? = null,
    val sets: List<RecordedSet> = emptyList(),
    /** Planned rows are template intent, not logged sets. */
    val plannedSetTargets: List<TemplateSetTarget> = emptyList(),
    /** Consecutive exercises sharing a value form a superset; null is ungrouped. */
    val supersetGroup: Int? = null,
)

/**
 * Status of a workout session.
 */
@Serializable
enum class SessionStatus {
    IN_PROGRESS,
    COMPLETED,
    DISCARDED,
}

interface PlanSession {
    val sessionId: String
    val planId: String?
    val startedAt: Instant
    val status: SessionStatus
}

data class CompletedPlanSession(
    override val sessionId: String,
    override val planId: String,
    override val startedAt: Instant,
) : PlanSession {
    override val status: SessionStatus get() = SessionStatus.COMPLETED
}

data class WorkoutActivity(val startedAt: Instant, val volumeKg: Double)

/**
 * A logged workout session with start/end times, recorded sets,
 * and optional link back to the template it was started from.
 *
 * Editing replaces the stored graph for [sessionId] and increments [version].
 * The version guards against concurrent edits; it does not retain revision history.
 */
data class WorkoutSession(
    override val sessionId: String,
    val templateId: String? = null,
    val templateNameSnapshot: String? = null,
    val name: String,
    val description: String? = null,
    val exercises: List<ExerciseInSession> = emptyList(),
    override val startedAt: Instant,
    val endedAt: Instant? = null,
    override val status: SessionStatus = SessionStatus.IN_PROGRESS,
    val notes: String? = null,
    val version: Long = 0,
    /** Plan this session was explicitly started from, or null for manual/imported history. */
    override val planId: String? = null,
    /** App-owned image references, separate from workout notes. */
    val photoUris: List<String> = emptyList(),
) : PlanSession {
    val actualDuration: Duration?
        get() = endedAt?.let { end -> (end.toEpochMilliseconds() - startedAt.toEpochMilliseconds()).milliseconds }
}
