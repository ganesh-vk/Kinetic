package app.kinetic.workout.data.local.dao

import androidx.room.Embedded
import androidx.room.Relation
import app.kinetic.workout.data.local.entity.PlanDayEntity
import app.kinetic.workout.data.local.entity.WorkoutPlanEntity
import app.kinetic.workout.data.local.entity.WorkoutTemplateEntity
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.domain.model.WorkoutPlan

data class PlanReadGraph(
    @Embedded val plan: WorkoutPlanEntity,
    @Relation(parentColumn = "id", entityColumn = "plan_id", entity = PlanDayEntity::class)
    val days: List<PlanDayReadGraph>,
)

data class PlanDayReadGraph(
    @Embedded val day: PlanDayEntity,
    @Relation(parentColumn = "template_id", entityColumn = "id", entity = WorkoutTemplateEntity::class)
    val template: TemplateReadGraph?,
)

fun PlanReadGraph.toDomain(): WorkoutPlan = plan.toDomain(
    days.sortedBy { it.day.dayNumber }.map { it.day.toDomain(it.template?.toDomain()) },
)
