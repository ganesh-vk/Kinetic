@file:OptIn(ExperimentalComposeUiApi::class)

package app.kinetic.workout.navigation

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.kinetic.workout.presentation.assistant.AssistantChatScreenModel
import app.kinetic.workout.presentation.assistant.VisualActionResult
import app.kinetic.workout.presentation.assistant.VisualActions
import app.kinetic.workout.presentation.data.DataScreenModel
import app.kinetic.workout.presentation.history.HistoricWorkoutEditorScreenModel
import app.kinetic.workout.presentation.plan.PlanEditorScreenModel
import app.kinetic.workout.presentation.settings.SettingsScreenModel
import app.kinetic.workout.presentation.template.TemplateEditorScreenModel
import app.kinetic.workout.presentation.workout.ActiveWorkoutScreenModel
import app.kinetic.workout.presentation.workout.currentExercise
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import app.kinetic.workout.ui.components.ActiveWorkoutMiniBar
import app.kinetic.workout.ui.components.BottomNavScreen
import app.kinetic.workout.ui.components.KineticBottomNavBar
import app.kinetic.workout.ui.screens.workout.WorkoutScreen
import app.kinetic.workout.ui.screens.history.HistoricWorkoutEditorScreen
import app.kinetic.workout.ui.screens.history.HistoricExerciseReorderScreen
import app.kinetic.workout.ui.screens.home.HomeScreen
import app.kinetic.workout.ui.screens.plan.PlanEditorScreen
import app.kinetic.workout.ui.screens.settings.SettingsScreen
import app.kinetic.workout.ui.screens.settings.RestTimerSettingsScreen
import app.kinetic.workout.ui.screens.workout.ActiveWorkoutScreen
import app.kinetic.workout.ui.screens.workout.ActiveExerciseReorderScreen
import app.kinetic.workout.ui.screens.bodyweight.BodyweightScreen
import app.kinetic.workout.ui.screens.data.DataScreen
import app.kinetic.workout.ui.screens.data.MonthlyReportScreen
import app.kinetic.workout.ui.screens.exercise.ImportExerciseCleanupScreen
import app.kinetic.workout.ui.screens.assistant.AssistantChatScreen
import app.kinetic.workout.ui.screens.assistant.AssistantHistoryScreen
import app.kinetic.workout.ui.screens.assistant.AssistantModelsScreen
import app.kinetic.workout.ui.screens.assistant.visual.VisualHandlers
import org.koin.compose.LocalKoinApplication
import kotlin.time.Duration.Companion.seconds

