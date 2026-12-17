package app.kinetic.workout.presentation.exercise

import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseCategory
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.stats.OneRepMaxCalculator
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.math.round

enum class TimeRangeFilter(val label: String) {
    ALL_TIME("All time"),
    THREE_MONTHS("Last 3 months"),
    SIX_MONTHS("Last 6 months"),
    ONE_YEAR("Last 1 year"),
}

fun TimeRangeFilter.cutoffInstant(nowInstant: Instant, timeZone: TimeZone): Instant? {
    val today = nowInstant.toLocalDateTime(timeZone).date
    val cutoffDate = when (this) {
        TimeRangeFilter.ALL_TIME -> null
        TimeRangeFilter.THREE_MONTHS -> today.minus(THREE_MONTHS_COUNT, DateTimeUnit.MONTH)
        TimeRangeFilter.SIX_MONTHS -> today.minus(SIX_MONTHS_COUNT, DateTimeUnit.MONTH)
        TimeRangeFilter.ONE_YEAR -> today.minus(1, DateTimeUnit.YEAR)
    } ?: return null
    return LocalDateTime(cutoffDate.year, cutoffDate.monthNumber, cutoffDate.dayOfMonth, 0, 0, 0).toInstant(timeZone)
}

enum class ExerciseProgressionMetric(val label: String) {
    DURATION("Duration"),
    ESTIMATED_ONE_REP_MAX("One Rep Max"),
    TOP_SET("Heaviest Weight"),
    BEST_SET_VOLUME("Best Set Volume"),
    TOTAL_VOLUME("Total Volume"),
    TOTAL_REPS("Total Reps"),
}

fun ExerciseProgressionMetric.isWeightMetric(): Boolean = when (this) {
    ExerciseProgressionMetric.DURATION,
    ExerciseProgressionMetric.TOTAL_REPS -> false
    else -> true
}

data class ExerciseProgressionPoint(
    val sessionId: String,
    val performedAt: Instant,
    val valueKg: Double,
    val dateLabel: String,
)

internal fun defaultProgressionMetric(exercise: Exercise): ExerciseProgressionMetric {
    if (exercise.trackingType == ExerciseTrackingType.DURATION) {
        return ExerciseProgressionMetric.DURATION
    }
    val strengthCategories = setOf(
        ExerciseCategory.STRENGTH,
        ExerciseCategory.STRONGMAN,
        ExerciseCategory.POWERLIFTING,
        ExerciseCategory.OLYMPIC_WEIGHTLIFTING,
    )
    val hasExternalLoad = exercise.equipment.any {
        it != Equipment.BODYWEIGHT && it != Equipment.NONE
    }
    return if (exercise.category in strengthCategories && hasExternalLoad) {
        ExerciseProgressionMetric.TOP_SET
    } else {
        ExerciseProgressionMetric.TOTAL_VOLUME
    }
}

internal fun progressionMetricsFor(trackingType: ExerciseTrackingType): List<ExerciseProgressionMetric> =
    if (trackingType == ExerciseTrackingType.DURATION) {
        listOf(ExerciseProgressionMetric.DURATION)
    } else {
        listOf(
            ExerciseProgressionMetric.TOP_SET,
            ExerciseProgressionMetric.ESTIMATED_ONE_REP_MAX,
            ExerciseProgressionMetric.BEST_SET_VOLUME,
            ExerciseProgressionMetric.TOTAL_VOLUME,
            ExerciseProgressionMetric.TOTAL_REPS,
        )
    }

internal fun exerciseProgressionPoints(
    sessions: List<WorkoutSession>,
    exerciseId: String,
    metric: ExerciseProgressionMetric,
    formula: OneRepMaxFormula,
    timeZone: TimeZone,
    cutoffInstant: Instant? = null,
): List<ExerciseProgressionPoint> = sessions
    .filter { cutoffInstant == null || it.startedAt >= cutoffInstant }
    .sortedWith(compareBy<WorkoutSession> { it.startedAt }.thenBy { it.sessionId })
    .mapNotNull { session ->
        val sets = session.exercises
            .filter { it.exercise.id == exerciseId }
            .flatMap { it.sets }
        val value = metric.valueFor(sets) { weight, reps -> OneRepMaxCalculator.calculate(weight, reps, formula) }
            ?.takeIf { it <= MAX_DISPLAYABLE_KG }
            ?: return@mapNotNull null
        val date = session.startedAt.toLocalDateTime(timeZone).date
        ExerciseProgressionPoint(
            sessionId = session.sessionId,
            performedAt = session.startedAt,
            valueKg = value,
            dateLabel = "${date.dayOfMonth}/${date.monthNumber}",
        )
    }

internal fun progressionInterpretation(
    metric: ExerciseProgressionMetric,
    points: List<ExerciseProgressionPoint>,
    timeZone: TimeZone,
): String = when {
    points.isEmpty() -> "No eligible sets for ${metric.label}."
    points.size == 1 -> "First recorded ${metric.label.lowercase()} session."
    else -> progressionInterpretationForSeries(metric, points, timeZone)
}

private fun progressionInterpretationForSeries(
    metric: ExerciseProgressionMetric,
    points: List<ExerciseProgressionPoint>,
    timeZone: TimeZone,
): String {
    val previousDate = points[points.lastIndex - 1].performedAt.toLocalDateTime(timeZone).date
    val latestDate = points.last().performedAt.toLocalDateTime(timeZone).date
    val sessionGap = previousDate.daysUntil(latestDate)
    val recent = points.takeLast(MAX_STABLE_SESSIONS)
    val recentMax = recent.maxOf { it.valueKg }
    val recentMin = recent.minOf { it.valueKg }
    val recentBaseline = recent.first().valueKg
    val stableTolerance = maxOf(abs(recentBaseline) * STABLE_PERCENT, STABLE_ABSOLUTE_TOLERANCE)
    val first = points.first().valueKg
    val last = points.last().valueKg
    return when {
        sessionGap >= LONG_SESSION_GAP_DAYS -> "First session in $sessionGap days."
        first == 0.0 && last == 0.0 -> "Stable across the last ${recent.size} sessions."
        first == 0.0 -> "Increased from zero across ${points.size} sessions."
        recentMax - recentMin <= stableTolerance -> "Stable across the last ${recent.size} sessions."
        else -> percentageInterpretation(metric, points, first, last, latestDate, timeZone)
    }
}

