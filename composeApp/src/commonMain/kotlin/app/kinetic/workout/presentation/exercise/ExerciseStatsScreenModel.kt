package app.kinetic.workout.presentation.exercise

import app.kinetic.workout.domain.stats.ExerciseProgressionMetric
import app.kinetic.workout.domain.stats.ExerciseProgressionPoint
import app.kinetic.workout.domain.stats.TimeRangeFilter
import app.kinetic.workout.domain.stats.cutoffInstant
import app.kinetic.workout.domain.stats.defaultProgressionMetric
import app.kinetic.workout.domain.stats.exerciseProgressionPoints
import app.kinetic.workout.domain.stats.progressionInterpretation
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.*
import app.kinetic.workout.core.display.effectiveWeightUnit
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.stats.PersonalRecordCalculator
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.domain.stats.valueFor
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.presentation.BaseScreenModel
import app.kinetic.workout.presentation.data.WeeklyVolume
import app.kinetic.workout.presentation.PersonalRecord
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.days

enum class ExerciseTab {
    SUMMARY,
    HISTORY,
}

data class ExerciseStatsUiState(
    val exercise: Exercise? = null,
    val selectedTab: ExerciseTab = ExerciseTab.SUMMARY,
    val selectedTimeRange: TimeRangeFilter = TimeRangeFilter.THREE_MONTHS,
    val selectedPointIndex: Int? = null,
    val personalRecord: PersonalRecord? = null,
    val volumeHistory: List<WeeklyVolume> = emptyList(),
    val sessionHistory: List<WorkoutSession> = emptyList(),
    val totalSessions: Int = 0,
    val totalVolume: Double = 0.0,
    val lastPerformed: Instant? = null,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val oneRepMaxFormula: OneRepMaxFormula = OneRepMaxFormula.EPLEY,
    val bestOneRepMaxKg: Double? = null,
    val bestSetVolumeKg: Double? = null,
    val bestSetVolumeWeightKg: Double? = null,
    val bestSetVolumeReps: Int? = null,
    val plateMathEnabled: Boolean = false,
    val defaultBarWeightKg: Double = 20.0,
    val plateDenominations: List<Double> = emptyList(),
    val isLoading: Boolean = true,
    val selectedProgressionMetric: ExerciseProgressionMetric = ExerciseProgressionMetric.TOP_SET,
    val progressionPoints: List<ExerciseProgressionPoint> = emptyList(),
    val progressionInterpretation: String = "",
    val totalSets: Int = 0,
    val totalReps: Long = 0L,
    val totalDurationSeconds: Long = 0L,
    val longestSetDurationSeconds: Long? = null,
    val message: String? = null,
)

private data class ComputedExerciseStats(
    val exerciseSessions: List<WorkoutSession>,
    val personalRecord: PersonalRecord?,
    val bestOneRepMaxKg: Double?,
    val bestSetVolumeKg: Double?,
    val bestSetVolumeWeightKg: Double?,
    val bestSetVolumeReps: Int?,
    val volumeHistory: List<WeeklyVolume>,
    val totalVolume: Double,
    val totalReps: Long,
    val totalSets: Int,
    val totalDurationSeconds: Long,
    val longestSetDurationSeconds: Long?,
    val lastPerformed: Instant?,
    val progressionPoints: List<ExerciseProgressionPoint>,
    val progressionInterpretation: String,
)

