package app.kinetic.workout.ui.screens.home

import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeScreenDateTest {
    @Test
    fun `history card date uses the local calendar day`() {
        val lateEvening = Instant.parse("2026-10-12T03:30:00Z")

        assertEquals("Sun, Oct 11", formatDate(lateEvening, TimeZone.of("America/New_York")))
        assertEquals("Mon, Oct 12", formatDate(lateEvening, TimeZone.UTC))
    }

    @Test
    fun `history duration pads minutes after hours`() {
        assertEquals("1h 04m", formatHistoryDuration(64))
        assertEquals("52m", formatHistoryDuration(52))
    }
}
