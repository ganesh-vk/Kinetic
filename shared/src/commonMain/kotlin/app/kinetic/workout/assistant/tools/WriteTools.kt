package app.kinetic.workout.assistant.tools

import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.core.display.displayWeightToKg
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.BodyweightEntry
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.ExerciseLoad
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.defaultSetTargets
import app.kinetic.workout.domain.model.load
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.validationError
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.usecase.BodyweightUseCases
import app.kinetic.workout.domain.usecase.ExerciseUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.session.resolveSetLoad
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlinx.datetime.Clock
import kotlinx.serialization.json.put

private const val DEFAULT_TEMPLATE_SETS = 3
private const val DEFAULT_TEMPLATE_REPS = 10
private const val MAX_TEMPLATE_SETS = 10
private const val MAX_TEMPLATE_REPS = 100
private const val MAX_TEMPLATE_EXERCISES = 20
private const val FREESTYLE_WORKOUT_NAME = "Freestyle Workout"

private val EXERCISE_ORDER = "exercise_order" to integerParam("The exercise's order in get_active_workout.")

/**
 * Non-destructive writes through the same validating use cases as the screens. Each write waits for user
 * approval and is dropped if app data was cleared in the meantime.
 */
internal class WriteTools(
    private val user: UserUseCases,
    private val exercises: ExerciseUseCases,
    private val sessions: SessionUseCases,
    private val sessionRepository: WorkoutSessionRepository,
    private val templates: TemplateUseCases,
    private val bodyweight: BodyweightUseCases,
    private val writeCoordinator: UserDataWriteCoordinator,
    private val clock: Clock = Clock.System,
) {
    fun tools(): List<AssistantTool> = listOf(
        tool(
            "log_bodyweight",
            "Log a bodyweight entry for now, in the user's unit. Needs user approval.",
            "Logging bodyweight",
            parameters("weight" to numberParam("Bodyweight."), "notes" to stringParam("Optional note."), required = listOf("weight")),
        ) { args -> logBodyweight(args) },
        tool(
            "create_template",
            "Create a workout template from catalog exercises. Needs user approval.",
            "Creating template",
            parameters(
                "name" to stringParam("Template name."),
                "exercises" to arrayParam(
                    "Exercises in order.",
                    parameters(
                        "exercise_id" to stringParam("Exercise id from search_exercises."),
                        "sets" to integerParam("Sets, default 3."),
                        "reps" to integerParam("Target reps, default 10."),
                        required = listOf("exercise_id"),
                    ),
                ),
                required = listOf("name", "exercises"),
            ),
        ) { args -> createTemplate(args) },
        tool(
            "start_workout",
            "Start a workout, from a template or empty. Fails if one is already in progress. Needs user approval.",
            "Starting workout",
            parameters("template_id" to stringParam("Template id from list_templates."), "name" to stringParam("Name for an empty workout.")),
        ) { args -> startWorkout(args) },
        tool(
            "log_set",
            "Add a completed set to an exercise in the workout in progress. Weight is the external load in the user's unit; " +
                "omit it for bodyweight exercises. Needs user approval.",
            "Logging set",
            parameters(
                EXERCISE_ORDER,
                "reps" to integerParam("Reps completed."),
                "weight" to numberParam("Load lifted."),
                "rpe" to numberParam("Optional effort, 0-10."),
                required = listOf("exercise_order", "reps"),
            ),
        ) { args -> logSet(args) },
        tool(
            "update_exercise_notes",
            "Replace the notes of an exercise in the workout in progress. Needs user approval.",
            "Saving notes",
            parameters(EXERCISE_ORDER, "notes" to stringParam("New notes; empty clears them."), required = listOf("exercise_order")),
        ) { args -> updateNotes(args) },
    )

    private fun approval(summary: String, commit: suspend () -> String): ToolAction {
        val generation = writeCoordinator.currentGeneration()
        return ToolAction.NeedsApproval(summary) {
            if (writeCoordinator.isCurrent(generation)) commit() else toolError("App data was cleared; nothing was saved.")
        }
    }

    private suspend fun logBodyweight(args: ToolArgs): ToolAction {
        val unit = weightUnit()
        val weight = args.requireDouble("weight")
        if (weight <= 0.0) return ToolAction.Done(toolError("weight must be positive."))
        val notes = args.string("notes")
        return approval("Log bodyweight ${weight.plain()} ${unit.label()}") {
            val entry = BodyweightEntry(Uuid.random().toString(), clock.now(), weight.displayWeightToKg(unit), notes)
            when (val result = bodyweight.logEntry(entry)) {
                is AppResult.Success -> toolResult { put("logged", true) }
                is AppResult.Error -> result.error.toolError("log bodyweight")
            }
        }
    }

    private suspend fun createTemplate(args: ToolArgs): ToolAction {
        val name = args.requireString("name")
        val entries = args.objects("exercises")
        if (entries.isEmpty() || entries.size > MAX_TEMPLATE_EXERCISES) {
            return ToolAction.Done(toolError("Use 1 to $MAX_TEMPLATE_EXERCISES exercises."))
        }
        val planned = mutableListOf<ExerciseInTemplate>()
        for ((index, entry) in entries.withIndex()) {
            val id = entry.requireString("exercise_id")
            val exercise = (exercises.getById(id) as? AppResult.Success)?.data ?: throw ToolArgumentException("Unknown exercise id $id.")
            val sets = (entry.int("sets") ?: DEFAULT_TEMPLATE_SETS).coerceIn(1, MAX_TEMPLATE_SETS)
            val reps = (entry.int("reps") ?: DEFAULT_TEMPLATE_REPS).coerceIn(1, MAX_TEMPLATE_REPS)
            planned += ExerciseInTemplate(
                exercise = exercise,
                order = index + 1,
                targetSets = sets,
                targetReps = reps,
                restBetweenSets = exercise.defaultRestSeconds.seconds,
                setTargets = defaultSetTargets(sets, reps),
            )
        }
        return approval("Create template $name (${planned.size} exercises)") {
            val template = WorkoutTemplate(id = Uuid.random().toString(), name = name, exercises = planned)
            when (val result = templates.create(template)) {
                is AppResult.Success -> toolResult { put("template_id", template.id) }
                is AppResult.Error -> result.error.toolError("create the template")
            }
        }
    }

    private suspend fun startWorkout(args: ToolArgs): ToolAction {
        if (sessions.getActive() != null) return ToolAction.Done(toolError("A workout is already in progress."))
        val templateId = args.string("template_id")
        val template = if (templateId == null) {
            null
        } else {
            when (val result = templates.getById(templateId)) {
                is AppResult.Success -> result.data
                is AppResult.Error -> return ToolAction.Done(result.error.toolError("find this template"))
            }
        }
        val name = template?.name ?: args.string("name") ?: FREESTYLE_WORKOUT_NAME
        return approval("Start workout $name") {
            when (val result = sessions.start(templateId = template?.id, name = name)) {
                is AppResult.Success -> toolResult { put("session_id", result.data.sessionId) }
                is AppResult.Error -> result.error.toolError("start the workout")
            }
        }
    }

    private suspend fun logSet(args: ToolArgs): ToolAction {
        val session = sessions.getActive() ?: return ToolAction.Done(toolError("No workout is in progress."))
        val order = args.requireInt("exercise_order")
        val occurrence = session.exercises.firstOrNull { it.order == order }
            ?: return ToolAction.Done(toolError("No exercise with order $order in the workout."))
        if (occurrence.exercise.trackingType != ExerciseTrackingType.WEIGHT_REPS) {
            return ToolAction.Done(toolError("Timed sets can only be logged in the app."))
        }
        val unit = weightUnit()
        val weight = args.double("weight")
        val entry = RecordedSet(
            reps = args.requireInt("reps"),
            weightKg = weight?.displayWeightToKg(unit) ?: 0.0.takeIf { occurrence.exercise.load != ExerciseLoad.WEIGHT },
            rpe = args.double("rpe"),
        )
        val invalid = entry.validationError(ExerciseTrackingType.WEIGHT_REPS)
        if (invalid != null) return ToolAction.Done(invalid.toolError("log this set"))
        val load = weight?.let { " ${it.plain()} ${unit.label()}" }.orEmpty()
        return approval("Log set: ${occurrence.exercise.name}$load × ${entry.reps}") {
            commitSet(session.sessionId, order, occurrence.exercise.id, entry)
        }
    }

    private suspend fun commitSet(sessionId: String, order: Int, exerciseId: String, entry: RecordedSet): String {
        val current = sessions.getActive()?.takeIf { it.sessionId == sessionId }
            ?.exercises?.firstOrNull { it.order == order && it.exercise.id == exerciseId }
            ?: return toolError("The workout changed; nothing was saved.")
        val set = entry.copy(id = (current.sets.maxOfOrNull { it.id } ?: 0) + 1)
        val performed = when (val result = sessionRepository.resolveSetLoad(current.exercise, set, previous = null)) {
            is AppResult.Success -> result.data
            is AppResult.Error -> return result.error.toolError("log this set")
        }
        return when (val result = sessions.logSet(sessionId, order, performed, ExerciseTrackingType.WEIGHT_REPS)) {
            is AppResult.Success -> toolResult { put("logged_set", set.id) }
            is AppResult.Error -> result.error.toolError("log this set")
        }
    }

    private suspend fun updateNotes(args: ToolArgs): ToolAction {
        val session = sessions.getActive() ?: return ToolAction.Done(toolError("No workout is in progress."))
        val order = args.requireInt("exercise_order")
        val occurrence = session.exercises.firstOrNull { it.order == order }
            ?: return ToolAction.Done(toolError("No exercise with order $order in the workout."))
        val notes = args.string("notes")
        val summary = if (notes == null) "Clear notes for ${occurrence.exercise.name}" else "Update notes for ${occurrence.exercise.name}"
        return approval(summary) {
            when (val result = sessions.updateNotes(session.sessionId, order, notes)) {
                is AppResult.Success -> toolResult { put("saved", true) }
                is AppResult.Error -> result.error.toolError("save the notes")
            }
        }
    }

    private suspend fun weightUnit(): WeightUnit = user.preferencesOrDefault().user.weightUnit
}

/** A user-entered number as short text, e.g. 80 or 82.5. */
private fun Double.plain(): String = kgToDisplay(WeightUnit.KG)
