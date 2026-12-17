package app.kinetic.workout.assistant.tools

import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.stats.PersonalRecordAchievement
import app.kinetic.workout.domain.stats.PersonalRecordCalculator
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.domain.stats.WarmupCalculator
import app.kinetic.workout.domain.stats.valueFor
import app.kinetic.workout.domain.usecase.ExerciseUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.core.result.AppResult
import kotlinx.coroutines.flow.first
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val DEFAULT_HISTORY_LIMIT = 10
private const val MAX_HISTORY_LIMIT = 50
private const val DEFAULT_SEARCH_LIMIT = 10
private const val MAX_SEARCH_LIMIT = 25
private const val MAX_RECORD_EXERCISES = 25

private val EXERCISE_ID = "exercise_id" to stringParam("Exercise id from search_exercises.")

/** Read-only tools over exercises, workout history, records and warm-ups. */
internal class TrainingTools(
    private val user: UserUseCases,
    private val exercises: ExerciseUseCases,
    private val sessions: SessionUseCases,
    private val sessionRepository: WorkoutSessionRepository,
    private val clock: Clock = Clock.System,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    fun tools(): List<AssistantTool> = listOf(
        tool(
            "search_exercises",
            "Find exercises in the user's catalog by name. Use the returned ids with other tools.",
            "Searching exercises",
            parameters("query" to stringParam("Exercise name or part of it."), "limit" to integerParam("Max results, default 10, max 25."), required = listOf("query")),
        ) { args -> searchExercises(args) },
        tool(
            "get_history",
            "Completed workouts, newest first, optionally only those containing one exercise and/or within a date range.",
            "Reading history",
            parameters(
                EXERCISE_ID,
                "from" to stringParam("First day, YYYY-MM-DD."),
                "to" to stringParam("Last day, YYYY-MM-DD."),
                "limit" to integerParam("Max workouts, default 10, max 50."),
            ),
        ) { args -> history(args) },
        tool(
            "get_session",
            "Every exercise and set of one workout.",
            "Reading workout",
            parameters("session_id" to stringParam("Workout id from get_history."), required = listOf("session_id")),
        ) { args -> session(args.requireString("session_id")) },
        tool("get_active_workout", "The workout in progress, if any, with exercise order numbers.", "Reading current workout") { activeWorkout() },
        tool(
            "get_last_sets",
            "Sets from the most recent workout that included an exercise.",
            "Reading last sets",
            parameters(EXERCISE_ID, required = listOf("exercise_id")),
        ) { args -> lastSets(args.requireString("exercise_id")) },
        tool(
            "get_personal_records",
            "Best weight, estimated one-rep max and set volume per exercise from completed workouts.",
            "Reading records",
            parameters(EXERCISE_ID),
        ) { args -> personalRecords(args.string("exercise_id")) },
        tool(
            "suggest_warmup",
            "Warm-up sets for an exercise based on its last working weight.",
            "Planning warm-up",
            parameters(EXERCISE_ID, required = listOf("exercise_id")),
        ) { args -> warmup(args.requireString("exercise_id")) },
    )

    private suspend fun searchExercises(args: ToolArgs): ToolAction {
        val found = exercises.search(args.requireString("query")).take(args.limit(DEFAULT_SEARCH_LIMIT, MAX_SEARCH_LIMIT))
        return ToolAction.Done(
            toolResult {
                putJsonArray("exercises") {
                    found.forEach { exercise ->
                        addJsonObject {
                            put("id", exercise.id)
                            put("name", exercise.name)
                            exercise.primaryMuscleGroup?.let { put("muscle", it.name.lowercase()) }
                            put("equipment", exercise.equipment.joinToString { it.name.lowercase() })
                            put("tracking", exercise.trackingType.name.lowercase())
                        }
                    }
                }
            },
        )
    }

    private suspend fun history(args: ToolArgs): ToolAction {
        val timeZone = zone()
        val exerciseId = args.string("exercise_id")
        val limit = args.limit(DEFAULT_HISTORY_LIMIT, MAX_HISTORY_LIMIT)
        val from = args.dayStart("from", timeZone)
        val to = args.dayStart("to", timeZone)?.plus(1, DateTimeUnit.DAY, timeZone)
        val range = if (from == null && to == null) null else (from ?: Instant.DISTANT_PAST)..(to ?: Instant.DISTANT_FUTURE)
        val filter = HistoryFilter(dateRange = range, status = SessionStatus.COMPLETED, limit = limit.takeIf { exerciseId == null })
        val found = sessions.getHistory(filter).first()
            .sortedByDescending { it.startedAt }
            .filter { session -> exerciseId == null || session.exercises.any { it.exercise.id == exerciseId } }
            .take(limit)
        val unit = weightUnit()
        return ToolAction.Done(
            toolResult {
                put("unit", unit.label())
                putJsonArray("workouts") {
                    found.forEach { session -> addJsonObject { putSummary(session, unit, timeZone, exerciseId) } }
                }
            },
        )
    }

    private suspend fun session(sessionId: String): ToolAction = when (val result = sessions.getById(sessionId)) {
        is AppResult.Success -> {
            val unit = weightUnit()
            ToolAction.Done(toolResult { putDetail(result.data, unit) })
        }
        is AppResult.Error -> ToolAction.Done(result.error.toolError("read this workout"))
    }

    private suspend fun activeWorkout(): ToolAction {
        val active = sessions.getActive() ?: return ToolAction.Done(toolResult { put("active", false) })
        val unit = weightUnit()
        return ToolAction.Done(
            toolResult {
                put("active", true)
                putDetail(active, unit)
            },
        )
    }

    private suspend fun lastSets(exerciseId: String): ToolAction {
        val sets = sessionRepository.getLastSetsForExercise(exerciseId)
        val unit = weightUnit()
        return ToolAction.Done(
            toolResult {
                put("unit", unit.label())
                putJsonArray("sets") { sets.forEach { addSet(it, unit) } }
            },
        )
    }

    private suspend fun personalRecords(exerciseId: String?): ToolAction {
        val preferences = user.preferencesOrDefault()
        val unit = preferences.user.weightUnit
        val byExercise = PersonalRecordCalculator.achievements(completedHistory(), preferences.workout.oneRepMaxCalculation)
            .filter { exerciseId == null || it.exerciseId == exerciseId }
            .groupBy { it.exerciseId }
            .values
            .sortedBy { it.first().exerciseName.lowercase() }
            .take(MAX_RECORD_EXERCISES)
        return ToolAction.Done(
            toolResult {
                put("unit", unit.label())
                putJsonArray("records") {
                    byExercise.forEach { records -> addJsonObject { putRecords(records, unit) } }
                }
            },
        )
    }

    private suspend fun warmup(exerciseId: String): ToolAction {
        val unit = weightUnit()
        val plan = WarmupCalculator.calculate(exerciseId, clock.now(), completedHistory())
            ?: return ToolAction.Done(toolError("No earlier working sets for this exercise."))
        return ToolAction.Done(
            toolResult {
                put("unit", unit.label())
                putJsonObject("based_on") {
                    putWeight("weight", plan.reference.loadKg, unit)
                    put("reps", plan.reference.reps)
                    put("date", plan.reference.startedAt.localDate(zone()))
                }
                putJsonArray("warmup_sets") {
                    plan.suggestions.forEach { step ->
                        addJsonObject {
                            put("percent", step.percentage)
                            putWeight("weight", step.weightKg, unit)
                            put("reps", step.reps)
                        }
                    }
                }
            },
        )
    }

    private suspend fun completedHistory(): List<WorkoutSession> =
        sessions.getHistory(HistoryFilter(status = SessionStatus.COMPLETED)).first()

    private suspend fun weightUnit(): WeightUnit = user.preferencesOrDefault().user.weightUnit

    private fun JsonObjectBuilder.putSummary(session: WorkoutSession, unit: WeightUnit, timeZone: TimeZone, detailExerciseId: String?) {
        put("id", session.sessionId)
        put("name", session.name)
        put("date", session.startedAt.localDate(timeZone))
        session.actualDuration?.let { put("minutes", it.inWholeMinutes) }
        putJsonArray("exercises") {
            session.exercises.sortedBy { it.order }.forEach { entry ->
                addJsonObject {
                    put("exercise_id", entry.exercise.id)
                    put("name", entry.exercise.name)
                    put("sets", entry.sets.count { it.setType != SetType.Warmup })
                    entry.sets.bestSet()?.let { best -> putJsonObject("best_set") { putSetValues(best, unit) } }
                    if (entry.exercise.id == detailExerciseId) putJsonArray("set_log") { entry.sets.forEach { addSet(it, unit) } }
                }
            }
        }
    }

    private fun JsonObjectBuilder.putRecords(records: List<PersonalRecordAchievement>, unit: WeightUnit) {
        val first = records.first()
        put("exercise_id", first.exerciseId)
        put("name", first.exerciseName)
        RECORD_KEYS.forEach { (dimension, key) ->
            val best = records.filter { dimension in it.dimensions }.maxByOrNull { it.valueFor(dimension) ?: 0.0 } ?: return@forEach
            putJsonObject(key) {
                putWeight("value", best.valueFor(dimension), unit)
                put("reps", best.set.reps)
                put("date", best.achievedAt.localDate(zone()))
            }
        }
    }
}

