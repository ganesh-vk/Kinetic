package app.kinetic.workout.presentation.data

import app.kinetic.workout.core.result.runCatchingCancellable
import app.kinetic.workout.core.display.effectiveWeightUnit
import app.kinetic.workout.domain.stats.PersonalRecordAchievement
import app.kinetic.workout.domain.stats.PersonalRecordCalculator
import app.kinetic.workout.presentation.PersonalRecord
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.deloadSessionIds
import app.kinetic.workout.domain.model.BodyweightEntry
import app.kinetic.workout.domain.model.MeasurementTrackingData
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.PlanAdherenceEvent
import app.kinetic.workout.domain.model.preferences.PlanAdherenceEventType
import app.kinetic.workout.domain.model.preferences.sanitizedPlanAdherenceEvents
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.repository.AnalyticsCacheRepository
import app.kinetic.workout.domain.stats.PlanAdherenceCalculator
import app.kinetic.workout.domain.stats.PlanAdherencePeriod
import app.kinetic.workout.domain.stats.PlanAdherenceReport
import app.kinetic.workout.domain.usecase.BodyweightUseCases
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.measurement.MeasurementUseCases
import app.kinetic.workout.presentation.BaseScreenModel
import app.kinetic.workout.domain.stats.ExerciseProgressionMetric
import app.kinetic.workout.domain.stats.defaultProgressionMetric
import app.kinetic.workout.domain.stats.progressionMetricsFor
import app.kinetic.workout.domain.stats.valueFor
import app.kinetic.workout.domain.stats.OneRepMaxCalculator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.round

// Small selections can update the chart in the same frame without a dispatcher round trip.
private const val INLINE_PROGRESSION_LIMIT = 64
private const val CONSISTENCY_WEEK_COUNT = 12
private const val RECENT_RECORD_LIMIT = 3
private const val MONTHS_PER_YEAR = 12
private const val DAYS_PER_WEEK = 7
private const val PERCENT_SCALE = 100.0

private const val REPORT_PROMOTION_DAYS = 5

private fun LocalDate.overviewMonth(): ReportMonth {
    val current = ReportMonth(year, month)
    return if (dayOfMonth <= REPORT_PROMOTION_DAYS) current.previous() else current
}

@Serializable
data class MuscleGroupVolume(
    val muscleGroup: MuscleGroup,
    val totalVolumeKg: Double,
    val setCount: Int,
    /** Sets excluding warm-ups; drives weekly sets against the working-set target. */
    val workingSetCount: Int = 0,
)

@Serializable
data class WeeklyVolume(
    val weekStart: Instant,
    val volumeKg: Double,
    val workoutCount: Int,
    val setCount: Int = 0,
)

@Serializable
data class ExerciseFrequency(
    val exerciseId: String,
    val exerciseName: String,
    val sessionCount: Int,
    val lastPerformed: Instant,
    val aliases: List<String> = emptyList(),
)

@Serializable
data class ProgressionTemplateOption(
    val templateId: String,
    val templateName: String,
    val sessionCount: Int,
    val lastPerformed: Instant,
)

enum class ProgressionMode { EXERCISE, TEMPLATE, VOLUME }

enum class AnalyticsRange(val label: String, val weeks: Int?) {
    ONE_MONTH("1M", 4),
    THREE_MONTHS("3M", 13),
    SIX_MONTHS("6M", 26),
    ONE_YEAR("1Y", 52),
    ALL_TIME("ALL", null),
}

private fun AnalyticsRange.bucketCount(total: Int): Int =
    if (weeks == null) total else minOf(weeks, total)

/** Average working (non-warm-up) sets per week for one muscle group over the selected range. */
data class MuscleWeeklySets(
    val muscleGroup: MuscleGroup,
    val averageSets: Double,
)

/** Totals for an equal-length period, used to compare the selected range with the one before it. */
data class PeriodTotals(
    val volumeKg: Double,
    val setCount: Int,
    val workoutCount: Int,
)

data class ProgressionPoint(
    val date: Instant,
    val value: Double,
    val label: String,
    /** Replaces the date in the readout, for points that aren't a single day. */
    val detail: String? = null,
    /** Replaces the one-decimal value in the readout. */
    val valueText: String? = null,
)

data class DataUiState(
    val weeklyVolumeHistory: List<WeeklyVolume> = emptyList(),
    val consistencyHistory: List<WeeklyVolume> = emptyList(),
    val totalVolume: Double = 0.0,
    val totalSets: Int = 0,
    val totalWorkouts: Int = 0,
    val exerciseFrequency: List<ExerciseFrequency> = emptyList(),
    val weeklyWorkoutGoal: Int = 3,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val isLoading: Boolean = true,
    val progressionData: List<ProgressionPoint> = emptyList(),
    val selectedProgressionExerciseId: String? = null,
    val progressionMode: ProgressionMode = ProgressionMode.EXERCISE,
    val progressionTemplateOptions: List<ProgressionTemplateOption> = emptyList(),
    val selectedProgressionTemplateId: String? = null,
    val progressionMetric: ExerciseProgressionMetric? = null,
    val progressionMetricOptions: List<ExerciseProgressionMetric> = emptyList(),
    val muscleWeeklySets: List<MuscleWeeklySets> = emptyList(),
    /** Selected range and the equal period before it, both without deload sessions. */
    val currentPeriodTotals: PeriodTotals? = null,
    val previousPeriodTotals: PeriodTotals? = null,
    /** Week-over-week volume change without deload sessions. */
    val weeklyVolumeChangePercent: Int? = null,
    val analyticsRange: AnalyticsRange = AnalyticsRange.THREE_MONTHS,
    val monthlyReport: MonthlyProgressReport? = null,
    val today: LocalDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date,
    val reportMonth: ReportMonth = today.overviewMonth(),
    val earliestReportMonth: ReportMonth? = null,
    val oneRepMaxFormula: OneRepMaxFormula = OneRepMaxFormula.EPLEY,
    val firstDayOfWeek: FirstDayOfWeek = FirstDayOfWeek.MONDAY,
    val planAdherence: PlanAdherenceReport? = null,
    val recentRecords: List<PersonalRecord> = emptyList(),
    val rangeAdherence: PlanAdherenceReport? = null,
) {
    val overviewMonth: ReportMonth get() = today.overviewMonth()
    val promoteReport: Boolean get() = today.dayOfMonth <= REPORT_PROMOTION_DAYS
    val adherenceReport: PlanAdherenceReport? get() = planAdherence
}

