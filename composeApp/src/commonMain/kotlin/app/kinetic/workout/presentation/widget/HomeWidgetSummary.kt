package app.kinetic.workout.presentation.widget

import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.repository.ActiveSessionHeader
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.stats.StreakCalculator
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.presentation.workout.scheduledWorkout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn

/** What the home-screen widget shows: the next workout and this week's progress. */
data class HomeWidgetSummary(
    val heading: String,
    val title: String,
    val dateLabel: String?,
    val workoutsThisWeek: Int,
    val weeklyGoal: Int,
) {
    val progressLabel: String get() = "$workoutsThisWeek / $weeklyGoal this week"
    val progress: Float get() = (workoutsThisWeek.toFloat() / weeklyGoal).coerceIn(0f, 1f)
}

private const val DEFAULT_WEEKLY_GOAL = 3
private const val HISTORY_WINDOW_DAYS = 7
private val SHORT_WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

/** Widget summary from the shared use cases; re-emits whenever plans, history, or preferences change. */
fun observeHomeWidgetSummary(
    planUseCases: PlanUseCases,
    templateUseCases: TemplateUseCases,
    userUseCases: UserUseCases,
    sessionUseCases: SessionUseCases,
): Flow<HomeWidgetSummary> {
    val timeZone = TimeZone.currentSystemDefault()
    // A week covers this week's count; a later "today" only ever needs newer sessions.
    val windowStart = Clock.System.todayIn(timeZone)
        .minus(HISTORY_WINDOW_DAYS, DateTimeUnit.DAY)
        .atStartOfDayIn(timeZone)
    val recentCompleted = sessionUseCases.getHistory(
        HistoryFilter(dateRange = windowStart..Instant.DISTANT_FUTURE, status = SessionStatus.COMPLETED),
    )
    return combine(
        planUseCases.getAll(),
        templateUseCases.getAll(),
        userUseCases.observeUser(),
        recentCompleted,
        sessionUseCases.observeActive.header(),
    ) { plans, templates, user, sessions, active ->
        homeWidgetSummary(
            plans = plans,
            templates = templates,
            preferences = user?.preferences,
            sessions = sessions,
            activeSession = active,
            today = Clock.System.todayIn(timeZone),
            timeZone = timeZone,
        )
    }
}

/** Mirrors Home's up-next card: the active plan's scheduled day, or the in-progress workout. */
@Suppress("LongParameterList")
internal fun homeWidgetSummary(
    plans: List<WorkoutPlan>,
    templates: List<WorkoutTemplate>,
    preferences: KineticPreferences?,
    sessions: List<WorkoutSession>,
    activeSession: ActiveSessionHeader?,
    today: LocalDate,
    timeZone: TimeZone,
): HomeWidgetSummary {
    val firstDayOfWeek = preferences?.user?.firstDayOfWeek ?: FirstDayOfWeek.MONDAY
    val streak = StreakCalculator.calculateWeekly(
        sessions = sessions,
        today = today,
        timeZone = timeZone,
        firstDayOfWeek = firstDayOfWeek,
        weeklyGoal = preferences?.workout?.expectedTrainingDaysPerWeek ?: DEFAULT_WEEKLY_GOAL,
    )
    val selectedPlanId = preferences?.workout?.selectedPlanId
    val activePlan = (
        plans.firstOrNull { it.id == selectedPlanId && !it.isArchived }
            ?: plans.firstOrNull { !it.isArchived }
        )?.withCurrentTemplates(templates)
    val occurrence = scheduledWorkout(activePlan, preferences?.workout, firstDayOfWeek, today)
    val (heading, title, date) = when {
        activeSession != null -> Triple("In progress", activeSession.name, null)
        activePlan == null -> Triple("Up next", "No plan", null)
        occurrence == null -> Triple("Up next", "No workout scheduled", null)
        else -> Triple("Up next", occurrence.day.template?.name ?: "Workout", occurrence.date)
    }
    return HomeWidgetSummary(
        heading = heading,
        title = title,
        dateLabel = date?.let { shortDateLabel(it, today) },
        workoutsThisWeek = streak.workoutsThisWeek,
        weeklyGoal = streak.weeklyGoal,
    )
}

private fun WorkoutPlan.withCurrentTemplates(templates: List<WorkoutTemplate>): WorkoutPlan {
    val byId = templates.associateBy { it.id }
    return copy(days = days.map { day -> day.template?.id?.let { day.copy(template = byId[it]) } ?: day })
}

internal fun shortDateLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.plus(1, DateTimeUnit.DAY) -> "Tomorrow"
    else -> SHORT_WEEKDAYS[date.dayOfWeek.ordinal]
}
