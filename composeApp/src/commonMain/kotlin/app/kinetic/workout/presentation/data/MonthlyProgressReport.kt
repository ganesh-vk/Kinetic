package app.kinetic.workout.presentation.data

import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.domain.model.BodyweightEntry
import app.kinetic.workout.domain.model.MeasurementCheckIn
import app.kinetic.workout.domain.model.MeasurementDefinition
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.validationError
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.PersonalRecordAchievement
import app.kinetic.workout.domain.stats.PersonalRecordCalculator
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

private const val TOP_ITEM_COUNT = 3
private const val PERSONAL_RECORD_LIMIT = 5
private const val PERCENT_SCALE = 100.0
private const val DAYS_PER_WEEK = 7
private const val ROLLING_OFFSET_START = 11
private const val MONTHS_IN_YEAR = 12

data class ReportMonth(val year: Int, val month: Month) {
    fun start(): LocalDate = LocalDate(year, month, 1)

    fun next(): ReportMonth {
        val date = start().plus(1, DateTimeUnit.MONTH)
        return ReportMonth(date.year, date.month)
    }

    fun previous(): ReportMonth {
        val date = start().minus(1, DateTimeUnit.MONTH)
        return ReportMonth(date.year, date.month)
    }

    fun contains(instant: Instant, timeZone: TimeZone): Boolean {
        val date = instant.toLocalDateTime(timeZone).date
        return date.year == year && date.month == month
    }

    fun label(): String = "${month.name.lowercase().replaceFirstChar { it.uppercase() }} $year"
}

data class MonthlyRankedItem(val name: String, val count: Int, val volumeKg: Double = 0.0)

data class MonthlyChange(
    val current: Double,
    val previous: Double,
    val percent: Double?,
    val diff: Double = current - previous,
)

data class MonthlyBodyChange(val first: Double, val last: Double, val change: Double)

data class MonthlyTrendPoint(
    val month: ReportMonth,
    val initial: String,
    val workouts: Int,
    val durationSeconds: Long?,
    val volumeKg: Double,
    val totalSets: Int,
    val isSelected: Boolean,
)

enum class RadarMuscle(val label: String) {
    BACK("Back"),
    CHEST("Chest"),
    CORE("Core"),
    SHOULDERS("Shoulders"),
    ARMS("Arms"),
    LEGS("Legs"),
}

data class RadarMuscleDistribution(
    val muscle: RadarMuscle,
    val currentMonthSets: Double,
    val previousMonthSets: Double,
)

data class MainMuscleGroupSets(
    val muscleGroup: MuscleGroup,
    val name: String,
    val sets: Double,
)

data class ExercisePersonalRecordGroup(
    val exerciseId: String,
    val exerciseName: String,
    val primaryMuscleGroup: MuscleGroup?,
    val achievements: List<PersonalRecordAchievement>,
)

enum class MonthlyReportMetric(val label: String) {
    WORKOUTS("Workouts"),
    DURATION("Duration"),
    VOLUME("Volume"),
    SETS("Sets"),
}

data class MonthlyProgressReport(
    val month: ReportMonth,
    val workoutCount: Int,
    val trainingDays: Int,
    val goalWeeksMet: Int,
    val goalWeeks: Int,
    val goal: Int,
    val totalSets: Int,
    val volumeKg: Double,
    val durationSeconds: Long?,
    val topMuscles: List<MonthlyRankedItem>,
    val topExercises: List<MonthlyRankedItem>,
    val personalRecords: List<PersonalRecordAchievement>,
    val personalRecordCount: Int,
    val bodyweightChangeKg: MonthlyBodyChange?,
    val measurementChangesCm: List<Pair<String, MonthlyBodyChange>>,
    val previousWorkouts: MonthlyChange?,
    val previousSets: MonthlyChange?,
    val previousVolume: MonthlyChange?,
    val previousDurationSeconds: MonthlyChange?,
    val hasAnyData: Boolean,
    val streakWeeks: Int = 0,
    val workoutDates: Set<LocalDate> = emptySet(),
    val rolling12Months: List<MonthlyTrendPoint> = emptyList(),
    val radarMuscles: List<RadarMuscleDistribution> = emptyList(),
    val mainMuscleGroups: List<MainMuscleGroupSets> = emptyList(),
    val exercisePRGroups: List<ExercisePersonalRecordGroup> = emptyList(),
)

