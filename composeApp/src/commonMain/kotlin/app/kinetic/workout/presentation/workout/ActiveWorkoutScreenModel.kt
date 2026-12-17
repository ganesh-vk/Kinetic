package app.kinetic.workout.presentation.workout

import app.kinetic.workout.application.WorkoutCompletionWorkflow
import app.kinetic.workout.core.display.effectiveWeightUnit
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.application.WorkoutProgressionCoordinator
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.ExerciseLoad
import app.kinetic.workout.domain.model.load
import app.kinetic.workout.domain.usecase.session.resolveSetLoad
import app.kinetic.workout.ui.components.SetInputState
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.validationError
import app.kinetic.workout.domain.model.ProgressionDeloadReduction
import app.kinetic.workout.domain.model.ProgressionRecommendation
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanPhase
import app.kinetic.workout.domain.model.calculateWorkoutPlanTimeline
import app.kinetic.workout.domain.model.deloadLoadKg
import app.kinetic.workout.domain.model.deloadSessionIds
import app.kinetic.workout.domain.model.recommendProgression
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.startsRestAfterSet
import app.kinetic.workout.domain.model.withNormalizedSupersets
import app.kinetic.workout.domain.model.removeFromSuperset as ungroupSuperset
import app.kinetic.workout.domain.model.supersetWithNext as joinSuperset
import app.kinetic.workout.domain.model.preferences.AdvancedTrackingMode
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.model.preferences.RestDurationSource
import app.kinetic.workout.domain.stats.ExercisePrBaseline
import app.kinetic.workout.domain.stats.PersonalRecordCalculator
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.domain.stats.WarmupCalculator
import app.kinetic.workout.domain.stats.WarmupPlan
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.usecase.session.LogSetUseCase
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.presentation.BaseScreenModel
import app.kinetic.workout.presentation.exercise.exerciseUpdateMessage
import app.kinetic.workout.timer.TimerServiceManager
import app.kinetic.workout.timer.timerClockMillis
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.ZERO
import kotlin.time.Duration.Companion.seconds

enum class TimerMode { TIMER, STOPWATCH }

internal const val MAX_REVIEW_DURATION_SECONDS = 604800L

data class ActiveWorkoutUiState(
    val session: WorkoutSession? = null,
    val availableExercises: List<Exercise> = emptyList(),
    val isBusy: Boolean = false,
    val isCompleting: Boolean = false,
    val finishReview: WorkoutFinishReview? = null,
    val finishDraft: WorkoutFinishReview? = null,
    val photoDrafts: List<String>? = null,
    val message: String? = null,
    val advancedTrackingMode: AdvancedTrackingMode = AdvancedTrackingMode.NONE,
    val previousSets: Map<Int, List<RecordedSet>> = emptyMap(),
    val suggestedSets: Map<Int, List<RecordedSet>> = emptyMap(),
    val previousNotes: Map<String, String?> = emptyMap(),
    val weightUnit: WeightUnit = WeightUnit.KG,
    val showTimerSheet: Boolean = false,
    val defaultRestTimeSeconds: Int = 90,
    val autoStartStopwatch: Boolean = false,
    val restDurationSource: RestDurationSource = RestDurationSource.EXERCISE,
    val pickerMode: TimerMode = TimerMode.TIMER,
    val pickerDurationSeconds: Int = 90,
    val templateNotes: Map<Long, String> = emptyMap(),
    val notesDrafts: Map<Long, String> = emptyMap(),
    val plateMathEnabled: Boolean = false,
    val defaultBarWeightKg: Double = 20.0,
    val defaultPlateDenominations: List<Double> = emptyList(),
    val warmupSetSuggestions: Boolean = true,
    val recordDimensions: Map<ActiveSetRecordKey, Set<PersonalRecordDimension>> = emptyMap(),
    val warmupPlans: Map<Int, WarmupPlan> = emptyMap(),
    val warmupDrafts: Map<Int, List<RecordedSet>> = emptyMap(),
    val progressionSuggestions: Map<Int, ProgressionRecommendation> = emptyMap(),
    val isDeload: Boolean = false,
    /** Occurrence of the most recently logged (not edited) set; drives the current exercise. */
    val lastLoggedSessionExerciseId: Long? = null,
)

data class ActiveSetRecordKey(val exerciseOrder: Int, val setId: Int)

private data class PrBaselineKey(
    val sessionId: String,
    val startedAt: Instant,
    val historyVersion: Int,
    val formula: OneRepMaxFormula,
)

private data class WarmupPlansKey(
    val sessionId: String,
    val startedAt: Instant,
    val exercises: List<Triple<Int, String, WeightUnit?>>,
    val historyVersion: Int,
    val weightUnit: WeightUnit,
    val warmupSetSuggestions: Boolean,
)

