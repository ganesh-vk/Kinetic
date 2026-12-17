package app.kinetic.workout.presentation.history

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.result.fold
import app.kinetic.workout.core.display.displayWeightToKg
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.withNormalizedSupersets
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.ExerciseLoad
import app.kinetic.workout.domain.model.load
import app.kinetic.workout.domain.model.entryWeightKg
import app.kinetic.workout.domain.usecase.session.resolveSetLoad
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.toWorkoutTemplate
import app.kinetic.workout.domain.model.validationError
import app.kinetic.workout.domain.model.preferences.AdvancedTrackingMode
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.stats.PersonalRecordCalculator
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.presentation.BaseScreenModel
import app.kinetic.workout.presentation.workout.AdvancedTrackingConversion
import app.kinetic.workout.presentation.workout.isExactExerciseOrderPermutation
import app.kinetic.workout.ui.components.SetInputState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val MAX_HOUR = 23
private const val MAX_MINUTE = 59

data class HistoricWorkoutUiState(
    val session: WorkoutSession? = null,
    val availableExercises: List<Exercise> = emptyList(),
    val previousSets: Map<String, List<RecordedSet>> = emptyMap(),
    val previousNotes: Map<String, String?> = emptyMap(),
    val weightUnit: WeightUnit = WeightUnit.KG,
    val advancedTrackingMode: AdvancedTrackingMode = AdvancedTrackingMode.NONE,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val error: String? = null,
    val recordDimensions: Map<HistoricSetRecordKey, Set<PersonalRecordDimension>> = emptyMap(),
    val isNew: Boolean = false,
    val isDirty: Boolean = false,
    val durationMinutesInput: String = "",
    val timeError: String? = null,
    val setsError: String? = null,
    val setsErrorExerciseOrder: Int? = null,
    val templateSaveMessage: String? = null,
    val templateSaveError: String? = null,
)

data class HistoricSetRecordKey(val exerciseOrder: Int, val setId: Int)

private data class PreviousSessionData(
    val previousSets: Map<String, List<RecordedSet>>,
    val recordDimensions: Map<HistoricSetRecordKey, Set<PersonalRecordDimension>>,
)