@Suppress("LongParameterList", "CyclomaticComplexMethod", "LongMethod")
internal fun calculateMonthlyProgressReport(
    month: ReportMonth,
    completedSessions: List<WorkoutSession>,
    bodyweightEntries: List<BodyweightEntry>,
    measurementDefinitions: List<MeasurementDefinition>,
    measurementCheckIns: List<MeasurementCheckIn>,
    timeZone: TimeZone,
    weeklyGoal: Int,
    oneRepMaxFormula: OneRepMaxFormula,
    firstDayOfWeek: FirstDayOfWeek = FirstDayOfWeek.MONDAY,
    today: LocalDate? = null,
    deloadSessionIds: Set<String> = emptySet(),
    historyRecords: List<PersonalRecordAchievement> = PersonalRecordCalculator.achievements(completedSessions, oneRepMaxFormula),
): MonthlyProgressReport {
    fun sessionsFor(target: ReportMonth): List<WorkoutSession> = completedSessions.filter {
        it.status == SessionStatus.COMPLETED && target.contains(it.startedAt, timeZone)
    }
    fun stats(target: ReportMonth, excluded: Set<String> = emptySet()): MonthlyStats {
        val sessions = sessionsFor(target).filterNot { it.sessionId in excluded }
        val sets = sessions.flatMap { session ->
            session.exercises.flatMap { exercise ->
                exercise.sets.mapNotNull { set ->
                    setVolume(set)?.let { volume -> exercise to (set to volume) }
                }
            }
        }
        val byMuscle = mutableMapOf<MuscleGroup, Pair<Int, Double>>()
        val byExercise = mutableMapOf<String, Triple<String, Int, Double>>()
        sessions.forEach { session ->
            session.exercises.forEach { exercise ->
                val valid = exercise.sets.mapNotNull { set ->
                    setVolume(set)?.let { volume -> set to volume }
                }
                if (valid.isNotEmpty()) {
                    val volume = valid.sumFiniteOf { it.second }
                    val prior = byExercise[exercise.exercise.id]
                    byExercise[exercise.exercise.id] = Triple(
                        exercise.exercise.name,
                        (prior?.second ?: 0) + valid.size,
                        safeAdd(prior?.third ?: 0.0, volume),
                    )
                    val muscles = buildSet {
                        exercise.exercise.primaryMuscleGroup?.let(::add)
                        addAll(exercise.exercise.secondaryMuscleGroups)
                    }
                    muscles.forEach { muscle ->
                        val old = byMuscle[muscle] ?: (0 to 0.0)
                        byMuscle[muscle] = old.first + valid.size to safeAdd(old.second, volume)
                    }
                }
            }
        }
        val trainingDates = sessions.map { it.startedAt.toLocalDateTime(timeZone).date }.toSet()
        val weeks = trainingDates.groupBy { date -> weekStartFor(date, firstDayOfWeek) }
        val durationValues = sessions.map { it.actualDuration?.inWholeSeconds }
        val duration = durationValues.takeIf { values ->
            values.isNotEmpty() && values.all { it != null && it >= 0L }
        }?.let { values ->
            values.fold(0L) { total, value ->
                val seconds = value ?: return@fold total
                if (Long.MAX_VALUE - total < seconds) Long.MAX_VALUE else total + seconds
            }
        }
        return MonthlyStats(
            workouts = sessions.size,
            trainingDays = trainingDates.size,
            goalWeeksMet = weeks.count { weeklyGoal > 0 && it.value.size >= weeklyGoal },
            goalWeeks = weeks.size,
            sets = sets.size,
            volumeKg = sets.sumFiniteOf { it.second.second },
            durationSeconds = duration,
            topMuscles = byMuscle.entries.sortedWith(compareByDescending<Map.Entry<MuscleGroup, Pair<Int, Double>>> { it.value.first }
                .thenByDescending { it.value.second }.thenBy { it.key.name }).take(TOP_ITEM_COUNT)
                .map { MonthlyRankedItem(it.key.name, it.value.first, it.value.second) },
            topExercises = byExercise.values.sortedWith(compareByDescending<Triple<String, Int, Double>> { it.second }
                .thenByDescending { it.third }.thenBy { it.first }).take(TOP_ITEM_COUNT)
                .map { MonthlyRankedItem(it.first, it.second, it.third) },
        )
    }

    val current = stats(month)
    // Month-over-month changes leave deloads out of both months; a month of only deloads has none.
    val trainingCurrent = if (deloadSessionIds.isEmpty()) current else stats(month, deloadSessionIds)
    val trainingPrevious = stats(month.previous(), deloadSessionIds)
    val compared = (trainingCurrent to trainingPrevious).takeUnless {
        (current.workouts > 0 && trainingCurrent.workouts == 0) ||
            (trainingPrevious.workouts == 0 && sessionsFor(month.previous()).isNotEmpty())
    }
    val bodyweight = bodyweightEntries.filter { month.contains(it.recordedAt, timeZone) }
        .sortedWith(compareBy<BodyweightEntry> { it.recordedAt }.thenBy { it.id })
        .takeIf { it.size >= 2 }?.let { MonthlyBodyChange(it.first().weightKg, it.last().weightKg, it.last().weightKg - it.first().weightKg) }
    val definitionsById = measurementDefinitions.associateBy { it.id }
    val measurementChanges = measurementCheckIns.filter { month.contains(it.recordedAt, timeZone) }
        .sortedWith(compareBy<app.kinetic.workout.domain.model.MeasurementCheckIn> { it.recordedAt }.thenBy { it.id })
        .flatMap { it.values }
        .groupBy { it.definitionId }
        .mapNotNull { (id, values) ->
            if (values.size < 2) return@mapNotNull null
            val definition = definitionsById[id] ?: return@mapNotNull null
            val first = values.first().valueCm
            val last = values.last().valueCm
            definition.name to MonthlyBodyChange(first, last, last - first)
        }.sortedBy { it.first }
    val allAchievements = historyRecords
        .filter { month.contains(it.achievedAt, timeZone) }
        .sortedWith(compareBy<PersonalRecordAchievement> { it.achievedAt }.thenBy { it.exerciseName }.thenBy { it.setId })
    val achievements = allAchievements.take(PERSONAL_RECORD_LIMIT)
    val hasBodyData = bodyweightEntries.any { month.contains(it.recordedAt, timeZone) } ||
        measurementCheckIns.any { month.contains(it.recordedAt, timeZone) }

    val currentSessions = sessionsFor(month)
    val workoutDates = currentSessions.map { it.startedAt.toLocalDateTime(timeZone).date }.toSet()
    val todayDate = today ?: Clock.System.now().toLocalDateTime(timeZone).date
    val streakWeeks = app.kinetic.workout.domain.stats.StreakCalculator.calculateWeekly(
        sessions = completedSessions,
        today = todayDate,
        timeZone = timeZone,
        firstDayOfWeek = firstDayOfWeek,
        weeklyGoal = weeklyGoal,
    ).currentStreak

    val todayMonth = ReportMonth(todayDate.year, todayDate.month)
    val latestSessionMonth = completedSessions
        .filter { it.status == SessionStatus.COMPLETED }
        .map { it.startedAt.toLocalDateTime(timeZone).date.let { d -> ReportMonth(d.year, d.month) } }
        .maxWithOrNull(compareBy<ReportMonth> { it.year }.thenBy { it.month.ordinal })
    val latestMonth = if (latestSessionMonth != null && (latestSessionMonth.year > todayMonth.year ||
            (latestSessionMonth.year == todayMonth.year && latestSessionMonth.month > todayMonth.month))) {
        latestSessionMonth
    } else {
        todayMonth
    }

    val monthsDiff = (latestMonth.year - month.year) * MONTHS_IN_YEAR + (latestMonth.month.ordinal - month.month.ordinal)
    val anchorMonth = if (monthsDiff in 0..ROLLING_OFFSET_START) latestMonth else month

    val rolling12Months = (ROLLING_OFFSET_START downTo 0).map { offset ->
        var target = anchorMonth
        repeat(offset) { target = target.previous() }
        val st = stats(target)
        MonthlyTrendPoint(
            month = target,
            initial = target.month.name.take(1),
            workouts = st.workouts,
            durationSeconds = st.durationSeconds,
            volumeKg = st.volumeKg,
            totalSets = st.sets,
            isSelected = (target == month),
        )
    }

    val currentMuscleSets = calculateMuscleSets(currentSessions)
    val previousMuscleSets = calculateMuscleSets(sessionsFor(month.previous()))
    val currentRadar = calculateRadarDistribution(currentMuscleSets)
    val previousRadar = calculateRadarDistribution(previousMuscleSets)
    val radarMuscles = RadarMuscle.entries.map { radar ->
        RadarMuscleDistribution(
            muscle = radar,
            currentMonthSets = currentRadar[radar] ?: 0.0,
            previousMonthSets = previousRadar[radar] ?: 0.0,
        )
    }
    val mainMuscleGroups = currentMuscleSets.entries
        .filter { it.value > 0.0 }
        .sortedWith(compareByDescending<Map.Entry<MuscleGroup, Double>> { it.value }.thenBy { it.key.name })
        .map { MainMuscleGroupSets(it.key, formatMuscleGroupName(it.key), it.value) }

    val exerciseMap = completedSessions.flatMap { it.exercises }.associate { it.exercise.id to it.exercise }
    val exercisePRGroups = achievements
        .groupBy { it.exerciseId }
        .map { (exerciseId, list) ->
            val ex = exerciseMap[exerciseId]
            ExercisePersonalRecordGroup(
                exerciseId = exerciseId,
                exerciseName = list.first().exerciseName,
                primaryMuscleGroup = ex?.primaryMuscleGroup,
                achievements = list,
            )
        }
        .sortedBy { it.exerciseName }

    return MonthlyProgressReport(
        month = month,
        workoutCount = current.workouts,
        trainingDays = current.trainingDays,
        goalWeeksMet = current.goalWeeksMet,
        goalWeeks = current.goalWeeks,
        goal = weeklyGoal,
        totalSets = current.sets,
        volumeKg = current.volumeKg,
        durationSeconds = current.durationSeconds,
        topMuscles = current.topMuscles,
        topExercises = current.topExercises,
        personalRecords = achievements,
        personalRecordCount = allAchievements.size,
        bodyweightChangeKg = bodyweight,
        measurementChangesCm = measurementChanges,
        previousWorkouts = compared?.let { (thisMonth, lastMonth) -> thisMonth.workouts.changeFrom(lastMonth.workouts) },
        previousSets = compared?.let { (thisMonth, lastMonth) -> thisMonth.sets.changeFrom(lastMonth.sets) },
        previousVolume = compared?.let { (thisMonth, lastMonth) -> thisMonth.volumeKg.changeFrom(lastMonth.volumeKg) },
        previousDurationSeconds = compared?.let { (thisMonth, lastMonth) ->
            thisMonth.durationSeconds?.let { currentDuration ->
                lastMonth.durationSeconds?.let { previousDuration ->
                    currentDuration.toDouble().changeFrom(previousDuration.toDouble())
                }
            }
        },
        hasAnyData = current.workouts > 0 || hasBodyData,
        streakWeeks = streakWeeks,
        workoutDates = workoutDates,
        rolling12Months = rolling12Months,
        radarMuscles = radarMuscles,
        mainMuscleGroups = mainMuscleGroups,
        exercisePRGroups = exercisePRGroups,
    )
}

