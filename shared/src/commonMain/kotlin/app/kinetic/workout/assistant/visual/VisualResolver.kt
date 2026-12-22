package app.kinetic.workout.assistant.visual

import app.kinetic.workout.assistant.tools.AssistantTool
import app.kinetic.workout.assistant.tools.ToolAction
import app.kinetic.workout.assistant.tools.ToolArgumentException
import app.kinetic.workout.assistant.tools.inUnit
import app.kinetic.workout.assistant.tools.label
import app.kinetic.workout.assistant.tools.preferencesOrDefault
import app.kinetic.workout.assistant.tools.toolResult
import app.kinetic.workout.core.display.displayWeightToKg
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.bodyHeatScores
import app.kinetic.workout.domain.calculateBodyHeatScores
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.stats.PersonalRecordAchievement
import app.kinetic.workout.domain.stats.PersonalRecordCalculator
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.domain.stats.calculateMuscleSets
import app.kinetic.workout.domain.stats.calculateRadarDistribution
import app.kinetic.workout.domain.stats.exerciseProgressionPoints
import app.kinetic.workout.domain.stats.isWeightMetric
import app.kinetic.workout.domain.usecase.BodyweightUseCases
import app.kinetic.workout.domain.usecase.ExerciseUseCases
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

internal const val MAX_LINE_POINTS = 60
internal const val MAX_BARS = 24

/** Every snapshot is saved with its chat, so one visual may only add this much. */
private const val MAX_SHOW_OUTPUT = 48_000
private const val MAX_CARD_EXERCISES = 20
private const val MAX_SUMMARY_MUSCLES = 6
private const val DAYS_PER_WEEK = 7
private const val WEEKLY_BUCKET_MONTHS = 3
private const val SECONDS_PER_MINUTE = 60.0
private const val DECIMALS = 100.0
private const val MONTH_ABBREVIATION = 3
private const val YEAR_MONTH_LENGTH = 7

/** A resolved block, with the numbers the model needs to describe it. */
private class Resolved(val block: VisualBlock, val summary: JsonObject? = null)