class ActiveWorkoutScreenModel(
    private val sessionRepository: WorkoutSessionRepository,
    private val exerciseRepository: ExerciseRepository,
    private val timerServiceManager: TimerServiceManager,
    private val userUseCases: UserUseCases,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
    private val progressionCoordinator: WorkoutProgressionCoordinator = WorkoutProgressionCoordinator(),
    private val timerClock: () -> Long = ::timerClockMillis,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val templateUseCases: TemplateUseCases? = null,
    private val planUseCases: PlanUseCases? = null,
    private val computationDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : BaseScreenModel() {

    private val logSetUseCase = LogSetUseCase(sessionRepository)

    private var lastLoadedSessionKey: Pair<String, List<Triple<Long, Int, String>>>? = null
    private var previousDataJob: Job? = null
    private var exerciseReorderJob: Job? = null
    private var historyObserverJob: Job? = null
    private var exercisesObserverJob: Job? = null
    private var prComputationJob: Job? = null
    private var warmupComputationJob: Job? = null
    private var completedHistory: List<WorkoutSession> = emptyList()
    private var historyLoaded = false
    private var historyVersion = 0
    private var prBaselineKey: PrBaselineKey? = null
    private var cachedPrBaseline: Map<String, ExercisePrBaseline> = emptyMap()
    private var lastWarmupPlansKey: WarmupPlansKey? = null
    private var oneRepMaxFormula = OneRepMaxFormula.EPLEY
    private val restTimerNotificationPermissionGate = RestTimerNotificationPermissionGate()
    private val notesWriteMutex = Mutex()
    private val pickerWriteMutex = Mutex()
    private val setWriteMutex = Mutex()
    private var queuedSetWrites = 0
    private val setStructures = mutableMapOf<Long, List<WorkoutSetStructure>>()
    private val setInputDrafts = mutableMapOf<Pair<Long, String>, List<SetInputState>>()
    private val uncheckedSetSnapshots = mutableMapOf<Pair<Long, String>, MutableMap<Int, RecordedSet>>()
    private val historyOrders = mutableMapOf<Long, Int>()
    private val originalTemplateOrders = mutableMapOf<Long, Int>()
    private val pendingNoteDrafts = mutableMapOf<Long, String>()
    private val noteDebounceJobs = mutableMapOf<Long, Job>()
    // Notes saved without republishing the session; cleared on the next full session update.
    private val persistedNotes = mutableMapOf<Pair<Long, String>, String?>()
    private val pendingSetEdits = mutableMapOf<Pair<Long, Int>, RecordedSet?>()
    private val setEditDebounceJobs = mutableMapOf<Pair<Long, Int>, Job>()

    private val _uiState = MutableStateFlow(ActiveWorkoutUiState())
    val uiState: StateFlow<ActiveWorkoutUiState> = _uiState.asStateFlow()

    private val _timerState = MutableStateFlow(WorkoutTimerState())
    val timerState: StateFlow<WorkoutTimerState> = _timerState.asStateFlow()

    private val completionWorkflow = WorkoutCompletionWorkflow(userUseCases, progressionCoordinator, timeZone)

    private val timerController = WorkoutTimerController(scope, timerServiceManager, timerClock) { timer ->
        _timerState.value = timer
    }

    init {
        scope.launch {
            val recovered = withContext(computationDispatcher) { timerServiceManager.recoverTimer() }
            if (recovered != null) timerController.applyRecoveredTimer(recovered)
        }
        scope.launch {
            sessionRepository.observeActiveSession().retryWhen { _, _ ->
                _uiState.value = _uiState.value.copy(message = "Could not load workout. Retrying…")
                delay(WORKOUT_LOAD_RETRY_MILLIS)
                true
            }.collect { session ->
                handleActiveSessionUpdate(session)
            }
        }
        scope.launch {
            userUseCases.observeUser().collect { user ->
                if (user != null) {
                    if (_uiState.value.advancedTrackingMode != user.preferences.ui.resolvedAdvancedTrackingMode()) {
                        setInputDrafts.clear()
                    }
                    oneRepMaxFormula = user.preferences.workout.oneRepMaxCalculation
                    timerController.timerPreferences = user.preferences.timer
                    _uiState.value = _uiState.value.copy(
                        advancedTrackingMode = user.preferences.ui.resolvedAdvancedTrackingMode(),
                        weightUnit = user.preferences.user.weightUnit,
                        defaultRestTimeSeconds = user.preferences.timer.defaultRestTimeSeconds,
                        autoStartStopwatch = user.preferences.timer.autoStartStopwatch,
                        restDurationSource = user.preferences.timer.restDurationSource,
                        pickerMode = if (user.preferences.timer.pickerStopwatch) TimerMode.STOPWATCH else TimerMode.TIMER,
                        pickerDurationSeconds = user.preferences.timer.pickerDurationSeconds
                            ?: user.preferences.timer.defaultRestTimeSeconds,
                        plateMathEnabled = user.preferences.workout.plateMathEnabled,
                        defaultBarWeightKg = user.preferences.workout.defaultBarWeightKg,
                        defaultPlateDenominations = user.preferences.workout.defaultPlateDenominations,
                        warmupSetSuggestions = user.preferences.workout.warmupSetSuggestions,
                    )
                    updateRecordDimensions()
                    updateWarmupPlans()
                }
            }
        }
    }

    override fun onDispose() {
        cancelAllDebounceJobs()
        super.onDispose()
    }

    private fun cancelAllDebounceJobs() {
        noteDebounceJobs.values.forEach { it.cancel() }
        noteDebounceJobs.clear()
        pendingNoteDrafts.clear()
        setEditDebounceJobs.values.forEach { it.cancel() }
        setEditDebounceJobs.clear()
        pendingSetEdits.clear()
    }

    private fun ensureActiveSessionObservers() {
        if (historyObserverJob == null) {
            historyObserverJob = scope.launch {
                // Completed only: live set edits must not reload previous data for the whole workout.
                sessionRepository.observeHistory(HistoryFilter(status = SessionStatus.COMPLETED)).retryWhen { _, _ ->
                    _uiState.value = _uiState.value.copy(message = "Could not load workout history. Retrying…")
                    delay(WORKOUT_LOAD_RETRY_MILLIS)
                    true
                }.collect { sessions ->
                    val historyChanged = sessions != completedHistory
                    if (!historyChanged && historyLoaded) return@collect
                    completedHistory = sessions
                    historyLoaded = true
                    historyVersion++
                    updateRecordDimensions()
                    updateWarmupPlans()
                    if (historyChanged) {
                        lastLoadedSessionKey = null
                        _uiState.value.session?.let(::loadPreviousDataForSession)
                    }
                }
            }
        }
        if (exercisesObserverJob == null) {
            exercisesObserverJob = scope.launch {
                exerciseRepository.getAllExercises().collect { exercises ->
                    _uiState.value = _uiState.value.copy(availableExercises = exercises)
                }
            }
        }
    }

    private fun stopHistoryObserver() {
        historyObserverJob?.cancel()
        historyObserverJob = null
        prComputationJob?.cancel()
        prComputationJob = null
        warmupComputationJob?.cancel()
        warmupComputationJob = null
        completedHistory = emptyList()
        historyLoaded = false
        historyVersion++
        prBaselineKey = null
        cachedPrBaseline = emptyMap()
        lastWarmupPlansKey = null
    }

    private fun isUnchangedSession(session: WorkoutSession?, previousSession: WorkoutSession?): Boolean {
        if (session != previousSession) return false
        return if (session == null) !_timerState.value.isTimerRunning else historyObserverJob != null
    }

    private fun differsOnlyInExerciseNotes(session: WorkoutSession?, previousSession: WorkoutSession?): Boolean {
        if (session == null || previousSession == null || session.sessionId != previousSession.sessionId) return false
        if (session.exercises.size != previousSession.exercises.size) return false
        // Note writes also advance the session version; the active screen never writes with it.
        return session.copy(version = previousSession.version, exercises = session.exercises.mapIndexed { index, exercise ->
            exercise.copy(notes = previousSession.exercises[index].notes)
        }) == previousSession
    }

    private fun pruneDraftsForSession(session: WorkoutSession?, previousSession: WorkoutSession?) {
        if (session?.sessionId != previousSession?.sessionId) {
            setStructures.clear()
            setInputDrafts.clear()
            uncheckedSetSnapshots.clear()
            originalTemplateOrders.clear()
            historyOrders.clear()
            cancelAllDebounceJobs()
        }
        val identities = session?.exercises?.map { it.sessionExerciseId to it.exercise.id }.orEmpty().toSet()
        setInputDrafts.keys.retainAll(identities)
        uncheckedSetSnapshots.keys.retainAll(identities)
        session?.exercises?.forEach { occurrence ->
            val previous = previousSession?.exercises?.firstOrNull { it.sessionExerciseId == occurrence.sessionExerciseId }
            if (previous != null && previous.exercise.id != occurrence.exercise.id) {
                historyOrders.remove(occurrence.sessionExerciseId)
                originalTemplateOrders.remove(occurrence.sessionExerciseId)
                setStructures.remove(occurrence.sessionExerciseId)
            }
            if (previous?.exercise?.trackingType != occurrence.exercise.trackingType ||
                previous?.exercise?.load != occurrence.exercise.load
            ) {
                setInputDrafts.remove(occurrence.sessionExerciseId to occurrence.exercise.id)
            }
        }
    }

    private fun handleActiveSessionUpdate(session: WorkoutSession?) {
        val previousSession = _uiState.value.session
        if (isUnchangedSession(session, previousSession)) return
        if (historyObserverJob != null && differsOnlyInExerciseNotes(session, previousSession)) {
            // Typed notes already live in the field; republishing would recompose the whole workout.
            session?.exercises?.forEach { persistedNotes[it.sessionExerciseId to it.exercise.id] = it.notes }
            return
        }
        persistedNotes.clear()
        if (session != null) ensureActiveSessionObservers() else stopHistoryObserver()
        pruneDraftsForSession(session, previousSession)
        val exerciseRowsChanged = session != null && previousSession != null &&
            session.historyKey() != previousSession.historyKey()
        if (session == null && (previousSession != null || _timerState.value.isTimerRunning)) {
            stopRestTimer()
            lastLoadedSessionKey = null
            previousDataJob?.cancel()
            previousDataJob = null
        }
        val sameSession = session != null && session.sessionId == previousSession?.sessionId
        val inlineDimensions = session?.let(::recordDimensionsIfBaselineReady)
        _uiState.value = buildUpdatedSessionState(
            current = _uiState.value,
            session = session,
            previousSession = previousSession,
            sameSession = sameSession,
            exerciseRowsChanged = exerciseRowsChanged,
            inlineDimensions = inlineDimensions,
        )
        if (inlineDimensions == null) updateRecordDimensions()
        updateWarmupPlans()
        if (session != null) loadPreviousDataForSession(session)
    }

    private fun matchingExerciseOrders(previous: WorkoutSession?, updated: WorkoutSession?): Map<Int, Int> {
        if (previous == null || updated == null || previous.sessionId != updated.sessionId) return emptyMap()
        val byIdentity = updated.exercises.associateBy { it.sessionExerciseId to it.exercise.id }
        return previous.exercises.mapNotNull { old ->
            byIdentity[old.sessionExerciseId to old.exercise.id]?.let { old.order to it.order }
        }.toMap()
    }

    private fun buildUpdatedSessionState(
        current: ActiveWorkoutUiState,
        session: WorkoutSession?,
        previousSession: WorkoutSession?,
        sameSession: Boolean,
        exerciseRowsChanged: Boolean,
        inlineDimensions: Map<ActiveSetRecordKey, Set<PersonalRecordDimension>>?,
    ): ActiveWorkoutUiState {
        val newOrders = if (exerciseRowsChanged) matchingExerciseOrders(previousSession, session) else emptyMap()
        fun <T> Map<Int, T>.followingExercises(): Map<Int, T> = when {
            !sameSession -> emptyMap()
            !exerciseRowsChanged -> this
            else -> mapNotNull { (order, value) -> newOrders[order]?.let { it to value } }.toMap()
        }
        return current.copy(
            session = session,
            message = if (sameSession) current.message else null,
            finishReview = if (sameSession) current.finishReview else null,
            finishDraft = if (sameSession) current.finishDraft else null,
            photoDrafts = if (sameSession) current.photoDrafts else null,
            notesDrafts = if (sameSession) current.notesDrafts else emptyMap(),
            templateNotes = if (sameSession) current.templateNotes else emptyMap(),
            previousSets = current.previousSets.followingExercises(),
            suggestedSets = current.suggestedSets.followingExercises(),
            progressionSuggestions = current.progressionSuggestions.followingExercises(),
            isDeload = sameSession && current.isDeload,
            previousNotes = if (sameSession) current.previousNotes else emptyMap(),
            recordDimensions = inlineDimensions ?: current.recordDimensions.following(sameSession, exerciseRowsChanged, newOrders),
            warmupPlans = current.warmupPlans.followingExercises(),
            warmupDrafts = current.warmupDrafts.followingExercises(),
        )
    }

    private fun recordDimensionsIfBaselineReady(
        session: WorkoutSession,
    ): Map<ActiveSetRecordKey, Set<PersonalRecordDimension>>? {
        if (!historyLoaded) return null
        val key = PrBaselineKey(session.sessionId, session.startedAt, historyVersion, oneRepMaxFormula)
        if (key != prBaselineKey) return null
        return computeSessionRecordDimensions(session, cachedPrBaseline, oneRepMaxFormula)
    }

    private fun updateRecordDimensions() {
        val session = _uiState.value.session
        if (session == null || !historyLoaded) {
            prComputationJob?.cancel()
            prComputationJob = null
            if (_uiState.value.recordDimensions.isNotEmpty()) {
                _uiState.value = _uiState.value.copy(recordDimensions = emptyMap())
            }
            return
        }
        val key = PrBaselineKey(session.sessionId, session.startedAt, historyVersion, oneRepMaxFormula)
        if (key == prBaselineKey) {
            val dimensions = computeSessionRecordDimensions(session, cachedPrBaseline, oneRepMaxFormula)
            if (dimensions != _uiState.value.recordDimensions) {
                _uiState.value = _uiState.value.copy(recordDimensions = dimensions)
            }
            return
        }
        prComputationJob?.cancel()
        val historySnapshot = completedHistory
        prComputationJob = scope.launch {
            val baseline = withContext(computationDispatcher) {
                PersonalRecordCalculator.baselinesBefore(
                    startedAt = key.startedAt,
                    completedHistory = historySnapshot.filter { it.sessionId != key.sessionId },
                    formula = key.formula,
                )
            }
            val current = _uiState.value.session ?: return@launch
            if (current.sessionId != key.sessionId ||
                current.startedAt != key.startedAt ||
                historyVersion != key.historyVersion ||
                oneRepMaxFormula != key.formula
            ) {
                return@launch
            }
            prBaselineKey = key
            cachedPrBaseline = baseline
            val dimensions = computeSessionRecordDimensions(current, baseline, key.formula)
            if (dimensions != _uiState.value.recordDimensions) {
                _uiState.value = _uiState.value.copy(recordDimensions = dimensions)
            }
        }
    }

    private fun app.kinetic.workout.domain.model.preferences.UiPreferences.resolvedAdvancedTrackingMode(): AdvancedTrackingMode = when {
        advancedTrackingMode != AdvancedTrackingMode.NONE -> advancedTrackingMode
        showRpe -> AdvancedTrackingMode.RPE
        showRir -> AdvancedTrackingMode.RIR
        else -> AdvancedTrackingMode.NONE
    }

    private fun loadPreviousDataForSession(session: WorkoutSession) {
        val sessionKey = session.historyKey()
        if (sessionKey == lastLoadedSessionKey) return
        lastLoadedSessionKey = sessionKey
        previousDataJob?.cancel()
        val historySnapshot = completedHistory
        // Keep duplicate occurrences aligned with their original history and template slots after reordering.
        val referenceOrders = session.exercises.associate { row ->
            row.sessionExerciseId to historyOrders.getOrPut(row.sessionExerciseId) { row.order }
        }
        previousDataJob = scope.launch {
            val plan = session.planId?.let { planId -> (planUseCases?.getById(planId) as? AppResult.Success)?.data }
            val template = session.templateId?.let { id ->
                (templateUseCases?.getById(id) as? AppResult.Success)?.data
            }
            val prevNotesMap = sessionRepository.getLastExerciseNotes(session.exercises.map { it.exercise.id }.distinct())
            val computed = withContext(computationDispatcher) {
                val (phase, history) = planPhaseAndTrainingHistory(session, plan, historySnapshot)
                val setHistory = resolveActiveSetHistory(session, history, referenceOrders)
                val progressionSuggestions = resolveProgressionSuggestions(session, template, setHistory, phase, referenceOrders)
                val templateNotes = session.exercises.mapNotNull { occurrence ->
                    val guidance = template?.exercises
                        ?.firstOrNull { it.order == referenceOrders[occurrence.sessionExerciseId] && it.exercise.id == occurrence.exercise.id }
                        ?.notes ?: template?.exercises?.singleOrNull { it.exercise.id == occurrence.exercise.id }?.notes
                    guidance?.takeIf { it.isNotBlank() }?.let { occurrence.sessionExerciseId to it }
                }.toMap()
                PreviousSessionData(phase, setHistory, progressionSuggestions, templateNotes)
            }

            val currentKey = _uiState.value.session?.historyKey()
            if (currentKey == sessionKey) {
                val unused = template?.exercises.orEmpty().filter { it.order !in originalTemplateOrders.values }.toMutableList()
                session.exercises.filter { it.sessionExerciseId !in originalTemplateOrders }.forEach { occurrence ->
                    val match = unused.firstOrNull { it.order == referenceOrders[occurrence.sessionExerciseId] && it.exercise.id == occurrence.exercise.id }
                        ?: unused.firstOrNull { it.exercise.id == occurrence.exercise.id && it.setTargets == occurrence.plannedSetTargets }
                    if (match != null) {
                        originalTemplateOrders[occurrence.sessionExerciseId] = match.order
                        unused.remove(match)
                    }
                }
                _uiState.value = _uiState.value.copy(
                    isDeload = computed.phase == WorkoutPlanPhase.DELOAD,
                    previousSets = computed.setHistory.previousSets,
                    suggestedSets = computed.setHistory.suggestedSets,
                    progressionSuggestions = computed.progressionSuggestions,
                    previousNotes = prevNotesMap,
                    templateNotes = computed.templateNotes,
                )
            }
        }
    }

    /** The session's plan phase, and completed history without deload sessions of that plan. */
    private fun planPhaseAndTrainingHistory(
        session: WorkoutSession,
        plan: WorkoutPlan?,
        history: List<WorkoutSession>,
    ): Pair<WorkoutPlanPhase?, List<WorkoutSession>> {
        if (plan == null) return null to history
        // Deload sessions never become the reference for later sets or progression.
        return sessionPlanPhase(plan, history, session, timeZone()) to
            history.withoutDeloadSessions(plan, timeZone())
    }

    private fun resolveProgressionSuggestions(
        session: WorkoutSession,
        template: app.kinetic.workout.domain.model.WorkoutTemplate?,
        setHistory: ActiveSetHistory,
        phase: WorkoutPlanPhase?,
        referenceOrders: Map<Long, Int>,
    ): Map<Int, ProgressionRecommendation> {
        if (template == null) return emptyMap()
        val deloadReduction = ProgressionDeloadReduction().takeIf { phase == WorkoutPlanPhase.DELOAD }
        return session.exercises.mapNotNull { current ->
            if (current.exercise.trackingType == ExerciseTrackingType.DURATION) return@mapNotNull null
            val matches = template.exercises.filter { it.exercise.id == current.exercise.id }
            val target = matches.firstOrNull { it.order == referenceOrders[current.sessionExerciseId] }
                ?: matches.singleOrNull()?.takeIf { session.exercises.count { it.exercise.id == current.exercise.id } == 1 }
                ?: return@mapNotNull null
            val previous = setHistory.routineSessions[current.exercise.id] ?: return@mapNotNull null
            val logged = previous.exercises.firstOrNull { it.order == target.order && it.exercise.id == target.exercise.id }
                ?: previous.exercises.singleOrNull { it.exercise.id == target.exercise.id }?.takeIf { matches.size == 1 }
                ?: return@mapNotNull null
            recommendProgression(
                exerciseInTemplate = target.copy(order = logged.order),
                previousSession = previous,
                planPhase = phase,
                deloadReduction = deloadReduction,
            )?.let { current.order to it }
        }.toMap()
    }

    fun startFreestyleSession() {
        scope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true, message = null)
            when (val result = sessionRepository.startSession(name = "Freestyle Workout")) {
                is AppResult.Success -> {
                    val firstExercise = _uiState.value.availableExercises.firstOrNull()
                        ?: exerciseRepository.getAllExercises().first().firstOrNull()
                    val session = if (firstExercise != null) {
                        addExercise(result.data, firstExercise)
                    } else {
                        result.data
                    }
                    ensureActiveSessionObservers()
                    _uiState.value = _uiState.value.copy(session = session, isBusy = false)
                }
                is AppResult.Error -> {
                    _uiState.value = _uiState.value.copy(
                        isBusy = false,
                        message = "Could not start workout. Please try again.",
                    )
                }
            }
        }
    }

    fun updateWeightUnit(unit: WeightUnit) {
        scope.launch {
            when (
                userUseCases.updatePreferences { preferences ->
                    preferences.copy(user = preferences.user.copy(weightUnit = unit))
                }
            ) {
                is AppResult.Success -> Unit
                is AppResult.Error -> {
                    _uiState.value = _uiState.value.copy(message = "Could not update weight unit. Please try again.")
                }
            }
        }
    }

    fun logSet(
        exerciseOrder: Int,
        setOrder: Int,
        reps: Int,
        weightKg: Double?,
        setType: SetType,
        rpe: Double?,
        onResult: (Boolean) -> Unit = {},
        duration: Duration? = null,
    ) = writeSet(exerciseOrder, RecordedSet(id = setOrder, reps = reps, weightKg = weightKg, duration = duration,
        setType = setType, rpe = rpe), isEdit = false, onResult = onResult)

    /**
     * Re-saves a logged set at its order with edited values, keeping its load snapshot and
     * without restarting the clock. A null [edited] set is invalid input and is not saved.
     */
    fun editLoggedSet(exerciseOrder: Int, setOrder: Int, edited: RecordedSet?, debounce: Boolean = false) {
        val occurrence = _uiState.value.session?.exercises?.firstOrNull { it.order == exerciseOrder } ?: return
        if (occurrence.sets.none { it.id == setOrder }) return
        val occurrenceId = occurrence.sessionExerciseId
        val key = occurrenceId to setOrder
        setEditDebounceJobs.remove(key)?.cancel()
        if (debounce) {
            pendingSetEdits[key] = edited
            setEditDebounceJobs[key] = scope.launch {
                delay(SET_EDIT_DEBOUNCE_MILLIS)
                setEditDebounceJobs.remove(key)
                val latest = pendingSetEdits.remove(key)
                commitLoggedSetEdit(occurrenceId, setOrder, latest)
            }
            return
        }
        pendingSetEdits.remove(key)
        commitLoggedSetEdit(occurrenceId, setOrder, edited)
    }

    private fun commitLoggedSetEdit(occurrenceId: Long, setOrder: Int, edited: RecordedSet?) {
        val occurrence = _uiState.value.session?.exercises?.firstOrNull { it.sessionExerciseId == occurrenceId } ?: return
        if (occurrence.sets.none { it.id == setOrder }) return
        if (edited == null) {
            _uiState.value = _uiState.value.copy(message = INVALID_SET_EDIT_MESSAGE)
            return
        }
        writeSet(occurrence.order, edited.copy(id = setOrder), isEdit = true)
    }

    private fun flushPendingSetEdits(): Boolean {
        if (pendingSetEdits.isEmpty()) return false
        setEditDebounceJobs.values.forEach { it.cancel() }
        setEditDebounceJobs.clear()
        val edits = pendingSetEdits.toMap()
        pendingSetEdits.clear()
        edits.forEach { (key, edited) ->
            commitLoggedSetEdit(key.first, key.second, edited)
        }
        return true
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod") // One queued path keeps logging and edit validation identical.
    private fun writeSet(exerciseOrder: Int, entry: RecordedSet, isEdit: Boolean, onResult: (Boolean) -> Unit = {}) {
        val setOrder = entry.id
        val state = _uiState.value
        val session = state.session
        val occurrence = session?.exercises?.firstOrNull { it.order == exerciseOrder }
        val trackingType = occurrence?.exercise?.trackingType
        if (session == null || !canQueueSetWrite() || trackingType == null || occurrence == null) {
            onResult(false)
            return
        }
        val set = entry.copy(
            weightKg = if (occurrence.exercise.load == ExerciseLoad.BODYWEIGHT && entry.weightKg == null) 0.0 else entry.weightKg,
        )
        val validInput = set.validationError(trackingType) == null && when (trackingType) {
            ExerciseTrackingType.WEIGHT_REPS -> set.duration == null
            ExerciseTrackingType.DURATION -> set.rpe == null
        }
        if (!validInput) {
            if (isEdit) _uiState.value = _uiState.value.copy(message = INVALID_SET_EDIT_MESSAGE)
            onResult(false)
            return
        }
        launchQueuedSetWrite {
            val current = currentOccurrence(session.sessionId, occurrence)
            val logged = current?.sets?.firstOrNull { it.id == setOrder }
            if (current == null || (isEdit && logged == null)) {
                onResult(false)
                return@launchQueuedSetWrite
            }
            val previous = logged
                ?: uncheckedSetSnapshots[current.sessionExerciseId to current.exercise.id]?.get(setOrder)
            val toSave = if (logged != null && isEdit) {
                set.copy(restTaken = logged.restTaken, distanceMeters = logged.distanceMeters, notes = logged.notes)
            } else {
                set
            }
            val result = when (val performed = sessionRepository.resolveSetLoad(current.exercise, toSave, previous)) {
                is AppResult.Success -> logSetUseCase(session.sessionId, exerciseOrder, performed.data, trackingType = trackingType)
                is AppResult.Error -> performed
            }
            if (_uiState.value.session?.sessionId != session.sessionId) {
                onResult(false)
                return@launchQueuedSetWrite
            }
            when (result) {
                is AppResult.Success -> {
                    uncheckedSetSnapshots[current.sessionExerciseId to current.exercise.id]?.remove(setOrder)
                    val updatedDimensions = recordDimensionsIfBaselineReady(result.data)
                    _uiState.value = _uiState.value.copy(
                        session = result.data,
                        lastLoggedSessionExerciseId = if (isEdit) {
                            _uiState.value.lastLoggedSessionExerciseId
                        } else {
                            current.sessionExerciseId
                        },
                        recordDimensions = updatedDimensions ?: _uiState.value.recordDimensions,
                    )
                    if (updatedDimensions == null) updateRecordDimensions()
                    updateWarmupPlans()
                    if (!isEdit) startAutomaticClock(result.data, exerciseOrder)
                    onResult(true)
                }
                is AppResult.Error -> {
                    _uiState.value = _uiState.value.copy(message = "Could not log set. Please try again.")
                    onResult(false)
                }
            }
        }
    }

    private fun canQueueSetWrite(): Boolean = !_uiState.value.isBusy || queuedSetWrites > 0

    /**
     * Set writes (and discard) run one at a time in tap order instead of rejecting a
     * quick second tap while the first write is in flight. isBusy stays set until the
     * queue drains so other workout actions still wait for it.
     */
    private fun launchQueuedSetWrite(write: suspend () -> Unit) {
        queuedSetWrites++
        _uiState.value = _uiState.value.copy(isBusy = true, message = null)
        scope.launch {
            try {
                setWriteMutex.withLock { write() }
            } finally {
                queuedSetWrites--
                if (queuedSetWrites == 0 && !_uiState.value.isCompleting) {
                    _uiState.value = _uiState.value.copy(isBusy = false)
                }
            }
        }
    }

    private fun currentOccurrence(sessionId: String, occurrence: ExerciseInSession): ExerciseInSession? =
        _uiState.value.session?.takeIf { it.sessionId == sessionId }?.exercises
            ?.firstOrNull { it.order == occurrence.order }
            ?.takeIf { it.sessionExerciseId == occurrence.sessionExerciseId && it.exercise.id == occurrence.exercise.id }

    /** Unlogging keeps the row draft and its original performed-load snapshot, not a new measurement. */
    fun uncheckSet(exerciseOrder: Int, setOrder: Int, onResult: (Boolean) -> Unit = {}) {
        cancelPendingSetEdit(exerciseOrder, setOrder)
        removeSet(exerciseOrder, setOrder) { occurrence, original ->
            if (occurrence != null && original != null) {
                uncheckedSetSnapshots.getOrPut(occurrence.sessionExerciseId to occurrence.exercise.id) { mutableMapOf() }[setOrder] = original
            }
            onResult(original != null)
        }
    }

    private fun cancelPendingSetEdit(exerciseOrder: Int, setOrder: Int) {
        val occurrenceId = _uiState.value.session?.exercises
            ?.firstOrNull { it.order == exerciseOrder }?.sessionExerciseId ?: return
        val key = occurrenceId to setOrder
        setEditDebounceJobs.remove(key)?.cancel()
        pendingSetEdits.remove(key)
    }

    private fun cancelPendingEditsForOccurrence(occurrenceId: Long) {
        val matchingKeys = setEditDebounceJobs.keys.filter { it.first == occurrenceId } +
            pendingSetEdits.keys.filter { it.first == occurrenceId }
        matchingKeys.forEach { key ->
            setEditDebounceJobs.remove(key)?.cancel()
            pendingSetEdits.remove(key)
        }
    }

    fun discardSetDraft(exerciseOrder: Int, setOrder: Int) {
        val occurrence = _uiState.value.session?.exercises?.firstOrNull { it.order == exerciseOrder } ?: return
        val identity = occurrence.sessionExerciseId to occurrence.exercise.id
        uncheckedSetSnapshots[identity]?.remove(setOrder)
        setInputDrafts[identity]?.let { inputs -> setInputDrafts[identity] = inputs.filterNot { it.setOrder == setOrder } }
    }

    fun retainSetInputs(exerciseOrder: Int, inputs: List<SetInputState>) {
        val occurrence = _uiState.value.session?.exercises?.firstOrNull { it.order == exerciseOrder } ?: return
        if (_uiState.value.isCompleting) return
        val identity = occurrence.sessionExerciseId to occurrence.exercise.id
        setInputDrafts[identity] = inputs
        inputs.filter { !it.completed && it.hasLoadSnapshot && it.setOrder != null }.forEach { input ->
            val order = requireNotNull(input.setOrder)
            if (occurrence.sets.none { it.id == order }) {
                uncheckedSetSnapshots.getOrPut(identity) { mutableMapOf() }.getOrPut(order) {
                    RecordedSet(id = order, reps = input.reps.toIntOrNull() ?: 0,
                        weightKg = input.performedWeightKg, bodyweightKg = input.bodyweightKg)
                }
            }
        }
    }

    fun retainedSetInputs(occurrenceId: Long, exerciseId: String): List<SetInputState>? = setInputDrafts[occurrenceId to exerciseId]

    fun deleteSet(exerciseOrder: Int, setOrder: Int, onResult: (Boolean) -> Unit = {}) {
        cancelPendingSetEdit(exerciseOrder, setOrder)
        removeSet(exerciseOrder, setOrder) { _, removed -> onResult(removed != null) }
    }

    /** Reports the occurrence and the removed set, or a null set when nothing was removed. */
    private fun removeSet(exerciseOrder: Int, setOrder: Int, onResult: (ExerciseInSession?, RecordedSet?) -> Unit) {
        val session = _uiState.value.session
        val exercise = session?.exercises?.firstOrNull { it.order == exerciseOrder }
        if (session == null || !canQueueSetWrite() || exercise == null) {
            onResult(null, null)
            return
        }

        launchQueuedSetWrite {
            val current = currentOccurrence(session.sessionId, exercise)
            val original = current?.sets?.firstOrNull { it.id == setOrder }
            if (current == null || original == null) {
                onResult(null, null)
                return@launchQueuedSetWrite
            }
            when (val result = sessionRepository.deleteSet(session.sessionId, exerciseOrder, setOrder)) {
                is AppResult.Success -> {
                    if (_uiState.value.session?.sessionId != session.sessionId) {
                        onResult(null, null)
                        return@launchQueuedSetWrite
                    }
                    discardSetDraft(exerciseOrder, setOrder)
                    val updatedDimensions = recordDimensionsIfBaselineReady(result.data)
                    _uiState.value = _uiState.value.copy(
                        session = result.data,
                        recordDimensions = updatedDimensions ?: _uiState.value.recordDimensions,
                    )
                    if (updatedDimensions == null) updateRecordDimensions()
                    updateWarmupPlans()
                    onResult(current, original)
                }
                is AppResult.Error -> {
                    _uiState.value = _uiState.value.copy(message = "Could not remove set. Please try again.")
                    onResult(null, null)
                }
            }
        }
    }

    private fun startAutomaticClock(session: WorkoutSession, exerciseOrder: Int) {
        // Within a superset the next exercise follows immediately; rest starts after the group's last exercise.
        val index = session.exercises.indexOfFirst { it.order == exerciseOrder }
        if (index >= 0 && !startsRestAfterSet(session.exercises.map { it.supersetGroup }, index)) return
        if (_uiState.value.autoStartStopwatch) {
            startStopwatch()
        } else {
            val seconds = resolveRestDurationSeconds(session, exerciseOrder)
            if (seconds > 0) startRestTimer(seconds)
        }
    }

    /**
     * Adds calculator rows as unchecked drafts. Existing set rows remain
     * untouched; checking a draft uses the normal logSet persistence path.
     */
    fun applyWarmupSuggestions(exerciseOrder: Int, requestedFirstSetOrder: Int? = null): Boolean {
        val state = _uiState.value
        val session = state.session ?: return false
        val exercise = session.exercises
            .firstOrNull { it.order == exerciseOrder }
            ?.takeIf { it.exercise.trackingType == ExerciseTrackingType.WEIGHT_REPS }
            ?: return false
        val plan = state.warmupPlans[exerciseOrder]
            ?.takeIf { state.warmupSetSuggestions }
            ?: return false
        if (exercise.sets.any { it.setType == SetType.Warmup } || !state.warmupDrafts[exerciseOrder].isNullOrEmpty()) {
            _uiState.value = state.copy(message = "Warm-up rows are already present for this exercise.")
            return false
        }

        val nextSetOrder = maxOf(
            exercise.sets.maxOfOrNull { it.id } ?: 0,
            exercise.plannedSetTargets.maxOfOrNull { it.order } ?: 0,
            requestedFirstSetOrder?.minus(1) ?: 0,
        ) + 1
        val drafts = plan.suggestions.mapIndexed { index, suggestion ->
            RecordedSet(
                id = nextSetOrder + index,
                setType = SetType.Warmup,
                reps = suggestion.reps,
                weightKg = suggestion.weightKg,
            )
        }
        _uiState.value = state.copy(
            warmupDrafts = state.warmupDrafts + (exerciseOrder to drafts),
            message = null,
        )
        return true
    }

    private fun updateWarmupPlans() {
        val state = _uiState.value
        val session = state.session
        if (!state.warmupSetSuggestions || session == null) {
            lastWarmupPlansKey = null
            warmupComputationJob?.cancel()
            warmupComputationJob = null
            if (state.warmupPlans.isNotEmpty()) {
                _uiState.value = state.copy(warmupPlans = emptyMap())
            }
            return
        }
        val key = WarmupPlansKey(
            sessionId = session.sessionId,
            startedAt = session.startedAt,
            exercises = session.exercises.map { Triple(it.order, it.exercise.id, it.exercise.weightUnitOverride) },
            historyVersion = historyVersion,
            weightUnit = state.weightUnit,
            warmupSetSuggestions = state.warmupSetSuggestions,
        )
        if (key == lastWarmupPlansKey) return
        lastWarmupPlansKey = key
        warmupComputationJob?.cancel()
        val historySnapshot = completedHistory
        warmupComputationJob = scope.launch {
            val plans = withContext(computationDispatcher) {
                computeWarmupPlans(session, historySnapshot, key.weightUnit)
            }
            if (lastWarmupPlansKey == key && _uiState.value.session?.sessionId == session.sessionId) {
                if (plans != _uiState.value.warmupPlans) {
                    _uiState.value = _uiState.value.copy(warmupPlans = plans)
                }
            }
        }
    }

    private fun WorkoutSession.historyKey() = sessionId to exercises.map { Triple(it.sessionExerciseId, it.order, it.exercise.id) }

    private fun resolveRestDurationSeconds(session: WorkoutSession, exerciseOrder: Int): Int =
        session.exercises.find { it.order == exerciseOrder }?.let { resolveRestDurationSeconds(it) } ?: 0

    private fun resolveRestDurationSeconds(occurrence: ExerciseInSession): Int {
        val templateRest = occurrence.restBetweenSets?.inWholeSeconds?.toInt()?.takeIf { it > 0 }
            ?.takeIf { _uiState.value.restDurationSource == RestDurationSource.TEMPLATE }
        return templateRest ?: occurrence.exercise.defaultRestSeconds.coerceAtLeast(0)
    }

    fun exerciseRestSeconds(exerciseOrder: Int): Int = _uiState.value.session
        ?.let { resolveRestDurationSeconds(it, exerciseOrder) } ?: 0

    /** Rest seconds for a stable session-exercise occurrence id, independent of its current order. */
    fun exerciseRestSeconds(occurrenceId: Long): Int = _uiState.value.session
        ?.exercises?.firstOrNull { it.sessionExerciseId == occurrenceId }
        ?.let { resolveRestDurationSeconds(it) } ?: 0

    fun updateExerciseRest(
        occurrenceId: Long,
        seconds: Int,
        onSaved: () -> Unit = {},
        onFailure: () -> Unit = {},
    ) {
        val session = _uiState.value.session
        if (session == null || seconds < 0) {
            onFailure()
            return
        }
        scope.launch {
            when (sessionRepository.updateExerciseRest(session.sessionId, occurrenceId, seconds)) {
                is AppResult.Success -> {
                    val current = _uiState.value.session
                    if (current?.sessionId != session.sessionId || current.exercises.none { it.sessionExerciseId == occurrenceId }) {
                        onFailure()
                        return@launch
                    }
                    onSaved()
                }
                is AppResult.Error -> onFailure()
            }
        }
    }

    fun supersetWithNext(occurrenceId: Long) = updateSupersets(occurrenceId, ::joinSuperset)

    fun removeFromSuperset(occurrenceId: Long) = updateSupersets(occurrenceId, ::ungroupSuperset)

    private fun updateSupersets(occurrenceId: Long, change: (List<Int?>, Int) -> List<Int?>) {
        val state = _uiState.value
        val session = state.session ?: return
        val index = session.exercises.indexOfFirst { it.sessionExerciseId == occurrenceId }
        if (state.isBusy || state.isCompleting || index < 0) return
        val groups = change(session.exercises.map { it.supersetGroup }, index)
        val updates = session.exercises.mapIndexed { position, exercise -> exercise.sessionExerciseId to groups[position] }.toMap()
        scope.launch {
            when (val result = sessionRepository.updateSupersetGroups(session.sessionId, updates)) {
                is AppResult.Success -> {
                    if (_uiState.value.session?.sessionId != session.sessionId) return@launch
                    _uiState.value = _uiState.value.copy(session = result.data)
                }
                is AppResult.Error -> _uiState.value = _uiState.value.copy(message = "Could not update superset. Try again.")
            }
        }
    }

    fun logDemoSet() {
        val session = _uiState.value.session ?: return
        val exercise = session.exercises.firstOrNull() ?: return
        scope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true, message = null)
            val set = if (exercise.exercise.trackingType == ExerciseTrackingType.DURATION) {
                RecordedSet(reps = 1, weightKg = null, duration = 60.seconds, setType = SetType.Normal)
            } else {
                RecordedSet(reps = 8, weightKg = 60.0, setType = SetType.Normal)
            }
            when (
                val result = logSetUseCase(
                    session.sessionId,
                    exercise.order,
                    set,
                    trackingType = exercise.exercise.trackingType,
                )
            ) {
                is AppResult.Success -> {
                    _uiState.value = _uiState.value.copy(session = result.data, isBusy = false)
                    updateRecordDimensions()
                    updateWarmupPlans()
                }
                is AppResult.Error -> {
                    _uiState.value = _uiState.value.copy(
                        isBusy = false,
                        message = "Could not log set. Please try again.",
                    )
                }
            }
        }
    }

    fun retainSetStructure(occurrenceId: Long, rows: List<WorkoutSetStructure>) {
        if (!_uiState.value.isCompleting) setStructures[occurrenceId] = rows
    }

    fun retainedSetStructure(occurrenceId: Long): List<WorkoutSetStructure>? = setStructures[occurrenceId]

    fun openFinishReview() {
        val state = _uiState.value
        val session = state.session ?: return
        if (state.isBusy) return
        if (flushPendingSetEdits()) {
            scope.launch {
                setWriteMutex.withLock {}
                val updated = _uiState.value
                val currentSession = updated.session?.takeIf { it.sessionId == session.sessionId } ?: return@launch
                if (updated.isCompleting) return@launch
                showFinishReview(updated, currentSession)
            }
            return
        }
        showFinishReview(state, session)
    }

    private fun showFinishReview(state: ActiveWorkoutUiState, session: WorkoutSession) {
        val draft = state.finishDraft
        val duration = draft?.takeIf { it.editedDuration != null }?.preciseDuration
            ?: (kotlinx.datetime.Clock.System.now() - session.startedAt).coerceAtLeast(1.seconds)
        _uiState.value = state.copy(message = null, finishDraft = null, finishReview = WorkoutFinishReview(
            draft?.name ?: session.name, draft?.notes ?: session.notes.orEmpty(),
            duration.inWholeSeconds, preciseDuration = duration, editedDuration = draft?.editedDuration,
        ))
    }

    fun editFinishReview(name: String, notes: String, durationSeconds: Long, input: ReviewDurationInput? = null) {
        val state = _uiState.value
        if (state.isBusy) return
        val review = state.finishReview ?: return
        val durationChanged = input != null || durationSeconds != review.durationSeconds
        _uiState.value = state.copy(finishReview = review.copy(name = name, notes = notes,
            durationSeconds = durationSeconds,
            preciseDuration = if (durationChanged) durationSeconds.seconds else review.preciseDuration,
            editedDuration = input ?: if (durationChanged) ReviewDurationInput(durationSeconds) else review.editedDuration,
            templateChoiceRequired = false, template = null))
    }

    fun dismissFinishReview() {
        val state = _uiState.value
        val review = state.finishReview ?: return
        if (!state.isBusy) _uiState.value = state.copy(finishDraft = review.copy(templateChoiceRequired = false, template = null),
            finishReview = null, message = null)
    }

    fun updateWorkoutPhotos(photos: List<String>) {
        val state = _uiState.value
        val session = state.session ?: return
        if (state.isBusy || !app.kinetic.workout.domain.model.validWorkoutPhotos(photos)) return
        val generation = writeCoordinator.currentGeneration()
        _uiState.value = state.copy(photoDrafts = photos, isBusy = true, message = null)
        scope.launch {
            notesWriteMutex.withLock { persistWorkoutPhotos(session.sessionId, photos, generation) }
            if (_uiState.value.session?.sessionId == session.sessionId) _uiState.value = _uiState.value.copy(isBusy = false)
        }
    }

    fun reportPhotoPickerError() {
        _uiState.value = _uiState.value.copy(message = "Could not add all photos. Try smaller images or select them again (25 MiB max).")
    }

    private suspend fun persistWorkoutPhotos(sessionId: String, photos: List<String>, generation: Long): Boolean {
        if (!writeCoordinator.isCurrent(generation) || _uiState.value.session?.sessionId != sessionId) return false
        val result = sessionRepository.updateSessionPhotos(sessionId, photos)
        if (!writeCoordinator.isCurrent(generation) || _uiState.value.session?.sessionId != sessionId) return false
        return when (result) {
            is AppResult.Success -> {
                _uiState.value = _uiState.value.copy(session = result.data, photoDrafts = null)
                true
            }
            is AppResult.Error -> {
                _uiState.value = _uiState.value.copy(message = "Could not save photos. Save workout to retry.")
                false
            }
        }
    }

    fun confirmFinishReview(updateTemplate: Boolean? = null, onCompleted: (String) -> Unit = {}) {
        val state = _uiState.value
        val session = state.session ?: return
        val review = state.finishReview ?: return
        val generation = writeCoordinator.currentGeneration()
        if (state.isBusy) return
        if (review.name.isBlank() || !review.validDuration) return
        _uiState.value = state.copy(isBusy = true, message = null)
        scope.launch {
            val template = session.templateId?.let { (templateUseCases?.getById(it) as? AppResult.Success)?.data }
            if (!writeCoordinator.isCurrent(generation) || _uiState.value.session?.sessionId != session.sessionId) {
                _uiState.value = _uiState.value.copy(isBusy = false)
                return@launch
            }
            if (session.templateId != null && template == null) {
                _uiState.value = _uiState.value.copy(isBusy = false, message = "Could not load template. Try again.")
                return@launch
            }
            val occurrenceOrderChanged = template != null && session.exercises.sortedBy { it.order }
                .mapNotNull { originalTemplateOrders[it.sessionExerciseId] } != template.exercises.sortedBy { it.order }.map { it.order }
            val changed = template?.let { reviewedTemplateStructure(session, it, setStructures, originalTemplateOrders) }
                ?.takeUnless { it.hasSameStructure(template!!) && !occurrenceOrderChanged }
            if (changed != null && updateTemplate == null) {
                _uiState.value = _uiState.value.copy(isBusy = false,
                    finishReview = review.copy(templateChoiceRequired = true, template = changed))
            } else {
                _uiState.value = _uiState.value.copy(isBusy = false,
                    finishReview = review.copy(templateChoiceRequired = false))
                completeSessionReviewed(onCompleted, review, changed.takeIf { updateTemplate == true },
                    template.takeIf { updateTemplate == true })
            }
        }
    }

    fun completeSession(onCompleted: (String) -> Unit = {}) = completeSessionReviewed(onCompleted)

    private fun completeSessionReviewed(onCompleted: (String) -> Unit, review: WorkoutFinishReview? = null,
        template: app.kinetic.workout.domain.model.WorkoutTemplate? = null,
        expectedTemplate: app.kinetic.workout.domain.model.WorkoutTemplate? = null) {
        if (_uiState.value.isBusy) return
        val session = _uiState.value.session ?: return
        flushPendingSetEdits()
        val generation = writeCoordinator.currentGeneration()
        _uiState.value = _uiState.value.copy(isBusy = true, isCompleting = true, message = null)
        scope.launch {
            setWriteMutex.withLock {}
            val notesSaved = notesWriteMutex.withLock {
                val photosSaved = _uiState.value.photoDrafts?.let { persistWorkoutPhotos(session.sessionId, it, generation) } ?: true
                photosSaved && flushNotesBeforeCompletion(session.sessionId, generation)
            }
            if (!notesSaved) {
                val msg = if (writeCoordinator.isCurrent(generation) && _uiState.value.session?.sessionId == session.sessionId) {
                    if (_uiState.value.photoDrafts != null) "Could not save photos. Save workout to retry."
                    else "Could not save notes. Try finishing again."
                } else _uiState.value.message
                _uiState.value = _uiState.value.copy(isBusy = false, isCompleting = false, message = msg)
                return@launch
            }
            val saved = if (review == null) sessionRepository.completeSession(session.sessionId) else
                sessionRepository.completeReviewedSession(session.sessionId,
                    session.startedAt + review.preciseDuration, review.name.trim(), review.notes.takeIf { it.isNotBlank() },
                    template, expectedTemplate)
            when (val result = saved) {
                is AppResult.Success -> {
                    if (!writeCoordinator.isCurrent(generation)) {
                        _uiState.value = _uiState.value.copy(isBusy = false, isCompleting = false)
                        return@launch
                    }
                    val progressionResult = completionWorkflow.record(result.data, generation)
                    if (!writeCoordinator.isCurrent(generation) || _uiState.value.session?.sessionId?.let { it != session.sessionId } == true) {
                        _uiState.value = _uiState.value.copy(isBusy = false, isCompleting = false)
                        return@launch
                    }
                    val completionMessage = if (progressionResult is AppResult.Error) {
                        "Session completed, but progress could not be saved"
                    } else {
                        null
                    }
                    stopRestTimer()
                    _uiState.value = _uiState.value.copy(session = null, finishReview = null, finishDraft = null,
                        isBusy = false, isCompleting = false, message = completionMessage)
                    onCompleted(result.data.sessionId)
                }
                is AppResult.Error -> {
                    val message = if (result.error == DomainError.SessionError.NoSetsLogged) {
                        "Log at least one set before finishing."
                    } else {
                        "Could not finish workout. Please try again."
                    }
                    _uiState.value = _uiState.value.copy(isBusy = false, isCompleting = false, message = message)
                }
            }
        }
    }

    private suspend fun flushNotesBeforeCompletion(sessionId: String, generation: Long): Boolean {
        val session = _uiState.value.session?.takeIf { it.sessionId == sessionId } ?: return false
        if (!writeCoordinator.isCurrent(generation)) return false
        noteDebounceJobs.values.forEach { it.cancel() }
        noteDebounceJobs.clear()
        val liveIds = session.exercises.mapTo(hashSetOf()) { it.sessionExerciseId }
        val pending = pendingNoteDrafts.filterKeys { it in liveIds }
        pendingNoteDrafts.clear()
        if (pending.isNotEmpty()) {
            _uiState.value = _uiState.value.copy(notesDrafts = _uiState.value.notesDrafts + pending)
        }
        val drafts = _uiState.value.notesDrafts.filterKeys { it in liveIds }
        for ((occurrenceId, notes) in drafts) {
            if (!persistExerciseNotes(sessionId, occurrenceId, notes, generation)) return false
        }
        return writeCoordinator.isCurrent(generation) && _uiState.value.session?.sessionId == sessionId
    }

    fun discardSession() {
        val session = _uiState.value.session ?: return
        if (!canQueueSetWrite()) {
            _uiState.value = _uiState.value.copy(message = "Could not discard while saving. Try again.")
            return
        }
        cancelAllDebounceJobs()
        val generation = writeCoordinator.currentGeneration()
        launchQueuedSetWrite {
            if (_uiState.value.session?.sessionId != session.sessionId) return@launchQueuedSetWrite
            when (sessionRepository.deleteSession(session.sessionId)) {
                is AppResult.Success -> {
                    stopRestTimer()
                    progressionCoordinator.clear(session.sessionId)
                    val preferencesResult = userUseCases.updatePreferences(
                        { preferences ->
                            val workout = preferences.workout
                            if (workout.pendingSessionId != session.sessionId) {
                                preferences
                            } else {
                                preferences.copy(
                                    workout = workout.copy(
                                        pendingSessionId = null,
                                        pendingPlanDayIndex = null,
                                        pendingPlanId = null,
                                    ),
                                )
                            }
                        },
                        generation,
                    )
                    _uiState.value = _uiState.value.copy(
                        session = null, finishReview = null, finishDraft = null,
                        message = if (preferencesResult is AppResult.Error) {
                            "Workout discarded, but plan progress cleanup failed."
                        } else {
                            null
                        },
                    )
                }
                is AppResult.Error -> {
                    _uiState.value = _uiState.value.copy(message = "Could not discard workout. Please try again.")
                }
            }
        }
    }

    fun setShowTimerSheet(show: Boolean) {
        _uiState.value = _uiState.value.copy(showTimerSheet = show)
    }

    internal fun consumeRestTimerNotificationPermissionRequest(): Boolean {
        val state = _uiState.value
        val timer = _timerState.value
        return restTimerNotificationPermissionGate.consumeRequest(
            sessionId = state.session?.sessionId,
            isTimerRunning = timer.isTimerRunning,
            timerMode = timer.timerMode,
        )
    }

    internal fun onRestTimerNotificationPermissionResult(granted: Boolean) {
        val state = _uiState.value
        val timer = _timerState.value
        if (!granted && timer.isTimerRunning && timer.timerMode == TimerMode.TIMER && state.message == null) {
            _uiState.value = state.copy(message = "Rest alerts are off. Enable notifications in system settings.")
        }
    }

    fun startTimerFromSheet(mode: TimerMode, durationSeconds: Int) {
        rememberTimerSelection(mode, durationSeconds)
        _uiState.value = _uiState.value.copy(showTimerSheet = false)
        if (mode == TimerMode.TIMER) {
            startRestTimer(durationSeconds)
        } else {
            startStopwatch()
        }
    }

    fun rememberTimerSelection(mode: TimerMode, durationSeconds: Int) {
        val generation = writeCoordinator.currentGeneration()
        _uiState.value = _uiState.value.copy(pickerMode = mode, pickerDurationSeconds = durationSeconds)
        scope.launch {
            pickerWriteMutex.withLock {
                when (userUseCases.updatePreferences({ preferences ->
                    preferences.copy(timer = preferences.timer.copy(
                        pickerStopwatch = mode == TimerMode.STOPWATCH,
                        pickerDurationSeconds = durationSeconds,
                    ))
                }, generation)) {
                    is AppResult.Success -> Unit
                    is AppResult.Error -> if (writeCoordinator.isCurrent(generation)) {
                        _uiState.value = _uiState.value.copy(message = "Could not save clock selection. Try again.")
                    }
                }
            }
        }
    }

    fun startRestTimer(durationSeconds: Int) = timerController.startRestTimer(durationSeconds)

    fun startStopwatch() = timerController.startStopwatch()

    fun pauseRestTimer() = timerController.pauseRestTimer()

    fun resumeRestTimer() = timerController.resumeRestTimer()

    fun stopRestTimer() = timerController.stopRestTimer()

    fun addRestTimerTime(seconds: Int) = timerController.addRestTimerTime(seconds)

    fun updateExercise(exercise: Exercise) {
        scope.launch {
            when (val result = exerciseRepository.updateExercise(exercise)) {
                is AppResult.Success -> {
                    val session = _uiState.value.session ?: return@launch
                    val updatedExercises = session.exercises.map { eis ->
                        if (eis.exercise.id == exercise.id) {
                            eis.copy(exercise = exercise)
                        } else {
                            eis
                        }
                    }
                    val updatedAvailableExercises = _uiState.value.availableExercises.map {
                        if (it.id == exercise.id) exercise else it
                    }
                    _uiState.value = _uiState.value.copy(
                        session = session.copy(exercises = updatedExercises),
                        availableExercises = updatedAvailableExercises,
                    )
                }
                is AppResult.Error -> {
                    _uiState.value = _uiState.value.copy(message = result.error.exerciseUpdateMessage())
                }
            }
        }
    }

    fun updateExerciseWeightUnit(exerciseId: String, override: WeightUnit?) {
        val exercise = _uiState.value.availableExercises.firstOrNull { it.id == exerciseId }
            ?: _uiState.value.session?.exercises?.firstOrNull { it.exercise.id == exerciseId }?.exercise
            ?: return
        updateExercise(exercise.copy(weightUnitOverride = override))
    }

    fun createExerciseForSession(exercise: Exercise, replaceOrder: Int? = null) {
        val state = _uiState.value
        val session = state.session ?: return
        if (state.isBusy) return
        _uiState.value = state.copy(isBusy = true, message = null)
        scope.launch {
            when (exerciseRepository.createExercise(exercise)) {
                is AppResult.Success -> {
                    val sessionResult = if (replaceOrder != null) {
                        sessionRepository.swapExerciseInSession(session.sessionId, replaceOrder, exercise.id)
                    } else {
                        sessionRepository.addExerciseToSession(session.sessionId, exercise.id, session.exercises.size)
                    }
                    val availableExercises = (_uiState.value.availableExercises + exercise).distinctBy { it.id }
                    when (sessionResult) {
                        is AppResult.Success -> {
                            handleActiveSessionUpdate(sessionResult.data)
                            _uiState.value = _uiState.value.copy(
                                availableExercises = availableExercises,
                                isBusy = false,
                                warmupDrafts = replaceOrder?.let { _uiState.value.warmupDrafts - it } ?: _uiState.value.warmupDrafts,
                            )
                        }
                        is AppResult.Error -> {
                            _uiState.value = _uiState.value.copy(
                                availableExercises = availableExercises,
                                isBusy = false,
                                message = "Could not update workout. Please try again.",
                            )
                        }
                    }
                }
                is AppResult.Error -> {
                    _uiState.value = _uiState.value.copy(
                        isBusy = false,
                        message = "Could not create exercise. Please try again.",
                    )
                }
            }
        }
    }

    fun addExerciseToSession(exercise: Exercise) {
        val session = _uiState.value.session ?: return
        scope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true)
            when (val result = sessionRepository.addExerciseToSession(session.sessionId, exercise.id, session.exercises.size)) {
                is AppResult.Success -> {
                    handleActiveSessionUpdate(result.data)
                    _uiState.value = _uiState.value.copy(isBusy = false)
                }
                is AppResult.Error -> {
                    _uiState.value = _uiState.value.copy(
                        isBusy = false,
                        message = "Could not add exercise. Please try again.",
                    )
                }
            }
        }
    }

    fun swapExerciseInSession(oldExerciseOrder: Int, newExerciseId: String) {
        val session = _uiState.value.session ?: return
        val oldOccurrenceId = session.exercises.firstOrNull { it.order == oldExerciseOrder }?.sessionExerciseId
        scope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true)
            when (val result = sessionRepository.swapExerciseInSession(session.sessionId, oldExerciseOrder, newExerciseId)) {
                is AppResult.Success -> {
                    if (oldOccurrenceId != null) {
                        cancelPendingEditsForOccurrence(oldOccurrenceId)
                        noteDebounceJobs.remove(oldOccurrenceId)?.cancel()
                        pendingNoteDrafts.remove(oldOccurrenceId)
                    }
                    handleActiveSessionUpdate(result.data)
                    _uiState.value = _uiState.value.copy(
                        isBusy = false,
                        warmupDrafts = _uiState.value.warmupDrafts - oldExerciseOrder,
                        notesDrafts = oldOccurrenceId?.let { _uiState.value.notesDrafts - it } ?: _uiState.value.notesDrafts,
                    )
                }
                is AppResult.Error -> {
                    _uiState.value = _uiState.value.copy(
                        isBusy = false,
                        message = "Could not swap exercise. Please try again.",
                    )
                }
            }
        }
    }

    fun retainWarmupDrafts(exerciseOrder: Int, setOrders: Set<Int>) {
        val state = _uiState.value
        val drafts = state.warmupDrafts[exerciseOrder] ?: return
        val retained = drafts.filter { it.id in setOrders }
        if (retained == drafts) return
        _uiState.value = state.copy(warmupDrafts = state.warmupDrafts + (exerciseOrder to retained))
    }

    fun removeExercise(occurrenceId: Long) {
        val state = _uiState.value
        val session = state.session ?: return
        if (state.isBusy || state.isCompleting || session.exercises.none { it.sessionExerciseId == occurrenceId }) return
        val generation = writeCoordinator.currentGeneration()
        _uiState.value = state.copy(isBusy = true, message = null)
        scope.launch {
            notesWriteMutex.withLock {
                if (!writeCoordinator.isCurrent(generation) || _uiState.value.session?.sessionId != session.sessionId) {
                    if (_uiState.value.session?.sessionId == session.sessionId || _uiState.value.session == null) {
                        _uiState.value = _uiState.value.copy(isBusy = false)
                    }
                    return@withLock
                }
                val latest = when (val result = sessionRepository.getSessionById(session.sessionId)) {
                    is AppResult.Success -> result.data
                    is AppResult.Error -> null
                }
                val result = latest?.takeIf { it.status == SessionStatus.IN_PROGRESS }?.let {
                    sessionRepository.updateSession(it.copy(exercises = it.exercises
                        .filterNot { exercise -> exercise.sessionExerciseId == occurrenceId }
                        .mapIndexed { index, exercise -> exercise.copy(order = index) }))
                }
                if (!writeCoordinator.isCurrent(generation) || _uiState.value.session?.sessionId != session.sessionId) {
                    if (_uiState.value.session?.sessionId == session.sessionId || _uiState.value.session == null) {
                        _uiState.value = _uiState.value.copy(isBusy = false)
                    }
                    return@withLock
                }
                when (result) {
                    is AppResult.Success -> {
                        cancelPendingEditsForOccurrence(occurrenceId)
                        noteDebounceJobs.remove(occurrenceId)?.cancel()
                        pendingNoteDrafts.remove(occurrenceId)
                        handleActiveSessionUpdate(result.data)
                        _uiState.value = _uiState.value.copy(isBusy = false,
                            notesDrafts = _uiState.value.notesDrafts - occurrenceId,
                            templateNotes = _uiState.value.templateNotes - occurrenceId)
                    }
                    else -> _uiState.value = _uiState.value.copy(isBusy = false,
                        message = "Could not remove exercise. Please try again.")
                }
            }
        }
    }

    fun notesDraftFor(occurrenceId: Long): String? =
        pendingNoteDrafts[occurrenceId] ?: _uiState.value.notesDrafts[occurrenceId] ?: run {
            val exerciseId = _uiState.value.session?.exercises
                ?.firstOrNull { it.sessionExerciseId == occurrenceId }?.exercise?.id ?: return@run null
            val key = occurrenceId to exerciseId
            if (key in persistedNotes) persistedNotes[key].orEmpty() else null
        }

    fun updateExerciseNotes(exerciseOrder: Int, notes: String?) {
        val session = _uiState.value.session ?: return
        val occurrence = session.exercises.firstOrNull { it.order == exerciseOrder } ?: return
        updateExerciseNotesById(occurrence.sessionExerciseId, notes.orEmpty())
    }

    fun updateExerciseNotesById(occurrenceId: Long, notes: String, debounce: Boolean = false) {
        if (_uiState.value.isCompleting) return
        val session = _uiState.value.session ?: return
        if (session.exercises.none { it.sessionExerciseId == occurrenceId }) return
        val generation = writeCoordinator.currentGeneration()
        noteDebounceJobs.remove(occurrenceId)?.cancel()
        if (debounce) {
            pendingNoteDrafts[occurrenceId] = notes
            if (occurrenceId in _uiState.value.notesDrafts) {
                _uiState.value = _uiState.value.copy(notesDrafts = _uiState.value.notesDrafts - occurrenceId)
            }
            noteDebounceJobs[occurrenceId] = scope.launch {
                delay(NOTES_DEBOUNCE_MILLIS)
                noteDebounceJobs.remove(occurrenceId)
                val latestNotes = pendingNoteDrafts.remove(occurrenceId) ?: return@launch
                notesWriteMutex.withLock {
                    if (_uiState.value.isCompleting) {
                        pendingNoteDrafts[occurrenceId] = latestNotes
                        return@withLock
                    }
                    val saved = persistExerciseNotes(session.sessionId, occurrenceId, latestNotes, generation, publish = false)
                    if (!saved && _uiState.value.session?.sessionId == session.sessionId) {
                        _uiState.value = _uiState.value.copy(
                            notesDrafts = _uiState.value.notesDrafts + (occurrenceId to latestNotes),
                        )
                    }
                }
            }
            return
        }
        pendingNoteDrafts.remove(occurrenceId)
        _uiState.value = _uiState.value.copy(notesDrafts = _uiState.value.notesDrafts + (occurrenceId to notes))
        scope.launch {
            notesWriteMutex.withLock {
                if (_uiState.value.isCompleting) return@withLock
                val latestNotes = _uiState.value.notesDrafts[occurrenceId] ?: return@withLock
                persistExerciseNotes(session.sessionId, occurrenceId, latestNotes, generation)
            }
        }
    }

    fun flushExerciseNotes(occurrenceId: Long) {
        val pending = pendingNoteDrafts.remove(occurrenceId) ?: return
        noteDebounceJobs.remove(occurrenceId)?.cancel()
        updateExerciseNotesById(occurrenceId, pending, debounce = false)
    }

    /**
     * [publish] = false keeps the session object unchanged so a background save while typing
     * does not recompose the workout; the saved text is served through [notesDraftFor].
     */
    private suspend fun persistExerciseNotes(
        sessionId: String,
        occurrenceId: Long,
        notes: String,
        generation: Long,
        publish: Boolean = true,
    ): Boolean {
        if (!writeCoordinator.isCurrent(generation) || _uiState.value.session?.sessionId != sessionId) return false
        if (_uiState.value.session?.exercises?.none { it.sessionExerciseId == occurrenceId } != false) return false
        val result = sessionRepository.updateExerciseNotesById(sessionId, occurrenceId, notes.takeUnless { it.isBlank() })
        if (!writeCoordinator.isCurrent(generation) || _uiState.value.session?.sessionId != sessionId) return false
        return when (result) {
            is AppResult.Success -> {
                val current = _uiState.value
                val saved = result.data.exercises.firstOrNull { it.sessionExerciseId == occurrenceId }
                if (saved != null) persistedNotes[occurrenceId to saved.exercise.id] = saved.notes
                _uiState.value = current.copy(
                    session = if (!publish) current.session else current.session?.copy(exercises = current.session.exercises.map {
                        if (it.sessionExerciseId == occurrenceId) it.copy(notes = saved?.notes) else it
                    }),
                    notesDrafts = if (current.notesDrafts[occurrenceId] == notes) current.notesDrafts - occurrenceId else current.notesDrafts,
                    message = current.message.takeUnless {
                        it == "Could not save notes. Tap Done to retry." || it == "Could not save notes. Try finishing again."
                    },
                )
                true
            }
            is AppResult.Error -> {
                _uiState.value = _uiState.value.copy(message = "Could not save notes. Tap Done to retry.")
                false
            }
        }
    }

    fun moveExerciseUp(exerciseOrder: Int) {
        if (_uiState.value.isBusy || exerciseReorderJob?.isActive == true) return
        val session = _uiState.value.session ?: return
        val currentIndex = session.exercises.indexOfFirst { it.order == exerciseOrder }
        if (currentIndex <= 0) return
        exerciseReorderJob = scope.launch {
            requestExerciseReorder(session, currentIndex, currentIndex - 1)
        }.also { job ->
            job.invokeOnCompletion {
                if (exerciseReorderJob === job) exerciseReorderJob = null
            }
        }
    }

    fun moveExerciseDown(exerciseOrder: Int) {
        if (_uiState.value.isBusy || exerciseReorderJob?.isActive == true) return
        val session = _uiState.value.session ?: return
        val currentIndex = session.exercises.indexOfFirst { it.order == exerciseOrder }
        if (currentIndex < 0 || currentIndex >= session.exercises.size - 1) return
        exerciseReorderJob = scope.launch {
            requestExerciseReorder(session, currentIndex, currentIndex + 1)
        }.also { job ->
            job.invokeOnCompletion {
                if (exerciseReorderJob === job) exerciseReorderJob = null
            }
        }
    }

    /**
     * Persists one complete order for the current active session.
     *
     * The input is an occurrence order, not an exercise-definition order. This keeps
     * duplicate exercise definitions distinct through their session row IDs.
     */
    fun reorderExercises(sessionExerciseIds: List<Long>) {
        if (_uiState.value.isBusy || exerciseReorderJob?.isActive == true) return
        val session = _uiState.value.session ?: return
        val currentIds = session.exercises.map { it.sessionExerciseId }
        if (!isExactExerciseOrderPermutation(currentIds, sessionExerciseIds) || currentIds == sessionExerciseIds) return

        val exercisesById = session.exercises.associateBy { it.sessionExerciseId }
        val reordered = sessionExerciseIds.mapIndexed { index, id ->
            exercisesById.getValue(id).copy(order = index)
        }
        exerciseReorderJob = scope.launch {
            requestExerciseReorder(session, reordered)
        }.also { job ->
            job.invokeOnCompletion {
                if (exerciseReorderJob === job) exerciseReorderJob = null
            }
        }
    }

    private suspend fun requestExerciseReorder(session: WorkoutSession, fromIndex: Int, toIndex: Int) {
        val exercises = session.exercises
        if (fromIndex !in exercises.indices) return
        val boundedToIndex = toIndex.coerceIn(0, exercises.lastIndex)
        if (fromIndex == boundedToIndex) return

        val reordered = exercises.toMutableList().apply {
            add(boundedToIndex, removeAt(fromIndex))
        }

        requestExerciseReorder(session, reordered)
    }

    private suspend fun requestExerciseReorder(
        session: WorkoutSession,
        reordered: List<ExerciseInSession>,
    ) {
        val originalIds = session.exercises.map { it.sessionExerciseId }
        val reorderedIds = reordered.map { it.sessionExerciseId }
        if (!isExactExerciseOrderPermutation(originalIds, reorderedIds)) return

        val optimistic = session.copy(
            exercises = reordered.mapIndexed { index, exercise -> exercise.copy(order = index) }.withNormalizedSupersets(),
        )
        handleActiveSessionUpdate(optimistic)
        _uiState.value = _uiState.value.copy(
            isBusy = true,
            message = null,
        )
        when (val result = sessionRepository.reorderExercises(
            sessionId = session.sessionId,
            sessionExerciseIds = reordered.map { it.sessionExerciseId },
        )) {
            is AppResult.Success -> {
                _uiState.value = _uiState.value.copy(isBusy = false)
                updateRecordDimensions()
                updateWarmupPlans()
            }
            is AppResult.Error -> {
                val currentSession = _uiState.value.session
                val restoredSession = currentSession
                    ?.takeIf { it.sessionId == session.sessionId }
                    ?.let { current ->
                        val currentById = current.exercises.associateBy { it.sessionExerciseId }
                        current.copy(
                            exercises = session.exercises.map { original ->
                                currentById[original.sessionExerciseId]
                                    ?.copy(order = original.order, supersetGroup = original.supersetGroup) ?: original
                            },
                        )
                    }
                restoredSession?.let(::handleActiveSessionUpdate)
                _uiState.value = _uiState.value.copy(
                    isBusy = false,
                    message = "Could not reorder exercises. Please try again.",
                )
                updateRecordDimensions()
                updateWarmupPlans()
            }
        }
    }

    private suspend fun addExercise(session: WorkoutSession, exercise: Exercise): WorkoutSession =
        when (val result = sessionRepository.addExerciseToSession(session.sessionId, exercise.id, 0)) {
            is AppResult.Success -> result.data
            is AppResult.Error -> session
        }
}