private const val SECONDARY_MUSCLE_WEIGHT = 0.5

private fun calculateMuscleSets(sessions: List<WorkoutSession>): Map<MuscleGroup, Double> {
    val setsByMuscle = mutableMapOf<MuscleGroup, Double>()
    sessions.forEach { session ->
        session.exercises.forEach { exercise ->
            val validCount = exercise.sets.count { set -> set.isValidWorkingSet(exercise.exercise.trackingType) }
            if (validCount > 0) {
                val primary = exercise.exercise.primaryMuscleGroup
                if (primary != null) {
                    setsByMuscle[primary] = (setsByMuscle[primary] ?: 0.0) + (validCount * 1.0)
                }
                exercise.exercise.secondaryMuscleGroups.filterNot { it == primary }.forEach { secondary ->
                    setsByMuscle[secondary] =
                        (setsByMuscle[secondary] ?: 0.0) + (validCount * SECONDARY_MUSCLE_WEIGHT)
                }
            }
        }
    }
    return setsByMuscle
}

private fun RecordedSet.isValidWorkingSet(trackingType: ExerciseTrackingType): Boolean {
    if (setType == SetType.Warmup || validationError(trackingType, requireCompleteValues = false) != null) return false
    return when (trackingType) {
        ExerciseTrackingType.WEIGHT_REPS -> reps > 0 && weightKg?.let { it >= 0.0 } != false
        ExerciseTrackingType.DURATION -> true
    }
}