/** Fills visuals with the user's own data, so the model can only point at numbers, never supply them. */
internal class VisualResolver(
    private val user: UserUseCases,
    private val exercises: ExerciseUseCases,
    private val sessions: SessionUseCases,
    private val templates: TemplateUseCases,
    private val plans: PlanUseCases,
    private val bodyweight: BodyweightUseCases,
    private val clock: Clock = Clock.System,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    fun tool(): AssistantTool = AssistantTool(SHOW_SPEC, "Preparing visual") { args -> ToolAction.Done(show(args.json)) }

    /** The tool output: a short confirmation for the model, then the snapshot the chat renders. */
    suspend fun show(arguments: JsonObject): String = withContext(dispatcher) {
        val request = parseVisual(arguments)
        val context = Context(user.preferencesOrDefault(), zone(), clock.now())
        val summaries = mutableListOf<JsonObject>()
        val rows = request.rows.map { row ->
            row.map { block -> context.resolve(block).also { resolved -> resolved.summary?.let(summaries::add) }.block }
        }
        val result = toolResult {
            put("shown", true)
            if (summaries.isNotEmpty()) putJsonArray("data") { summaries.forEach { add(it) } }
        }
        showOutput(result, Visual(request.title, rows)).also {
            if (it.length > MAX_SHOW_OUTPUT) throw ToolArgumentException("Too much data for one visual; use fewer blocks.")
        }
    }

    private inner class Context(preferences: KineticPreferences, private val timeZone: TimeZone, now: Instant) {
        private val unit = preferences.user.weightUnit
        private val firstDay = preferences.user.firstDayOfWeek
        private val workout = preferences.workout
        private val today = now.toLocalDateTime(timeZone).date

        suspend fun resolve(request: BlockRequest): Resolved = when (request) {
            is BlockRequest.Ready -> Resolved(request.block)
            is BlockRequest.Button -> Resolved(VisualBlock.Button(request.label, request.action.also { requireTarget(it) }))
            is BlockRequest.OneRepMax ->
                Resolved(VisualBlock.OneRepMax(request.weight.displayWeightToKg(unit), request.reps, unit, workout.oneRepMaxCalculation))
            is BlockRequest.Plates -> Resolved(
                VisualBlock.Plates(request.weight.displayWeightToKg(unit), workout.defaultBarWeightKg, workout.defaultPlateDenominations, unit),
            )
            is BlockRequest.Chart -> chart(request)
            is BlockRequest.MuscleMap -> muscleMap(request)
            is BlockRequest.Balance -> balance(request)
            is BlockRequest.Calendar -> calendar(request.month ?: LocalDate(today.year, today.monthNumber, 1))
            is BlockRequest.Records -> records(request)
            is BlockRequest.Template -> Resolved(templateCard(template(request.id)))
            is BlockRequest.Routine -> Resolved(routineCard(routine(request.id)))
        }

        private suspend fun requireTarget(action: VisualAction) {
            when (action) {
                is VisualAction.Send -> Unit
                is VisualAction.OpenTemplate -> template(action.id)
                is VisualAction.StartTemplate -> template(action.id)
                is VisualAction.OpenRoutine -> routine(action.id)
            }
        }

        private suspend fun chart(request: BlockRequest.Chart): Resolved {
            val maxPoints = if (request.bars) MAX_BARS else MAX_LINE_POINTS
            val (chartUnit, points) = when {
                request.metric == ChartMetric.Bodyweight -> unit.label() to bodyweightPoints(request.range)
                request.metric == ChartMetric.Workouts -> "workouts" to trainingPoints(request.range) { 1.0 }
                request.exerciseId == null -> unit.label() to trainingPoints(request.range) { it.inUnit(unit) }
                else -> exercisePoints(request, request.exerciseId)
            }
            if (points.none { it.value > 0.0 }) throw ToolArgumentException("No data for \"${request.label}\" in this range; nothing was shown.")
            val shown = thinned(points, maxPoints)
            val chart = VisualBlock.Chart(
                label = request.label,
                points = shown,
                unit = chartUnit,
                bars = request.bars,
                zoomed = !request.bars && (request.metric == ChartMetric.Bodyweight || request.exerciseId != null),
            )
            return Resolved(chart, chartSummary(chart, points.size))
        }

        private suspend fun exercisePoints(request: BlockRequest.Chart, exerciseId: String): Pair<String, List<ChartPoint>> {
            exercise(exerciseId)
            val metric = request.metric.exercise ?: throw ToolArgumentException("${request.metric.key} is not an exercise metric.")
            val points = exerciseProgressionPoints(
                sessions = sessions.getHistoryForExercise(exerciseId).first(),
                exerciseId = exerciseId,
                metric = metric,
                formula = workout.oneRepMaxCalculation,
                timeZone = timeZone,
                cutoffInstant = cutoff(request.range),
            )
            val (chartUnit, convert) = when {
                metric.isWeightMetric() -> unit.label() to { value: Double -> value.inUnit(unit) }
                request.metric == ChartMetric.Duration -> "min" to { value: Double -> rounded(value / SECONDS_PER_MINUTE) }
                else -> "reps" to { value: Double -> value }
            }
            return chartUnit to points.map { dayPoint(it.performedAt, convert(it.valueKg)) }
        }

        private suspend fun bodyweightPoints(range: VisualRange): List<ChartPoint> {
            val from = cutoff(range)
            return bodyweight.getHistory().first()
                .filter { from == null || it.recordedAt >= from }
                .sortedBy { it.recordedAt }
                .map { dayPoint(it.recordedAt, it.weightKg.inUnit(unit)) }
        }

        /** Workout totals per week for short ranges, per month for long ones and per year for long histories. */
        private suspend fun trainingPoints(range: VisualRange, value: (volumeKg: Double) -> Double): List<ChartPoint> {
            val activity = sessions.getHistory.activity().first().map { it.startedAt.toLocalDateTime(timeZone).date to it.volumeKg }
            val from = range.months?.let { today.minus(it, DateTimeUnit.MONTH) } ?: activity.minOfOrNull { it.first } ?: return emptyList()
            val period = when {
                range.months != null && range.months <= WEEKLY_BUCKET_MONTHS -> Period.Week
                from.plus(MAX_BARS - 1, DateTimeUnit.MONTH) >= today -> Period.Month
                else -> Period.Year
            }
            // Whole periods only, so the first one is not understated.
            val firstStart = period.start(from, firstDay)
            val totals = activity.filter { (date, _) -> date in firstStart..today }
                .groupBy({ (date, _) -> period.start(date, firstDay) }, { (_, volume) -> value(volume) })
            return generateSequence(firstStart) { period.next(it) }
                .takeWhile { it <= today }
                .map { start -> ChartPoint(period.label(start), rounded(totals[start].orEmpty().sum()), period.detail(start)) }
                .toList()
        }

        private suspend fun muscleMap(request: BlockRequest.MuscleMap): Resolved {
            val sets = when {
                request.templateId != null -> bodyHeatScores(template(request.templateId).exercises.map { it.exercise to it.workingSets() })
                request.sessionId != null -> calculateBodyHeatScores(listOf(session(request.sessionId)))
                else -> calculateBodyHeatScores(completedSessions(request.range))
            }
            if (sets.isEmpty()) throw ToolArgumentException("No working sets for \"${request.label}\"; nothing was shown.")
            val summary = buildJsonObject {
                put("label", request.label)
                putSets(sets.entries.sortedByDescending { it.value }.take(MAX_SUMMARY_MUSCLES).associate { it.key.name to it.value })
            }
            return Resolved(VisualBlock.Muscles(request.label, sets), summary)
        }

        private suspend fun balance(request: BlockRequest.Balance): Resolved {
            val sets = calculateRadarDistribution(calculateMuscleSets(completedSessions(request.range)))
            if (sets.isEmpty()) throw ToolArgumentException("No working sets in this range; nothing was shown.")
            val summary = buildJsonObject {
                put("label", request.label)
                putSets(sets.mapKeys { it.key.name })
            }
            return Resolved(VisualBlock.Balance(request.label, sets), summary)
        }

        private suspend fun calendar(month: LocalDate): Resolved {
            val days = sessions.getHistory.activity().first()
                .map { it.startedAt.toLocalDateTime(timeZone).date }
                .filter { it.year == month.year && it.month == month.month }
                .map { it.dayOfMonth }
                .toSet()
            val summary = buildJsonObject {
                put("month", month.toString().take(YEAR_MONTH_LENGTH))
                put("training_days", days.size)
            }
            return Resolved(VisualBlock.Calendar(month.year, month.monthNumber, days, firstDay), summary)
        }

        /** One exercise's best of each kind, or the latest heaviest sets across exercises. */
        private suspend fun records(request: BlockRequest.Records): Resolved {
            val history = if (request.exerciseId == null) {
                completedSessions(VisualRange.All)
            } else {
                exercise(request.exerciseId)
                sessions.getHistoryForExercise(request.exerciseId).first()
            }
            val achievements = PersonalRecordCalculator.achievements(history, workout.oneRepMaxCalculation)
            // Achievements run oldest to newest and each beats the one before, so the last is the standing record.
            val best = if (request.exerciseId == null) {
                achievements.filter { PersonalRecordDimension.WEIGHT in it.dimensions }
                    .associateBy { it.exerciseId }.values
                    .sortedByDescending { it.achievedAt }
                    .map { it.toItem(PersonalRecordDimension.WEIGHT) }
            } else {
                PersonalRecordDimension.entries.mapNotNull { dimension ->
                    achievements.lastOrNull { it.exerciseId == request.exerciseId && dimension in it.dimensions }?.toItem(dimension)
                }
            }.take(request.limit)
            if (best.isEmpty()) throw ToolArgumentException("No records yet; nothing was shown.")
            return Resolved(VisualBlock.Records(unit, best), recordsSummary(best))
        }

        private fun recordsSummary(records: List<RecordItem>): JsonObject = buildJsonObject {
            put("unit", unit.label())
            putJsonArray("records") {
                records.forEach { record ->
                    add(
                        buildJsonObject {
                            put("name", record.exerciseName)
                            put("kind", record.dimension.name.lowercase())
                            put("weight", record.weightKg.inUnit(unit))
                            put("reps", record.reps)
                            if (record.dimension == PersonalRecordDimension.ESTIMATED_ONE_REP_MAX) record.oneRepMaxKg?.let { put("value", it.inUnit(unit)) }
                            if (record.dimension == PersonalRecordDimension.SET_VOLUME) put("value", record.volumeKg.inUnit(unit))
                            put("date", record.date.toLocalDateTime(timeZone).date.toString())
                        },
                    )
                }
            }
        }

        private fun cutoff(range: VisualRange): Instant? =
            range.months?.let { today.minus(it, DateTimeUnit.MONTH).atStartOfDayIn(timeZone) }

        private fun dayPoint(at: Instant, value: Double): ChartPoint {
            val date = at.toLocalDateTime(timeZone).date
            return ChartPoint(shortDate(date), value, "${shortDate(date)} ${date.year}")
        }

        private suspend fun completedSessions(range: VisualRange): List<WorkoutSession> {
            val dates = cutoff(range)?.let { it..Instant.DISTANT_FUTURE }
            return sessions.getHistory(HistoryFilter(dateRange = dates, status = SessionStatus.COMPLETED)).first()
        }
    }

    private suspend fun template(id: String): WorkoutTemplate = found(templates.getById(id), "template_id $id")

    private suspend fun routine(id: String): WorkoutPlan = found(plans.getById(id), "routine_id $id")

    private suspend fun session(id: String): WorkoutSession = found(sessions.getById(id), "session_id $id")

    private suspend fun exercise(id: String): Exercise = found(exercises.getById(id), "exercise_id $id")

    private fun <T> found(result: AppResult<T>, what: String): T =
        (result as? AppResult.Success)?.data ?: throw ToolArgumentException("Unknown $what.")
}

