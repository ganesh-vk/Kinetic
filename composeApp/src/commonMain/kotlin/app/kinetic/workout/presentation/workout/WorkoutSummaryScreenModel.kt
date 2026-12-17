package app.kinetic.workout.presentation.workout

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.display.effectiveWeightUnit
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.deloadSessionIds
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.stats.PersonalRecordCalculator
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.domain.model.toWorkoutTemplate
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.presentation.BaseScreenModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone

data class SummaryPersonalRecord(
    val exerciseName: String,
    val weightKg: Double,
    val reps: Int,
    val dimensions: Set<PersonalRecordDimension>,
    val estimatedOneRepMaxKg: Double?,
    val setVolumeKg: Double,
    val weightUnit: WeightUnit = WeightUnit.KG,
)

data class ExerciseComparison(
    val exerciseName: String,
    val currentSets: Int,
    val previousSets: Int?,
    val currentVolumeKg: Double,
    val previousVolumeKg: Double?,
    val currentBestWeightKg: Double?,
    val previousBestWeightKg: Double?,
    val currentBestReps: Int?,
    val previousBestReps: Int?,
    val weightUnit: WeightUnit = WeightUnit.KG,
)

data class WorkoutSummaryUiState(
    val session: WorkoutSession? = null,
    val sessionId: String = "",
    val sessionName: String = "",
    val completedAt: Instant? = null,
    val totalVolume: Double = 0.0,
    val totalSets: Int = 0,
    val completedSets: Int = 0,
    val durationSeconds: Long = 0,
    val exercisesCompleted: Int = 0,
    val personalRecords: List<SummaryPersonalRecord> = emptyList(),
    val workoutNotes: String = "",
    val previousWorkoutName: String? = null,
    val previousWorkoutAt: Instant? = null,
    val volumeChangeKg: Double? = null,
    val volumeChangePercent: Double? = null,
    val durationChangeSeconds: Long? = null,
    val exerciseComparisons: List<ExerciseComparison> = emptyList(),
    val isDeload: Boolean = false,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val isSaving: Boolean = false,
    val isTemplateSaved: Boolean = false,
    val message: String? = null,
    val isLoading: Boolean = true,
) {
    val personalRecordsHit: Int get() = personalRecords.size
}