private fun calculateRadarDistribution(muscleSets: Map<MuscleGroup, Double>): Map<RadarMuscle, Double> {
    val radarMap = mutableMapOf<RadarMuscle, Double>()
    muscleSets.forEach { (muscle, sets) ->
        val radar = when (muscle) {
            MuscleGroup.CHEST -> RadarMuscle.CHEST
            MuscleGroup.BACK, MuscleGroup.LATS, MuscleGroup.LOWER_BACK, MuscleGroup.TRAPS -> RadarMuscle.BACK
            MuscleGroup.SHOULDERS -> RadarMuscle.SHOULDERS
            MuscleGroup.BICEPS, MuscleGroup.TRICEPS, MuscleGroup.FOREARMS -> RadarMuscle.ARMS
            MuscleGroup.ABS, MuscleGroup.OBLIQUES -> RadarMuscle.CORE
            MuscleGroup.QUADS, MuscleGroup.HAMSTRINGS, MuscleGroup.GLUTES, MuscleGroup.CALVES,
            MuscleGroup.ADDUCTORS, MuscleGroup.HIP_FLEXORS, MuscleGroup.TIBIALIS_ANTERIOR -> RadarMuscle.LEGS
            MuscleGroup.FULL_BODY -> null
        }
        if (radar != null) {
            radarMap[radar] = (radarMap[radar] ?: 0.0) + sets
        } else {
            val fraction = sets / RadarMuscle.entries.size
            RadarMuscle.entries.forEach { r ->
                radarMap[r] = (radarMap[r] ?: 0.0) + fraction
            }
        }
    }
    return radarMap
}