private enum class Period {
    Week,
    Month,
    Year,
    ;

    fun start(date: LocalDate, firstDay: FirstDayOfWeek): LocalDate = when (this) {
        Week -> date.minus((date.dayOfWeek.ordinal - firstDay.ordinal + DAYS_PER_WEEK) % DAYS_PER_WEEK, DateTimeUnit.DAY)
        Month -> LocalDate(date.year, date.monthNumber, 1)
        Year -> LocalDate(date.year, 1, 1)
    }

    fun next(start: LocalDate): LocalDate = when (this) {
        Week -> start.plus(1, DateTimeUnit.WEEK)
        Month -> start.plus(1, DateTimeUnit.MONTH)
        Year -> start.plus(1, DateTimeUnit.YEAR)
    }

    fun label(start: LocalDate): String = when (this) {
        Week -> shortDate(start)
        Month -> shortMonth(start)
        Year -> start.year.toString()
    }

    fun detail(start: LocalDate): String = when (this) {
        Week -> "Week of ${shortDate(start)} ${start.year}"
        Month -> "${shortMonth(start)} ${start.year}"
        Year -> start.year.toString()
    }
}

private fun shortMonth(date: LocalDate): String =
    date.month.name.take(MONTH_ABBREVIATION).lowercase().replaceFirstChar { it.uppercaseChar() }

