package app.kinetic.workout.data.importer

import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.validationError
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Writes Kinetic's documented, Hevy-compatible workout-history format. */
class HevyCsvExporter {
    fun export(
        sessions: List<WorkoutSession>,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): String {
        require(sessions.isNotEmpty()) { "No completed workouts are available to export." }
        val hasBodyweight = sessions.any { session -> session.exercises.any { occurrence -> occurrence.sets.any { it.bodyweightKg != null } } }

        val rows = sessions.flatMap { session ->
            require(session.status == SessionStatus.COMPLETED && session.endedAt != null) {
                "Only completed workouts can be exported."
            }
            require(session.name.isNotBlank()) { "A completed workout is missing its name." }
            require(session.endedAt >= session.startedAt) { "A completed workout has an invalid end time." }
            require(session.exercises.flatMap { it.sets }.sumOf { (it.weightKg ?: 0.0) * it.reps }.isFinite()) {
                "A completed workout contains invalid volume."
            }

            session.exercises.flatMapIndexed { exerciseIndex, exercise ->
                require(exercise.exercise.name.isNotBlank()) { "A completed workout is missing an exercise name." }
                exercise.sets.mapIndexed { index, set ->
                    require(set.validationError(exercise.exercise.trackingType, requireCompleteValues = false) == null) {
                        "A completed workout contains an invalid set."
                    }

                    listOf(
                        session.name,
                        formatDate(session.startedAt, timeZone),
                        formatDate(session.endedAt, timeZone),
                        session.description.orEmpty(),
                        exercise.exercise.name,
                        "", // superset_id stays blank; the column is kept for Hevy compatibility.
                        exercise.notes.orEmpty(),
                        index.toString(),
                        set.setType.toHevyValue(),
                        set.weightKg?.toString().orEmpty(),
                        set.reps.toString(),
                        set.distanceMeters?.div(1_000.0)?.toString().orEmpty(),
                        set.duration?.inWholeSeconds?.toString().orEmpty(),
                        set.rpe?.toString().orEmpty(),
                        session.sessionId,
                        exerciseIndex.toString(),
                    ) + if (hasBodyweight) listOf(set.bodyweightKg?.toString().orEmpty()) else emptyList()
                }
            }
        }

        require(rows.isNotEmpty()) { "No logged sets are available to export." }
        return buildString {
            appendLine((HEADER + if (hasBodyweight) listOf("bodyweight_kg") else emptyList()).joinToString(",") { it.toCsvField() })
            rows.forEach { row -> appendLine(row.joinToString(",") { it.toCsvField() }) }
        }
    }

    private fun formatDate(
        instant: kotlinx.datetime.Instant,
        timeZone: TimeZone,
    ): String {
        val local = instant.toLocalDateTime(timeZone)
        val month = MONTHS[local.monthNumber - 1]
        return "${local.dayOfMonth} $month ${local.year}, ${local.hour.pad2()}:${local.minute.pad2()}"
    }

    private fun Int.pad2(): String = toString().padStart(2, '0')

    private fun String.toCsvField(): String = "\"${replace("\"", "\"\"")}\""

    private fun SetType.toHevyValue(): String = when (this) {
        SetType.Normal -> "normal"
        SetType.Warmup -> "warmup"
        SetType.Drop -> "dropset"
        SetType.Failure -> "failure"
        // Hevy has no PR type; the Kinetic importer accepts this extension for round trips.
        SetType.PR -> "pr"
    }

    private companion object {
        val HEADER = listOf(
            "title",
            "start_time",
            "end_time",
            "description",
            "exercise_title",
            "superset_id",
            "exercise_notes",
            "set_index",
            "set_type",
            "weight_kg",
            "reps",
            "distance_km",
            "duration_seconds",
            "rpe",
            // Optional Kinetic column; unknown columns are ignored by other CSV readers.
            "session_id",
            "exercise_index",
        )
        val MONTHS = listOf(
            "Jan",
            "Feb",
            "Mar",
            "Apr",
            "May",
            "Jun",
            "Jul",
            "Aug",
            "Sep",
            "Oct",
            "Nov",
            "Dec",
        )
    }
}