private fun percentageInterpretation(
    metric: ExerciseProgressionMetric,
    points: List<ExerciseProgressionPoint>,
    first: Double,
    last: Double,
    latestDate: LocalDate,
    timeZone: TimeZone,
): String {
    val percent = (last - first) / abs(first) * PERCENT_SCALE
    val direction = if (percent >= 0.0) "up" else "down"
    val firstDate = points.first().performedAt.toLocalDateTime(timeZone).date
    val elapsedDays = firstDate.daysUntil(latestDate).coerceAtLeast(0)
    val span = if (elapsedDays < DAYS_PER_WEEK) {
        "across ${points.size} sessions"
    } else {
        "over ${(elapsedDays + DAYS_PER_WEEK - 1) / DAYS_PER_WEEK} weeks"
    }
    return "${metric.label} $direction ${formatPercent(abs(percent))}% $span."
}

internal fun ExerciseProgressionMetric.valueFor(
    sets: List<RecordedSet>,
    oneRepMax: (Double, Int) -> Double?,
): Double? = when (this) {
    ExerciseProgressionMetric.DURATION -> durationProgressionValue(sets)
    ExerciseProgressionMetric.ESTIMATED_ONE_REP_MAX -> estimatedOneRepMaxProgressionValue(sets, oneRepMax)
    ExerciseProgressionMetric.TOP_SET -> topSetProgressionValue(sets)
    ExerciseProgressionMetric.BEST_SET_VOLUME -> bestSetVolumeProgressionValue(sets)
    ExerciseProgressionMetric.TOTAL_VOLUME -> totalVolumeProgressionValue(sets)
    ExerciseProgressionMetric.TOTAL_REPS -> totalRepsProgressionValue(sets)
}

private fun durationProgressionValue(sets: List<RecordedSet>): Double? = sets
    .filter { it.setType != SetType.Warmup }
    .mapNotNull { set ->
        set.duration
            ?.takeIf { duration -> duration.isFinite() && duration.inWholeSeconds > 0L }
            ?.inWholeSeconds
            ?.toDouble()
    }.takeIf { it.isNotEmpty() }?.sum()?.takeIf { it.isFinite() && it > 0.0 }

private fun estimatedOneRepMaxProgressionValue(
    sets: List<RecordedSet>,
    oneRepMax: (Double, Int) -> Double?,
): Double? = sets
    .filter { it.setType != SetType.Warmup && it.reps > 0 }
    .mapNotNull { set ->
        set.weightKg?.takeIf { it.isFinite() && it > 0.0 }
            ?.let { oneRepMax(it, set.reps) }
            ?.takeIf { it.isFinite() && it > 0.0 }
    }.maxOrNull()

private fun topSetProgressionValue(sets: List<RecordedSet>): Double? = sets
    .filter { it.setType != SetType.Warmup && it.reps > 0 }
    .mapNotNull { it.weightKg?.takeIf { weight -> weight.isFinite() && weight > 0.0 } }
    .maxOrNull()

private fun bestSetVolumeProgressionValue(sets: List<RecordedSet>): Double? = sets
    .filter { it.setType != SetType.Warmup && it.reps > 0 }
    .mapNotNull { set ->
        set.weightKg?.takeIf { it.isFinite() && it > 0.0 }
            ?.times(set.reps)
            ?.takeIf { it.isFinite() }
    }.maxOrNull()

private fun totalVolumeProgressionValue(sets: List<RecordedSet>): Double? = sets
    .filter { it.reps > 0 }
    .takeIf { it.isNotEmpty() }
    ?.sumOf { set ->
        set.weightKg?.takeIf { it.isFinite() && it > 0.0 }?.times(set.reps) ?: 0.0
    }?.takeIf { it.isFinite() }

private fun totalRepsProgressionValue(sets: List<RecordedSet>): Double? = sets
    .filter { it.setType != SetType.Warmup && it.reps > 0 && it.reps < Int.MAX_VALUE }
    .takeIf { it.isNotEmpty() }
    ?.sumOf { it.reps.toDouble() }
    ?.takeIf { it.isFinite() && it > 0.0 && it <= MAX_DISPLAYABLE_REPS }

private fun formatPercent(value: Double): String {
    val rounded = round(value * PERCENT_DECIMAL_SCALE) / PERCENT_DECIMAL_SCALE
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
}

private const val THREE_MONTHS_COUNT = 3
private const val SIX_MONTHS_COUNT = 6
private const val MAX_STABLE_SESSIONS = 5
private const val LONG_SESSION_GAP_DAYS = 14
private const val DAYS_PER_WEEK = 7
private const val PERCENT_SCALE = 100.0
private const val PERCENT_DECIMAL_SCALE = 10.0
private const val STABLE_PERCENT = 0.02
private const val STABLE_ABSOLUTE_TOLERANCE = 0.01
private const val POUNDS_PER_KILOGRAM = 2.20462
private val MAX_DISPLAYABLE_KG = Double.MAX_VALUE / POUNDS_PER_KILOGRAM
private const val MAX_DISPLAYABLE_REPS = 100_000.0