@Serializable
private data class CachedDataAnalytics(
    val muscleGroupVolumes: List<MuscleGroupVolume>,
    val weekMuscleVolumes: List<List<MuscleGroupVolume>>,
    val weeklyVolumeHistory: List<WeeklyVolume>,
    val totalVolume: Double,
    val totalSets: Int,
    val totalWorkouts: Int,
    val exerciseFrequency: List<ExerciseFrequency>,
    val progressionTemplateOptions: List<ProgressionTemplateOption>,
)

private data class ProgressionSession(
    val startedAt: Instant,
    val templateId: String,
    val exerciseMetrics: Map<String, Map<ExerciseProgressionMetric, Double>>,
    val totalVolume: Double,
)

private data class ReportInputs(
    val user: app.kinetic.workout.domain.model.User?,
    val bodyweight: List<BodyweightEntry>,
    val measurements: MeasurementTrackingData,
    val analyticsVersion: Int,
)

private data class StatsInputs(
    val completed: List<WorkoutSession>,
    val deloadIds: Set<String>,
    val weekStart: Instant,
    val period: Pair<String, Instant>,
)

private data class StatsPrecheck(
    val completed: List<WorkoutSession>,
    val deloadIds: Set<String>,
    val weekStart: Instant,
    val period: Pair<String, Instant>,
    val cacheKey: String,
)

// One snapshot per model. Access achievements only on the computation dispatcher.
private class RecordHistory(val sessions: List<WorkoutSession>, val formula: OneRepMaxFormula) {
    val achievements by lazy { PersonalRecordCalculator.achievements(sessions, formula) }
}

private data class DerivedStats(
    val trainingVolume: List<WeeklyVolume>,
    val progressionSessions: List<ProgressionSession>,
    val progressionExercises: Map<String, Exercise>,
    val muscleGroupVolumes: List<MuscleGroupVolume>,
    val recentRecords: List<PersonalRecord>,
)

private data class MonthlyReportResult(
    val reportMonth: ReportMonth,
    val earliestReportMonth: ReportMonth,
    val monthlyReport: MonthlyProgressReport,
    val planAdherence: PlanAdherenceReport?,
)