class ExerciseStatsScreenModel(
    private val sessionUseCases: SessionUseCases,
    private val exerciseRepository: ExerciseRepository,
    private val userUseCases: UserUseCases,
    private val computationDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : BaseScreenModel() {

    private val _state = MutableStateFlow(ExerciseStatsUiState())
    val state: StateFlow<ExerciseStatsUiState> = _state.asStateFlow()
    private var statsJob: Job? = null
    private var progressionMetric: ExerciseProgressionMetric? = null

    fun loadStats(exerciseId: String) {
        statsJob?.cancel()
        statsJob = scope.launch {
            _state.value = _state.value.copy(isLoading = true)

            val exerciseResult = exerciseRepository.getExerciseById(exerciseId)
            val exercise = (exerciseResult as? AppResult.Success)?.data
            if (exercise == null) {
                _state.value = ExerciseStatsUiState(isLoading = false)
                return@launch
            }
            val defaultMetric = defaultProgressionMetric(exercise)
            progressionMetric = defaultMetric

            userUseCases.observeUser()
                .combine(sessionUseCases.getHistoryForExercise(exerciseId)) { user, sessions -> user to sessions }
                .collect { (user, sessions) ->
                    val weightUnit = exercise.effectiveWeightUnit(
                        user?.preferences?.user?.weightUnit ?: WeightUnit.KG,
                    )
                    val workoutPreferences = user?.preferences?.workout ?: WorkoutPreferences()
                    val oneRepMaxFormula = workoutPreferences.oneRepMaxCalculation
                    val selectedMetric = progressionMetric ?: defaultMetric
                    val currentRange = _state.value.selectedTimeRange

                    val computed = withContext(computationDispatcher) {
                        val completed = sessions.filter { it.status == SessionStatus.COMPLETED }
                        val exerciseSessions = completed.filter { session ->
                            session.exercises.any { it.exercise.id == exerciseId }
                        }
                        val prSessions = exerciseSessions.map { session ->
                            session.copy(exercises = session.exercises.filter { it.exercise.id == exerciseId })
                        }

                        // All displayed record dimensions come from the same eligible achievements.
                        val recordAchievements = PersonalRecordCalculator.achievements(prSessions, oneRepMaxFormula)
                        val maxWeightRecord = recordAchievements
                            .filter { PersonalRecordDimension.WEIGHT in it.dimensions }
                            .maxWithOrNull(
                                compareBy<app.kinetic.workout.domain.stats.PersonalRecordAchievement> {
                                    it.valueFor(PersonalRecordDimension.WEIGHT) ?: Double.NEGATIVE_INFINITY
                                }
                                    .thenBy { it.achievedAt }
                                    .thenBy { it.sessionId }
                                    .thenBy { it.setId },
                            )
                        val personalRecord = maxWeightRecord?.let {
                            PersonalRecord(
                                exerciseId = exerciseId,
                                exerciseName = it.exerciseName,
                                weightKg = requireNotNull(it.set.weightKg),
                                reps = it.set.reps,
                                date = it.achievedAt,
                                dimensions = it.dimensions,
                                estimatedOneRepMaxKg = it.estimatedOneRepMaxKg,
                                setVolumeKg = it.setVolumeKg,
                            )
                        }

                        val bestOneRepMaxKg = recordAchievements
                            .filter { PersonalRecordDimension.ESTIMATED_ONE_REP_MAX in it.dimensions }
                            .maxOfOrNull { requireNotNull(it.valueFor(PersonalRecordDimension.ESTIMATED_ONE_REP_MAX)) }
                        val bestSetVolumeRecord = recordAchievements
                            .filter { PersonalRecordDimension.SET_VOLUME in it.dimensions }
                            .maxWithOrNull(
                                compareBy<app.kinetic.workout.domain.stats.PersonalRecordAchievement> {
                                    it.valueFor(PersonalRecordDimension.SET_VOLUME) ?: Double.NEGATIVE_INFINITY
                                }
                                    .thenBy { it.achievedAt }
                                    .thenBy { it.sessionId }
                                    .thenBy { it.setId },
                            )

                        val tz = TimeZone.currentSystemDefault()
                        val nowInstant = Clock.System.now()
                        val nowLocalDateTime = nowInstant.toLocalDateTime(tz)
                        val currentDayOfWeek = nowLocalDateTime.dayOfWeek.ordinal // Monday=0, Sunday=6
                        val currentDayStart = LocalDateTime(
                            nowLocalDateTime.year,
                            nowLocalDateTime.monthNumber,
                            nowLocalDateTime.dayOfMonth,
                            0, 0, 0
                        ).toInstant(tz)
                        val currentWeekStart = currentDayStart.minus(currentDayOfWeek.toLong().days)

                        val volumeHistory = (0..11).map { i ->
                            val weekStart = currentWeekStart.minus((i * 7).toLong().days)
                            val weekEnd = weekStart.plus(7.days)
                            val sessionsInWeek = exerciseSessions.filter {
                                it.startedAt >= weekStart && it.startedAt < weekEnd
                            }
                            val weekVolume = sessionsInWeek.sumOf { session ->
                                session.exercises
                                    .filter { it.exercise.id == exerciseId }
                                    .sumOf { exerciseInSession ->
                                        exerciseInSession.sets.sumOf {
                                            if (it.setType == SetType.Warmup) 0.0 else (it.weightKg ?: 0.0) * it.reps
                                        }
                                    }
                            }
                            WeeklyVolume(
                                weekStart = weekStart,
                                volumeKg = weekVolume,
                                workoutCount = sessionsInWeek.size,
                            )
                        }.reversed()

                        val totalVolume = exerciseSessions.sumOf { session ->
                            session.exercises
                                .filter { it.exercise.id == exerciseId }
                                .sumOf { exerciseInSession ->
                                    exerciseInSession.sets.sumOf {
                                        if (it.setType == SetType.Warmup) 0.0 else (it.weightKg ?: 0.0) * it.reps
                                    }
                                }
                        }
                        val totalReps = exerciseSessions.asSequence()
                            .flatMap { it.exercises.asSequence() }
                            .filter { it.exercise.id == exerciseId }
                            .flatMap { it.sets.asSequence() }
                            .filter { it.setType != SetType.Warmup && it.reps > 0 }
                            .fold(0L) { total, set ->
                                val reps = set.reps.toLong()
                                if (Long.MAX_VALUE - total < reps) Long.MAX_VALUE else total + reps
                            }
                        val durationSets = exerciseSessions.flatMap { session ->
                            session.exercises
                                .filter { it.exercise.id == exerciseId }
                                .flatMap { it.sets }
                                .filter { it.setType != SetType.Warmup }
                        }.mapNotNull { set ->
                            set.duration
                                ?.takeIf { duration -> duration.isFinite() && duration.inWholeSeconds > 0L }
                                ?.inWholeSeconds
                        }
                        val totalDurationSeconds = durationSets.fold(0L) { total, seconds ->
                            if (Long.MAX_VALUE - total < seconds) Long.MAX_VALUE else total + seconds
                        }
                        val cutoffInstant = currentRange.cutoffInstant(nowInstant, tz)
                        val progressionPoints = exerciseProgressionPoints(
                            sessions = exerciseSessions,
                            exerciseId = exerciseId,
                            metric = selectedMetric,
                            formula = oneRepMaxFormula,
                            timeZone = tz,
                            cutoffInstant = cutoffInstant,
                        )
                        ComputedExerciseStats(
                            exerciseSessions = exerciseSessions,
                            personalRecord = personalRecord,
                            bestOneRepMaxKg = bestOneRepMaxKg,
                            bestSetVolumeKg = bestSetVolumeRecord?.setVolumeKg,
                            bestSetVolumeWeightKg = bestSetVolumeRecord?.set?.weightKg,
                            bestSetVolumeReps = bestSetVolumeRecord?.set?.reps,
                            volumeHistory = volumeHistory,
                            totalVolume = totalVolume,
                            totalReps = totalReps,
                            totalSets = durationSets.size,
                            totalDurationSeconds = totalDurationSeconds,
                            longestSetDurationSeconds = durationSets.maxOrNull(),
                            lastPerformed = exerciseSessions.maxOfOrNull { it.startedAt },
                            progressionPoints = progressionPoints,
                            progressionInterpretation = progressionInterpretation(
                                metric = selectedMetric,
                                points = progressionPoints,
                                timeZone = tz,
                            ),
                        )
                    }

                    _state.value = _state.value.copy(
                        exercise = exercise,
                        personalRecord = computed.personalRecord,
                        volumeHistory = computed.volumeHistory,
                        sessionHistory = computed.exerciseSessions,
                        totalSessions = computed.exerciseSessions.size,
                        totalSets = computed.totalSets,
                        totalReps = computed.totalReps,
                        totalVolume = computed.totalVolume,
                        totalDurationSeconds = computed.totalDurationSeconds,
                        longestSetDurationSeconds = computed.longestSetDurationSeconds,
                        lastPerformed = computed.lastPerformed,
                        weightUnit = weightUnit,
                        oneRepMaxFormula = oneRepMaxFormula,
                        bestOneRepMaxKg = computed.bestOneRepMaxKg,
                        bestSetVolumeKg = computed.bestSetVolumeKg,
                        bestSetVolumeWeightKg = computed.bestSetVolumeWeightKg,
                        bestSetVolumeReps = computed.bestSetVolumeReps,
                        plateMathEnabled = workoutPreferences.plateMathEnabled,
                        defaultBarWeightKg = workoutPreferences.defaultBarWeightKg,
                        plateDenominations = workoutPreferences.defaultPlateDenominations,
                        isLoading = false,
                        selectedProgressionMetric = selectedMetric,
                        selectedPointIndex = null,
                        progressionPoints = computed.progressionPoints,
                        progressionInterpretation = computed.progressionInterpretation,
                    )
                }
        }
    }

    fun selectTab(tab: ExerciseTab) {
        _state.value = _state.value.copy(selectedTab = tab)
    }

    fun selectPointIndex(index: Int?) {
        _state.value = _state.value.copy(selectedPointIndex = index)
    }

    fun selectTimeRange(range: TimeRangeFilter) {
        val state = _state.value
        val exercise = state.exercise ?: return
        val tz = TimeZone.currentSystemDefault()
        val cutoffInstant = range.cutoffInstant(Clock.System.now(), tz)
        val points = exerciseProgressionPoints(
            sessions = state.sessionHistory,
            exerciseId = exercise.id,
            metric = state.selectedProgressionMetric,
            formula = state.oneRepMaxFormula,
            timeZone = tz,
            cutoffInstant = cutoffInstant,
        )
        _state.value = state.copy(
            selectedTimeRange = range,
            selectedPointIndex = null,
            progressionPoints = points,
            progressionInterpretation = progressionInterpretation(state.selectedProgressionMetric, points, tz),
        )
    }

    fun selectProgressionMetric(metric: ExerciseProgressionMetric) {
        val state = _state.value
        val exercise = state.exercise ?: return
        val selectedMetric = if (exercise.trackingType == ExerciseTrackingType.DURATION) {
            ExerciseProgressionMetric.DURATION
        } else {
            metric.takeUnless { it == ExerciseProgressionMetric.DURATION }
                ?: defaultProgressionMetric(exercise)
        }
        progressionMetric = selectedMetric
        val tz = TimeZone.currentSystemDefault()
        val cutoffInstant = state.selectedTimeRange.cutoffInstant(Clock.System.now(), tz)
        val points = exerciseProgressionPoints(
            sessions = state.sessionHistory,
            exerciseId = exercise.id,
            metric = selectedMetric,
            formula = state.oneRepMaxFormula,
            timeZone = tz,
            cutoffInstant = cutoffInstant,
        )
        _state.value = state.copy(
            selectedProgressionMetric = selectedMetric,
            selectedPointIndex = null,
            progressionPoints = points,
            progressionInterpretation = progressionInterpretation(selectedMetric, points, tz),
        )
    }

    fun updateExercise(exercise: Exercise, onSuccess: () -> Unit = {}) {
        scope.launch {
            when (val result = exerciseRepository.updateExercise(exercise)) {
                is AppResult.Success -> {
                    loadStats(exercise.id)
                    onSuccess()
                }
                is AppResult.Error -> {
                    _state.value = _state.value.copy(message = result.error.exerciseUpdateMessage())
                }
            }
        }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }
}

internal fun DomainError.exerciseUpdateMessage(): String =
    if (this == DomainError.ExerciseError.IncompatibleTrackingType) {
        "Tracking can't change after sets are logged."
    } else {
        "Could not update exercise. Please try again."
    }