private fun shortDate(date: LocalDate): String = "${date.dayOfMonth} ${shortMonth(date)}"

private fun rounded(value: Double): Double = (value * DECIMALS).roundToLong() / DECIMALS

/** At most [max] evenly spread points, always keeping the first, last, lowest and highest. */
internal fun thinned(points: List<ChartPoint>, max: Int): List<ChartPoint> {
    if (points.size <= max) return points
    val extremes = setOf(0, points.lastIndex, points.indices.minBy { points[it].value }, points.indices.maxBy { points[it].value })
    val slots = max - extremes.size
    val spread = (1..slots).map { it * points.lastIndex / (slots + 1) }
    return (extremes + spread).sorted().map(points::get)
}

private fun chartSummary(chart: VisualBlock.Chart, total: Int): JsonObject = buildJsonObject {
    val low = chart.points.minBy { it.value }
    val high = chart.points.maxBy { it.value }
    put("label", chart.label)
    put("unit", chart.unit)
    put("points", total)
    listOf("first" to chart.points.first(), "last" to chart.points.last(), "min" to low, "max" to high).forEach { (key, point) ->
        put(key, "${plain(point.value)} (${point.detail ?: point.label})")
    }
}

private fun JsonObjectBuilder.putSets(sets: Map<String, Double>) {
    put("sets", buildJsonObject { sets.forEach { (name, count) -> put(name.lowercase(), rounded(count)) } })
}

private fun plain(value: Double): String = if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

private fun PersonalRecordAchievement.toItem(dimension: PersonalRecordDimension): RecordItem = RecordItem(
    exerciseId = exerciseId,
    exerciseName = exerciseName,
    dimension = dimension,
    weightKg = set.weightKg ?: 0.0,
    reps = set.reps,
    date = achievedAt,
    oneRepMaxKg = estimatedOneRepMaxKg,
    volumeKg = setVolumeKg,
)

private fun ExerciseInTemplate.workingSets(): Int =
    if (setTargets.isEmpty()) targetSets else setTargets.count { it.setType != SetType.Warmup }

private fun templateCard(template: WorkoutTemplate): VisualBlock.Template = VisualBlock.Template(
    id = template.id,
    name = template.name,
    exercises = template.exercises.sortedBy { it.order }.take(MAX_CARD_EXERCISES).map { entry ->
        val sets = entry.workingSets()
        val reps = entry.setTargets.filter { it.setType != SetType.Warmup }.map { it.targetReps }.distinct().singleOrNull()
        TemplateLine(entry.exercise.name, if (reps != null) "$sets × $reps" else if (sets == 1) "1 set" else "$sets sets")
    },
)

private fun routineCard(plan: WorkoutPlan): VisualBlock.Routine =
    VisualBlock.Routine(plan.id, plan.name, plan.days.mapNotNull { it.template?.name })
