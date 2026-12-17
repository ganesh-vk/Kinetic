package app.kinetic.workout.data.mapper

import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

class WorkoutPlanMapperTest {
    @Test
    fun plan_entities_round_trip_days() {
        val plan = WorkoutPlan(
            id = "plan-1",
            name = "Three Day Split",
            description = "Simple weekly plan",
            days = listOf(
                WorkoutPlanDay(dayNumber = 1, label = "Push", template = null),
                WorkoutPlanDay(dayNumber = 2, label = "Pull", template = null),
            ),
            createdAt = Instant.fromEpochMilliseconds(1_000),
            updatedAt = Instant.fromEpochMilliseconds(2_000),
            version = 2L,
            durationWeeks = 6,
            blockStartedOn = LocalDate(2026, 1, 5),
            deloadWeeks = setOf(3, 6),
            archivedAt = Instant.fromEpochMilliseconds(3_000),
        )

        val entity = plan.toEntity()
        val dayEntities = plan.days.map { it.toEntity(plan.id) }
        val result = entity.toDomain(dayEntities.map { it.toDomain(template = null) })

        assertEquals(plan, result)
    }

    @Test
    fun `periodic interval persists in existing column and legacy arrays remain fixed`() {
        val periodic = WorkoutPlan(id = "periodic", name = "Open", durationWeeks = null, periodicDeloadEveryWeeks = 4)
        val entity = periodic.toEntity()
        assertEquals("{\"mode\":\"periodic\",\"everyWeeks\":4}", entity.deloadWeeksJson)
        assertEquals(periodic, entity.toDomain(emptyList()))
        assertEquals(setOf(2, 4), entity.copy(durationWeeks = 4, deloadWeeksJson = "[2,4]").toDomain(emptyList()).deloadWeeks)
        assertEquals(null, entity.copy(deloadWeeksJson = "{\"mode\":\"periodic\",\"everyWeeks\":0}")
            .toDomain(emptyList()).periodicDeloadEveryWeeks)
    }
}