@Suppress("LargeClass")
class DataScreenModel(
    private val sessionUseCases: SessionUseCases,
    private val userUseCases: UserUseCases,
    private val analyticsCacheRepository: AnalyticsCacheRepository,
    private val bodyweightUseCases: BodyweightUseCases? = null,
    private val measurementUseCases: MeasurementUseCases? = null,
    private val planUseCases: PlanUseCases? = null,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
    private val now: () -> Instant = { Clock.System.now() },
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val computationDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : BaseScreenModel() {
    private val _state = MutableStateFlow(DataUiState(today = now().toLocalDateTime(timeZone()).date))
    val state: StateFlow<DataUiState> = _state.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true }
    private var cachedAnalytics: CachedDataAnalytics? = null
    private var cachedAnalyticsKey: String? = null
    private var cachedAnalyticsPeriod: Pair<String, Instant>? = null
    private var progressionSessions: List<ProgressionSession> = emptyList()
    private var progressionExercises: Map<String, Exercise> = emptyMap()
    private var progressionFormula: OneRepMaxFormula? = null
    private var recordHistory: RecordHistory? = null
    private val cachedCompletedSessions get() = recordHistory?.sessions
    private var progressionJob: Job? = null
    private var cachedDeloadIds: Set<String> = emptySet()
    // Weekly totals without deload sessions; only comparisons use them.
    private var trainingVolumeHistory: List<WeeklyVolume> = emptyList()
    private var bodyweightEntries: List<BodyweightEntry> = emptyList()
    private var measurementTracking = MeasurementTrackingData(emptyList(), emptyList())
    private var adherenceEvents: List<PlanAdherenceEvent> = emptyList()
    private var firstDayOfWeek = FirstDayOfWeek.MONDAY
    private val dateRefreshes = MutableStateFlow(0)
    private val analyticsVersion = MutableStateFlow(0)
    private var monthlyReportJob: Job? = null
    private var rangeAdherenceJob: Job? = null

    init {
        loadData()
    }

    /** The weekly analytics cache can stay valid across both ends of the promotion. */
    fun refreshForCurrentDate(browsingReport: Boolean = false) {
        val today = now().toLocalDateTime(timeZone()).date
        val previous = _state.value
        val month = if (browsingReport) previous.reportMonth else today.overviewMonth()
        if (today != previous.today || month != previous.reportMonth) {
            _state.value = previous.copy(today = today, reportMonth = month)
            launchMonthlyReportRefresh()
        }
        if (today != previous.today) {
            launchRangeAdherenceRefresh()
            calculateProgressionData()
        }
        dateRefreshes.value++
    }

    internal fun millisUntilTomorrow(): Long {
        val zone = timeZone()
        val instant = now()
        val tomorrow = instant.toLocalDateTime(zone).date.plus(1, DateTimeUnit.DAY)
        return (tomorrow.atStartOfDayIn(zone) - instant).inWholeMilliseconds.coerceAtLeast(1)
    }

    private fun loadData() {
        val bodyweightFlow = bodyweightUseCases?.getHistory() ?: flowOf(emptyList())
        val measurementFlow = measurementUseCases?.observe()
            ?: flowOf(MeasurementTrackingData(emptyList(), emptyList()))
        scope.launch {
            combine(
                userUseCases.observeUser(),
                bodyweightFlow,
                measurementFlow,
                analyticsVersion,
                ::ReportInputs,
            ).collect { (user, entries, tracking, _) ->
                bodyweightEntries = entries
                measurementTracking = tracking
                if (user != null) applyUserPreferences(user)
                if (cachedCompletedSessions != null) {
                    launchMonthlyReportRefresh()
                    launchRangeAdherenceRefresh()
                }
            }
        }
        scope.launch {
            val weekStartDay = userUseCases.observeUser()
                .map { it?.preferences?.user?.firstDayOfWeek ?: FirstDayOfWeek.MONDAY }
                .distinctUntilChanged()
            val plans = planUseCases?.getAll() ?: flowOf(emptyList())
            combine(sessionUseCases.getHistory(), weekStartDay, dateRefreshes, plans) { sessions, day, _, allPlans ->
                Triple(sessions, day, allPlans)
            }.collect { (sessions, day, allPlans) -> loadOrCalculateStats(sessions, day, allPlans) }
        }
    }

    private suspend fun applyUserPreferences(user: app.kinetic.workout.domain.model.User) {
        val previous = _state.value
        val nextWeightUnit = user.preferences.user.weightUnit
        val nextFormula = user.preferences.workout.oneRepMaxCalculation
        _state.value = previous.copy(
            weightUnit = nextWeightUnit,
            weeklyWorkoutGoal = user.preferences.workout.expectedTrainingDaysPerWeek,
            oneRepMaxFormula = nextFormula,
            firstDayOfWeek = user.preferences.user.firstDayOfWeek,
        )
        adherenceEvents = user.preferences.workout.planAdherenceEvents.sanitizedPlanAdherenceEvents()
        firstDayOfWeek = user.preferences.user.firstDayOfWeek
        val current = recordHistory ?: return
        val history = if (current.formula == nextFormula) current else RecordHistory(current.sessions, nextFormula)
        recordHistory = history
        if (previous.weightUnit != nextWeightUnit || current !== history) {
            val updatedRecords = withContext(computationDispatcher) { recentRecords(history, nextWeightUnit) }
            if (history !== recordHistory) return
            _state.value = _state.value.copy(recentRecords = updatedRecords)
        }
        if (progressionFormula != null && progressionFormula != nextFormula) {
            val (builtSessions, builtExercises) = withContext(computationDispatcher) {
                buildProgressionSessions(history.sessions, nextFormula)
            }
            if (history !== recordHistory) return
            progressionSessions = builtSessions
            progressionExercises = builtExercises
            progressionFormula = nextFormula
            calculateProgressionData()
        }
    }

    private fun recentRecords(history: RecordHistory, weightUnit: WeightUnit): List<PersonalRecord> {
        return history.achievements
            .groupBy { it.exerciseId }
            .values
            .mapNotNull { achievements ->
                achievements.maxWithOrNull(
                    compareBy<PersonalRecordAchievement> { it.achievedAt }
                        .thenBy { it.sessionId }
                        .thenBy { it.exerciseOrder }
                        .thenBy { it.setId },
                )
            }
            .sortedWith(
                compareByDescending<PersonalRecordAchievement> { it.achievedAt }
                    .thenByDescending { it.sessionId }
                    .thenByDescending { it.exerciseOrder }
                    .thenByDescending { it.setId },
            )
            .take(RECENT_RECORD_LIMIT)
            .map {
                val recordUnit = history.sessions
                    .firstOrNull { session -> session.sessionId == it.sessionId }
                    ?.exercises
                    ?.firstOrNull { exercise -> exercise.exercise.id == it.exerciseId }
                    ?.exercise
                    ?.effectiveWeightUnit(weightUnit)
                PersonalRecord(
                    exerciseId = it.exerciseId,
                    exerciseName = it.exerciseName,
                    weightKg = it.set.weightKg!!,
                    reps = it.set.reps,
                    date = it.achievedAt,
                    dimensions = it.dimensions,
                    estimatedOneRepMaxKg = it.estimatedOneRepMaxKg,
                    setVolumeKg = it.setVolumeKg,
                    weightUnit = recordUnit ?: weightUnit,
                )
            }
    }

    private suspend fun loadOrCalculateStats(
        sessions: List<WorkoutSession>,
        weekStartDay: FirstDayOfWeek,
        plans: List<WorkoutPlan>,
    ) {
        val generation = writeCoordinator.currentGeneration()
        val timeZone = timeZone()
        val previousSessions = cachedCompletedSessions
        val (completed, deloadIds, weekStart, period) = withContext(computationDispatcher) {
            val done = sessions.filter { it.status == SessionStatus.COMPLETED }
            val deloads = deloadSessionIds(plans, sessions, timeZone)
            // Each first day of week yields a distinct current week start, so it also keys both caches.
            val start = currentWeekStart(timeZone, weekStartDay)
            StatsInputs(previousSessions?.takeIf { it == done } ?: done, deloads, start, timeZone.id to start)
        }
        if (cachedAnalytics != null && cachedAnalyticsPeriod == period &&
            cachedCompletedSessions === completed && cachedDeloadIds == deloadIds
        ) return
        val cacheKey = withContext(computationDispatcher) {
            val fingerprint = analyticsFingerprint(completed)
            "data-analytics-v12:${timeZone.id}:${weekStart.toEpochMilliseconds()}:$fingerprint"
        }
        val precheck = StatsPrecheck(completed, deloadIds, weekStart, period, cacheKey)
        val analytics = resolveOrComputeAnalytics(precheck, timeZone, weekStartDay, generation)
        while (writeCoordinator.isCurrent(generation)) {
            val state = _state.value
            val bucketCount = state.analyticsRange.bucketCount(analytics.weeklyVolumeHistory.size)
            val history = recordHistory?.takeIf { it.sessions === completed && it.formula == state.oneRepMaxFormula }
                ?: RecordHistory(completed, state.oneRepMaxFormula)
            val derived = withContext(computationDispatcher) {
                val training = trainingVolumeHistory(
                    analytics.weeklyVolumeHistory, completed, deloadIds, timeZone, weekStartDay,
                )
                val (builtSessions, builtExercises) = buildProgressionSessions(completed, history.formula)
                val muscles = aggregateMuscleVolumes(analytics.weekMuscleVolumes.takeLast(bucketCount))
                DerivedStats(training, builtSessions, builtExercises, muscles, recentRecords(history, state.weightUnit))
            }
            val latest = _state.value
            if (state.oneRepMaxFormula == latest.oneRepMaxFormula && state.weightUnit == latest.weightUnit &&
                state.analyticsRange == latest.analyticsRange && writeCoordinator.isCurrent(generation)
            ) {
                applyCalculatedStats(analytics, precheck, derived, history, bucketCount)
                return
            }
        }
        resetClearedAnalytics()
    }

    private fun applyCalculatedStats(
        analytics: CachedDataAnalytics,
        precheck: StatsPrecheck,
        derived: DerivedStats,
        history: RecordHistory,
        bucketCount: Int,
    ) {
        cachedAnalytics = analytics
        cachedAnalyticsKey = precheck.cacheKey
        cachedAnalyticsPeriod = precheck.period
        recordHistory = history
        cachedDeloadIds = precheck.deloadIds
        trainingVolumeHistory = derived.trainingVolume
        progressionSessions = derived.progressionSessions
        progressionExercises = derived.progressionExercises
        progressionFormula = history.formula

        val exerciseId = _state.value.selectedProgressionExerciseId
            ?.takeIf { selected -> analytics.exerciseFrequency.any { it.exerciseId == selected } }
            ?: analytics.exerciseFrequency.firstOrNull()?.exerciseId
        val templateId = _state.value.selectedProgressionTemplateId
            ?.takeIf { selected -> analytics.progressionTemplateOptions.any { it.templateId == selected } }
            ?: analytics.progressionTemplateOptions.firstOrNull()?.templateId
        val (metric, metricOptions) = resolveProgressionMetric(exerciseId, _state.value.progressionMetric)

        _state.value = _state.value.copy(
            recentRecords = derived.recentRecords,
            muscleWeeklySets = averageWeeklySets(derived.muscleGroupVolumes, bucketCount),
            currentPeriodTotals = currentPeriodTotals(analytics.weeklyVolumeHistory, trainingVolumeHistory, _state.value.analyticsRange),
            previousPeriodTotals = previousPeriodTotals(trainingVolumeHistory, _state.value.analyticsRange),
            weeklyVolumeChangePercent = weeklyVolumeChangePercent(analytics.weeklyVolumeHistory, trainingVolumeHistory),
            progressionMetric = metric,
            progressionMetricOptions = metricOptions,
            weeklyVolumeHistory = analytics.weeklyVolumeHistory.takeLast(bucketCount),
            consistencyHistory = analytics.weeklyVolumeHistory.takeLast(CONSISTENCY_WEEK_COUNT),
            totalVolume = analytics.totalVolume,
            totalSets = analytics.totalSets,
            totalWorkouts = analytics.totalWorkouts,
            exerciseFrequency = analytics.exerciseFrequency,
            selectedProgressionExerciseId = exerciseId,
            progressionTemplateOptions = analytics.progressionTemplateOptions,
            selectedProgressionTemplateId = templateId,
            isLoading = false,
        )
        calculateProgressionData()
        analyticsVersion.value++
    }

    private suspend fun resolveOrComputeAnalytics(
        precheck: StatsPrecheck,
        timeZone: TimeZone,
        weekStartDay: FirstDayOfWeek,
        generation: Long,
    ): CachedDataAnalytics {
        val sameKeyForDifferentInput =
            cachedAnalyticsKey == precheck.cacheKey && cachedCompletedSessions !== precheck.completed
        val persisted = if (sameKeyForDifferentInput) {
            null
        } else {
            runCatchingCancellable { analyticsCacheRepository.get(precheck.cacheKey) }.getOrNull()?.let { payload ->
                withContext(computationDispatcher) {
                    runCatchingCancellable { json.decodeFromString<CachedDataAnalytics>(payload) }.getOrNull()
                }
            }
        }
        return persisted ?: run {
            val (computed, encoded) = withContext(computationDispatcher) {
                val calc = calculateAnalytics(precheck.completed, precheck.weekStart, timeZone, weekStartDay)
                calc to json.encodeToString(CachedDataAnalytics.serializer(), calc)
            }
            runCatchingCancellable {
                analyticsCacheRepository.putIfCurrent(precheck.cacheKey, encoded, generation)
            }
            computed
        }
    }

    private fun resetClearedAnalytics() {
        cachedAnalytics = null
        cachedAnalyticsKey = null
        cachedAnalyticsPeriod = null
        progressionSessions = emptyList()
        progressionExercises = emptyMap()
        recordHistory = null
        progressionJob?.cancel()
        monthlyReportJob?.cancel()
        rangeAdherenceJob?.cancel()
        cachedDeloadIds = emptySet()
        trainingVolumeHistory = emptyList()
        _state.value = _state.value.copy(
            weeklyVolumeHistory = emptyList(),
            monthlyReport = null,
            consistencyHistory = emptyList(),
            totalVolume = 0.0,
            totalSets = 0,
            totalWorkouts = 0,
            exerciseFrequency = emptyList(),
            progressionData = emptyList(),
            selectedProgressionExerciseId = null,
            progressionTemplateOptions = emptyList(),
            selectedProgressionTemplateId = null,
            recentRecords = emptyList(),
            progressionMetric = null,
            progressionMetricOptions = emptyList(),
            muscleWeeklySets = emptyList(),
            currentPeriodTotals = null,
            previousPeriodTotals = null,
            weeklyVolumeChangePercent = null,
            isLoading = false,
        )
    }

    private fun ReportMonth.coerceIn(minimum: ReportMonth, maximum: ReportMonth): ReportMonth {
        val value = year * MONTHS_PER_YEAR + month.ordinal
        val min = minimum.year * MONTHS_PER_YEAR + minimum.month.ordinal
        val max = maximum.year * MONTHS_PER_YEAR + maximum.month.ordinal
        return when {
            value < min -> minimum
            value > max -> maximum
            else -> this
        }
    }

    private fun currentReportMonth(): ReportMonth {
        val zone = timeZone()
        val date = now().toLocalDateTime(zone).date
        return ReportMonth(date.year, date.month)
    }

    private suspend fun refreshMonthlyReport() {
        val history = recordHistory ?: return
        val state = _state.value
        val zone = timeZone()
        val currentDate = now().toLocalDateTime(zone).date
        val bwEntries = bodyweightEntries
        val tracking = measurementTracking
        val events = adherenceEvents
        val weekStart = firstDayOfWeek
        val deloadIds = cachedDeloadIds
        val (month, earliest, report, adherence) = withContext(computationDispatcher) {
            computeMonthlyReport(
                history = history,
                bwEntries = bwEntries,
                tracking = tracking,
                events = events,
                zone = zone,
                currentDate = currentDate,
                requestedMonth = state.reportMonth,
                weeklyGoal = state.weeklyWorkoutGoal,
                weekStart = weekStart,
                deloadIds = deloadIds,
            )
        }
        if (history !== recordHistory) return
        _state.value = _state.value.copy(
            reportMonth = month,
            earliestReportMonth = earliest,
            monthlyReport = report,
            planAdherence = adherence,
        )
    }

    @Suppress("LongParameterList")
    private fun computeMonthlyReport(
        history: RecordHistory,
        bwEntries: List<BodyweightEntry>,
        tracking: MeasurementTrackingData,
        events: List<PlanAdherenceEvent>,
        zone: TimeZone,
        currentDate: LocalDate,
        requestedMonth: ReportMonth,
        weeklyGoal: Int,
        weekStart: FirstDayOfWeek,
        deloadIds: Set<String>,
    ): MonthlyReportResult {
        val sessions = history.sessions
        val currentMonth = ReportMonth(currentDate.year, currentDate.month)
        val available = sessions.map {
            it.startedAt.toLocalDateTime(zone).date.let { date -> ReportMonth(date.year, date.month) }
        } + bwEntries.map {
            it.recordedAt.toLocalDateTime(zone).date.let { date -> ReportMonth(date.year, date.month) }
        } + tracking.checkIns.map {
            it.recordedAt.toLocalDateTime(zone).date.let { date -> ReportMonth(date.year, date.month) }
        } + events.mapNotNull { it.reportDate()?.let { date -> ReportMonth(date.year, date.month) } }
        val minMonth = (available + currentDate.overviewMonth()).minWith(
            compareBy<ReportMonth> { it.year }.thenBy { it.month.ordinal },
        )
        val coercedMonth = requestedMonth.coerceIn(minMonth, currentMonth)
        // Consistency tracks this month independently of the report being browsed.
        val monthPeriod = currentMonth.adherencePeriod(currentDate)
        val monthly = calculateMonthlyProgressReport(
            month = coercedMonth,
            completedSessions = sessions,
            bodyweightEntries = bwEntries,
            measurementDefinitions = tracking.definitions,
            measurementCheckIns = tracking.checkIns,
            timeZone = zone,
            weeklyGoal = weeklyGoal,
            oneRepMaxFormula = history.formula,
            historyRecords = history.achievements,
            today = currentDate,
            firstDayOfWeek = weekStart,
            deloadSessionIds = deloadIds,
        )
        val planAdherence = PlanAdherenceCalculator.calculate(
            events = events,
            completedSessions = sessions,
            period = monthPeriod,
            timeZone = zone,
        )
        return MonthlyReportResult(coercedMonth, minMonth, monthly, planAdherence)
    }

    private suspend fun refreshRangeAdherence() {
        val sessions = cachedCompletedSessions ?: return
        val zone = timeZone()
        val today = now().toLocalDateTime(zone).date
        val events = adherenceEvents
        val rangeWeeks = _state.value.analyticsRange.weeks
        val adherence = withContext(computationDispatcher) {
            val allDates = sessions.map { it.startedAt.toLocalDateTime(zone).date } +
                events.mapNotNull { it.reportDate() }
            val earliest = allDates.minOrNull() ?: today
            val start = rangeWeeks?.let { weeks ->
                today.minus((weeks * DAYS_PER_WEEK - 1).coerceAtLeast(0).toLong(), DateTimeUnit.DAY)
            } ?: minOf(earliest, today)
            PlanAdherenceCalculator.calculate(
                events = events,
                completedSessions = sessions,
                period = PlanAdherencePeriod(start, today),
                timeZone = zone,
            )
        }
        _state.value = _state.value.copy(rangeAdherence = adherence)
    }

    private fun launchMonthlyReportRefresh() {
        monthlyReportJob?.cancel()
        monthlyReportJob = scope.launch { refreshMonthlyReport() }
    }

    private fun launchRangeAdherenceRefresh() {
        rangeAdherenceJob?.cancel()
        rangeAdherenceJob = scope.launch { refreshRangeAdherence() }
    }

    fun previousReportMonth() {
        val earliest = _state.value.earliestReportMonth ?: return
        val target = _state.value.reportMonth.previous()
        _state.value = _state.value.copy(reportMonth = target.coerceIn(earliest, currentReportMonth()))
        launchMonthlyReportRefresh()
    }

    fun nextReportMonth() {
        val target = _state.value.reportMonth.next()
        _state.value = _state.value.copy(reportMonth = target.coerceIn(_state.value.earliestReportMonth ?: target, currentReportMonth()))
        launchMonthlyReportRefresh()
    }

    fun selectReportMonth(month: ReportMonth) {
        val earliest = _state.value.earliestReportMonth ?: month
        _state.value = _state.value.copy(reportMonth = month.coerceIn(earliest, currentReportMonth()))
        launchMonthlyReportRefresh()
    }

    private fun calculateAnalytics(
        completed: List<WorkoutSession>,
        currentWeekStart: Instant,
        timeZone: TimeZone,
        weekStartDay: FirstDayOfWeek,
    ): CachedDataAnalytics {
        val totalVolume = completed.sumOf(::sessionVolume)
        val totalSets = completed.sumOf(::sessionSetCount)
        val currentWeekDate = weekStartDate(currentWeekStart, timeZone, weekStartDay)
        val firstWeekDate = completed.minOfOrNull { weekStartDate(it.startedAt, timeZone, weekStartDay) } ?: currentWeekDate
        val weekCount = ((currentWeekDate.toEpochDays() - firstWeekDate.toEpochDays()) / 7 + 1).toInt()
        val weekDates = (0 until weekCount).map { index ->
            firstWeekDate.plus(index * 7, DateTimeUnit.DAY)
        }
        val weekIndexes = weekDates.withIndex().associate { (index, date) -> date to index }
        val weekStarts = weekDates.map { date -> date.atStartOfDay(timeZone) }
        val sessionsByWeek = completed.mapNotNull { session ->
            weekIndexes[weekStartDate(session.startedAt, timeZone, weekStartDay)]?.let { index -> index to session }
        }.groupBy({ it.first }, { it.second })
        val weeklyVolumes = weekStarts.mapIndexed { index, start ->
            val sessions = sessionsByWeek[index].orEmpty()
            WeeklyVolume(
                weekStart = start,
                volumeKg = sessions.sumOf(::sessionVolume),
                workoutCount = sessions.size,
                setCount = sessions.sumOf(::sessionSetCount),
            )
        }
        val weekMuscleVolumes = weekStarts.mapIndexed { index, _ ->
            val volumeByGroup = mutableMapOf<MuscleGroup, MuscleGroupVolume>()
            sessionsByWeek[index].orEmpty().forEach { session ->
                session.exercises.forEach { exerciseInSession ->
                    val volume = exerciseVolume(exerciseInSession)
                    val workingSetCount = exerciseInSession.sets.count { it.setType != SetType.Warmup }
                    val setCount = workingSetCount
                    val groups = buildSet {
                        exerciseInSession.exercise.primaryMuscleGroup?.let(::add)
                        addAll(exerciseInSession.exercise.secondaryMuscleGroups)
                    }
                    groups.forEach { group ->
                        val previous = volumeByGroup[group] ?: MuscleGroupVolume(group, 0.0, 0)
                        volumeByGroup[group] = previous.copy(
                            totalVolumeKg = previous.totalVolumeKg + volume,
                            setCount = previous.setCount + setCount,
                            workingSetCount = previous.workingSetCount + workingSetCount,
                        )
                    }
                }
            }
            volumeByGroup.values.sortedByDescending { it.totalVolumeKg }
        }
        val muscleVolumes = aggregateMuscleVolumes(weekMuscleVolumes)
        val frequencies = completed
            .flatMap { session -> session.exercises.map { Triple(it.exercise.id, it.exercise, session) } }
            .groupBy { it.first }
            .map { (exerciseId, entries) ->
                ExerciseFrequency(
                    exerciseId = exerciseId,
                    exerciseName = entries.first().second.name,
                    sessionCount = entries.distinctBy { it.third.sessionId }.size,
                    lastPerformed = entries.maxOf { it.third.startedAt },
                    aliases = entries.first().second.aliases,
                )
            }
            .sortedByDescending { it.sessionCount }
        val templates = completed
            .groupBy(::progressionTemplateKey)
            .map { (templateId, sessions) ->
                val latest = sessions.maxBy { it.startedAt }
                ProgressionTemplateOption(
                    templateId = templateId,
                    templateName = latest.templateNameSnapshot?.takeIf { it.isNotBlank() } ?: latest.name,
                    sessionCount = sessions.size,
                    lastPerformed = sessions.maxOf { it.startedAt },
                )
            }
            .sortedByDescending { it.sessionCount }
        return CachedDataAnalytics(
            muscleGroupVolumes = muscleVolumes,
            weekMuscleVolumes = weekMuscleVolumes,
            weeklyVolumeHistory = weeklyVolumes,
            totalVolume = totalVolume,
            totalSets = totalSets,
            totalWorkouts = completed.size,
            exerciseFrequency = frequencies,
            progressionTemplateOptions = templates,
        )
    }

    fun selectProgressionExercise(exerciseId: String) {
        val options = cachedAnalytics?.exerciseFrequency ?: _state.value.exerciseFrequency
        if (options.none { it.exerciseId == exerciseId }) return
        val keptMetric = _state.value.progressionMetric
            .takeIf { _state.value.selectedProgressionExerciseId == exerciseId }
        val (metric, metricOptions) = resolveProgressionMetric(exerciseId, keptMetric)
        _state.value = _state.value.copy(
            progressionMode = ProgressionMode.EXERCISE,
            selectedProgressionExerciseId = exerciseId,
            progressionMetric = metric,
            progressionMetricOptions = metricOptions,
        )
        calculateProgressionData()
    }

    fun selectProgressionTemplate(templateId: String) {
        val options = cachedAnalytics?.progressionTemplateOptions ?: _state.value.progressionTemplateOptions
        if (options.none { it.templateId == templateId }) return
        _state.value = _state.value.copy(
            progressionMode = ProgressionMode.TEMPLATE,
            selectedProgressionTemplateId = templateId,
        )
        calculateProgressionData()
    }

    /** Plots total volume across every completed workout. */
    fun selectAllWorkoutsProgression() {
        _state.value = _state.value.copy(progressionMode = ProgressionMode.VOLUME)
        calculateProgressionData()
    }

    fun selectProgressionMetric(metric: ExerciseProgressionMetric) {
        if (metric !in _state.value.progressionMetricOptions) return
        _state.value = _state.value.copy(progressionMetric = metric)
        calculateProgressionData()
    }

    private fun resolveProgressionMetric(
        exerciseId: String?,
        current: ExerciseProgressionMetric?,
    ): Pair<ExerciseProgressionMetric?, List<ExerciseProgressionMetric>> {
        val exercise = exerciseId?.let(progressionExercises::get) ?: return null to emptyList()
        val options = progressionMetricsFor(exercise.trackingType)
        return (current?.takeIf { it in options } ?: defaultProgressionMetric(exercise)) to options
    }

    /** Pre-computes every exercise metric once so selection changes never traverse recorded sets. */
    private fun buildProgressionSessions(
        completed: List<WorkoutSession>,
        formula: OneRepMaxFormula,
    ): Pair<List<ProgressionSession>, Map<String, Exercise>> {
        val oneRepMax = { weight: Double, reps: Int -> OneRepMaxCalculator.calculate(weight, reps, formula) }
        val exercises = mutableMapOf<String, Exercise>()
        val built = completed.sortedBy { it.startedAt }.map { session ->
            val rowsByExercise = session.exercises.groupBy { it.exercise.id }
            rowsByExercise.forEach { (id, rows) -> exercises[id] = rows.first().exercise }
            val exerciseMetrics = rowsByExercise.mapValues { (_, rows) ->
                val sets = rows.flatMap { it.sets }
                ExerciseProgressionMetric.entries.mapNotNull { metric ->
                    metric.valueFor(sets, oneRepMax)?.let { metric to it }
                }.toMap()
            }
            ProgressionSession(
                startedAt = session.startedAt,
                templateId = progressionTemplateKey(session),
                exerciseMetrics = exerciseMetrics,
                totalVolume = sessionVolume(session),
            )
        }
        return built to exercises
    }

    fun selectAnalyticsRange(range: AnalyticsRange) {
        if (_state.value.analyticsRange == range) return
        _state.value = _state.value.copy(analyticsRange = range)
        val analytics = cachedAnalytics ?: return
        val bucketCount = range.bucketCount(analytics.weeklyVolumeHistory.size)
        val muscleGroupVolumes = aggregateMuscleVolumes(analytics.weekMuscleVolumes.takeLast(bucketCount))
        _state.value = _state.value.copy(
            weeklyVolumeHistory = analytics.weeklyVolumeHistory.takeLast(bucketCount),
            muscleWeeklySets = averageWeeklySets(muscleGroupVolumes, bucketCount),
            currentPeriodTotals = currentPeriodTotals(analytics.weeklyVolumeHistory, trainingVolumeHistory, range),
            previousPeriodTotals = previousPeriodTotals(trainingVolumeHistory, range),
        )
        rangeAdherenceJob?.cancel()
        rangeAdherenceJob = scope.launch { refreshRangeAdherence() }
        calculateProgressionData()
    }

    private fun aggregateMuscleVolumes(weekly: List<List<MuscleGroupVolume>>): List<MuscleGroupVolume> =
        weekly.flatten()
            .groupBy { it.muscleGroup }
            .map { (group, volumes) ->
                MuscleGroupVolume(group, volumes.sumOf { it.totalVolumeKg }, volumes.sumOf { it.setCount },
                    volumes.sumOf { it.workingSetCount })
            }
            .sortedByDescending { it.totalVolumeKg }

    private fun calculateProgressionData() {
        if (cachedAnalytics == null) return
        val timeZone = timeZone()
        val state = _state.value
        val cutoff = state.analyticsRange.weeks?.let { weeks ->
            now().toLocalDateTime(timeZone).date.minus(weeks * 7, DateTimeUnit.DAY)
        }
        val sessions = progressionSessions
        progressionJob?.cancel()
        if (sessions.size <= INLINE_PROGRESSION_LIMIT) {
            _state.value = state.copy(progressionData = progressionPoints(sessions, state, cutoff, timeZone))
            return
        }
        // Never show the old metric's values under the new axis label.
        _state.value = state.copy(progressionData = emptyList())
        progressionJob = scope.launch {
            val points = withContext(computationDispatcher) { progressionPoints(sessions, state, cutoff, timeZone) }
            _state.value = _state.value.copy(progressionData = points)
        }
    }

    private fun progressionPoints(
        sessions: List<ProgressionSession>,
        state: DataUiState,
        cutoff: LocalDate?,
        timeZone: TimeZone,
    ): List<ProgressionPoint> {
        val takesBestOfDay = state.progressionMode == ProgressionMode.EXERCISE &&
            state.progressionMetric in BEST_OF_DAY_METRICS
        val daily = mutableMapOf<LocalDate, Double>()
        sessions.forEach { session ->
            val value = when (state.progressionMode) {
                ProgressionMode.EXERCISE -> state.progressionMetric
                    ?.let { metric -> session.exerciseMetrics[state.selectedProgressionExerciseId]?.get(metric) }
                ProgressionMode.TEMPLATE -> session.totalVolume.takeIf { session.templateId == state.selectedProgressionTemplateId }
                ProgressionMode.VOLUME -> session.totalVolume
            } ?: return@forEach
            val date = session.startedAt.toLocalDateTime(timeZone).date
            if (cutoff != null && date < cutoff) return@forEach
            val previous = daily[date]
            daily[date] = when {
                previous == null -> value
                takesBestOfDay -> maxOf(previous, value)
                else -> previous + value
            }
        }
        return daily.entries.sortedBy { it.key }.map { (date, value) ->
            ProgressionPoint(date.atStartOfDay(timeZone), value, "${date.dayOfMonth}/${date.monthNumber}")
        }
    }

    private fun weekStartDate(instant: Instant, timeZone: TimeZone, weekStartDay: FirstDayOfWeek): LocalDate =
        instant.toLocalDateTime(timeZone).date.let { date ->
            date.minus((date.dayOfWeek.ordinal - weekStartDay.ordinal + DAYS_PER_WEEK) % DAYS_PER_WEEK, DateTimeUnit.DAY)
        }

    private fun LocalDate.atStartOfDay(timeZone: TimeZone): Instant =
        LocalDateTime(year, monthNumber, dayOfMonth, 0, 0, 0).toInstant(timeZone)

    private fun weekStartOf(instant: Instant, timeZone: TimeZone, weekStartDay: FirstDayOfWeek): Instant =
        weekStartDate(instant, timeZone, weekStartDay).atStartOfDay(timeZone)

    private fun currentWeekStart(timeZone: TimeZone, weekStartDay: FirstDayOfWeek): Instant =
        weekStartOf(now(), timeZone, weekStartDay)

    /** [history] rebuilt from the sessions outside [deloadIds], week by week. */
    private fun trainingVolumeHistory(
        history: List<WeeklyVolume>,
        completed: List<WorkoutSession>,
        deloadIds: Set<String>,
        timeZone: TimeZone,
        weekStartDay: FirstDayOfWeek,
    ): List<WeeklyVolume> {
        if (deloadIds.isEmpty()) return history
        val byWeek = completed.filterNot { it.sessionId in deloadIds }.groupBy { weekStartOf(it.startedAt, timeZone, weekStartDay) }
        return history.map { week ->
            val sessions = byWeek[week.weekStart].orEmpty()
            WeeklyVolume(
                weekStart = week.weekStart,
                volumeKg = sessions.sumOf(::sessionVolume),
                workoutCount = sessions.size,
                setCount = sessions.sumOf(::sessionSetCount),
            )
        }
    }

    private fun sessionVolume(session: WorkoutSession): Double = session.exercises.sumOf(::exerciseVolume)

    private fun exerciseVolume(exercise: ExerciseInSession): Double =
        exercise.sets.sumOf { if (it.setType == SetType.Warmup) 0.0 else (it.weightKg ?: 0.0) * it.reps }

    private fun sessionSetCount(session: WorkoutSession): Int =
        session.exercises.sumOf { exercise -> exercise.sets.count { it.setType != SetType.Warmup } }

    private fun analyticsFingerprint(sessions: List<WorkoutSession>): Long {
        var hash = 17L
        fun include(value: Any?) {
            hash = hash * 31 + (value?.hashCode() ?: 0)
        }
        sessions.sortedBy { it.sessionId }.forEach { session ->
            include(session.sessionId)
            include(session.version)
            include(session.startedAt.toEpochMilliseconds())
            include(session.status.name)
            include(session.name)
            include(session.templateId)
            include(session.templateNameSnapshot)
            session.exercises.sortedBy { it.exercise.id }.forEach { exercise ->
                include(exercise.exercise.id)
                include(exercise.exercise.name)
                exercise.exercise.aliases.sorted().forEach { include(it) }
                include(exercise.exercise.primaryMuscleGroup?.name)
                exercise.exercise.secondaryMuscleGroups.sortedBy { it.name }.forEach { include(it.name) }
                exercise.sets.forEach { set ->
                    include(set.reps)
                    include(set.weightKg)
                }
            }
        }
        return hash
    }

    private fun progressionTemplateKey(session: WorkoutSession): String =
        session.templateId
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "workout:${(session.templateNameSnapshot ?: session.name).trim().lowercase().ifBlank { session.sessionId }}"
}

