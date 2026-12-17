package app.kinetic.workout.data.mapper

import app.kinetic.workout.data.local.entity.PlanDayEntity
import app.kinetic.workout.data.local.entity.WorkoutPlanEntity
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.renumberContiguously

fun WorkoutPlanEntity.toDomain(days: List<WorkoutPlanDay>): WorkoutPlan {
    val (fixedWeeks, periodicWeeks) = runCatching { decodePlanDeloadSchedule(deloadWeeksJson, durationWeeks) }
        .getOrDefault(emptySet<Int>() to null)
    return WorkoutPlan(
        id = id,
        name = name,
        description = description,
        durationWeeks = durationWeeks,
        blockStartedOn = blockStartedOn,
        deloadWeeks = fixedWeeks,
        periodicDeloadEveryWeeks = periodicWeeks,
        archivedAt = archivedAt,
        days = days.renumberContiguously(),
        createdAt = createdAt,
        updatedAt = updatedAt,
        version = version,
    )
}

fun WorkoutPlan.toEntity(): WorkoutPlanEntity =
    WorkoutPlanEntity(
        id = id,
        name = name,
        description = description,
        durationWeeks = durationWeeks,
        createdAt = createdAt,
        updatedAt = updatedAt,
        version = version,
        blockStartedOn = blockStartedOn,
        deloadWeeksJson = encodePlanDeloadSchedule(deloadWeeks, periodicDeloadEveryWeeks),
        archivedAt = archivedAt,
    )

fun PlanDayEntity.toDomain(template: WorkoutTemplate?): WorkoutPlanDay =
    WorkoutPlanDay(
        dayNumber = dayNumber,
        label = label,
        template = template,
    )

fun WorkoutPlanDay.toEntity(planId: String): PlanDayEntity =
    PlanDayEntity(
        planId = planId,
        dayNumber = dayNumber,
        label = label,
        templateId = template?.id,
    )
