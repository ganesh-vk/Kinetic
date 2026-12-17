package app.kinetic.workout.ui.components

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class ScrollableDatePickerTest {

    @Test
    fun `date selection preserves a leap day`() {
        assertEquals(LocalDate(2024, 2, 29), dateForPickerSelection(2024, 2, 29))
    }

    @Test
    fun `date selection clamps a day when the selected year is not a leap year`() {
        assertEquals(LocalDate(2023, 2, 28), dateForPickerSelection(2023, 2, 29))
    }

    @Test
    fun `wheel snapping uses pixels rather than dp`() {
        assertEquals(10, wheelSelectionIndex(10, 70, 144f, 31))
        assertEquals(11, wheelSelectionIndex(10, 73, 144f, 31))
    }

    @Test
    fun `wheel snapping clamps at both year boundaries`() {
        assertEquals(0, wheelSelectionIndex(0, 0, 144f, 87))
        assertEquals(86, wheelSelectionIndex(86, 0, 144f, 87))
        assertEquals(86, wheelSelectionIndex(85, 100, 144f, 87))
    }

    @Test
    fun `stored years outside the picker range match the displayed boundary`() {
        assertEquals(1940, normalizedPickerYear(1930, 2026))
        assertEquals(2026, normalizedPickerYear(2030, 2026))
    }
}