@Suppress("CyclomaticComplexMethod") // One flat branch per muscle group.
fun formatMuscleGroupName(group: MuscleGroup): String = when (group) {
    MuscleGroup.CHEST -> "Chest"
    MuscleGroup.BACK -> "Upper Back"
    MuscleGroup.LATS -> "Lats"
    MuscleGroup.SHOULDERS -> "Shoulders"
    MuscleGroup.BICEPS -> "Biceps"
    MuscleGroup.TRICEPS -> "Triceps"
    MuscleGroup.FOREARMS -> "Forearms"
    MuscleGroup.ABS -> "Abs"
    MuscleGroup.OBLIQUES -> "Obliques"
    MuscleGroup.LOWER_BACK -> "Lower Back"
    MuscleGroup.GLUTES -> "Glutes"
    MuscleGroup.QUADS -> "Quadriceps"
    MuscleGroup.HAMSTRINGS -> "Hamstrings"
    MuscleGroup.CALVES -> "Calves"
    MuscleGroup.TRAPS -> "Traps"
    MuscleGroup.FULL_BODY -> "Full Body"
    MuscleGroup.ADDUCTORS -> "Adductors"
    MuscleGroup.HIP_FLEXORS -> "Hip Flexors"
    MuscleGroup.TIBIALIS_ANTERIOR -> "Tibialis Anterior"
}

