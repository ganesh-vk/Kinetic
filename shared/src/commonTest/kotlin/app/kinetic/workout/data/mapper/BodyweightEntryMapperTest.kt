package app.kinetic.workout.data.mapper

import app.kinetic.workout.domain.model.BodyweightEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.Instant

class BodyweightEntryMapperTest {
    @Test
    fun bodyweight_entry_round_trips_through_entity() {
        val entry = BodyweightEntry(
            id = "bodyweight-1",
            recordedAt = Instant.fromEpochMilliseconds(1_000),
            weightKg = 82.5,
            notes = "Morning weight",
            isEmptyStomach = true,
        )

        val result = entry.toEntity().toDomain()

        assertEquals(entry, result)
    }
}
