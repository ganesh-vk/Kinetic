package app.kinetic.workout.presentation.home

import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.WorkoutActivity
import app.kinetic.workout.domain.repository.ActiveSessionHeader
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.StreakCalculator
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.presentation.BaseScreenModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.plus
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn

data class ActivityDay(
    val date: Instant,
    val volumeKg: Double,
    val workoutCount: Int,
)

enum class HistoryDatePreset {
    ALL_TIME,
    THIS_WEEK,
    THIS_MONTH,
    LAST_THREE_MONTHS,
}

const val HOME_HISTORY_PREVIEW_LIMIT = 10

private const val HISTORY_PAGE_SIZE = 50

private const val EMPTY_DAY_MESSAGE_DURATION_MS = 3000L
private const val SEARCH_DEBOUNCE_MS = 180L
private const val DAYS_IN_WEEK = 7

data class WeekActivityDay(val date: LocalDate, val workoutCount: Int)

data class HomeUiState(
    val activityDays: List<ActivityDay> = emptyList(),
    val activityToday: LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault()),
    val activityWeek: List<WeekActivityDay> = activityWeek(activityToday, FirstDayOfWeek.MONDAY),
    val filteredWorkouts: List<WorkoutSession> = emptyList(),
    val activeSession: ActiveSessionHeader? = null,
    val totalWorkouts: Int = 0,
    val selectedMonth: LocalDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.let { LocalDate(it.year, it.monthNumber, 1) },
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val monthNavigationHint: String? = null,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val firstDayOfWeek: FirstDayOfWeek = FirstDayOfWeek.MONDAY,
    val weeklyWorkoutGoal: Int = 3,
    val streak: StreakCalculator.StreakResult = StreakCalculator.StreakResult.EMPTY,
    val historyFilter: HistoryFilter = HistoryFilter(),
    val historyDatePreset: HistoryDatePreset = HistoryDatePreset.ALL_TIME,
    val searchQuery: String = "",
    val showFilters: Boolean = false,
    val activeFilterCount: Int = 0,
    val selectedDay: LocalDate? = null,
    val emptyDayMessage: String? = null,
    val isLoading: Boolean = true,
    val isShowingAllWorkouts: Boolean = false,
    val hasMoreHistory: Boolean = false,
) {
    val visibleHistoryWorkouts: List<WorkoutSession>
        get() = if (isShowingAllWorkouts) {
            filteredWorkouts
        } else {
            filteredWorkouts.take(HOME_HISTORY_PREVIEW_LIMIT)
        }
}

private data class HomeComputedState(
    val activityDays: List<ActivityDay>,
    val activityToday: LocalDate,
    val activityWeek: List<WeekActivityDay>,
    val totalWorkouts: Int,
    val completedDates: Set<LocalDate>,
    val selectedMonth: LocalDate,
    val canGoBack: Boolean,
    val canGoForward: Boolean,
    val monthNavigationHint: String?,
    val streak: StreakCalculator.StreakResult,
)

