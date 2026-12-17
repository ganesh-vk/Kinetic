package app.kinetic.workout.domain.stats

import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

object StreakCalculator {

    data class StreakResult(
        val currentStreak: Int,
        val bestStreak: Int,
        val currentStreakStartWeek: LocalDate?,
        val bestStreakStartWeek: LocalDate?,
        val bestStreakEndWeek: LocalDate?,
        val workoutsThisWeek: Int,
        val weeklyGoal: Int,
        val currentWeekMetGoal: Boolean,
    ) {
        companion object {
            val EMPTY = StreakResult(
                currentStreak = 0,
                bestStreak = 0,
                currentStreakStartWeek = null,
                bestStreakStartWeek = null,
                bestStreakEndWeek = null,
                workoutsThisWeek = 0,
                weeklyGoal = 3,
                currentWeekMetGoal = false,
            )
        }
    }

    fun calculate(
        sessions: List<WorkoutSession>,
        today: LocalDate,
        timeZone: TimeZone,
    ): StreakResult {
        val dates = toWorkoutDates(sessions, timeZone)
        if (dates.isEmpty()) return StreakResult.EMPTY

        val runs = buildRuns(dates)
        if (runs.isEmpty()) return StreakResult.EMPTY

        val bestRun = runs.maxByOrNull { it.length }!!

        val latestDate = dates.last()
        val currentRun = if (latestDate == today || latestDate == today.minus(1, DateTimeUnit.DAY)) {
            runs.last()
        } else {
            null
        }

        return StreakResult(
            currentStreak = currentRun?.length ?: 0,
            bestStreak = bestRun.length,
            currentStreakStartWeek = currentRun?.start,
            bestStreakStartWeek = bestRun.start,
            bestStreakEndWeek = bestRun.end,
            workoutsThisWeek = 0,
            weeklyGoal = 3,
            currentWeekMetGoal = false,
        )
    }

    fun calculate(
        sessions: List<WorkoutSession>,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        clockNow: Instant = Clock.System.now(),
    ): StreakResult {
        val today = clockNow.toLocalDateTime(timeZone).date
        return calculate(sessions, today, timeZone)
    }

    fun calculateWeekly(
        sessions: List<WorkoutSession>,
        today: LocalDate,
        timeZone: TimeZone,
        firstDayOfWeek: FirstDayOfWeek,
        weeklyGoal: Int,
    ): StreakResult {
        val dates = sessions.filter { it.status == SessionStatus.COMPLETED }.map { it.startedAt.toLocalDateTime(timeZone).date }
        return calculateWeeklyDates(dates, today, firstDayOfWeek, weeklyGoal)
    }

    fun calculateWeeklyDates(
        dates: List<LocalDate>,
        today: LocalDate,
        firstDayOfWeek: FirstDayOfWeek,
        weeklyGoal: Int,
    ): StreakResult {
        val goal = weeklyGoal.coerceIn(1, 7)
        if (dates.isEmpty()) {
            return StreakResult.EMPTY.copy(weeklyGoal = goal)
        }

        val workoutsByWeek = dates.groupingBy { weekStartFor(it, firstDayOfWeek) }
            .eachCount()

        val qualifyingWeeks = workoutsByWeek
            .filterValues { it >= goal }
            .keys
            .sorted()

        if (qualifyingWeeks.isEmpty()) {
            val currentWeekStart = weekStartFor(today, firstDayOfWeek)
            val workoutsThisWeek = workoutsByWeek[currentWeekStart] ?: 0
            return StreakResult.EMPTY.copy(workoutsThisWeek = workoutsThisWeek, weeklyGoal = goal)
        }

        val qualifyingWeekSet = qualifyingWeeks.toHashSet()
        val currentWeekStart = weekStartFor(today, firstDayOfWeek)
        val previousWeekStart = currentWeekStart.minus(7, DateTimeUnit.DAY)

        val activeEnd = when {
            currentWeekStart in qualifyingWeekSet -> currentWeekStart
            else -> previousWeekStart
        }

        val currentStreakWeeks = if (activeEnd in qualifyingWeekSet) {
            var count = 1
            var checkWeek = activeEnd.minus(7, DateTimeUnit.DAY)
            while (checkWeek in qualifyingWeekSet) {
                count++
                checkWeek = checkWeek.minus(7, DateTimeUnit.DAY)
            }
            count
        } else {
            0
        }

        val currentStreakStart = if (currentStreakWeeks > 0) {
            activeEnd.minus(((currentStreakWeeks - 1) * 7).toLong(), DateTimeUnit.DAY)
        } else {
            null
        }

        val best = longestWeeklyRun(qualifyingWeeks)
        val workoutsThisWeek = workoutsByWeek[currentWeekStart] ?: 0
        val currentWeekMetGoal = currentWeekStart in qualifyingWeekSet

        return StreakResult(
            currentStreak = currentStreakWeeks,
            bestStreak = best.length,
            currentStreakStartWeek = currentStreakStart,
            bestStreakStartWeek = best.start,
            bestStreakEndWeek = best.end,
            workoutsThisWeek = workoutsThisWeek,
            weeklyGoal = goal,
            currentWeekMetGoal = currentWeekMetGoal,
        )
    }