@Composable
fun AppNavigator() {
    val koin = LocalKoinApplication.current
    val registry = LocalSaveableStateRegistry.current
    val restored = remember(koin) { registry?.consumeRestored(NAVIGATION_STATE_KEY) as? String }
    val owner = viewModel<NavigationOwner>(key = "kinetic-navigation-${koin.hashCode()}") {
        NavigationOwner(koin, NavigationState.restore(restored))
    }
    val navigation = owner.navigation
    val savedContent = rememberSaveableStateHolder()
    val savedEntryKeys = remember { mutableSetOf<Long>() }
    LaunchedEffect(navigation.liveEntryKeys) {
        (savedEntryKeys - navigation.liveEntryKeys).forEach(savedContent::removeState)
        savedEntryKeys.clear()
        savedEntryKeys.addAll(navigation.liveEntryKeys)
    }
    val currentScreen = navigation.currentScreen
    val entryScreenModels = owner.models
    val activeWorkoutModel = owner.activeWorkoutModel
    var showDeleteWorkoutConfirm by remember { mutableStateOf(false) }

    DisposableEffect(registry, owner) {
        val registration = registry?.registerProvider(NAVIGATION_STATE_KEY) { navigation.save() }
        onDispose { registration?.unregister() }
    }

    fun navigateTo(destination: NavDestination) = owner.navigateTo(destination)
    fun replaceWith(destination: NavDestination) = owner.replaceWith(destination)
    fun returnToTabRoot() = owner.returnToTabRoot()
    fun switchTab(tab: BottomNavScreen) = owner.switchTab(tab)
    fun goBack(): Boolean = owner.goBack()

    val showBottomBar = currentScreen is NavDestination.Home ||
        currentScreen is NavDestination.Workout ||
        currentScreen is NavDestination.Data ||
        currentScreen is NavDestination.Settings

    val canGoBack = navigation.canGoBack
    BackHandler(enabled = canGoBack && currentScreen !is NavDestination.WorkoutSummary) {
        goBack()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            if (showBottomBar) {
                Column {
                    if (currentScreen !is NavDestination.ActiveWorkout) {
                        ActiveWorkoutMiniBarHost(
                            activeWorkoutModel = activeWorkoutModel,
                            onOpenActiveWorkout = { navigateTo(NavDestination.ActiveWorkout) },
                            onRequestDelete = { showDeleteWorkoutConfirm = true },
                        )
                    }
                    KineticBottomNavBar(
                        currentRoute = when (currentScreen) {
                            is NavDestination.Home -> BottomNavScreen.HOME.route
                            is NavDestination.Workout -> BottomNavScreen.WORKOUT.route
                            is NavDestination.Data -> BottomNavScreen.DATA.route
                            is NavDestination.Settings -> BottomNavScreen.SETTINGS.route
                            else -> null
                        },
                        onNavigate = { screen ->
                            switchTab(screen)
                        },
                    )
                }
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            savedContent.SaveableStateProvider(navigation.currentEntryKey) {
            when (val dest = currentScreen) {
                is NavDestination.Home -> {
                    owner.ensure(NavDestination.Workout)
                    HomeScreen(
                        screenModel = entryScreenModels.get(dest),
                        workoutScreenModel = entryScreenModels.get(NavDestination.Workout),
                        onNavigateToHistoricWorkout = { sessionId -> navigateTo(NavDestination.HistoricWorkout(sessionId)) },
                        onCreateHistoricWorkout = { navigateTo(NavDestination.HistoricWorkout()) },
                        onNavigateToWorkout = { switchTab(BottomNavScreen.WORKOUT) },
                        onNavigateToActiveWorkout = { navigateTo(NavDestination.ActiveWorkout) },
                    )
                }
                is NavDestination.Workout -> WorkoutScreen(
                    screenModel = entryScreenModels.get(dest),
                    onNavigateToPlanEditor = { planId -> navigateTo(NavDestination.PlanEditor(planId)) },
                    onNavigateToActiveWorkout = { navigateTo(NavDestination.ActiveWorkout) },
                    onNavigateToTemplateEditor = { templateId -> navigateTo(NavDestination.TemplateEditor(templateId)) }
                )
                is NavDestination.Data -> DataScreen(
                    screenModel = entryScreenModels.get(dest),
                    onNavigateToMonthlyReport = { navigateTo(NavDestination.MonthlyReport) },
                    onNavigateToExerciseStats = { exerciseId -> navigateTo(NavDestination.ExerciseStats(exerciseId)) },
                    onNavigateToSettings = { switchTab(BottomNavScreen.SETTINGS) },
                    onNavigateToWorkout = { switchTab(BottomNavScreen.WORKOUT) },
                )
                is NavDestination.MonthlyReport -> MonthlyReportScreen(
                    screenModel = entryScreenModels.get<DataScreenModel>(NavDestination.Data),
                    onBack = { goBack() },
                    onNavigateToExerciseStats = { exerciseId -> navigateTo(NavDestination.ExerciseStats(exerciseId)) },
                )
                is NavDestination.Settings -> SettingsScreen(
                    screenModel = entryScreenModels.get(dest),
                    onNavigateToBodyweight = { navigateTo(NavDestination.Bodyweight) },
                    onNavigateToImportCleanup = { navigateTo(NavDestination.ImportExerciseCleanup) },
                    onNavigateToRestTimerSettings = { navigateTo(NavDestination.RestTimerSettings) },
                    assistantModel = owner.assistantSectionModel,
                    onNavigateToAssistantChat = { navigateTo(NavDestination.AssistantChat) },
                    onNavigateToAssistantModels = { navigateTo(NavDestination.AssistantModels) },
                )
                is NavDestination.RestTimerSettings -> RestTimerSettingsScreen(
                    state = entryScreenModels.get<SettingsScreenModel>(NavDestination.Settings).state.collectAsState().value,
                    screenModel = entryScreenModels.get(NavDestination.Settings),
                    onBack = { goBack() },
                )
                is NavDestination.PlanEditor -> PlanEditorScreen(
                    screenModel = entryScreenModels.get(dest),
                    planId = dest.planId,
                    onBack = { goBack() },
                    onNavigateToTemplateEditor = { templateId, attachToDay ->
                        navigateTo(NavDestination.TemplateEditor(templateId, attachToDay))
                    },
                )
                is NavDestination.HistoricWorkout -> HistoricWorkoutEditorScreen(
                    screenModel = entryScreenModels.get(dest),
                    sessionId = dest.sessionId,
                    onBack = { goBack() },
                    onNavigateToExerciseStats = { exerciseId -> navigateTo(NavDestination.ExerciseStats(exerciseId)) },
                    onNavigateToExerciseReorder = { navigateTo(NavDestination.HistoricExerciseReorder(dest.sessionId)) },
                )
                is NavDestination.HistoricExerciseReorder -> {
                    val model = entryScreenModels.get<HistoricWorkoutEditorScreenModel>(dest)
                    // A restored stack recreates the editor model without composing the editor screen.
                    LaunchedEffect(dest.sessionId) { model.loadSession(dest.sessionId) }
                    val state by model.state.collectAsState()
                    HistoricExerciseReorderScreen(
                        state = state,
                        screenModel = model,
                        onBack = { goBack() },
                    )
                }
                is NavDestination.ActiveWorkout -> {
                    val workoutState by activeWorkoutModel.uiState.collectAsState()
                    ActiveWorkoutScreen(
                        state = workoutState,
                        screenModel = activeWorkoutModel,
                        onBack = { goBack() },
                        onWorkoutCompleted = { sessionId ->
                            replaceWith(NavDestination.WorkoutSummary(sessionId))
                        },
                        onNavigateToExerciseStats = { exerciseId -> navigateTo(NavDestination.ExerciseStats(exerciseId)) },
                        onNavigateToExerciseReorder = { navigateTo(NavDestination.ActiveExerciseReorder) },
                    )
                }
                is NavDestination.ActiveExerciseReorder -> {
                    val workoutState by activeWorkoutModel.uiState.collectAsState()
                    ActiveExerciseReorderScreen(
                        state = workoutState,
                        screenModel = activeWorkoutModel,
                        onBack = { goBack() },
                    )
                }
                is NavDestination.ExerciseStats -> app.kinetic.workout.ui.screens.exercise.ExerciseStatsScreen(
                    screenModel = entryScreenModels.get(dest),
                    exerciseId = dest.exerciseId,
                    onBack = { goBack() },
                    onNavigateToHistoricWorkout = { sessionId -> navigateTo(NavDestination.HistoricWorkout(sessionId)) }
                )
                is NavDestination.WorkoutSummary -> app.kinetic.workout.ui.screens.workout.WorkoutSummaryScreen(
                    screenModel = entryScreenModels.get(dest),
                    sessionId = dest.sessionId,
                    onBack = { returnToTabRoot() },
                    onConfirm = {
                        returnToTabRoot()
                    },
                )
                is NavDestination.TemplateEditor -> app.kinetic.workout.ui.screens.template.TemplateEditorScreen(
                    screenModel = entryScreenModels.get(dest),
                    templateId = dest.templateId,
                    onBack = { goBack() },
                    onNavigateToExerciseReorder = { navigateTo(NavDestination.TemplateExerciseReorder(dest.templateId)) },
                    onSaved = { templateId ->
                        val day = dest.attachToDay
                        if (day == null) true else {
                            val plan = navigation.parentPlan(dest)
                            if (plan == null) false else {
                                entryScreenModels.get<PlanEditorScreenModel>(plan).attachTemplateAndSave(day, templateId)
                            }
                        }
                    },
                )
                is NavDestination.TemplateExerciseReorder -> {
                    val model = entryScreenModels.get<TemplateEditorScreenModel>(dest)
                    // A restored stack recreates the editor model without composing the editor screen.
                    LaunchedEffect(dest.templateId) { model.load(dest.templateId) }
                    val state by model.state.collectAsState()
                    app.kinetic.workout.ui.screens.template.TemplateExerciseReorderScreen(
                        state = state,
                        screenModel = model,
                        onBack = { goBack() },
                    )
                }
                NavDestination.Bodyweight -> BodyweightScreen(
                    screenModel = entryScreenModels.get(dest),
                    onBack = { goBack() },
                )
                NavDestination.ImportExerciseCleanup -> ImportExerciseCleanupScreen(
                    screenModel = entryScreenModels.get(dest),
                    onBack = { goBack() },
                )
                NavDestination.AssistantChat -> {
                    val chatModel = entryScreenModels.get<AssistantChatScreenModel>(dest)
                    val visualHandlers = remember(owner, chatModel) {
                        visualHandlers(koin.get(), chatModel::send, owner::navigateTo)
                    }
                    AssistantChatScreen(
                        screenModel = chatModel,
                        onBack = { goBack() },
                        onOpenModels = { navigateTo(NavDestination.AssistantModels) },
                        onOpenHistory = { navigateTo(NavDestination.AssistantHistory) },
                        visualHandlers = visualHandlers,
                    )
                }
                NavDestination.AssistantHistory -> {
                    val chatModel = entryScreenModels.get<AssistantChatScreenModel>(dest)
                    AssistantHistoryScreen(
                        screenModel = chatModel,
                        onBack = { goBack() },
                        onOpen = { id ->
                            chatModel.open(id)
                            goBack()
                        },
                    )
                }
                NavDestination.AssistantModels -> AssistantModelsScreen(
                    screenModel = entryScreenModels.get(dest),
                    onBack = { goBack() },
                )
            }
            }
        }
    }

    if (showDeleteWorkoutConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteWorkoutConfirm = false },
            title = { Text("Discard workout?") },
            text = { Text("This will permanently delete the current workout. This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteWorkoutConfirm = false
                        activeWorkoutModel.discardSession()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Discard")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteWorkoutConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun visualHandlers(actions: VisualActions, send: (String) -> Unit, navigateTo: (NavDestination) -> Unit) = VisualHandlers(
    onAction = { action ->
        val result = actions.run(action)
        when (result) {
            is VisualActionResult.Refused -> Unit
            is VisualActionResult.Send -> send(result.text)
            is VisualActionResult.OpenTemplate -> navigateTo(NavDestination.TemplateEditor(result.id))
            is VisualActionResult.OpenRoutine -> navigateTo(NavDestination.PlanEditor(result.id))
            VisualActionResult.OpenActiveWorkout -> navigateTo(NavDestination.ActiveWorkout)
        }
        (result as? VisualActionResult.Refused)?.message
    },
    onOpenExercise = { exerciseId -> navigateTo(NavDestination.ExerciseStats(exerciseId)) },
)

private data class ActiveWorkoutMiniBarSummary(
    val title: String,
    val detail: String?,
)

@Composable
private fun ActiveWorkoutMiniBarHost(
    activeWorkoutModel: ActiveWorkoutScreenModel,
    onOpenActiveWorkout: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val initialSummary = remember(activeWorkoutModel) {
        val state = activeWorkoutModel.uiState.value
        val session = state.session ?: return@remember null
        val current = currentExercise(session, state.lastLoggedSessionExerciseId)
        ActiveWorkoutMiniBarSummary(
            title = current?.name ?: "All sets done",
            detail = current?.setLabel,
        )
    }
    val summaryFlow = remember(activeWorkoutModel) {
        activeWorkoutModel.uiState
            .map { state ->
                val session = state.session ?: return@map null
                val current = currentExercise(session, state.lastLoggedSessionExerciseId)
                ActiveWorkoutMiniBarSummary(
                    title = current?.name ?: "All sets done",
                    detail = current?.setLabel,
                )
            }
            .distinctUntilChanged()
    }
    val summary by summaryFlow.collectAsState(initial = initialSummary)
    val activeSummary = summary ?: return
    val timerState by activeWorkoutModel.timerState.collectAsState()
    ActiveWorkoutMiniBar(
        title = activeSummary.title,
        detail = activeSummary.detail,
        clock = timerState.restTimerSeconds.coerceAtLeast(0).seconds
            .takeIf { timerState.isTimerRunning },
        onClick = onOpenActiveWorkout,
        onDelete = onRequestDelete,
    )
}
