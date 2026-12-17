package app.kinetic.workout.data.local.dao

import androidx.room.Embedded
import androidx.room.Relation
import app.kinetic.workout.data.local.entity.ExerciseEntity
import app.kinetic.workout.data.local.entity.RecordedSetEntity
import app.kinetic.workout.data.local.entity.SessionExerciseEntity
import app.kinetic.workout.data.local.entity.SessionPlannedSetTargetEntity
import app.kinetic.workout.data.local.entity.WorkoutSessionEntity
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.WorkoutSession

data class SessionReadGraph(
    @Embedded val session: WorkoutSessionEntity,
    @Relation(parentColumn = "session_id", entityColumn = "session_id", entity = SessionExerciseEntity::class)
    val exercises: List<SessionExerciseReadGraph>,
)

data class SessionExerciseReadGraph(
    @Embedded val sessionExercise: SessionExerciseEntity,
    @Relation(parentColumn = "exercise_id", entityColumn = "id")
    val exercise: ExerciseEntity,
    @Relation(parentColumn = "id", entityColumn = "session_exercise_id")
    val sets: List<RecordedSetEntity>,
    @Relation(parentColumn = "id", entityColumn = "session_exercise_id")
    val plannedSetTargets: List<SessionPlannedSetTargetEntity>,
)

fun SessionReadGraph.toDomain(
    exerciseCache: MutableMap<String, Exercise>? = null,
): WorkoutSession = session.toDomain(
    exercises.sortedBy { it.sessionExercise.exerciseOrder }.map { graph ->
        val exercise = exerciseCache?.getOrPut(graph.exercise.id) { graph.exercise.toDomain() }
            ?: graph.exercise.toDomain()
        graph.sessionExercise.toDomain(
            exercise = exercise,
            sets = graph.sets.sortedBy { it.setOrder }.map { it.toDomain() },
            plannedSetTargets = graph.plannedSetTargets.sortedBy { it.setOrder }.map { it.toDomain() },
        )
    },
)

fun List<SessionReadGraph>.toDomainList(): List<WorkoutSession> {
    if (isEmpty()) return emptyList()
    val exerciseCache = HashMap<String, Exercise>()
    return map { it.toDomain(exerciseCache) }
}
