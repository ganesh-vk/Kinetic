package app.kinetic.workout.data.mapper

import app.kinetic.workout.domain.model.SessionSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlinx.datetime.Instant

class SessionSummaryMapperTest {
    private val now = Instant.fromEpochMilliseconds(1_000)

    @Test
    fun summary_round_trips_through_entity() {
        val summary =
            SessionSummary(
                sessionId = "session-1",
                totalSets = 15,
                completedSets = 12,
                totalVolumeKg = 5000.0,
                duration = 45.minutes,
                personalRecordsHit = 2,
                startedAt = now,
                completedAt = now + 45.minutes,
            )

        val restored = summary.toEntity().toDomain()

        assertEquals(summary, restored)
    }

    @Test
    fun summary_round_trip_preserves_null_duration() {
        val summary =
            SessionSummary(
                sessionId = "session-1",
                totalSets = 5,
                completedSets = 5,
                totalVolumeKg = 1000.0,
                duration = null,
                personalRecordsHit = 0,
                startedAt = now,
                completedAt = now,
            )

        val restored = summary.toEntity().toDomain()

        assertNull(restored.duration)
    }
}
