package app.kinetic.workout.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.kinetic.workout.core.display.toFixedDecimals
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.repository.ActiveSessionHeader
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.StreakCalculator
import app.kinetic.workout.presentation.home.HomeScreenModel
import app.kinetic.workout.presentation.home.HomeUiState
import app.kinetic.workout.presentation.workout.PlanSchedule
import app.kinetic.workout.presentation.workout.WorkoutScreenModel
import app.kinetic.workout.presentation.workout.WorkoutUiState
import app.kinetic.workout.ui.components.ActivityHeatmap
import app.kinetic.workout.ui.components.KineticCard
import app.kinetic.workout.ui.components.KineticTextFieldDefaults
import app.kinetic.workout.ui.components.PlanCompletionDialog
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.More_vert
import com.composables.icons.materialsymbols.outlined.Close
import com.composables.icons.materialsymbols.outlined.Add
import com.composables.icons.materialsymbols.outlined.Search
import com.composables.icons.materialsymbols.outlined.Play_arrow
import com.composables.icons.materialsymbols.outlined.Local_fire_department
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlinx.datetime.toLocalDateTime

private const val DAYS_IN_WEEK = 7
private const val MINUTES_IN_HOUR = 60
private const val DATE_ABBREVIATION_LENGTH = 3

@Composable
fun HomeScreen(
    screenModel: HomeScreenModel,
    workoutScreenModel: WorkoutScreenModel,
    onNavigateToHistoricWorkout: (String) -> Unit = {},
    onCreateHistoricWorkout: () -> Unit = {},
    onNavigateToWorkout: () -> Unit = {},
    onNavigateToActiveWorkout: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by screenModel.state.collectAsState()
    val workoutState by workoutScreenModel.uiState.collectAsState()
    LifecycleResumeEffect(screenModel) {
        screenModel.refreshForCurrentDate()
        onPauseOrDispose {}
    }

    HomeContent(
        state = state,
        workoutState = workoutState,
        onNavigateToWorkout = onNavigateToWorkout,
        onNavigateToActiveWorkout = onNavigateToActiveWorkout,
        onStartUpNext = { occurrence ->
            workoutScreenModel.startWorkout(
                templateId = occurrence.day.template?.id,
                name = occurrence.day.template?.name ?: "Workout",
                planDayIndex = occurrence.dayIndex,
                onStarted = onNavigateToActiveWorkout,
            )
        },
        onSkipUpNext = workoutScreenModel::skipUpNext,
        onRescheduleUpNext = workoutScreenModel::rescheduleUpNext,
        onNavigateToHistoricWorkout = onNavigateToHistoricWorkout,
        onCreateHistoricWorkout = onCreateHistoricWorkout,
        onSearchQueryChanged = screenModel::onSearchQueryChanged,
        onShowFilters = screenModel::showFilters,
        onHideFilters = screenModel::hideFilters,
        onClearFilters = screenModel::clearHistoryFilters,
        onClearDateFilter = screenModel::clearDateRangeFilter,
        onFilterThisWeek = screenModel::filterThisWeek,
        onFilterThisMonth = screenModel::filterThisMonth,
        onFilterLastThreeMonths = screenModel::filterLastThreeMonths,
        onToggleWorkoutHistory = screenModel::toggleWorkoutHistory,
        onLoadMoreHistory = screenModel::loadMoreHistory,
        onActivityMonthChange = screenModel::selectMonth,
        onDaySelected = screenModel::selectDay,
        onDismissPlanCompletion = workoutScreenModel::dismissPlanCompletion,
        onRepeatPlan = { workoutScreenModel.repeatCompletedPlan() },
        onExtendPlan = { weeks -> workoutScreenModel.extendCompletedPlan(weeks) },
        onArchivePlan = { workoutScreenModel.archiveCompletedPlan() },
        onChooseAnotherPlan = {
            workoutScreenModel.dismissPlanCompletion()
            onNavigateToWorkout()
        },
        modifier = modifier,
    )
}