/** Keeps PR badges on their exercises across row changes until the baseline recomputes them. */
private fun Map<ActiveSetRecordKey, Set<PersonalRecordDimension>>.following(
    sameSession: Boolean,
    exerciseRowsChanged: Boolean,
    newOrders: Map<Int, Int>,
): Map<ActiveSetRecordKey, Set<PersonalRecordDimension>> = when {
    !sameSession -> emptyMap()
    !exerciseRowsChanged -> this
    else -> mapNotNull { (key, value) -> newOrders[key.exerciseOrder]?.let { key.copy(exerciseOrder = it) to value } }.toMap()
}

internal fun isExactExerciseOrderPermutation(
    currentIds: List<Long>,
    proposedIds: List<Long>,
): Boolean =
    currentIds.size == proposedIds.size &&
        currentIds.size == currentIds.toSet().size &&
        proposedIds.size == proposedIds.toSet().size &&
        currentIds.toSet() == proposedIds.toSet()

internal data class ActiveSetHistory(
    val previousSets: Map<Int, List<RecordedSet>>,
    val suggestedSets: Map<Int, List<RecordedSet>>,
    val routineSessions: Map<String, WorkoutSession>,
)

internal fun resolveActiveSetHistory(
    session: WorkoutSession,
    history: List<WorkoutSession>,
    referenceOrders: Map<Long, Int> = emptyMap(),
): ActiveSetHistory {
    val earlier = history
        .asSequence()
        .filter { it.status == SessionStatus.COMPLETED }
        .filter { it.sessionId != session.sessionId && it.startedAt < session.startedAt }
        .sortedWith(compareByDescending<WorkoutSession> { it.startedAt }.thenByDescending { it.sessionId })
        .toList()

    // Workouts where the exercise was skipped (no logged sets) never become its reference.
    val exerciseIds = session.exercises.map { it.exercise.id }.toSet()
    val latestByExercise = mutableMapOf<String, List<ExerciseInSession>>()
    val routineSessions = mutableMapOf<String, WorkoutSession>()
    val latestInTemplate = mutableMapOf<String, List<ExerciseInSession>>()
    for (historic in earlier) {
        if (latestByExercise.size == exerciseIds.size &&
            (session.templateId == null || latestInTemplate.size == exerciseIds.size)
        ) break
        historic.exercises.filter { it.exercise.id in exerciseIds && it.sets.isNotEmpty() }.groupBy { it.exercise.id }.forEach { (exerciseId, rows) ->
            latestByExercise.getOrPut(exerciseId) { rows }
            if (session.templateId != null && historic.templateId == session.templateId) {
                latestInTemplate.getOrPut(exerciseId) {
                    routineSessions[exerciseId] = historic
                    rows
                }
            }
        }
    }
    val previous = mutableMapOf<Int, List<RecordedSet>>()
    val suggested = mutableMapOf<Int, List<RecordedSet>>()
    session.exercises.forEach { current ->
        val exerciseId = current.exercise.id
        // Previous is the latest performance anywhere; hints prefer the latest in this routine.
        val referenceOrder = referenceOrders[current.sessionExerciseId] ?: current.order
        val latest = latestByExercise[exerciseId].orEmpty().matchingOrder(referenceOrder)?.sets.orEmpty()
        previous[current.order] = latest
        suggested[current.order] = latestInTemplate[exerciseId]?.matchingOrder(referenceOrder)?.sets ?: latest
    }
    return ActiveSetHistory(previousSets = previous, suggestedSets = suggested, routineSessions = routineSessions)
}

