package app.kinetic.workout.domain.stats

import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StreakCalculatorTest {

    private val utc = TimeZone.UTC

    @Test
    fun empty_history_returns_zero_streaks() {
        val result = StreakCalculator.calculate(emptyList(), today(2025, 6, 15), utc)

        assertEquals(0, result.currentStreak)
        assertEquals(0, result.bestStreak)
        assertNull(result.currentStreakStartWeek)
        assertNull(result.bestStreakStartWeek)
    }

    @Test
    fun multiple_workouts_same_day_count_once() {
        val sessions = listOf(
            sessionOn(date(2025, 6, 15), id = "s1"),
            sessionOn(date(2025, 6, 15), id = "s2"),
        )

        val result = StreakCalculator.calculate(sessions, today(2025, 6, 15), utc)

        assertEquals(1, result.currentStreak)
        assertEquals(1, result.bestStreak)
    }

    @Test
    fun consecutive_days_calculate_current_streak() {
        val sessions = listOf(
            sessionOn(date(2025, 6, 13)),
            sessionOn(date(2025, 6, 14)),
            sessionOn(date(2025, 6, 15)),
        )

        val result = StreakCalculator.calculate(sessions, today(2025, 6, 15), utc)

        assertEquals(3, result.currentStreak)
        assertEquals(3, result.bestStreak)
    }

    @Test
    fun yesterday_keeps_current_streak_alive() {
        val sessions = listOf(
            sessionOn(date(2025, 6, 12)),
            sessionOn(date(2025, 6, 13)),
            sessionOn(date(2025, 6, 14)),
        )

        val result = StreakCalculator.calculate(sessions, today(2025, 6, 15), utc)

        assertEquals(3, result.currentStreak)
        assertEquals(3, result.bestStreak)
    }

    @Test
    fun two_days_missed_breaks_current_streak() {
        val sessions = listOf(
            sessionOn(date(2025, 6, 10)),
            sessionOn(date(2025, 6, 11)),
            sessionOn(date(2025, 6, 12)),
            sessionOn(date(2025, 6, 13)),
        )

        val result = StreakCalculator.calculate(sessions, today(2025, 6, 15), utc)

        assertEquals(0, result.currentStreak)
        assertEquals(4, result.bestStreak)
    }

    @Test
    fun best_streak_can_be_older_than_current_streak() {
        val sessions = listOf(
            sessionOn(date(2025, 6, 1)),
            sessionOn(date(2025, 6, 2)),
            sessionOn(date(2025, 6, 3)),
            sessionOn(date(2025, 6, 4)),
            sessionOn(date(2025, 6, 5)),
            sessionOn(date(2025, 6, 14)),
            sessionOn(date(2025, 6, 15)),
        )

        val result = StreakCalculator.calculate(sessions, today(2025, 6, 15), utc)

        assertEquals(2, result.currentStreak)
        assertEquals(5, result.bestStreak)
    }

    @Test
    fun ignores_in_progress_and_discarded_sessions() {
        val sessions = listOf(
            sessionOn(date(2025, 6, 15)),
            sessionOn(date(2025, 6, 14), status = SessionStatus.IN_PROGRESS),
            sessionOn(date(2025, 6, 14), status = SessionStatus.DISCARDED),
        )

        val result = StreakCalculator.calculate(sessions, today(2025, 6, 15), utc)

        assertEquals(1, result.currentStreak)
        assertEquals(1, result.bestStreak)
    }

    // Weekly streak tests

    @Test
    fun weekly_empty_history_returns_zero_weekly_streak() {
        val result = StreakCalculator.calculateWeekly(
            sessions = emptyList(),
            today = today(2025, 6, 15),
            timeZone = utc,
            firstDayOfWeek = FirstDayOfWeek.MONDAY,
            weeklyGoal = 3,
        )

        assertEquals(0, result.currentStreak)
        assertEquals(0, result.bestStreak)
        assertEquals(0, result.workoutsThisWeek)
        assertEquals(3, result.weeklyGoal)
        assertFalse(result.currentWeekMetGoal)
    }

    @Test
    fun weekly_empty_history_coerces_invalid_weekly_goal() {
        val result = StreakCalculator.calculateWeekly(
            sessions = emptyList(),
            today = today(2025, 6, 15),
            timeZone = utc,
            firstDayOfWeek = FirstDayOfWeek.MONDAY,
            weeklyGoal = 0,
        )

        assertEquals(1, result.weeklyGoal)
    }

    @Test
    fun weekly_multiple_workouts_same_week_count_toward_goal() {
        val sessions = listOf(
            sessionOn(date(2025, 6, 9)),
            sessionOn(date(2025, 6, 10)),
            sessionOn(date(2025, 6, 11)),
            sessionOn(date(2025, 6, 12)),
        )

        val result = StreakCalculator.calculateWeekly(
            sessions = sessions,
            today = today(2025, 6, 15),
            timeZone = utc,
            firstDayOfWeek = FirstDayOfWeek.MONDAY,
            weeklyGoal = 3,
        )

        assertEquals(4, result.workoutsThisWeek)
        assertTrue(result.currentWeekMetGoal)
    }

    @Test
    fun weekly_current_week_not_met_does_not_break_previous_streak() {
        val sessions = listOf(
            sessionOn(date(2025, 6, 2)),
            sessionOn(date(2025, 6, 3)),
            sessionOn(date(2025, 6, 4)),
            sessionOn(date(2025, 6, 9)),
        )

        val result = StreakCalculator.calculateWeekly(
            sessions = sessions,
            today = today(2025, 6, 11),
            timeZone = utc,
            firstDayOfWeek = FirstDayOfWeek.MONDAY,
            weeklyGoal = 3,
        )

        assertEquals(1, result.currentStreak)
        assertEquals(1, result.bestStreak)
        assertEquals(1, result.workoutsThisWeek)
        assertFalse(result.currentWeekMetGoal)
    }

    @Test
    fun weekly_missed_previous_week_breaks_current_streak() {
        val sessions = listOf(
            sessionOn(date(2025, 5, 26)),
            sessionOn(date(2025, 5, 27)),
            sessionOn(date(2025, 5, 28)),
            sessionOn(date(2025, 6, 9)),
            sessionOn(date(2025, 6, 10)),
        )

        val result = StreakCalculator.calculateWeekly(
            sessions = sessions,
            today = today(2025, 6, 11),
            timeZone = utc,
            firstDayOfWeek = FirstDayOfWeek.MONDAY,
            weeklyGoal = 3,
        )

        assertEquals(0, result.currentStreak)
        assertEquals(1, result.bestStreak)
    }

    @Test
    fun weekly_best_streak_can_be_older_than_current() {
        val sessions = listOf(
            sessionOn(date(2025, 5, 5)),
            sessionOn(date(2025, 5, 6)),
            sessionOn(date(2025, 5, 7)),
            sessionOn(date(2025, 5, 12)),
            sessionOn(date(2025, 5, 13)),
            sessionOn(date(2025, 5, 14)),
            sessionOn(date(2025, 5, 19)),
            sessionOn(date(2025, 5, 20)),
            sessionOn(date(2025, 5, 21)),
            sessionOn(date(2025, 6, 2)),
            sessionOn(date(2025, 6, 3)),
            sessionOn(date(2025, 6, 4)),
            sessionOn(date(2025, 6, 9)),
            sessionOn(date(2025, 6, 10)),
        )

        val result = StreakCalculator.calculateWeekly(
            sessions = sessions,
            today = today(2025, 6, 11),
            timeZone = utc,
            firstDayOfWeek = FirstDayOfWeek.MONDAY,
            weeklyGoal = 3,
        )

        // Qualifying weeks: May 5, May 12, May 19 (3 consecutive), June 2 (isolated - gap at May 26)
        // Current week (June 9) has only 2 workouts, not met
        // Previous week (June 2) qualifies, so current streak = 1
        // Best streak = 3 (May 5 through May 19)
        assertEquals(1, result.currentStreak)
        assertEquals(3, result.bestStreak)
    }

    @Test
    fun weekly_first_day_of_week_changes_week_buckets() {
        // June 9, 2025 is Monday, June 10 is Tuesday, June 11 is Wednesday
        val sessions = listOf(
            sessionOn(date(2025, 6, 9)),
            sessionOn(date(2025, 6, 10)),
            sessionOn(date(2025, 6, 11)),
        )

        val resultMonday = StreakCalculator.calculateWeekly(
            sessions = sessions,
            today = today(2025, 6, 11),
            timeZone = utc,
            firstDayOfWeek = FirstDayOfWeek.MONDAY,
            weeklyGoal = 3,
        )

        // With Sunday start, June 9 (Mon) is in week starting June 8 (Sun)
        val resultSunday = StreakCalculator.calculateWeekly(
            sessions = sessions,
            today = today(2025, 6, 11),
            timeZone = utc,
            firstDayOfWeek = FirstDayOfWeek.SUNDAY,
            weeklyGoal = 3,
        )

        assertTrue(resultMonday.currentWeekMetGoal)
        assertTrue(resultSunday.currentWeekMetGoal)
        assertEquals(3, resultMonday.workoutsThisWeek)
        assertEquals(3, resultSunday.workoutsThisWeek)
    }

    @Test
    fun weekly_ignores_in_progress_and_discarded_sessions() {
        val sessions = listOf(
            sessionOn(date(2025, 6, 9)),
            sessionOn(date(2025, 6, 10)),
            sessionOn(date(2025, 6, 11)),
            sessionOn(date(2025, 6, 12), status = SessionStatus.IN_PROGRESS),
            sessionOn(date(2025, 6, 13), status = SessionStatus.DISCARDED),
        )

        val result = StreakCalculator.calculateWeekly(
            sessions = sessions,
            today = today(2025, 6, 15),
            timeZone = utc,
            firstDayOfWeek = FirstDayOfWeek.MONDAY,
            weeklyGoal = 3,
        )

        assertEquals(1, result.currentStreak)
        assertEquals(3, result.workoutsThisWeek)
    }

    @Test
    fun weekly_long_history_counts_consecutive_qualifying_weeks_across_a_gap() {
        val firstWeek = date(2020, 1, 6)
        val sessions = (0 until 240).filter { it != 90 }.flatMap { week ->
            val monday = firstWeek.plus(week * 7, DateTimeUnit.DAY)
            listOf(
                sessionOn(monday, id = "monday-$week"),
                sessionOn(monday.plus(1, DateTimeUnit.DAY), id = "tuesday-$week"),
            )
        }
        val currentWeek = firstWeek.plus(239 * 7, DateTimeUnit.DAY)

        val result = StreakCalculator.calculateWeekly(
            sessions = sessions,
            today = currentWeek,
            timeZone = utc,
            firstDayOfWeek = FirstDayOfWeek.MONDAY,
            weeklyGoal = 2,
        )

        assertEquals(149, result.currentStreak)
        assertEquals(149, result.bestStreak)
        assertEquals(firstWeek.plus(91 * 7, DateTimeUnit.DAY), result.currentStreakStartWeek)
        assertEquals(result.currentStreakStartWeek, result.bestStreakStartWeek)
        assertEquals(currentWeek, result.bestStreakEndWeek)
        assertEquals(2, result.workoutsThisWeek)
        assertTrue(result.currentWeekMetGoal)
    }

    private fun today(year: Int, month: Int, day: Int): LocalDate =
        LocalDate(year, month, day)

    private fun date(year: Int, month: Int, day: Int): LocalDate =
        LocalDate(year, month, day)

    private fun sessionOn(
        date: LocalDate,
        status: SessionStatus = SessionStatus.COMPLETED,
        id: String = "session-$date",
    ): WorkoutSession = WorkoutSession(
        sessionId = id,
        name = "Workout",
        startedAt = date.atTime(12, 0).toInstant(utc),
        status = status,
    )
}
