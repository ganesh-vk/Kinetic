package app.kinetic.workout.ui.screens.history

import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoricWorkoutEditorScreenDateTest {
    @Test
    fun `workout date button uses the local calendar day`() {
        val morning = Instant.parse("2026-10-11T22:00:00Z")

        assertEquals("12/10/26", formatDate(morning, TimeZone.of("Australia/Sydney")))
        assertEquals("11/10/26", formatDate(morning, TimeZone.UTC))
    }
}