private val RECORD_KEYS = listOf(
    PersonalRecordDimension.WEIGHT to "heaviest",
    PersonalRecordDimension.ESTIMATED_ONE_REP_MAX to "estimated_one_rep_max",
    PersonalRecordDimension.SET_VOLUME to "best_set_volume",
)

private fun List<RecordedSet>.bestSet(): RecordedSet? =
    filter { it.setType != SetType.Warmup }.maxWithOrNull(compareBy<RecordedSet> { it.weightKg ?: 0.0 }.thenBy { it.reps })

/** Workout detail; exercise `order` is what the active-workout write tools expect. */
internal fun JsonObjectBuilder.putDetail(session: WorkoutSession, unit: WeightUnit) {
    put("id", session.sessionId)
    put("name", session.name)
    put("status", session.status.name.lowercase())
    put("unit", unit.label())
    session.notes?.let { put("notes", it) }
    putJsonArray("exercises") { session.exercises.sortedBy { it.order }.forEach { addExercise(it, unit) } }
}

private fun JsonArrayBuilder.addExercise(entry: ExerciseInSession, unit: WeightUnit) {
    addJsonObject {
        put("order", entry.order)
        put("exercise_id", entry.exercise.id)
        put("name", entry.exercise.name)
        put("tracking", entry.exercise.trackingType.name.lowercase())
        entry.notes?.let { put("notes", it) }
        putJsonArray("sets") { entry.sets.forEach { addSet(it, unit) } }
    }
}

private fun JsonArrayBuilder.addSet(set: RecordedSet, unit: WeightUnit) {
    addJsonObject {
        put("set", set.id)
        putSetValues(set, unit)
    }
}

private fun JsonObjectBuilder.putSetValues(set: RecordedSet, unit: WeightUnit) {
    put("reps", set.reps)
    putWeight("weight", set.weightKg, unit)
    set.duration?.let { put("seconds", it.inWholeSeconds) }
    set.rpe?.let { put("rpe", it) }
    if (set.setType != SetType.Normal) put("type", set.setType.toString().lowercase())
}