class WorkoutSummaryScreenModel(
    private val sessionUseCases: SessionUseCases,
    private val templateUseCases: TemplateUseCases,
    private val userUseCases: UserUseCases,
    private val planUseCases: PlanUseCases? = null,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val computationDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : BaseScreenModel() {
    private var loadJob: Job? = null
    private val _state = MutableStateFlow(WorkoutSummaryUiState())
    val state: StateFlow<WorkoutSummaryUiState> = _state.asStateFlow()

    fun loadSummary(sessionId: String) {
        // A recreated screen requests the same summary again; keep its unsaved notes.
        val current = _state.value
        if (current.sessionId == sessionId && (current.isLoading || current.session != null)) return
        loadJob?.cancel()
        _state.value = WorkoutSummaryUiState(sessionId = sessionId, isLoading = true)
        loadJob = scope.launch {
            val result = sessionUseCases.getById(sessionId)
            if (result !is AppResult.Success) {
                _state.value = _state.value.copy(isLoading = false, message = "Workout not found")
                return@launch
            }

            _state.value = withContext(computationDispatcher) { buildSummary(result.data) }
        }
    }

    private suspend fun buildSummary(session: WorkoutSession): WorkoutSummaryUiState {
        val history = sessionUseCases.getHistory().first()
        val deloadIds = deloadIds(session, history)
        val isDeload = session.sessionId in deloadIds
        // A deload recap has no comparison; a training recap skips deloads when finding its baseline.
        val previous = if (isDeload) null else findPreviousEquivalent(session, history.filterNot { it.sessionId in deloadIds })
        val totalVolume = session.volumeKg()
        val previousVolume = previous?.volumeKg()
        val durationSeconds = session.actualDuration?.inWholeSeconds ?: 0
        val previousDuration = previous?.actualDuration?.inWholeSeconds
        val userPreferences = when (val userResult = userUseCases.getUser()) {
            is AppResult.Success -> userResult.data.preferences
            is AppResult.Error -> null
        }
        val weightUnit = userPreferences?.user?.weightUnit ?: WeightUnit.KG
        val records = findPersonalRecords(
            session = session,
            history = history,
            formula = userPreferences?.workout?.oneRepMaxCalculation ?: OneRepMaxFormula.EPLEY,
            globalWeightUnit = weightUnit,
        )

        return WorkoutSummaryUiState(
            session = session,
            sessionId = session.sessionId,
            sessionName = session.name,
            completedAt = session.endedAt,
            totalVolume = totalVolume,
            totalSets = session.exercises.sumOf { it.workingSetCount() },
            completedSets = session.exercises.sumOf { it.workingSetCount() },
            durationSeconds = durationSeconds,
            exercisesCompleted = session.exercises.size,
            personalRecords = records,
            workoutNotes = session.notes.orEmpty(),
            previousWorkoutName = previous?.name,
            previousWorkoutAt = previous?.startedAt,
            volumeChangeKg = previousVolume?.let { totalVolume - it },
            volumeChangePercent = previousVolume
                ?.takeIf { it > 0.0 }
                ?.let { ((totalVolume - it) / it) * 100.0 },
            durationChangeSeconds = previousDuration?.let { durationSeconds - it },
            exerciseComparisons = buildExerciseComparisons(session, previous, weightUnit),
            isDeload = isDeload,
            weightUnit = weightUnit,
            isLoading = false,
        )
    }

    fun updateNotes(notes: String) {
        _state.value = _state.value.copy(workoutNotes = notes)
    }

    fun confirmAndSave(onSaved: () -> Unit) {
        val session = _state.value.session ?: run {
            onSaved()
            return
        }
        scope.launch {
            _state.value = _state.value.copy(isSaving = true, message = null)
            when (val result = sessionUseCases.update(session.copy(notes = _state.value.workoutNotes.ifBlank { null }))) {
                is AppResult.Success -> {
                    _state.value = _state.value.copy(session = result.data, isSaving = false)
                    onSaved()
                }
                is AppResult.Error -> {
                    _state.value = _state.value.copy(isSaving = false, message = "Notes could not be saved")
                }
            }
        }
    }

    fun saveAsTemplate(name: String) {
        val session = _state.value.session ?: return
        if (name.isBlank()) return
        scope.launch {
            _state.value = _state.value.copy(isSaving = true, message = null)
            val templateSource = session.copy(notes = _state.value.workoutNotes.ifBlank { null })
            when (templateUseCases.create(templateSource.toWorkoutTemplate(name = name.trim()))) {
                is AppResult.Success -> {
                    _state.value = _state.value.copy(
                        isSaving = false,
                        isTemplateSaved = true,
                        message = "Template saved",
                    )
                }
                is AppResult.Error -> {
                    _state.value = _state.value.copy(isSaving = false, message = "Template could not be saved")
                }
            }
        }
    }

    private suspend fun deloadIds(session: WorkoutSession, history: List<WorkoutSession>): Set<String> {
        val plans = planUseCases?.getAll()?.first() ?: return emptySet()
        return deloadSessionIds(plans, history.filterNot { it.sessionId == session.sessionId } + session, timeZone())
    }

    private fun findPreviousEquivalent(
        session: WorkoutSession,
        history: List<WorkoutSession>,
    ): WorkoutSession? {
        val earlier = history
            .asSequence()
            .filter { it.status == SessionStatus.COMPLETED }
            .filter { it.sessionId != session.sessionId && it.startedAt < session.startedAt }
            .sortedByDescending { it.startedAt }
            .toList()
        session.templateId?.let { templateId ->
            earlier.firstOrNull { it.templateId == templateId }?.let { return it }
        }
        val signature = session.exerciseSignature()
        return earlier.firstOrNull { it.exerciseSignature() == signature }
    }

    private fun findPersonalRecords(
        session: WorkoutSession,
        history: List<WorkoutSession>,
        formula: OneRepMaxFormula,
        globalWeightUnit: WeightUnit,
    ): List<SummaryPersonalRecord> = PersonalRecordCalculator
        .achievementsForSession(session, history, formula)
        .distinctBy { Triple(it.sessionId, it.exerciseOrder, it.setId) }
        .map {
            SummaryPersonalRecord(
                exerciseName = it.exerciseName,
                weightKg = requireNotNull(it.set.weightKg),
                reps = it.set.reps,
                dimensions = it.dimensions,
                estimatedOneRepMaxKg = it.estimatedOneRepMaxKg,
                setVolumeKg = it.setVolumeKg,
                weightUnit = session.exercises
                    .firstOrNull { exercise -> exercise.exercise.id == it.exerciseId }
                    ?.exercise
                    ?.effectiveWeightUnit(globalWeightUnit)
                    ?: globalWeightUnit,
            )
        }

    private fun buildExerciseComparisons(
        session: WorkoutSession,
        previous: WorkoutSession?,
        globalWeightUnit: WeightUnit,
    ): List<ExerciseComparison> =
        session.exercises.map { current ->
            val old = previous?.exercises?.firstOrNull { it.exercise.id == current.exercise.id }
            val currentBest = current.sets.bestWeightedSet()
            val previousBest = old?.sets?.bestWeightedSet()
            ExerciseComparison(
                exerciseName = current.exercise.name,
                currentSets = current.workingSetCount(),
                previousSets = old?.workingSetCount(),
                currentVolumeKg = current.volumeKg(),
                previousVolumeKg = old?.volumeKg(),
                currentBestWeightKg = currentBest?.weightKg,
                previousBestWeightKg = previousBest?.weightKg,
                currentBestReps = currentBest?.reps,
                previousBestReps = previousBest?.reps,
                weightUnit = current.exercise.effectiveWeightUnit(globalWeightUnit),
            )
        }

    private fun WorkoutSession.exerciseSignature(): List<String> = exercises.map { it.exercise.id }.sorted()

    private fun WorkoutSession.volumeKg(): Double = exercises.sumOf { it.volumeKg() }

    private fun ExerciseInSession.volumeKg(): Double =
        sets.sumOf { if (it.setType == SetType.Warmup) 0.0 else (it.weightKg ?: 0.0) * it.reps }

    private fun ExerciseInSession.workingSetCount(): Int = sets.count { it.setType != SetType.Warmup }

    private fun List<RecordedSet>.bestWeightedSet(): RecordedSet? =
        filter { it.weightKg != null && it.setType != SetType.Warmup }
            .maxWithOrNull(compareBy<RecordedSet> { it.weightKg }.thenBy { it.reps })

}