/** Peak metrics keep the day's best session; cumulative metrics add same-day sessions together. */
private val BEST_OF_DAY_METRICS = setOf(
    ExerciseProgressionMetric.ESTIMATED_ONE_REP_MAX,
    ExerciseProgressionMetric.TOP_SET,
    ExerciseProgressionMetric.BEST_SET_VOLUME,
)

/** Sets are averaged over every week in the range since the first workout, including weeks without training. */
internal fun averageWeeklySets(volumes: List<MuscleGroupVolume>, weekCount: Int): List<MuscleWeeklySets> {
    if (weekCount <= 0) return emptyList()
    return volumes.filter { it.workingSetCount > 0 }
        .map { MuscleWeeklySets(it.muscleGroup, it.workingSetCount.toDouble() / weekCount) }
        .sortedByDescending { it.averageSets }
}

/** Totals for the equal-length period before the selected range; null for all time or an empty previous period. */
internal fun previousPeriodTotals(history: List<WeeklyVolume>, range: AnalyticsRange): PeriodTotals? {
    val weeks = range.weeks ?: return null
    val previous = history.dropLast(weeks).takeLast(weeks)
    if (previous.none { it.workoutCount > 0 }) return null
    return previous.totals()
}

/** Training totals for the selected range; null when every workout in it was a deload. */
internal fun currentPeriodTotals(history: List<WeeklyVolume>, training: List<WeeklyVolume>, range: AnalyticsRange): PeriodTotals? {
    val weeks = range.bucketCount(training.size)
    val current = training.takeLast(weeks)
    if (current.none { it.workoutCount > 0 } && history.takeLast(weeks).any { it.workoutCount > 0 }) return null
    return current.totals()
}

