package app.kinetic.workout.data.local.dao

import androidx.room.Embedded
import androidx.room.Relation
import app.kinetic.workout.data.local.entity.ExerciseEntity
import app.kinetic.workout.data.local.entity.TemplateExerciseEntity
import app.kinetic.workout.data.local.entity.TemplateSetTargetEntity
import app.kinetic.workout.data.local.entity.WorkoutTemplateEntity
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.domain.model.WorkoutTemplate

data class TemplateReadGraph(
    @Embedded val template: WorkoutTemplateEntity,
    @Relation(parentColumn = "id", entityColumn = "template_id", entity = TemplateExerciseEntity::class)
    val exercises: List<TemplateExerciseReadGraph>,
    @Relation(parentColumn = "id", entityColumn = "template_id")
    val setTargets: List<TemplateSetTargetEntity>,
)

data class TemplateExerciseReadGraph(
    @Embedded val templateExercise: TemplateExerciseEntity,
    @Relation(parentColumn = "exercise_id", entityColumn = "id")
    val exercise: ExerciseEntity,
)

fun TemplateReadGraph.toDomain(): WorkoutTemplate = template.toDomain(
    exercises.sortedBy { it.templateExercise.exerciseOrder }.map { graph ->
        graph.templateExercise.toDomain(
            exercise = graph.exercise.toDomain(),
            setTargets = setTargets.filter { it.exerciseOrder == graph.templateExercise.exerciseOrder }
                .sortedBy { it.setOrder }.map { it.toDomain() },
        )
    },
)