@Composable
internal fun HomeContent(
    state: HomeUiState,
    workoutState: WorkoutUiState,
    onNavigateToWorkout: () -> Unit,
    onNavigateToActiveWorkout: () -> Unit,
    onStartUpNext: (PlanSchedule) -> Unit,
    onSkipUpNext: () -> Unit,
    onRescheduleUpNext: (PlanSchedule, LocalDate) -> Unit,
    onNavigateToHistoricWorkout: (String) -> Unit,
    onCreateHistoricWorkout: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onShowFilters: () -> Unit,
    onHideFilters: () -> Unit,
    onClearFilters: () -> Unit,
    onClearDateFilter: () -> Unit,
    onFilterThisWeek: () -> Unit,
    onFilterThisMonth: () -> Unit,
    onFilterLastThreeMonths: () -> Unit,
    onToggleWorkoutHistory: () -> Unit,
    onLoadMoreHistory: () -> Unit,
    onActivityMonthChange: (LocalDate) -> Unit,
    onDaySelected: (LocalDate) -> Unit,
    onDismissPlanCompletion: () -> Unit,
    onRepeatPlan: () -> Unit,
    onExtendPlan: (Int) -> Unit,
    onArchivePlan: () -> Unit,
    onChooseAnotherPlan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var rescheduling by remember { mutableStateOf<PlanSchedule?>(null) }
    var monthExpanded by rememberSaveable { mutableStateOf(false) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val searchActive = state.searchQuery.isNotEmpty() || state.activeFilterCount > 0
    val showSearch = searchExpanded || searchActive
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("home_scroll"),
        contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        item {
            UpNextCard(
                state = workoutState,
                activeSession = state.activeSession,
                onResume = onNavigateToActiveWorkout,
                onStart = onStartUpNext,
                onSkip = onSkipUpNext,
                onReschedule = { occurrence -> rescheduling = occurrence },
                onConfigure = onNavigateToWorkout,
                streak = state.streak,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            )
        }

        item {
            KineticCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                ActivityWeekStrip(state, monthExpanded) { monthExpanded = !monthExpanded }
                if (monthExpanded) ActivityHeatmap(
                    activityDays = state.activityDays,
                    selectedMonth = state.selectedMonth,
                    canGoBack = state.canGoBack,
                    canGoForward = state.canGoForward,
                    firstDayOfWeek = state.firstDayOfWeek,
                    selectedDay = state.selectedDay,
                    emptyDayMessage = state.emptyDayMessage,
                    onMonthChange = onActivityMonthChange,
                    onDaySelected = onDaySelected,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("history_header"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Past workouts", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { searchExpanded = !showSearch }, enabled = !searchActive) {
                    Icon(
                        if (showSearch && !searchActive) MaterialSymbols.Outlined.Close else MaterialSymbols.Outlined.Search,
                        contentDescription = if (showSearch && !searchActive) "Hide search" else "Search workouts",
                    )
                }
                IconButton(onClick = onCreateHistoricWorkout) {
                    Icon(MaterialSymbols.Outlined.Add, contentDescription = "Log past workout")
                }
            }
        }
        if (showSearch) item {
            HistorySearchBar(
                query = state.searchQuery,
                activeFilterCount = state.activeFilterCount,
                onQueryChange = onSearchQueryChanged,
                onFilterClick = onShowFilters,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            )
        }

        // 8. Past Workouts List
        if (state.filteredWorkouts.isEmpty() && !state.isLoading) {
            item {
                EmptyHistoryCard(
                    hasActiveFilters = state.activeFilterCount > 0,
                )
            }
        } else {
            itemsIndexed(state.visibleHistoryWorkouts, key = { _, session -> session.sessionId }) { index, session ->
                val shape = RoundedCornerShape(
                    topStart = if (index == 0) 12.dp else 0.dp,
                    topEnd = if (index == 0) 12.dp else 0.dp,
                    bottomStart = if (index == state.visibleHistoryWorkouts.lastIndex) 12.dp else 0.dp,
                    bottomEnd = if (index == state.visibleHistoryWorkouts.lastIndex) 12.dp else 0.dp,
                )
                WorkoutHistoryCard(
                    session = session,
                    weightUnit = state.weightUnit,
                    onClick = { onNavigateToHistoricWorkout(session.sessionId) },
                    modifier = Modifier.padding(horizontal = 16.dp).clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                )
                if (index != state.visibleHistoryWorkouts.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 32.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                    )
                }
            }
        }
        item(key = "history_footer") {
            HistoryFooter(
                state = state,
                onToggle = onToggleWorkoutHistory,
                onLoadMore = onLoadMoreHistory,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }

    if (state.showFilters) {
        HistoryFilterSheet(
            state = state,
            onDismiss = onHideFilters,
            onClearFilters = onClearFilters,
            onClearDateFilter = onClearDateFilter,
            onFilterThisWeek = onFilterThisWeek,
            onFilterThisMonth = onFilterThisMonth,
            onFilterLastThreeMonths = onFilterLastThreeMonths,
        )
    }

    rescheduling?.let { occurrence ->
        RescheduleWorkoutDialog(
            occurrence = occurrence,
            onDismiss = { rescheduling = null },
            onConfirm = { date ->
                rescheduling = null
                onRescheduleUpNext(occurrence, date)
            },
        )
    }

    val completionPlan = workoutState.completionPromptPlanId
        ?.let { planId -> workoutState.plans.firstOrNull { it.id == planId } }
    completionPlan?.let { plan ->
        PlanCompletionDialog(
            plan = plan,
            isBusy = workoutState.isPlanLifecycleBusy,
            onRepeat = onRepeatPlan,
            onExtend = onExtendPlan,
            onArchive = onArchivePlan,
            onChooseAnother = onChooseAnotherPlan,
            onDismiss = onDismissPlanCompletion,
        )
    }
}

@Composable
internal fun HistoryFooter(
    state: HomeUiState,
    onToggle: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canExpand = state.hasMoreHistory || state.filteredWorkouts.size > state.visibleHistoryWorkouts.size
    Column(modifier = modifier.fillMaxWidth().testTag("history_footer")) {
        if (state.isShowingAllWorkouts && state.hasMoreHistory) {
            TextButton(
                onClick = onLoadMore,
                enabled = !state.isLoading,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Load more") }
        }
        if (state.isShowingAllWorkouts || canExpand) {
            TextButton(
                onClick = onToggle,
                enabled = !state.isLoading,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(if (state.isShowingAllWorkouts) "Show less" else "Show more") }
        }
    }
}

@Composable
internal fun UpNextCard(
    state: WorkoutUiState,
    activeSession: ActiveSessionHeader?,
    onResume: () -> Unit,
    onStart: (PlanSchedule) -> Unit,
    onSkip: () -> Unit,
    onReschedule: (PlanSchedule) -> Unit,
    onConfigure: () -> Unit,
    modifier: Modifier = Modifier,
    streak: StreakCalculator.StreakResult = StreakCalculator.StreakResult.EMPTY,
) {
    val occurrence = state.upNextWorkout
    val hasActiveWorkout = activeSession != null
    val date = activeSession?.startedAt?.toLocalDateTime(TimeZone.currentSystemDefault())?.date
        ?: occurrence?.date
    var showMenu by remember(activeSession?.sessionId, occurrence) { mutableStateOf(false) }
    KineticCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stacked = maxWidth < 200.dp * LocalDensity.current.fontScale
                @Composable
                fun HeaderLabel() {
                    Text(
                        text = if (hasActiveWorkout) "In progress" else "Up next",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                @Composable
                fun DateLabel() {
                    date?.let {
                        Text(
                            text = formatOccurrenceDate(it),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (stacked) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        HeaderLabel()
                        DateLabel()
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HeaderLabel()
                        Spacer(Modifier.width(8.dp))
                        DateLabel()
                    }
                }
            }
            if (occurrence == null && !hasActiveWorkout) {
                val message = when {
                    state.isLoading -> "Loading your schedule…"
                    state.activePlan == null -> "No workout scheduled"
                    state.activePlan.days.isEmpty() -> "Add a day to ${state.activePlan.name}."
                    else -> "Attach a workout to a plan day."
                }
                Text(message, style = MaterialTheme.typography.titleMedium)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = activeSession?.name ?: occurrence?.day?.template?.name ?: "Workout",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        if (!hasActiveWorkout && occurrence != null) {
                            val subtitle = buildList {
                                add(occurrence.planName)
                                add("Day ${occurrence.day.dayNumber}")
                                occurrence.day.template?.let { template ->
                                    val count = template.exercises.size
                                    add(if (count == 1) "1 exercise" else "$count exercises")
                                    template.estimatedDuration?.let { add("~${it.inWholeMinutes} min") }
                                }
                            }.joinToString(" · ")
                            Text(subtitle, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }, modifier = Modifier.size(48.dp)) {
                            Icon(MaterialSymbols.Outlined.More_vert, contentDescription = "Workout options")
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            if (!hasActiveWorkout && occurrence != null) {
                                DropdownMenuItem(
                                    text = { Text("Skip") },
                                    enabled = !state.isScheduleBusy,
                                    onClick = { showMenu = false; onSkip() },
                                )
                                DropdownMenuItem(
                                    text = { Text("Reschedule") },
                                    enabled = !state.isScheduleBusy,
                                    onClick = { showMenu = false; onReschedule(occurrence) },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Choose another workout") },
                                onClick = { showMenu = false; onConfigure() },
                            )
                        }
                    }
                }
            }
            Button(
                onClick = {
                    when {
                        hasActiveWorkout -> onResume()
                        occurrence != null -> onStart(occurrence)
                        else -> onConfigure()
                    }
                },
                enabled = hasActiveWorkout || (!state.isLoading && !state.isScheduleBusy),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(MaterialSymbols.Outlined.Play_arrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (hasActiveWorkout) "Resume workout" else "Start workout")
            }
            state.message?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            StreakStrip(streak)
        }
    }
}

@Composable
private fun StreakStrip(streak: StreakCalculator.StreakResult) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val label = "${streak.workoutsThisWeek} / ${streak.weeklyGoal} this week"
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < 200.dp * LocalDensity.current.fontScale
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.semantics { contentDescription = "${streak.currentStreak} week streak" },
                ) {
                    Icon(MaterialSymbols.Outlined.Local_fire_department, null, Modifier.size(16.dp), tint = colors.tertiary)
                    Text("${streak.currentStreak} wk", style = typography.labelMedium)
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(streak.weeklyGoal) { index ->
                        Box(Modifier.weight(1f).height(5.dp).background(
                            if (index < streak.workoutsThisWeek) colors.primary else colors.surfaceContainerHighest,
                            CircleShape,
                        ))
                    }
                }
                if (!stacked) Text(label, style = typography.bodySmall, color = colors.onSurfaceVariant)
            }
            if (stacked) Text(label, style = typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun ActivityWeekStrip(state: HomeUiState, expanded: Boolean, onToggle: () -> Unit) {
    val today = state.activityToday
    val colors = MaterialTheme.colorScheme
    val description = state.activityWeek.joinToString("; ") { day ->
        val name = formatHomeDate(day.date)
        when {
            day.date == today -> "Today, $name, ${day.workoutCount} workouts"
            day.date > today -> name
            else -> "$name, ${day.workoutCount} workouts"
        } + if (day.date == state.selectedDay) ", selected" else ""
    }
    Row(
        Modifier.fillMaxWidth().testTag("activity_week").clickable(role = Role.Button,
            onClickLabel = if (expanded) "Collapse month calendar" else "Expand month calendar", onClick = onToggle)
            .semantics { contentDescription = "This week: $description" }
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        state.activityWeek.forEach { day ->
            val isToday = day.date == today
            val isSelected = day.date == state.selectedDay
            val color = when {
                day.date > today -> colors.onSurfaceVariant.copy(alpha = 0.5f)
                isToday || isSelected -> colors.primary
                day.workoutCount > 0 -> colors.onSurface
                else -> colors.onSurfaceVariant
            }
            val fill = when {
                isSelected -> colors.primaryContainer
                day.workoutCount > 0 -> colors.surfaceContainerHighest
                else -> colors.surfaceContainer
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(day.date.dayOfWeek.name.take(1), style = MaterialTheme.typography.labelSmall, color = color)
                Box(
                    Modifier.sizeIn(minWidth = 32.dp, minHeight = 32.dp)
                        .background(fill, CircleShape)
                        .then(if (isToday) Modifier.border(1.dp, colors.primary, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(day.date.dayOfMonth.toString(), style = MaterialTheme.typography.bodySmall,
                        color = if (isSelected) colors.onPrimaryContainer else color)
                }
            }
        }
    }
}

@Composable
internal fun RescheduleWorkoutDialog(
    occurrence: PlanSchedule,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
) {
    val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
    var selectedDate by remember(occurrence) { mutableStateOf(today) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reschedule workout") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Move ${occurrence.day.template?.name ?: "workout"} to")
                Text(
                    text = formatOccurrenceDate(selectedDate),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(0 to "Today", 1 to "+1 day", 3 to "+3 days", DAYS_IN_WEEK to "+1 week").forEach { (days, label) ->
                        AssistChip(
                            onClick = { selectedDate = today.plus(days, DateTimeUnit.DAY) },
                            label = { Text(label, maxLines = 1) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selectedDate) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun formatOccurrenceDate(date: LocalDate): String {
    val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
    return when (date) {
        today -> formatHomeDate(date, "Today")
        today.plus(1, DateTimeUnit.DAY) -> formatHomeDate(date, "Tomorrow")
        else -> formatHomeDate(date)
    }
}

@Composable
private fun WorkoutHistoryCard(
    session: WorkoutSession,
    weightUnit: WeightUnit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val totalSets = session.exercises.sumOf { exercise -> exercise.sets.count { it.setType != SetType.Warmup } }
    val totalVolume = session.exercises.sumOf { exercise ->
        exercise.sets.sumOf { if (it.setType == SetType.Warmup) 0.0 else (it.weightKg ?: 0.0) * it.reps }
    }
    val durationText = formatHistoryDuration(session.actualDuration?.inWholeMinutes ?: 0)

    val dateFormatted = formatDate(session.startedAt)

    Box(
        modifier = modifier.fillMaxWidth()
            .testTag("history_${session.sessionId}")
            .clickable(role = Role.Button, onClickLabel = "View workout", onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .heightIn(min = 44.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = session.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$dateFormatted · $durationText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                val volumeText = if (weightUnit == WeightUnit.KG) {
                    formatVolume(totalVolume) + " kg"
                } else {
                    formatVolume(totalVolume * 2.20462) + " lb"
                }
                Text(
                    text = volumeText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$totalSets sets",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

        }
    }
}

@Composable
private fun EmptyHistoryCard(
    hasActiveFilters: Boolean = false,
    modifier: Modifier = Modifier,
) {
    KineticCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = if (hasActiveFilters) "No matching workouts" else "No workouts yet",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (hasActiveFilters) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Clear search or filters",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HistorySearchBar(
    query: String,
    activeFilterCount: Int,
    onQueryChange: (String) -> Unit,
    onFilterClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text("Search workouts") },
            shape = KineticTextFieldDefaults.shape,
            singleLine = true,
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(MaterialSymbols.Outlined.Close, contentDescription = "Clear search")
                    }
                }
            },
            colors = KineticTextFieldDefaults.colors(),
            textStyle = MaterialTheme.typography.bodyMedium,
        )

        Button(
            onClick = onFilterClick,
            modifier = Modifier.heightIn(min = 48.dp),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (activeFilterCount > 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                contentColor = if (activeFilterCount > 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                text = if (activeFilterCount > 0) "Filter ($activeFilterCount)" else "Filter",
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun HistoryFilterSheet(
    state: HomeUiState,
    onDismiss: () -> Unit,
    onClearFilters: () -> Unit,
    onClearDateFilter: () -> Unit,
    onFilterThisWeek: () -> Unit,
    onFilterThisMonth: () -> Unit,
    onFilterLastThreeMonths: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Filter workouts",
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Date range",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.historyDatePreset == app.kinetic.workout.presentation.home.HistoryDatePreset.ALL_TIME,
                        onClick = {
                            onClearDateFilter()
                            onDismiss()
                        },
                        label = { Text("All time") },
                    )
                    FilterChip(
                        selected = state.historyDatePreset == app.kinetic.workout.presentation.home.HistoryDatePreset.THIS_WEEK,
                        onClick = {
                            onFilterThisWeek()
                            onDismiss()
                        },
                        label = { Text("This week") },
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.historyDatePreset == app.kinetic.workout.presentation.home.HistoryDatePreset.THIS_MONTH,
                        onClick = {
                            onFilterThisMonth()
                            onDismiss()
                        },
                        label = { Text("This month") },
                    )
                    FilterChip(
                        selected = state.historyDatePreset == app.kinetic.workout.presentation.home.HistoryDatePreset.LAST_THREE_MONTHS,
                        onClick = {
                            onFilterLastThreeMonths()
                            onDismiss()
                        },
                        label = { Text("3 months") },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onClearFilters) {
                Text("Clear all")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

private fun formatVolume(kg: Double): String {
    return if (kg >= 1000) {
        (kg / 1000).toFixedDecimals(1) + "k"
    } else {
        kg.toFixedDecimals(0)
    }
}

internal fun formatDate(instant: Instant, timeZone: TimeZone = TimeZone.currentSystemDefault()): String {
    return formatHomeDate(instant.toLocalDateTime(timeZone).date)
}

private fun formatHomeDate(date: LocalDate, weekday: String = date.dayOfWeek.name.abbreviated()): String =
    "$weekday, ${date.month.name.abbreviated()} ${date.dayOfMonth}"

private fun String.abbreviated(): String = take(DATE_ABBREVIATION_LENGTH).lowercase().replaceFirstChar { it.uppercase() }

internal fun formatHistoryDuration(minutes: Long): String = if (minutes >= MINUTES_IN_HOUR) {
    "${minutes / MINUTES_IN_HOUR}h ${(minutes % MINUTES_IN_HOUR).toString().padStart(2, '0')}m"
} else {
    "${minutes}m"
}