/** This week's training volume against last week's; null without a baseline or when this week was all deload. */
internal fun weeklyVolumeChangePercent(history: List<WeeklyVolume>, training: List<WeeklyVolume>): Int? {
    val current = training.lastOrNull() ?: return null
    if (current.workoutCount == 0 && history.last().workoutCount > 0) return null
    val previous = training.getOrNull(training.lastIndex - 1)?.volumeKg?.takeIf { it > 0.0 } ?: return null
    return ((current.volumeKg - previous) / previous * PERCENT_SCALE).toInt()
}

private fun List<WeeklyVolume>.totals() = PeriodTotals(
    volumeKg = sumOf { it.volumeKg },
    setCount = sumOf { it.setCount },
    workoutCount = sumOf { it.workoutCount },
)

/** Signed change from the previous period as a whole percentage or count; null without a baseline. */
internal fun periodChange(current: Double, previous: Double, asPercent: Boolean): Long? = when {
    previous <= 0.0 || !current.isFinite() || !previous.isFinite() -> null
    asPercent -> round((current - previous) / previous * PERCENT_SCALE).toLong()
    else -> round(current - previous).toLong()
}

private fun PlanAdherenceEvent.reportDate(): LocalDate? =
    runCatching {
        LocalDate.parse(
            if (type == PlanAdherenceEventType.MANUAL_COMPLETION) date else occurrenceDate ?: date,
        )
    }.getOrNull()

private fun ReportMonth.adherencePeriod(today: LocalDate): PlanAdherencePeriod {
    val monthEnd = next().start().minus(1, DateTimeUnit.DAY)
    return PlanAdherencePeriod(start(), minOf(monthEnd, today))
}