/** The plan phase [session] belongs to, counting only plan sessions completed before it. */
internal fun sessionPlanPhase(
    plan: WorkoutPlan,
    history: List<WorkoutSession>,
    session: WorkoutSession,
    timeZone: TimeZone,
): WorkoutPlanPhase? = calculateWorkoutPlanTimeline(
    plan = plan,
    plannedSessions = history,
    today = session.startedAt.toLocalDateTime(timeZone).date,
    timeZone = timeZone,
    before = session.startedAt,
).phase

internal fun List<WorkoutSession>.withoutDeloadSessions(plan: WorkoutPlan, timeZone: TimeZone): List<WorkoutSession> {
    val deloadIds = deloadSessionIds(plan, this, timeZone)
    return if (deloadIds.isEmpty()) this else filterNot { it.sessionId in deloadIds }
}

/** Reduce the chosen entry load once, after history and template fallbacks are resolved. */
internal val ExerciseInSession.hasDeloadLoad: Boolean
    get() = exercise.trackingType == ExerciseTrackingType.WEIGHT_REPS && exercise.load == ExerciseLoad.WEIGHT

internal fun ExerciseInSession.deloadWeight(weightKg: Double?, unit: WeightUnit): Double? {
    if (!hasDeloadLoad) return null
    val step = if (unit == WeightUnit.LBS) DELOAD_STEP_LB_IN_KG else DELOAD_STEP_KG
    return weightKg?.let { deloadLoadKg(it, ProgressionDeloadReduction(), step) }
}

