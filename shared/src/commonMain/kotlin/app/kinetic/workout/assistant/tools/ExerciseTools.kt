package app.kinetic.workout.assistant.tools

import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.assistant.ApprovalRow
import app.kinetic.workout.assistant.ApprovalSection
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseNameMatcher
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.usecase.ExerciseUseCases
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.first
import kotlinx.datetime.Clock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val MAX_NAME_LENGTH = 200
private const val MAX_REST_SECONDS = 600

private val MUSCLES = MuscleGroup.entries.associateBy { it.name.lowercase() }
private val EQUIPMENT = Equipment.entries.associateBy { it.name.lowercase() }
private val STRING_ITEM = buildJsonObject { put("type", "string") }

/** Adds custom exercises, unless the catalog already has the same one. */
internal class ExerciseTools(
    private val exercises: ExerciseUseCases,
    private val writeCoordinator: UserDataWriteCoordinator,
    private val clock: Clock = Clock.System,
) {
    fun tools(): List<AssistantTool> = listOf(
        writeTool(
            "create_exercise",
            "Add a custom exercise to the catalog. Only when search_exercises finds nothing suitable. Needs user approval.",
            "Creating exercise",
            parameters(
                "name" to stringParam("Exercise name."),
                "primary_muscle" to enumParam(MUSCLES.keys),
                "secondary_muscles" to arrayParam("Same values as primary_muscle.", STRING_ITEM),
                "equipment" to arrayParam("Equipment used.", enumParam(EQUIPMENT.keys)),
                "timed" to booleanParam("true when sets are timed instead of counted in reps."),
                "rest_seconds" to integerParam("Default rest, 0-$MAX_REST_SECONDS. Default 90."),
                "description" to stringParam("Optional."),
                required = listOf("name"),
            ),
        ) { args -> approvedWrite(writeCoordinator) { createExercise(args) } },
    )

    private suspend fun createExercise(args: ToolArgs): PreparedWrite {
        val name = args.requireString("name")
        if (name.length > MAX_NAME_LENGTH) args.fail("name can have at most $MAX_NAME_LENGTH characters.")
        exercises.getAll().first().firstOrNull { ExerciseNameMatcher.similarity(listOf(name), it) >= 1.0 }?.let {
            args.fail("${it.name} already exists (id ${it.id}); use it instead.")
        }
        val now = clock.now()
        val defaults = Exercise(id = Uuid.random().toString(), name = name, createdAt = now, updatedAt = now)
        val exercise = defaults.copy(
            description = args.string("description"),
            primaryMuscleGroup = args.choice("primary_muscle", MUSCLES),
            secondaryMuscleGroups = args.choices("secondary_muscles", MUSCLES).toSet(),
            equipment = args.choices("equipment", EQUIPMENT).toSet(),
            trackingType = if (args.boolean("timed")) ExerciseTrackingType.DURATION else ExerciseTrackingType.WEIGHT_REPS,
            defaultRestSeconds = args.int("rest_seconds", 0..MAX_REST_SECONDS) ?: defaults.defaultRestSeconds,
        )
        val rows = listOfNotNull(
            exercise.primaryMuscleGroup?.let { ApprovalRow("Primary muscle", it.displayName()) },
            exercise.secondaryMuscleGroups.takeIf { it.isNotEmpty() }?.let { muscles -> ApprovalRow("Secondary muscles", muscles.joinToString { it.displayName() }) },
            exercise.equipment.takeIf { it.isNotEmpty() }?.let { items -> ApprovalRow("Equipment", items.joinToString { it.displayName() }) },
            ApprovalRow("Tracking", if (exercise.trackingType == ExerciseTrackingType.DURATION) "Duration" else "Reps"),
            ApprovalRow("Rest", "${exercise.defaultRestSeconds} s"),
            exercise.description?.let { ApprovalRow("Description", it) },
        )
        return PreparedWrite("Create exercise", name, listOf(ApprovalSection(rows = rows))) {
            exercises.create(exercise).toToolResult("create the exercise") { toolResult { put("exercise_id", exercise.id) } }
        }
    }
}

private fun Enum<*>.displayName(): String = name.lowercase().replace('_', ' ').replaceFirstChar(Char::titlecase)
