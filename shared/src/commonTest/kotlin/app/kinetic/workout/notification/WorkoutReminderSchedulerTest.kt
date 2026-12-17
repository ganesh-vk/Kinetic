package app.kinetic.workout.notification

import app.kinetic.workout.domain.model.preferences.DayOfWeek
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorkoutReminderSchedulerTest {
    @Test
    fun `normalizes valid reminder time`() {
        assertEquals("09:05", normalizeWorkoutReminderTime("9:5"))
        assertEquals("23:59", normalizeWorkoutReminderTime("23:59"))
    }

    @Test
    fun `rejects invalid reminder time and empty days`() {
        assertNull(normalizeWorkoutReminderTime("24:00"))
        assertNull(normalizeWorkoutReminderTime("09:60"))
        assertNull(parseWorkoutReminderSchedule("09:00", emptySet()))
    }

    @Test
    fun `empty persisted days resolve to every day`() {
        assertEquals(DayOfWeek.entries.toSet(), effectiveWorkoutReminderDays(emptySet()))
    }
}
