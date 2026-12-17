package app.kinetic.workout.presentation.workout

import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

private const val DAYS_PER_WEEK = 7
private const val FIRST_ISO_WEEKDAY = 1

data class PlanSchedule(
    val planId: String,
    val planName: String,
    val dayIndex: Int,
    val day: WorkoutPlanDay,
    val date: LocalDate,
)

internal fun PlanSchedule.isSameOccurrence(other: PlanSchedule): Boolean =
    planId == other.planId && dayIndex == other.dayIndex && date == other.date

internal fun scheduledWorkout(
    plan: WorkoutPlan?,
    preferences: WorkoutPreferences?,
    firstDayOfWeek: FirstDayOfWeek,
    today: LocalDate,
): PlanSchedule? {
    if (plan == null || preferences == null) return null
    val routineIndices = plan.days.indices.filter { plan.days[it].template != null }
    if (routineIndices.isEmpty()) return null

    val overrideIndex = preferences.upNextPlanDayIndices[plan.id]
        ?.takeIf { it in routineIndices }
    val lastCompletedIndex = preferences.lastCompletedPlanDayIndex
        ?.takeIf { preferences.lastCompletedPlanId == plan.id }
    val dayIndex = overrideIndex ?: nextRoutineIndex(routineIndices, lastCompletedIndex)
    val weekday = configuredWeekday(
        plan = plan,
        dayIndex = dayIndex,
        preferences = preferences,
        firstDayOfWeek = firstDayOfWeek,
    )
    val overriddenDate = overrideIndex?.let {
        preferences.upNextDates[plan.id]
            ?.let { date -> runCatching { LocalDate.parse(date) }.getOrNull() }
            ?.takeIf { it >= today }
    }
    val date = overriddenDate ?: dateOnOrAfter(today, weekday)

    return PlanSchedule(
        planId = plan.id,
        planName = plan.name,
        dayIndex = dayIndex,
        day = plan.days[dayIndex],
        date = date,
    )
}

internal fun configuredWeekday(
    plan: WorkoutPlan,
    dayIndex: Int,
    preferences: WorkoutPreferences,
    firstDayOfWeek: FirstDayOfWeek,
): Int {
    return preferences.planDayWeekdays[plan.id]
        ?.getOrNull(dayIndex)
        ?.takeIf { it in FIRST_ISO_WEEKDAY..DAYS_PER_WEEK }
        ?: defaultWeekday(dayIndex, plan.days.size, firstDayOfWeek)
}

internal fun orderedWeekdays(firstDayOfWeek: FirstDayOfWeek): List<Int> {
    val first = firstDayOfWeek.ordinal + FIRST_ISO_WEEKDAY
    return List(DAYS_PER_WEEK) { offset ->
        ((first - FIRST_ISO_WEEKDAY + offset) % DAYS_PER_WEEK) + FIRST_ISO_WEEKDAY
    }
}

internal fun dateOnOrAfter(date: LocalDate, isoWeekday: Int): LocalDate {
    val current = date.dayOfWeek.ordinal + FIRST_ISO_WEEKDAY
    val days = (isoWeekday - current + DAYS_PER_WEEK) % DAYS_PER_WEEK
    return date.plus(days, DateTimeUnit.DAY)
}

internal fun dateAfter(date: LocalDate, isoWeekday: Int): LocalDate {
    val onOrAfter = dateOnOrAfter(date, isoWeekday)
    return if (onOrAfter == date) date.plus(DAYS_PER_WEEK, DateTimeUnit.DAY) else onOrAfter
}

internal fun nextRoutineIndex(routineIndices: List<Int>, currentIndex: Int?): Int {
    return routineIndices.firstOrNull { currentIndex == null || it > currentIndex }
        ?: routineIndices.first()
}

private fun defaultWeekday(
    dayIndex: Int,
    dayCount: Int,
    firstDayOfWeek: FirstDayOfWeek,
): Int {
    val first = firstDayOfWeek.ordinal + FIRST_ISO_WEEKDAY
    val offset = if (dayCount <= FIRST_ISO_WEEKDAY) 0 else dayIndex * DAYS_PER_WEEK / dayCount
    return ((first - FIRST_ISO_WEEKDAY + offset) % DAYS_PER_WEEK) + FIRST_ISO_WEEKDAY
}
