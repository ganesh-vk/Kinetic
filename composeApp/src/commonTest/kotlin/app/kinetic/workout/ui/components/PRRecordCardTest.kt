package app.kinetic.workout.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone

class PRRecordCardTest {
    @Test
    fun `record date uses the local calendar day rather than UTC`() {
        val achievedAt = Instant.parse("2026-10-11T21:30:00Z")

        assertEquals("12 Oct 2026", formatRecordDate(achievedAt, TimeZone.of("Asia/Kolkata")))
        assertEquals("11 Oct 2026", formatRecordDate(achievedAt, TimeZone.of("America/New_York")))
    }
}