class HomeScreenModel(
    private val sessionUseCases: SessionUseCases,
    private val userUseCases: UserUseCases,
    private val computationDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : BaseScreenModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var completedSessions: List<WorkoutActivity> = emptyList()
    private var completedDates: Set<LocalDate> = emptySet()
    private var hasLoadedHistory = false

    private var emptyDayMessageJob: Job? = null
    private var historyJob: Job? = null
    private var searchDebounceJob: Job? = null
    private var homeStateJob: Job? = null
    private var observedHistoryFilter: HistoryFilter? = null
    private var historyLimit = HOME_HISTORY_PREVIEW_LIMIT

    init {
        loadData()
        refreshHistory()
    }

    fun refreshForCurrentDate() {
        if (_state.value.activityToday != Clock.System.todayIn(TimeZone.currentSystemDefault())) updateHomeState()
    }

    private fun loadData() {
        scope.launch {
            userUseCases.observeUser()
                .combine(sessionUseCases.getHistory.activity()) { user, sessions -> user to sessions }
                .collect { (user, sessions) ->
                    val previousState = _state.value
                    val firstDayOfWeek = user?.preferences?.user?.firstDayOfWeek ?: previousState.firstDayOfWeek
                    val weeklyWorkoutGoal = user?.preferences?.workout?.expectedTrainingDaysPerWeek
                        ?: previousState.weeklyWorkoutGoal
                    val shouldRecalculate = !hasLoadedHistory ||
                        sessions != completedSessions ||
                        firstDayOfWeek != previousState.firstDayOfWeek ||
                        weeklyWorkoutGoal != previousState.weeklyWorkoutGoal ||
                        user?.preferences?.user?.weightUnit != previousState.weightUnit

                    completedSessions = sessions
                    hasLoadedHistory = true
                    if (user != null) {
                        _state.value = _state.value.copy(
                            weightUnit = user.preferences.user.weightUnit,
                            firstDayOfWeek = firstDayOfWeek,
                            weeklyWorkoutGoal = weeklyWorkoutGoal,
                        )
                    }
                    if (shouldRecalculate) {
                        updateHomeState()
                    }
                }
        }
        scope.launch {
            sessionUseCases.observeActive.header().collect { session ->
                _state.value = _state.value.copy(activeSession = session)
            }
        }
    }

    fun selectMonth(month: LocalDate) {
        val current = _state.value
        _state.value = current.copy(
            selectedMonth = month,
            selectedDay = null,
            emptyDayMessage = null,
            activeFilterCount = activeFilterCount(current.historyFilter, null),
        )
        updateHomeState()
    }

    fun selectDay(date: LocalDate) {
        val state = _state.value
        if (state.selectedDay == date) {
            _state.value = state.copy(
                selectedDay = null,
                emptyDayMessage = null,
                activeFilterCount = activeFilterCount(state.historyFilter, null),
            )
            updateHomeState()
            return
        }
        val hasWorkout = date in completedDates
        if (hasWorkout) {
            _state.value = state.copy(
                selectedDay = date,
                emptyDayMessage = null,
                activeFilterCount = activeFilterCount(state.historyFilter, date),
            )
            updateHomeState()
        } else {
            showEmptyDayMessage()
        }
    }

    private fun showEmptyDayMessage() {
        _state.value = _state.value.copy(emptyDayMessage = "No workouts on this day")
        emptyDayMessageJob?.cancel()
        emptyDayMessageJob = scope.launch {
            delay(EMPTY_DAY_MESSAGE_DURATION_MS)
            _state.value = _state.value.copy(emptyDayMessage = null)
        }
    }

    fun toggleWorkoutHistory() {
        _state.value = _state.value.copy(
            isShowingAllWorkouts = !_state.value.isShowingAllWorkouts,
        )
        historyLimit = if (_state.value.isShowingAllWorkouts) HISTORY_PAGE_SIZE else HOME_HISTORY_PREVIEW_LIMIT
        refreshHistory()
    }

    fun loadMoreHistory() {
        if (!_state.value.hasMoreHistory) return
        historyLimit += HISTORY_PAGE_SIZE
        refreshHistory()
    }

    fun onSearchQueryChanged(query: String) {
        val normalized = query.take(100)
        val trimmed = normalized.trim()
        val current = _state.value
        val nextFilter = current.historyFilter.copy(searchQuery = trimmed.takeIf { it.isNotBlank() })
        _state.value = current.copy(
            searchQuery = normalized,
            historyFilter = nextFilter,
            activeFilterCount = activeFilterCount(nextFilter, current.selectedDay),
        )
        searchDebounceJob?.cancel()
        searchDebounceJob = scope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            refreshHistory(resetLimit = true)
        }
    }

    fun showFilters() {
        _state.value = _state.value.copy(showFilters = true)
    }

    fun hideFilters() {
        _state.value = _state.value.copy(showFilters = false)
    }

    fun clearHistoryFilters() {
        searchDebounceJob?.cancel()
        _state.value = _state.value.copy(
            historyFilter = HistoryFilter(),
            searchQuery = "",
            historyDatePreset = HistoryDatePreset.ALL_TIME,
            showFilters = false,
            selectedDay = null,
            emptyDayMessage = null,
        )
        refreshHistory(resetLimit = true)
    }

    fun clearDateRangeFilter() {
        _state.value = _state.value.copy(
            historyFilter = _state.value.historyFilter.copy(dateRange = null),
            historyDatePreset = HistoryDatePreset.ALL_TIME,
        )
        refreshHistory(resetLimit = true)
    }

    fun filterThisWeek() {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val startOfWeek = weekStart(today, _state.value.firstDayOfWeek)
        val range = dateRangeFrom(startOfWeek, today, tz)
        _state.value = _state.value.copy(
            historyFilter = _state.value.historyFilter.copy(dateRange = range),
            historyDatePreset = HistoryDatePreset.THIS_WEEK,
        )
        refreshHistory(resetLimit = true)
    }

    fun filterThisMonth() {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val startOfMonth = LocalDate(today.year, today.monthNumber, 1)
        val range = dateRangeFrom(startOfMonth, today, tz)
        _state.value = _state.value.copy(
            historyFilter = _state.value.historyFilter.copy(dateRange = range),
            historyDatePreset = HistoryDatePreset.THIS_MONTH,
        )
        refreshHistory(resetLimit = true)
    }

    fun filterLastThreeMonths() {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val threeMonthsAgo = today.minus(3, DateTimeUnit.MONTH)
        val startOfMonth = LocalDate(threeMonthsAgo.year, threeMonthsAgo.monthNumber, 1)
        val range = dateRangeFrom(startOfMonth, today, tz)
        _state.value = _state.value.copy(
            historyFilter = _state.value.historyFilter.copy(dateRange = range),
            historyDatePreset = HistoryDatePreset.LAST_THREE_MONTHS,
        )
        refreshHistory(resetLimit = true)
    }

    private fun dateRangeFrom(startDate: LocalDate, endDateInclusive: LocalDate, timeZone: TimeZone): ClosedRange<Instant> {
        val startInstant = LocalDateTime(startDate.year, startDate.monthNumber, startDate.dayOfMonth, 0, 0, 0).toInstant(timeZone)
        val endInstant = LocalDateTime(endDateInclusive.year, endDateInclusive.monthNumber, endDateInclusive.dayOfMonth, 23, 59, 59, 999_999_999).toInstant(timeZone)
        return startInstant..endInstant
    }

    private fun refreshHistory(resetLimit: Boolean = false) {
        val state = _state.value
        if (resetLimit) historyLimit = if (state.isShowingAllWorkouts) HISTORY_PAGE_SIZE else HOME_HISTORY_PREVIEW_LIMIT
        val dayRange = state.selectedDay?.let { dateRangeFrom(it, it, TimeZone.currentSystemDefault()) }
        val filterRange = state.historyFilter.dateRange
        val range = if (dayRange != null && filterRange != null) {
            maxOf(dayRange.start, filterRange.start)..
                minOf(dayRange.endInclusive, filterRange.endInclusive)
        } else {
            dayRange ?: filterRange
        }
        val filter = state.historyFilter.copy(dateRange = range, limit = historyLimit + 1)
        _state.value = state.copy(activeFilterCount = activeFilterCount(state.historyFilter, state.selectedDay))
        if (observedHistoryFilter == filter) return
        observedHistoryFilter = filter
        historyJob?.cancel()
        historyJob = scope.launch {
            sessionUseCases.getHistory(filter).collect { sessions ->
                _state.value = _state.value.copy(
                    filteredWorkouts = sessions.take(historyLimit),
                    hasMoreHistory = sessions.size > historyLimit,
                )
            }
        }
    }

    private fun activeFilterCount(filter: HistoryFilter, selectedDay: LocalDate?): Int {
        var count = 0
        if (filter.dateRange != null) count++
        if (filter.templateId != null) count++
        if (filter.status != null) count++
        if (!filter.searchQuery.isNullOrBlank()) count++
        if (selectedDay != null) count++
        return count
    }

    private fun updateHomeState() {
        val completed = completedSessions
        val snapshot = _state.value
        homeStateJob?.cancel()
        homeStateJob = scope.launch {
            val computed = withContext(computationDispatcher) {
                val tz = TimeZone.currentSystemDefault()
                val now = Clock.System.now().toLocalDateTime(tz).date
                val currentMonth = LocalDate(now.year, now.monthNumber, 1)
                val requestedMonth = snapshot.selectedMonth

                val dates = completed.map { it.startedAt.toLocalDateTime(tz).date }
                val earliestHistoryMonth = dates.minOrNull()?.let { LocalDate(it.year, it.monthNumber, 1) }
                val earliestMonth = earliestHistoryMonth?.coerceAtMost(currentMonth) ?: currentMonth
                val selectedMonth = requestedMonth.coerceIn(earliestMonth, currentMonth)
                val activityDays = dates.indices
                    .filter { dates[it].year == selectedMonth.year && dates[it].month == selectedMonth.month }
                    .groupBy { dates[it] }
                    .map { (date, sessionsOnDay) ->
                        val dayVolume = sessionsOnDay.sumOf { completed[it].volumeKg }
                        val instant = LocalDateTime(date.year, date.month, date.dayOfMonth, 0, 0, 0).toInstant(tz)
                        ActivityDay(date = instant, volumeKg = dayVolume, workoutCount = sessionsOnDay.size)
                    }
                    .sortedBy { it.date }

                val canGoBack = selectedMonth > earliestMonth
                val canGoForward = selectedMonth < currentMonth

                val monthNavigationHint = if (completed.isEmpty()) {
                    "Complete a workout to build your activity history"
                } else {
                    null
                }

                val streak = StreakCalculator.calculateWeeklyDates(
                    dates = dates,
                    today = now,
                    firstDayOfWeek = snapshot.firstDayOfWeek,
                    weeklyGoal = snapshot.weeklyWorkoutGoal,
                )

                HomeComputedState(
                    activityDays = activityDays,
                    activityToday = now,
                    activityWeek = activityWeek(now, snapshot.firstDayOfWeek, dates),
                    totalWorkouts = completed.size,
                    completedDates = dates.toSet(),
                    selectedMonth = selectedMonth,
                    canGoBack = canGoBack,
                    canGoForward = canGoForward,
                    monthNavigationHint = monthNavigationHint,
                    streak = streak,
                )
            }

            val current = _state.value
            completedDates = computed.completedDates
            val selectedDay = current.selectedDay?.takeIf { it in computed.completedDates }
            _state.value = current.copy(
                activityDays = computed.activityDays,
                activityToday = computed.activityToday,
                activityWeek = computed.activityWeek,
                totalWorkouts = computed.totalWorkouts,
                selectedDay = selectedDay,
                selectedMonth = computed.selectedMonth,
                canGoBack = computed.canGoBack,
                canGoForward = computed.canGoForward,
                monthNavigationHint = computed.monthNavigationHint,
                streak = computed.streak,
                activeFilterCount = activeFilterCount(current.historyFilter, selectedDay),
                isLoading = false,
            )
            refreshHistory()
        }
    }
}

private fun weekStart(date: LocalDate, firstDayOfWeek: FirstDayOfWeek): LocalDate {
    val offset = (date.dayOfWeek.ordinal - firstDayOfWeek.ordinalFromMonday() + DAYS_IN_WEEK) % DAYS_IN_WEEK
    return date.minus(offset, DateTimeUnit.DAY)
}

internal fun activityWeek(
    today: LocalDate,
    firstDayOfWeek: FirstDayOfWeek,
    dates: List<LocalDate> = emptyList(),
): List<WeekActivityDay> {
    val start = weekStart(today, firstDayOfWeek)
    val counts = dates.groupingBy { it }.eachCount()
    return List(DAYS_IN_WEEK) { offset ->
        val date = start.plus(offset, DateTimeUnit.DAY)
        WeekActivityDay(date, counts[date] ?: 0)
    }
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