@Suppress("LargeClass") // Historic drafts, atomic save and load snapshots share the same editing boundary.
class HistoricWorkoutEditorScreenModel(
    private val sessionUseCases: SessionUseCases,
    private val sessionRepository: WorkoutSessionRepository,
    private val exerciseRepository: ExerciseRepository,
    private val userUseCases: UserUseCases,
    private val templateUseCases: TemplateUseCases,
    private val computationDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : BaseScreenModel() {
    private val _state = MutableStateFlow(HistoricWorkoutUiState())
    val state: StateFlow<HistoricWorkoutUiState> = _state.asStateFlow()
    private var completedHistory: List<WorkoutSession> = emptyList()
    private var historyLoaded = false
    private var previousNotesJob: Job? = null
    private var oneRepMaxFormula = OneRepMaxFormula.EPLEY
    private var originalSession: WorkoutSession? = null
    private val originalCatalog = mutableMapOf<String, Exercise?>()
    private val catalogDrafts = mutableMapOf<String, Exercise>()
    private var catalogSnapshot: List<Exercise> = emptyList()
    private var sessionLoadJob: Job? = null
    private var nextDraftOccurrenceId = -1L
    private var invalidDurationOrders = emptySet<Int>()

    fun updatePhotos(photos: List<String>) {
        val state = _state.value
        val session = state.session ?: return
        if (state.isSaving || !app.kinetic.workout.domain.model.validWorkoutPhotos(photos)) return
        setDraft(session.copy(photoUris = photos))
    }

    fun reportPhotoPickerError() {
        _state.value = _state.value.copy(error = "Could not add all photos. Try smaller images or select them again (25 MiB max).")
    }

    init {
        scope.launch {
            exerciseRepository.getAllExercises().collect { exercises ->
                catalogSnapshot = exercises
                refreshCatalog()
            }
        }
        scope.launch {
            userUseCases.observeUser().collect { user ->
                if (user != null) {
                    oneRepMaxFormula = user.preferences.workout.oneRepMaxCalculation
                    _state.value = _state.value.copy(
                        advancedTrackingMode = user.preferences.ui.resolvedAdvancedTrackingMode(),
                        weightUnit = user.preferences.user.weightUnit
                    )
                    updateRecordDimensions()
                }
            }
        }
    }

    private fun refreshCatalog() {
        _state.value = _state.value.copy(
            availableExercises = (catalogSnapshot + catalogDrafts.values).associateBy { it.id }.values.toList(),
        )
    }

    private fun setDraft(session: WorkoutSession) {
        val current = _state.value
        if (current.isSaving) return
        _state.value = current.copy(
            session = session,
            isDirty = session != originalSession || catalogDrafts.isNotEmpty() || current.timeError != null || current.setsError != null,
        )
    }

    private fun stageExercise(exercise: Exercise) {
        if (exercise.id !in originalCatalog) {
            // Compare against the definition the draft displayed, not a newer catalog emission.
            originalCatalog[exercise.id] = _state.value.session?.exercises
                ?.firstOrNull { it.exercise.id == exercise.id }?.exercise
                ?: catalogSnapshot.firstOrNull { it.id == exercise.id }
        }
        val original = originalCatalog[exercise.id]
        if (exercise == original) {
            catalogDrafts.remove(exercise.id)
            originalCatalog.remove(exercise.id)
        } else {
            catalogDrafts[exercise.id] = exercise
        }
        refreshCatalog()
        val current = _state.value
        _state.value = current.copy(
            isDirty = current.session != originalSession || catalogDrafts.isNotEmpty() || current.timeError != null || current.setsError != null,
        )
    }

    private fun app.kinetic.workout.domain.model.preferences.UiPreferences.resolvedAdvancedTrackingMode(): AdvancedTrackingMode = when {
        advancedTrackingMode != AdvancedTrackingMode.NONE -> advancedTrackingMode
        showRpe -> AdvancedTrackingMode.RPE
        showRir -> AdvancedTrackingMode.RIR
        else -> AdvancedTrackingMode.NONE
    }

    @OptIn(ExperimentalUuidApi::class)
    fun loadSession(sessionId: String?) {
        val current = _state.value
        if (current.session != null &&
            ((sessionId == null && current.isNew) || current.session.sessionId == sessionId)
        ) return
        sessionLoadJob?.cancel()
        historyLoaded = false
        previousNotesJob?.cancel()
        _state.value = _state.value.copy(previousNotes = emptyMap(), recordDimensions = emptyMap())
        setInvalidDurationOrders(emptySet())
        originalCatalog.clear()
        catalogDrafts.clear()
        refreshCatalog()
        if (sessionId == null) {
            val end = Clock.System.now()
            val session = WorkoutSession(
                sessionId = Uuid.random().toString(),
                name = "Workout",
                startedAt = end - 1.hours,
                endedAt = end,
                status = SessionStatus.COMPLETED,
            )
            originalSession = session
            _state.value = _state.value.copy(
                session = session,
                isDirty = false,
                isLoading = false,
                isNew = true,
                durationMinutesInput = "60",
                setsError = null,
            )
            loadPreviousDataForSession(session)
            return
        }
        sessionLoadJob = scope.launch {
            sessionUseCases.getById(sessionId).fold(
                onSuccess = { session ->
                    originalSession = session
                    _state.value = _state.value.copy(
                        session = session,
                        isDirty = false,
                        isLoading = false,
                        isNew = false,
                        durationMinutesInput = session.actualDuration?.inWholeMinutes?.toString().orEmpty(),
                        setsError = null,
                    )
                    loadPreviousDataForSession(session)
                },
                onError = {
                    _state.value = _state.value.copy(
                        isLoading = false,
                        isNew = false,
                        error = "Failed to load session",
                    )
                },
            )
        }
    }

    private fun loadPreviousDataForSession(session: WorkoutSession) {
        scope.launch {
            val historyList = sessionUseCases.getHistory().first()
            val currentSession = _state.value.session
            if (currentSession?.sessionId != session.sessionId) return@launch
            completedHistory = historyList
            historyLoaded = true
            refreshPreviousNotes()
            val formula = oneRepMaxFormula
            val previousData = withContext(computationDispatcher) {
                val prevSetsMap = mutableMapOf<String, List<RecordedSet>>()

                val priorCompletedSessions = historyList
                    .filter {
                        it.status == SessionStatus.COMPLETED &&
                            it.sessionId != session.sessionId &&
                            it.startedAt < session.startedAt
                    }
                    .sortedWith(
                        compareByDescending<WorkoutSession> { it.startedAt }
                            .thenByDescending { it.sessionId },
                    )

                session.exercises.forEach { exerciseInSession ->
                    val exerciseId = exerciseInSession.exercise.id
                    val lastSessionWithExercise = priorCompletedSessions.firstOrNull { histSession ->
                        histSession.exercises.any { it.exercise.id == exerciseId }
                    }

                    val lastExerciseInSession = lastSessionWithExercise?.exercises?.find { it.exercise.id == exerciseId }
                    prevSetsMap[exerciseId] = lastExerciseInSession?.sets ?: emptyList()
                }

                val records = PersonalRecordCalculator.achievementsForSession(currentSession, historyList, formula)
                    .groupBy { HistoricSetRecordKey(it.exerciseOrder, it.setId) }
                    .mapValues { (_, achievements) -> achievements.flatMap { it.dimensions }.toSet() }

                PreviousSessionData(prevSetsMap, records)
            }

            if (_state.value.session?.sessionId != session.sessionId) return@launch
            _state.value = _state.value.copy(
                previousSets = previousData.previousSets,
                recordDimensions = previousData.recordDimensions,
            )
        }
    }

    private fun refreshPreviousNotes() {
        if (!historyLoaded || _state.value.isSaving) return
        val session = _state.value.session ?: return
        val history = completedHistory
        previousNotesJob?.cancel()
        previousNotesJob = scope.launch {
            val notes = withContext(computationDispatcher) { historicPreviousNotes(history, session) }
            _state.value = _state.value.copy(previousNotes = notes)
        }
    }

    private fun updateRecordDimensions() {
        val session = _state.value.session
        _state.value = _state.value.copy(
            recordDimensions = if (session == null || !historyLoaded) emptyMap() else {
                PersonalRecordCalculator.achievementsForSession(session, completedHistory, oneRepMaxFormula)
                    .groupBy { HistoricSetRecordKey(it.exerciseOrder, it.setId) }
                    .mapValues { (_, achievements) -> achievements.flatMap { it.dimensions }.toSet() }
            },
        )
    }

    fun updateSessionName(name: String) {
        if (_state.value.isSaving) return
        val session = _state.value.session ?: return
        setDraft(session.copy(name = name))
    }

    fun updateSessionNotes(notes: String) {
        if (_state.value.isSaving) return
        val session = _state.value.session ?: return
        setDraft(session.copy(notes = notes.ifBlank { null }))
    }

    fun updateSessionDate(date: LocalDate) {
        if (_state.value.isSaving) return
        val session = _state.value.session ?: return
        val zone = TimeZone.currentSystemDefault()
        val localStart = session.startedAt.toLocalDateTime(zone)
        val newStart = LocalDateTime(
            date.year,
            date.monthNumber,
            date.dayOfMonth,
            localStart.hour,
            localStart.minute,
            localStart.second,
            localStart.nanosecond,
        ).toInstant(zone)
        updateStartPreservingDuration(newStart)
    }

    fun updateSessionStartTime(hour: Int, minute: Int) {
        if (_state.value.isSaving) return
        if (hour !in 0..MAX_HOUR || minute !in 0..MAX_MINUTE) return
        val session = _state.value.session ?: return
        val zone = TimeZone.currentSystemDefault()
        val localStart = session.startedAt.toLocalDateTime(zone)
        val newStart = LocalDateTime(
            localStart.year,
            localStart.monthNumber,
            localStart.dayOfMonth,
            hour,
            minute,
        ).toInstant(zone)
        updateStartPreservingDuration(newStart)
    }

    fun updateDurationMinutes(value: String) {
        if (_state.value.isSaving) return
        val session = _state.value.session ?: return
        val duration = value.toLongOrNull()
        if (duration == null || duration <= 0) {
            _state.value = _state.value.copy(durationMinutesInput = value, timeError = "Enter a positive duration", isDirty = true)
            return
        }
        val endedAt = runCatching { session.startedAt + duration.minutes }.getOrNull()
        _state.value = if (endedAt == null) {
            _state.value.copy(durationMinutesInput = value, timeError = "Enter a valid duration", isDirty = true)
        } else {
            setDraft(session.copy(endedAt = endedAt))
            _state.value.copy(durationMinutesInput = value, timeError = null,
                isDirty = _state.value.session != originalSession || catalogDrafts.isNotEmpty() || _state.value.setsError != null)
        }
    }

    private fun updateStartPreservingDuration(newStart: kotlinx.datetime.Instant) {
        val session = _state.value.session ?: return
        val duration = session.actualDuration ?: 1.hours
        setDraft(session.copy(startedAt = newStart, endedAt = newStart + duration))
        refreshPreviousNotes()
    }

    fun updateExerciseNotes(exerciseOrder: Int, notes: String) {
        if (_state.value.isSaving) return
        val session = _state.value.session ?: return
        val updatedExercises = session.exercises.map { exerciseInSession ->
            if (exerciseInSession.order == exerciseOrder) {
                exerciseInSession.copy(notes = notes.ifBlank { null })
            } else {
                exerciseInSession
            }
        }
        setDraft(session.copy(exercises = updatedExercises))
        updateRecordDimensions()
    }

    fun updateSets(
        exerciseOrder: Int,
        setInputs: List<SetInputState>,
        inputUnit: WeightUnit = _state.value.weightUnit,
    ) {
        if (_state.value.isSaving) return
        val session = _state.value.session ?: return
        val updatedExercises = session.exercises.map { exerciseInSession ->
            if (exerciseInSession.order == exerciseOrder) {
                val completedInputs = setInputs.filter { it.completed }
                val hasInvalidDuration = exerciseInSession.exercise.trackingType == ExerciseTrackingType.DURATION &&
                    completedInputs.any { input ->
                        input.durationSeconds.toLongOrNull()
                            ?.let { it > 0L && it.seconds.isFinite() } != true
                    }
                val updatedSets = exerciseInSession.updatedSets(completedInputs, inputUnit)
                val plannedSetTargets = exerciseInSession.updatedPlannedTargets(completedInputs)
                setInvalidDurationOrders(if (hasInvalidDuration) invalidDurationOrders + exerciseOrder else invalidDurationOrders - exerciseOrder)
                exerciseInSession.copy(
                    targetSets = updatedSets.size,
                    sets = updatedSets,
                    plannedSetTargets = plannedSetTargets,
                )
            } else {
                exerciseInSession
            }
        }
        setDraft(session.copy(exercises = updatedExercises))
        updateRecordDimensions()
    }

    private fun setInvalidDurationOrders(orders: Set<Int>) {
        invalidDurationOrders = orders
        _state.value = _state.value.copy(
            setsError = "Enter a positive duration in seconds".takeIf { orders.isNotEmpty() },
            setsErrorExerciseOrder = orders.firstOrNull(),
        )
    }

    private fun ExerciseInSession.updatedSets(
        inputs: List<SetInputState>,
        inputUnit: WeightUnit,
    ): List<RecordedSet> = if (exercise.trackingType == ExerciseTrackingType.DURATION) {
        inputs.mapIndexedNotNull { index, input -> durationSetFrom(input, index) }
    } else {
        inputs.mapIndexed { index, input -> weightedSetFrom(input, index, inputUnit) }
    }

    private fun ExerciseInSession.durationSetFrom(input: SetInputState, index: Int): RecordedSet? {
        val setId = input.setOrder ?: index + 1
        val existing = sets.firstOrNull { it.id == setId }
        val durationSeconds = input.durationSeconds.toLongOrNull()
            ?.takeIf { it > 0L && it.seconds.isFinite() }
            ?: return existing
        return (existing ?: RecordedSet(id = setId, reps = 1, weightKg = null)).copy(
            reps = 1,
            weightKg = null,
            duration = durationSeconds.seconds,
            setType = input.setType,
            rpe = null,
        )
    }

    private fun ExerciseInSession.weightedSetFrom(
        input: SetInputState,
        index: Int,
        inputUnit: WeightUnit,
    ): RecordedSet {
        val setId = input.setOrder ?: index + 1
        val existing = sets.firstOrNull { it.id == setId }
        return (existing ?: RecordedSet(id = setId, reps = 0, weightKg = null)).copy(
            reps = input.reps.toIntOrNull() ?: 0,
            weightKg = when (exercise.load) {
                ExerciseLoad.BODYWEIGHT -> existing?.weightKg ?: 0.0
                ExerciseLoad.BODYWEIGHT_PLUS_WEIGHT -> {
                    val added = input.weightKg ?: input.weight.toDoubleOrNull()?.displayWeightToKg(inputUnit)
                    added?.plus(existing?.bodyweightKg ?: 0.0)
                }
                ExerciseLoad.WEIGHT -> input.weightKg ?: input.weight.toDoubleOrNull()?.displayWeightToKg(inputUnit)
            },
            setType = input.setType,
            rpe = input.toStoredRpe(existing?.rpe),
        )
    }

    private fun ExerciseInSession.updatedPlannedTargets(
        inputs: List<SetInputState>,
    ): List<TemplateSetTarget> = inputs.mapIndexedNotNull { index, input ->
        if (
            exercise.trackingType == ExerciseTrackingType.DURATION &&
            input.durationSeconds.toLongOrNull()?.let { it > 0L && it.seconds.isFinite() } != true
        ) {
            null
        } else {
            val setOrder = input.setOrder ?: index + 1
            val existing = plannedSetTargets.firstOrNull { it.order == setOrder }
            (existing ?: TemplateSetTarget(order = setOrder)).copy(
                setType = input.setType,
                targetReps = input.reps.toIntOrNull().takeIf {
                    exercise.trackingType == ExerciseTrackingType.WEIGHT_REPS
                },
            )
        }
    }

    private fun SetInputState.toStoredRpe(existingRpe: Double?): Double? = when (_state.value.advancedTrackingMode) {
        AdvancedTrackingMode.RPE -> rpe.toDoubleOrNull()
        // RIR display is lossy; an unchanged RIR keeps the stored RPE.
        AdvancedTrackingMode.RIR -> rpe.toIntOrNull()?.let { rir ->
            existingRpe?.takeIf { AdvancedTrackingConversion.rpeToRir(it) == rir } ?: AdvancedTrackingConversion.rirToRpe(rir)
        }
        AdvancedTrackingMode.NONE -> existingRpe
    }

    fun deleteExercise(exerciseOrder: Int) {
        if (_state.value.isSaving) return
        val session = _state.value.session ?: return
        val invalidOccurrenceIds = session.exercises.filter { it.order in invalidDurationOrders }
            .map { it.sessionExerciseId }.toSet()
        val updatedExercises = session.exercises
            .filter { it.order != exerciseOrder }
            .mapIndexed { idx, item -> item.copy(order = idx + 1) }
            .withNormalizedSupersets()
        setInvalidDurationOrders(updatedExercises.filter { it.sessionExerciseId in invalidOccurrenceIds }.map { it.order }.toSet())
        setDraft(session.copy(exercises = updatedExercises))
        val removedId = session.exercises.firstOrNull { it.order == exerciseOrder }?.exercise?.id
        if (removedId != null && originalCatalog[removedId] == null &&
            updatedExercises.none { it.exercise.id == removedId }) {
            originalCatalog.remove(removedId)
            catalogDrafts.remove(removedId)
            refreshCatalog()
            setDraft(checkNotNull(_state.value.session))
        }
        refreshPreviousNotes()
        updateRecordDimensions()
    }

    fun swapExercise(oldExerciseOrder: Int, newExerciseId: String) {
        if (_state.value.isSaving) return
        val session = _state.value.session ?: return
        val newExercise = _state.value.availableExercises.firstOrNull { it.id == newExerciseId } ?: return
        setInvalidDurationOrders(invalidDurationOrders - oldExerciseOrder)
        val updatedExercises = session.exercises.map { exerciseInSession ->
            if (exerciseInSession.order == oldExerciseOrder) {
                exerciseInSession.copy(exercise = newExercise, sets = emptyList())
            } else {
                exerciseInSession
            }
        }
        setDraft(session.copy(exercises = updatedExercises))
        val swappedId = session.exercises.firstOrNull { it.order == oldExerciseOrder }?.exercise?.id
        if (swappedId != null && swappedId != newExerciseId && originalCatalog[swappedId] == null &&
            updatedExercises.none { it.exercise.id == swappedId }) {
            originalCatalog.remove(swappedId)
            catalogDrafts.remove(swappedId)
            refreshCatalog()
            setDraft(checkNotNull(_state.value.session))
        }
        refreshPreviousNotes()
        updateRecordDimensions()
    }

    fun addExercise(exercise: Exercise) {
        if (_state.value.isSaving) return
        val session = _state.value.session ?: return
        val nextOrder = (session.exercises.maxOfOrNull { it.order } ?: 0) + 1
        val newExerciseInSession = ExerciseInSession(
            sessionExerciseId = nextDraftOccurrenceId--,
            exercise = exercise,
            order = nextOrder,
            sets = emptyList()
        )
        setDraft(session.copy(exercises = session.exercises + newExerciseInSession))
        refreshPreviousNotes()
    }

    fun updateExercise(exercise: Exercise) {
        if (_state.value.isSaving) return
        stageExercise(exercise)
        _state.value.session?.let { session ->
            setDraft(session.copy(exercises = session.exercises.map { occurrence ->
                if (occurrence.exercise.id == exercise.id) occurrence.copy(exercise = exercise) else occurrence
            }))
        }
    }

    fun updateExerciseWeightUnit(exerciseId: String, override: WeightUnit?) {
        if (_state.value.isSaving) return
        val exercise = _state.value.availableExercises.firstOrNull { it.id == exerciseId }
            ?: _state.value.session?.exercises?.firstOrNull { it.exercise.id == exerciseId }?.exercise
            ?: return
        updateExercise(exercise.copy(weightUnitOverride = override))
    }

    fun createExercise(exercise: Exercise, replaceOrder: Int? = null) {
        val session = _state.value.session ?: return
        if (_state.value.isSaving) return
        if (_state.value.availableExercises.any { it.id == exercise.id }) {
            _state.value = _state.value.copy(error = "Exercise already exists")
            return
        }
        if (replaceOrder != null && session.exercises.none { it.order == replaceOrder }) return
        stageExercise(exercise)
        if (replaceOrder != null) {
            swapExercise(replaceOrder, exercise.id)
        } else {
            addExercise(exercise)
        }
    }

    fun discardChanges() {
        if (_state.value.isSaving) return
        val original = originalSession ?: return
        originalCatalog.clear()
        catalogDrafts.clear()
        refreshCatalog()
        setInvalidDurationOrders(emptySet())
        _state.value = _state.value.copy(
            session = original,
            isDirty = false,
            durationMinutesInput = original.actualDuration?.inWholeMinutes?.toString().orEmpty(),
            timeError = null,
            setsError = null,
            setsErrorExerciseOrder = null,
            error = null,
        )
        refreshPreviousNotes()
        updateRecordDimensions()
    }

    fun saveChanges() {
        val state = _state.value
        val session = state.session ?: return
        if (state.isSaving) return
        if (state.timeError != null) {
            _state.value = state.copy(error = "Enter a valid workout duration")
            return
        }
        val hasInvalidDurationSet = session.exercises.any { exerciseInSession ->
            exerciseInSession.exercise.trackingType == ExerciseTrackingType.DURATION &&
                exerciseInSession.sets.any { it.validationError(ExerciseTrackingType.DURATION) != null }
        }
        if (state.setsError != null || hasInvalidDurationSet) {
            val message = state.setsError ?: "Enter a positive duration in seconds"
            _state.value = state.copy(setsError = message, error = null)
            return
        }
        _state.value = state.copy(isSaving = true, error = null)
        scope.launch {
            val result = when (val performed = snapshotHistoricLoads(session)) {
                is AppResult.Success -> sessionRepository.saveHistoricDraft(
                    performed.data, originalCatalog.toMap(), catalogDrafts.toMap(), state.isNew,
                )
                is AppResult.Error -> performed
            }
            result.fold(
                onSuccess = { savedSession ->
                    originalSession = savedSession
                    originalCatalog.clear()
                    catalogDrafts.clear()
                    _state.value = _state.value.copy(
                        session = savedSession,
                        isDirty = false,
                        isSaving = false,
                        isSaved = true,
                    )
                },
                onError = { error ->
                    _state.value = _state.value.copy(
                        isSaving = false,
                        error = when (error) {
                            DomainError.SessionError.VersionConflict -> "Workout changed elsewhere. Save as template or discard and reopen."
                            DomainError.SessionError.NoSetsLogged -> "Log at least one set before saving."
                            DomainError.SessionError.InvalidWeight -> "Enter valid weights for each set."
                            DomainError.SessionError.InvalidReps -> "Enter valid reps for each set."
                            DomainError.SessionError.InvalidDuration -> "Enter a positive duration in seconds"
                            DomainError.SessionError.InvalidTime -> "Enter a valid workout time and duration."
                            DomainError.ExerciseError.IncompatibleTrackingType -> "Tracking can't change after sets are logged."
                            else -> "Failed to save changes"
                        },
                    )
                },
            )
        }
    }

    fun deleteSession() {
        val session = _state.value.session ?: return
        scope.launch {
            _state.value = _state.value.copy(isSaving = true, error = null)
            sessionUseCases.delete(session.sessionId).fold(
                onSuccess = {
                    _state.value = _state.value.copy(
                        session = null,
                        isSaving = false,
                        isSaved = true,
                    )
                },
                onError = {
                    _state.value = _state.value.copy(
                        isSaving = false,
                        error = "Failed to delete session",
                    )
                },
            )
        }
    }

    private suspend fun snapshotHistoricLoads(session: WorkoutSession): AppResult<WorkoutSession> {
        val occurrences = mutableListOf<ExerciseInSession>()
        for (occurrence in session.exercises) {
            val original = originalSession?.exercises?.firstOrNull {
                it.sessionExerciseId == occurrence.sessionExerciseId && it.exercise.id == occurrence.exercise.id
            }
            val sets = mutableListOf<RecordedSet>()
            for (set in occurrence.sets) {
                val entry = set.copy(weightKg = set.entryWeightKg(occurrence.exercise))
                when (val performed = sessionRepository.resolveSetLoad(occurrence.exercise, entry, original?.sets?.firstOrNull { it.id == set.id })) {
                    is AppResult.Success -> sets.add(performed.data)
                    is AppResult.Error -> return performed
                }
            }
            occurrences.add(occurrence.copy(sets = sets))
        }
        return AppResult.Success(session.copy(exercises = occurrences))
    }

    @OptIn(ExperimentalUuidApi::class)
    fun saveAsTemplate(name: String, onSaved: () -> Unit = {}) {
        val state = _state.value
        val session = state.session ?: return
        if (state.isSaving) return
        val trimmed = name.trim()
        if (trimmed.isBlank()) {
            _state.value = state.copy(templateSaveError = "Template name cannot be blank")
            return
        }
        val referencedIds = session.exercises.map { it.exercise.id }.toSet()
        val newExercises = catalogDrafts.filter { (id, _) -> id in referencedIds && originalCatalog[id] == null }
        _state.value = state.copy(isSaving = true, templateSaveError = null, templateSaveMessage = null)
        scope.launch {
            templateUseCases.create(session.toWorkoutTemplate(name = trimmed, id = Uuid.random().toString()), newExercises).fold(
                onSuccess = {
                    // Explicitly saved dependencies become the baseline for later workout saves.
                    newExercises.forEach { (id, exercise) ->
                        originalCatalog[id] = exercise
                        catalogDrafts.remove(id)
                    }
                    catalogSnapshot = (catalogSnapshot + newExercises.values).associateBy { it.id }.values.toList()
                    refreshCatalog()
                    _state.value = _state.value.copy(
                        isSaving = false,
                        templateSaveMessage = "Saved '$trimmed' as template",
                        templateSaveError = null,
                    )
                    onSaved()
                },
                onError = { domainError ->
                    val errorMsg = when (domainError) {
                        DomainError.TemplateError.AlreadyExists ->
                            "A workout template named '$trimmed' already exists"
                        DomainError.TemplateError.InvalidName ->
                            "Template name is invalid"
                        DomainError.TemplateError.ExerciseConflict ->
                            "An exercise changed elsewhere. Review or replace it before saving the template."
                        else -> "Failed to save template"
                    }
                    _state.value = _state.value.copy(
                        isSaving = false,
                        templateSaveError = errorMsg,
                    )
                },
            )
        }
    }

    fun clearTemplateSaveStatus() {
        _state.value = _state.value.copy(templateSaveMessage = null, templateSaveError = null)
    }

    fun reorderExercises(sessionExerciseIds: List<Long>) {
        if (_state.value.isSaving) return
        val session = _state.value.session ?: return
        val currentIds = session.exercises.map { it.sessionExerciseId }
        if (!isExactExerciseOrderPermutation(currentIds, sessionExerciseIds) || currentIds == sessionExerciseIds) return
        val byId = session.exercises.associateBy { it.sessionExerciseId }
        val reordered = sessionExerciseIds.mapIndexed { index, id ->
            byId.getValue(id).copy(order = index)
        }.withNormalizedSupersets()
        val invalidIds = session.exercises.filter { it.order in invalidDurationOrders }.map { it.sessionExerciseId }.toSet()
        setInvalidDurationOrders(reordered.filter { it.sessionExerciseId in invalidIds }.map { it.order }.toSet())
        setDraft(session.copy(exercises = reordered))
        updateRecordDimensions()
    }
}

/**
 * Historic note hint for each exercise in [current]: the note of the last performed occurrence
 * (highest exercise order with logged sets, warmups included) in the latest earlier completed
 * session that logged the exercise. History order is startedAt DESC, sessionId ASC, so at an
 * equal start an earlier session is one whose id sorts after [current]'s. A blank note on that
 * occurrence gives no hint and never falls back to an older session or occurrence.
 */
private fun historicPreviousNotes(
    history: List<WorkoutSession>,
    current: WorkoutSession,
): Map<String, String?> {
    val earlier = history
        .filter { candidate ->
            candidate.status == SessionStatus.COMPLETED &&
                candidate.sessionId != current.sessionId &&
                (candidate.startedAt < current.startedAt ||
                    (candidate.startedAt == current.startedAt && candidate.sessionId > current.sessionId))
        }
        .sortedWith(compareByDescending<WorkoutSession> { it.startedAt }.thenBy { it.sessionId })
    return current.exercises.map { it.exercise.id }.distinct().associateWith { exerciseId ->
        val session = earlier.firstOrNull { candidate ->
            candidate.exercises.any { it.exercise.id == exerciseId && it.sets.isNotEmpty() }
        } ?: return@associateWith null
        session.exercises
            .filter { it.exercise.id == exerciseId && it.sets.isNotEmpty() }
            .maxByOrNull { it.order }
            ?.notes
            ?.takeIf { it.isNotBlank() }
    }
}
