package app.kinetic.workout.presentation.workout

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorkoutDurationTest {
    @Test
    fun `workout duration displays only whole hours and minutes at boundaries`() {
        for ((seconds, expected) in listOf(0L to "0 min", 59L to "0 min", 60L to "1 min",
            3599L to "59 min", 3600L to "1h 0m", 3661L to "1h 1m", 604800L to "168h 0m")) {
            assertEquals(expected, formatWorkoutDuration(seconds))
        }
    }

    @Test
    fun `edited hours and minutes validate without overflow or seconds`() {
        assertEquals(60L, workoutDurationSeconds("0", "1"))
        assertEquals(7140L, workoutDurationSeconds("1", "59"))
        assertEquals(604800L, workoutDurationSeconds("168", "0"))
        for ((hours, minutes) in listOf("0" to "0", "1" to "60", "168" to "1",
            "-1" to "1", "" to "1", "9999999999999999999" to "0")) {
            assertNull(workoutDurationSeconds(hours, minutes))
        }
    }
}