private data class PreviousSessionData(
    val phase: WorkoutPlanPhase?,
    val setHistory: ActiveSetHistory,
    val progressionSuggestions: Map<Int, ProgressionRecommendation>,
    val templateNotes: Map<Long, String>,
)

private fun computeSessionRecordDimensions(
    session: WorkoutSession,
    baseline: Map<String, ExercisePrBaseline>,
    formula: OneRepMaxFormula,
): Map<ActiveSetRecordKey, Set<PersonalRecordDimension>> =
    PersonalRecordCalculator.achievementsForSession(session, baseline, formula)
        .groupBy { ActiveSetRecordKey(it.exerciseOrder, it.setId) }
        .mapValues { (_, items) -> items.flatMap { it.dimensions }.toSet() }

private fun computeWarmupPlans(
    session: WorkoutSession,
    completedHistory: List<WorkoutSession>,
    weightUnit: WeightUnit,
): Map<Int, WarmupPlan> {
    val sortedHistory = WarmupCalculator.sortHistoryNewestFirst(completedHistory)
    return session.exercises.mapNotNull { exercise ->
        if (exercise.exercise.trackingType == ExerciseTrackingType.DURATION) return@mapNotNull null
        WarmupCalculator.calculateFromSortedHistory(
            exercise.exercise.id,
            session.startedAt,
            sortedHistory,
            exercise.exercise.effectiveWeightUnit(weightUnit),
        )?.let { exercise.order to it }
    }.toMap()
}

private fun List<ExerciseInSession>.matchingOrder(order: Int) =
    firstOrNull { it.order == order } ?: firstOrNull()

private const val WORKOUT_LOAD_RETRY_MILLIS = 2_000L
private const val NOTES_DEBOUNCE_MILLIS = 350L
private const val SET_EDIT_DEBOUNCE_MILLIS = 350L
private const val DELOAD_STEP_KG = 2.5
private const val DELOAD_STEP_LB_IN_KG = 5 * 0.45359237
private const val INVALID_SET_EDIT_MESSAGE = "Enter valid values to save this set."
