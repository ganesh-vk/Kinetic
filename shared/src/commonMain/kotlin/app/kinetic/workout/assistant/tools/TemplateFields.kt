package app.kinetic.workout.assistant.tools

import app.kinetic.workout.assistant.ExercisePreview
import app.kinetic.workout.core.display.displayWeightToKg
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.ExerciseLoad
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.ProgressionType
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.defaultSetTargets
import app.kinetic.workout.domain.model.load
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.progressionRule
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val DEFAULT_SETS = 3
private const val DEFAULT_REPS = 10
private const val MAX_SETS = 10
private const val MAX_REPS = 100
private const val MAX_REST_SECONDS = 600

private val SET_TYPES = mapOf("normal" to SetType.Normal, "warmup" to SetType.Warmup, "drop" to SetType.Drop, "failure" to SetType.Failure)
private val PROGRESSION_TYPES = mapOf("double" to ProgressionType.DOUBLE_PROGRESSION, "percentage" to ProgressionType.PERCENTAGE)

internal val EXERCISE_ID_FIELD = "exercise_id" to stringParam("Id from search_exercises.")

/** What can be set on a template exercise; [withFields] reads exactly these. */
internal val EXERCISE_FIELDS: List<Pair<String, JsonObject>> = listOf(
    "sets" to integerParam("Number of sets, 1-$MAX_SETS."),
    "reps" to integerParam("Reps per working set, 1-$MAX_REPS. Omit for timed exercises."),
    "set_list" to arrayParam(
        "Every set in order, instead of sets and reps, when they differ.",
        parameters("type" to enumParam(SET_TYPES.keys), "reps" to integerParam("Omit for no target.")),
    ),
    "weight" to numberParam("Target weight in the user's unit. Not for bodyweight or timed exercises."),
    "rest_seconds" to integerParam("Rest between sets, 0-$MAX_REST_SECONDS."),
    "notes" to stringParam("Exercise notes."),
    "progression" to parameters(
        "type" to enumParam(PROGRESSION_TYPES.keys, "double: add reps up to max_reps, then weight. percentage: add percent each time."),
        "min_reps" to integerParam("double only."),
        "max_reps" to integerParam("double only."),
        "percent" to numberParam("percentage only."),
        "step" to numberParam("Smallest weight increase, in the user's unit."),
    ),
)

internal val CLEARABLE_FIELDS: Map<String, (ExerciseInTemplate) -> ExerciseInTemplate> = mapOf(
    "weight" to { it.copy(targetWeightKg = null) },
    "notes" to { it.copy(notes = null) },
    "progression" to { it.withoutProgression() },
)

private val Exercise.isTimed: Boolean get() = trackingType == ExerciseTrackingType.DURATION
private val Exercise.takesWeight: Boolean get() = !isTimed && load != ExerciseLoad.BODYWEIGHT

/** The template editor's defaults for a newly added exercise. */
internal fun newTemplateExercise(exercise: Exercise): ExerciseInTemplate {
    val reps = DEFAULT_REPS.takeUnless { exercise.isTimed }
    return ExerciseInTemplate(
        exercise = exercise,
        order = 1,
        targetSets = DEFAULT_SETS,
        targetReps = reps,
        restBetweenSets = exercise.defaultRestSeconds.seconds,
        setTargets = defaultSetTargets(DEFAULT_SETS, reps),
    )
}

/** Swaps the exercise and drops what belonged to the old one: its weight, and targets the new one cannot have. */
internal fun ExerciseInTemplate.swappedTo(other: Exercise): ExerciseInTemplate {
    if (other.id == exercise.id) return this
    val reps = if (other.isTimed) null else targetReps ?: DEFAULT_REPS
    val swapped = copy(
        exercise = other,
        targetWeightKg = null,
        targetReps = reps,
        setTargets = if (other.isTimed != exercise.isTimed) setTargets.map { it.copy(targetReps = reps) } else setTargets,
    )
    return if (other.takesWeight) swapped else swapped.withoutProgression()
}

