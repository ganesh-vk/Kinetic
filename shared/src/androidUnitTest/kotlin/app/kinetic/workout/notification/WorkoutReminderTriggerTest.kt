package app.kinetic.workout.notification

import app.kinetic.workout.domain.model.preferences.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class WorkoutReminderTriggerTest {
    private val zone = ZoneId.of("America/New_York")

    @Test
    fun reminder_in_the_spring_forward_gap_does_not_shift_other_days() {
        // 2026-03-08 is the US spring-forward day: 02:00-03:00 local does not exist.
        val now = ZonedDateTime.of(2026, 3, 8, 1, 0, 0, 0, zone)

        val trigger = nextWorkoutReminderTriggerAt(WorkoutReminderTime(2, 30), DayOfWeek.MONDAY, now)

        assertEquals(ZonedDateTime.of(2026, 3, 9, 2, 30, 0, 0, zone).toInstant().toEpochMilli(), trigger)
    }

    @Test
    fun passed_time_today_moves_to_the_same_wall_time_next_week() {
        val now = ZonedDateTime.of(2026, 3, 2, 9, 0, 0, 0, zone)

        val trigger = nextWorkoutReminderTriggerAt(WorkoutReminderTime(8, 0), DayOfWeek.MONDAY, now)

        assertEquals(ZonedDateTime.of(2026, 3, 9, 8, 0, 0, 0, zone).toInstant().toEpochMilli(), trigger)
    }
}
