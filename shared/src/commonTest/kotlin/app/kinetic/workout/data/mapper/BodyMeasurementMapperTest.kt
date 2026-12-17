package app.kinetic.workout.data.mapper

import app.kinetic.workout.data.local.entity.MeasurementCheckInEntity
import app.kinetic.workout.data.local.entity.MeasurementValueEntity
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class BodyMeasurementMapperTest {
    @Test
    fun `check-in mapping preserves timestamp note definition and canonical value`() {
        val entity = MeasurementCheckInEntity("check-in", Instant.parse("2026-01-01T08:30:00Z"), "morning")
        val value = MeasurementValueEntity("check-in", "waist", 81.28)

        val domain = entity.toDomain(listOf(value))

        assertEquals(entity.recordedAt, domain.recordedAt)
        assertEquals("morning", domain.notes)
        assertEquals("waist", domain.values.single().definitionId)
        assertEquals(81.28, domain.values.single().valueCm)
        assertEquals(listOf(value), domain.toValueEntities())
    }
}