/** Applies the [EXERCISE_FIELDS] present in [args]; everything else keeps its value. */
internal fun ExerciseInTemplate.withFields(args: ToolArgs, unit: WeightUnit): ExerciseInTemplate {
    val weight = args.double("weight")
    if (weight != null && weight < 0.0) args.fail("weight can't be negative.")
    if (weight != null && !exercise.takesWeight) args.fail("${exercise.name} has no added weight; omit weight.")
    val updated = withSets(args)
    return updated.copy(
        targetWeightKg = weight?.displayWeightToKg(unit) ?: updated.targetWeightKg,
        restBetweenSets = args.int("rest_seconds", 0..MAX_REST_SECONDS)?.seconds ?: updated.restBetweenSets,
        notes = args.string("notes") ?: updated.notes,
    ).withProgression(args.child("progression"), unit)
}

private fun ExerciseInTemplate.withSets(args: ToolArgs): ExerciseInTemplate {
    val listed = args.objects("set_list")
    val count = args.int("sets", 1..MAX_SETS)
    val reps = args.reps(exercise)
    if (listed.isNotEmpty() && (count != null || reps != null)) args.fail("Use either set_list or sets and reps.")
    if (listed.size > MAX_SETS) args.fail("set_list can have at most $MAX_SETS sets.")
    val targets = when {
        listed.isNotEmpty() -> listed.map { set ->
            TemplateSetTarget(order = 0, setType = set.choice("type", SET_TYPES) ?: SetType.Normal, targetReps = set.reps(exercise))
        }
        count == null && reps == null -> return this
        else -> {
            val lastReps = setTargets.lastOrNull { it.setType != SetType.Warmup }?.targetReps ?: targetReps
            val resized = List(count ?: setTargets.size) { index ->
                setTargets.getOrNull(index) ?: TemplateSetTarget(order = 0, targetReps = lastReps)
            }
            if (reps == null) resized else resized.map { if (it.setType == SetType.Warmup) it else it.copy(targetReps = reps) }
        }
    }.mapIndexed { index, target -> target.copy(order = index + 1) }
    return copy(
        targetSets = targets.size,
        targetReps = (targets.firstOrNull { it.setType != SetType.Warmup } ?: targets.first()).targetReps,
        setTargets = targets,
    )
}

private fun ToolArgs.reps(exercise: Exercise): Int? = int("reps", 1..MAX_REPS)?.also {
    if (exercise.isTimed) fail("${exercise.name} is timed; omit reps and put the target time in notes.")
}

private fun ExerciseInTemplate.withProgression(args: ToolArgs?, unit: WeightUnit): ExerciseInTemplate {
    if (args == null) return this
    if (!exercise.takesWeight) args.fail("${exercise.name} has no added weight, so it can't use progression.")
    val type = args.choice("type", PROGRESSION_TYPES) ?: progressionType.takeIf { it != ProgressionType.NONE }
        ?: args.fail("type is required: ${PROGRESSION_TYPES.keys.joinToString(" or ")}.")
    val double = type == ProgressionType.DOUBLE_PROGRESSION
    val updated = copy(
        progressionType = type,
        progressionMinReps = (args.int("min_reps", 1..MAX_REPS) ?: progressionMinReps).takeIf { double },
        progressionMaxReps = (args.int("max_reps", 1..MAX_REPS) ?: progressionMaxReps).takeIf { double },
        progressionPercentage = (args.double("percent") ?: progressionPercentage).takeUnless { double },
        progressionIncrementKg = args.double("step")?.displayWeightToKg(unit) ?: progressionIncrementKg,
    )
    if (!updated.progressionRule.isValid) {
        args.fail(
            if (double) "double needs min_reps, max_reps (not below min_reps) and a step above 0."
            else "percentage needs a percent and a step above 0.",
        )
    }
    return updated
}

private fun ExerciseInTemplate.withoutProgression(): ExerciseInTemplate = copy(
    progressionType = ProgressionType.NONE,
    progressionMinReps = null,
    progressionMaxReps = null,
    progressionIncrementKg = null,
    progressionPercentage = null,
)

/** Everything a card says about the exercise, by field name; null when unset. */
internal fun ExerciseInTemplate.describe(unit: WeightUnit): Map<String, String?> = mapOf(
    "Exercise" to exercise.name,
    "Sets" to setSummary(),
    "Weight" to targetWeightKg?.let { "${it.kgToDisplay(unit)} ${unit.label()}" },
    "Rest" to "${restBetweenSets.inWholeSeconds} s",
    "Progression" to progressionSummary(unit),
    "Notes" to notes,
)