private fun setVolume(set: app.kinetic.workout.domain.model.RecordedSet): Double? {
    if (set.setType == SetType.Warmup || set.reps <= 0) return null
    val weight = set.weightKg ?: return 0.0
    // Zero is a valid load (bodyweight-only sets logged without a recorded bodyweight).
    if (!weight.isFinite() || weight < 0.0) return null
    return (weight * set.reps).takeIf { it.isFinite() && it >= 0.0 }
}

private fun safeAdd(first: Double, second: Double): Double {
    val result = first + second
    return result.takeIf { it.isFinite() } ?: first
}

private fun <T> Iterable<T>.sumFiniteOf(selector: (T) -> Double): Double =
    fold(0.0) { total, item -> safeAdd(total, selector(item)) }

private fun weekStartFor(date: LocalDate, firstDayOfWeek: FirstDayOfWeek): LocalDate {
    val first = firstDayOfWeek.ordinal
    val current = date.dayOfWeek.ordinal
    val difference = (current - first + DAYS_PER_WEEK) % DAYS_PER_WEEK
    return date.minus(difference, DateTimeUnit.DAY)
}

private data class MonthlyStats(
    val workouts: Int,
    val trainingDays: Int,
    val goalWeeksMet: Int,
    val goalWeeks: Int,
    val sets: Int,
    val volumeKg: Double,
    val durationSeconds: Long?,
    val topMuscles: List<MonthlyRankedItem>,
    val topExercises: List<MonthlyRankedItem>,
)

private fun Number.changeFrom(previous: Number): MonthlyChange =
    toDouble().changeFrom(previous.toDouble())

private fun Double.changeFrom(previous: Double): MonthlyChange = MonthlyChange(
    current = this,
    previous = previous,
    percent = previous.takeIf { it > 0.0 }?.let { ((this - it) / it) * PERCENT_SCALE },
)

internal fun MonthlyProgressReport.shareText(weightUnit: WeightUnit): String = buildString {
    appendLine("Kinetic progress report — ${month.label()}")
    appendLine()
    appendLine("Workouts: $workoutCount")
    appendLine("Training days: $trainingDays")
    if (goal > 0 && goalWeeks > 0) appendLine("Weekly goal: $goalWeeksMet/$goalWeeks weeks met ($goal days/week)")
    if (totalSets > 0) appendLine("Working sets: $totalSets")
    if (volumeKg > 0.0) appendLine("Volume: ${volumeKg.kgToDisplay(weightUnit)} ${if (weightUnit == WeightUnit.LBS) "LBS" else "KG"}")
    durationSeconds?.let { appendLine("Training time: ${it.seconds.inWholeMinutes} min") }
    if (topMuscles.isNotEmpty()) appendLine("Most trained muscles: ${topMuscles.joinToString { it.name.replace('_', ' ') }}")
    if (topExercises.isNotEmpty()) appendLine("Most trained exercises: ${topExercises.joinToString { it.name }}")
    if (personalRecords.isNotEmpty()) appendLine("New PRs: ${personalRecords.joinToString { it.exerciseName }}")
    bodyweightChangeKg?.let { appendLine("Bodyweight change: ${it.change.kgToDisplay(weightUnit)} ${if (weightUnit == WeightUnit.LBS) "LBS" else "KG"}") }
    measurementChangesCm.forEach { (name, change) -> appendLine("$name change: ${change.change.roundToInt()} CM") }
}
