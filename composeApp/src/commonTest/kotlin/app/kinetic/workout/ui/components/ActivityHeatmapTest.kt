package app.kinetic.workout.ui.components

import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import kotlin.test.Test
import kotlin.test.assertEquals

class ActivityHeatmapTest {

    @Test
    fun `weekdayHeadersFor produces correct labels based on first day of week`() {
        val mondayHeaders = weekdayHeadersFor(FirstDayOfWeek.MONDAY)
        assertEquals(listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"), mondayHeaders)

        val sundayHeaders = weekdayHeadersFor(FirstDayOfWeek.SUNDAY)
        assertEquals(listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"), sundayHeaders)

        val saturdayHeaders = weekdayHeadersFor(FirstDayOfWeek.SATURDAY)
        assertEquals(listOf("Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri"), saturdayHeaders)
    }

    @Test
    fun `getDaysInMonth returns correct days across leap and non-leap years`() {
        // Leap years
        assertEquals(29, getDaysInMonth(2024, 2))
        assertEquals(29, getDaysInMonth(2000, 2))

        // Non-leap years
        assertEquals(28, getDaysInMonth(2023, 2))
        assertEquals(28, getDaysInMonth(2025, 2))
        assertEquals(28, getDaysInMonth(1900, 2))

        // 31-day months
        assertEquals(31, getDaysInMonth(2026, 1))
        assertEquals(31, getDaysInMonth(2026, 3))
        assertEquals(31, getDaysInMonth(2026, 5))
        assertEquals(31, getDaysInMonth(2026, 7))
        assertEquals(31, getDaysInMonth(2026, 8))
        assertEquals(31, getDaysInMonth(2026, 10))
        assertEquals(31, getDaysInMonth(2026, 12))

        // 30-day months
        assertEquals(30, getDaysInMonth(2026, 4))
        assertEquals(30, getDaysInMonth(2026, 6))
        assertEquals(30, getDaysInMonth(2026, 9))
        assertEquals(30, getDaysInMonth(2026, 11))
    }
}