/** The same fields as one line, for exercises that are entirely new. */
internal fun ExerciseInTemplate.describeLine(unit: WeightUnit): String =
    describe(unit).filterKeys { it != "Exercise" }.mapNotNull { (field, value) ->
        value?.let { if (field == "Sets" || field == "Weight") it else "$field $it" }
    }.joinToString(" · ")

/** Names the sets by their one run of normal sets, or by the number of working sets when they differ and [ExercisePreview.extra] lists them. */
internal fun ExerciseInTemplate.exercisePreview(unit: WeightUnit): ExercisePreview {
    val runs = setRuns()
    val (warmups, working) = runs.partition { (set, _) -> set.setType == SetType.Warmup }
    val main = working.singleOrNull()?.takeIf { (set, _) -> set.setType == SetType.Normal && runs.last() == working.last() }
    val fields = describe(unit)
    return ExercisePreview(
        name = exercise.name,
        sets = main?.let(::runLabel) ?: setCount(working.sumOf { (_, count) -> count }),
        restSeconds = restBetweenSets.inWholeSeconds,
        extra = listOfNotNull(
            (if (main != null) warmups else runs).joinToString(transform = ::runLabel).ifEmpty { null },
            fields["Weight"],
            fields["Progression"]?.let { "Progression $it" },
            fields["Notes"],
        ).joinToString(" · ").ifEmpty { null },
    )
}

/** Runs of equal sets, e.g. "1 × 12 warm-up, 3 × 8". */
private fun ExerciseInTemplate.setSummary(): String = setRuns().joinToString(transform = ::runLabel)

private fun ExerciseInTemplate.setRuns(): List<Pair<TemplateSetTarget, Int>> {
    val runs = mutableListOf<Pair<TemplateSetTarget, Int>>()
    setTargets.forEach { set ->
        val last = runs.lastOrNull()
        if (last != null && last.first.setType == set.setType && last.first.targetReps == set.targetReps) {
            runs[runs.lastIndex] = last.first to last.second + 1
        } else {
            runs += set to 1
        }
    }
    return runs
}

private fun runLabel(run: Pair<TemplateSetTarget, Int>): String {
    val (set, count) = run
    val amount = set.targetReps?.let { "$count × $it" } ?: setCount(count)
    val type = when (set.setType) {
        SetType.Normal -> ""
        SetType.Warmup -> " warm-up"
        SetType.Drop -> " drop"
        SetType.Failure -> " to failure"
        SetType.PR -> " PR"
    }
    return amount + type
}

private fun setCount(count: Int): String = if (count == 1) "1 set" else "$count sets"

private fun ExerciseInTemplate.progressionSummary(unit: WeightUnit): String? {
    val step = progressionIncrementKg?.let { "${it.kgToDisplay(unit)} ${unit.label()}" }
    return when (progressionType) {
        ProgressionType.NONE -> null
        ProgressionType.DOUBLE_PROGRESSION -> "$progressionMinReps–$progressionMaxReps reps, then +$step"
        ProgressionType.PERCENTAGE -> "+$progressionPercentage% in $step steps"
    }
}

/** Every editable field under the names [withFields] accepts. */
internal fun JsonObjectBuilder.putTemplateExercise(item: ExerciseInTemplate, unit: WeightUnit) {
    put("exercise_id", item.exercise.id)
    put("name", item.exercise.name)
    if (item.exercise.isTimed) put("timed", true)
    if (item.setTargets.distinctBy { it.setType to it.targetReps }.size == 1 && item.setTargets.first().setType == SetType.Normal) {
        put("sets", item.setTargets.size)
        item.setTargets.first().targetReps?.let { put("reps", it) }
    } else {
        putJsonArray("set_list") {
            item.setTargets.forEach { set ->
                addJsonObject {
                    put("type", set.setType.toString().lowercase())
                    set.targetReps?.let { put("reps", it) }
                }
            }
        }
    }
    putWeight("weight", item.targetWeightKg, unit)
    put("rest_seconds", item.restBetweenSets.inWholeSeconds)
    item.notes?.let { put("notes", it) }
    if (item.progressionType != ProgressionType.NONE) {
        putJsonObject("progression") {
            put("type", PROGRESSION_TYPES.entries.first { it.value == item.progressionType }.key)
            item.progressionMinReps?.let { put("min_reps", it) }
            item.progressionMaxReps?.let { put("max_reps", it) }
            item.progressionPercentage?.let { put("percent", it) }
            putWeight("step", item.progressionIncrementKg, unit)
        }
    }
}