    fun calculateWeekly(
        sessions: List<WorkoutSession>,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        clockNow: Instant = Clock.System.now(),
        firstDayOfWeek: FirstDayOfWeek = FirstDayOfWeek.MONDAY,
        weeklyGoal: Int = 3,
    ): StreakResult {
        val today = clockNow.toLocalDateTime(timeZone).date
        return calculateWeekly(sessions, today, timeZone, firstDayOfWeek, weeklyGoal)
    }

    private fun longestWeeklyRun(weeks: List<LocalDate>): DateRun {
        var bestStart = 0
        var bestLength = 1
        var start = 0
        for (index in 1 until weeks.size) {
            if (weeks[index] != weeks[index - 1].plus(7, DateTimeUnit.DAY)) start = index
            val length = index - start + 1
            if (length > bestLength) {
                bestStart = start
                bestLength = length
            }
        }
        return DateRun(weeks[bestStart], weeks[bestStart + bestLength - 1], bestLength)
    }

    private fun weekStartFor(date: LocalDate, firstDayOfWeek: FirstDayOfWeek): LocalDate {
        val first = firstDayOfWeek.ordinalFromMonday()
        val current = date.dayOfWeek.ordinal
        val diff = (current - first + 7) % 7
        return date.minus(diff.toLong(), DateTimeUnit.DAY)
    }

    private fun FirstDayOfWeek.ordinalFromMonday(): Int = when (this) {
        FirstDayOfWeek.MONDAY -> 0
        FirstDayOfWeek.TUESDAY -> 1
        FirstDayOfWeek.WEDNESDAY -> 2
        FirstDayOfWeek.THURSDAY -> 3
        FirstDayOfWeek.FRIDAY -> 4
        FirstDayOfWeek.SATURDAY -> 5
        FirstDayOfWeek.SUNDAY -> 6
    }

    private fun toWorkoutDates(
        sessions: List<WorkoutSession>,
        timeZone: TimeZone,
    ): List<LocalDate> {
        return sessions
            .filter { it.status == SessionStatus.COMPLETED }
            .map { it.startedAt.toLocalDateTime(timeZone).date }
            .distinct()
            .sorted()
    }

    private fun buildRuns(dates: List<LocalDate>): List<DateRun> {
        if (dates.isEmpty()) return emptyList()

        val runs = mutableListOf<DateRun>()
        var runStart = dates[0]
        var runEnd = dates[0]

        for (i in 1 until dates.size) {
            val expected = runEnd.plus(1, DateTimeUnit.DAY)
            if (dates[i] == expected) {
                runEnd = dates[i]
            } else {
                runs.add(DateRun(runStart, runEnd, (runEnd.toEpochDays() - runStart.toEpochDays()).toInt() + 1))
                runStart = dates[i]
                runEnd = dates[i]
            }
        }
        runs.add(DateRun(runStart, runEnd, (runEnd.toEpochDays() - runStart.toEpochDays()).toInt() + 1))

        return runs
    }

    private data class DateRun(
        val start: LocalDate,
        val end: LocalDate,
        val length: Int,
    )
}
