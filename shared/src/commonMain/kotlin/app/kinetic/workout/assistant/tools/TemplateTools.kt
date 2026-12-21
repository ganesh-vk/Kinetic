package app.kinetic.workout.assistant.tools

import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.assistant.ApprovalKind
import app.kinetic.workout.assistant.ApprovalRow
import app.kinetic.workout.assistant.ApprovalSection
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.withNormalizedSupersets
import app.kinetic.workout.domain.usecase.ExerciseUseCases
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val MAX_TEMPLATE_EXERCISES = 20
private const val MAX_NAME_LENGTH = 200

private val TEMPLATE_ID = "template_id" to stringParam("Id from list_templates.")

/** A whole new template; create_routine accepts the same object inline. */
internal val NEW_TEMPLATE_PARAMETERS: JsonObject = parameters(
    "name" to stringParam("Unique template name."),
    "description" to stringParam("Optional."),
    "exercises" to arrayParam(
        "1-$MAX_TEMPLATE_EXERCISES exercises in order.",
        parameters(listOf(EXERCISE_ID_FIELD) + EXERCISE_FIELDS, required = listOf("exercise_id")),
    ),
    required = listOf("name", "exercises"),
)

/** Reads, creates, edits and deletes templates (single workouts). */
internal class TemplateTools(
    private val user: UserUseCases,
    private val exercises: ExerciseUseCases,
    private val templates: TemplateUseCases,
    private val plans: PlanUseCases,
    private val writeCoordinator: UserDataWriteCoordinator,
) {
    fun tools(): List<AssistantTool> = listOf(
        tool(
            "get_template",
            "One template with every editable detail. Use its exercise positions with update_template.",
            "Reading template",
            parameters(TEMPLATE_ID, required = listOf("template_id")),
        ) { args -> details(args) },
        writeTool(
            "create_template",
            "Create a template: one workout. Unset fields default to 3 sets of 10 and the exercise's own rest. Needs user approval.",
            "Creating template",
            NEW_TEMPLATE_PARAMETERS,
        ) { args -> approvedWrite(writeCoordinator) { create(args) } },
        writeTool(
            "update_template",
            "Edit a template; anything you omit stays as it is. Call get_template first: all positions are the ones it " +
                "returned, even when one call makes several edits. Needs user approval.",
            "Editing template",
            parameters(
                listOf(
                    TEMPLATE_ID,
                    "name" to stringParam("New name."),
                    "description" to stringParam("New description."),
                    "change" to arrayParam(
                        "Exercises to change; only the given fields change.",
                        parameters(
                            listOf(
                                "position" to integerParam("Which exercise."),
                                "exercise_id" to stringParam("Swap to this exercise; clears the target weight."),
                            ) + EXERCISE_FIELDS + ("clear" to arrayParam("Fields to empty.", enumParam(CLEARABLE_FIELDS.keys))),
                            required = listOf("position"),
                        ),
                    ),
                ) + listEditParams(listOf(EXERCISE_ID_FIELD) + EXERCISE_FIELDS, addRequired = "exercise_id"),
                required = listOf("template_id"),
            ),
        ) { args -> approvedWrite(writeCoordinator) { update(args) } },
        writeTool(
            "delete_template",
            "Delete one template. Routines that use it keep an empty slot. The user must tap Delete.",
            "Deleting template",
            parameters(TEMPLATE_ID, required = listOf("template_id")),
        ) { args -> approvedWrite(writeCoordinator) { delete(args) } },
    )

    /** Builds a template from [NEW_TEMPLATE_PARAMETERS] without saving it. */
    suspend fun newTemplate(args: ToolArgs, unit: WeightUnit): WorkoutTemplate {
        val name = args.requireString("name")
        requireFreeName(args, name, ownId = null)
        val entries = args.objects("exercises")
        if (entries.isEmpty()) args.fail("exercises needs at least one exercise.")
        val items = entries.mapIndexed { index, entry -> newExercise(entry, unit).copy(order = index + 1) }
        return WorkoutTemplate(
            id = Uuid.random().toString(),
            name = name,
            description = args.string("description"),
            exercises = args.checked(items, entries),
        )
    }

    suspend fun existing(args: ToolArgs): WorkoutTemplate {
        val id = args.requireString("template_id")
        return (templates.getById(id) as? AppResult.Success)?.data
            ?: args.fail("No template has id $id; get ids from list_templates.")
    }

    private suspend fun details(args: ToolArgs): ToolAction {
        val template = existing(args)
        val unit = user.weightUnit()
        return ToolAction.Done(
            toolResult {
                put("id", template.id)
                put("name", template.name)
                template.description?.let { put("description", it) }
                put("weight_unit", unit.label())
                putJsonArray("exercises") {
                    template.exercises.forEachIndexed { index, item ->
                        addJsonObject {
                            put("position", index + 1)
                            putTemplateExercise(item, unit)
                        }
                    }
                }
            },
        )
    }

    private suspend fun create(args: ToolArgs): PreparedWrite {
        val unit = user.weightUnit()
        val template = newTemplate(args, unit)
        return PreparedWrite("Create template", template.name, listOf(template.previewSection(unit, heading = null))) {
            templates.create(template).toToolResult("create the template") { toolResult { put("template_id", template.id) } }
        }
    }

    private suspend fun update(args: ToolArgs): PreparedWrite {
        val unit = user.weightUnit()
        val template = existing(args)
        val old = template.exercises
        val name = args.string("name")?.also { requireFreeName(args, it, template.id) }
        val changes = args.objects("change")
        val placed = args.arrange(old.size) { entry -> newExercise(entry, unit) }
        val changed = applyChanges(old, changes, unit)
        val rearranged = placed.map { it.from } != old.indices.toList()
        val items = placed.mapIndexed { index, entry ->
            val item = entry.added ?: changed[requireNotNull(entry.from)]
            if (rearranged) item.copy(order = index + 1) else item
        }
        if (items.isEmpty() && old.isNotEmpty()) args.fail("A template needs at least one exercise; use delete_template to delete it.")
        val updated = template.copy(
            name = name ?: template.name,
            description = args.string("description") ?: template.description,
            exercises = args.checked(items, changes + args.objects("add"), allowed = maxOf(old.size, MAX_TEMPLATE_EXERCISES)),
        )
        if (updated == template) args.fail("This changes nothing; pass the fields to change.")
        val preview = changeRows(template, updated, placed, unit)
        return PreparedWrite("Edit template", template.name, listOf(ApprovalSection(rows = preview)), basedOn = template) {
            templates.update(updated).toToolResult("edit the template") { toolResult { put("updated", true) } }
        }
    }

    private suspend fun applyChanges(old: List<ExerciseInTemplate>, changes: List<ToolArgs>, unit: WeightUnit): List<ExerciseInTemplate> {
        val changed = old.toMutableList()
        val seen = mutableSetOf<Int>()
        for (change in changes) {
            val position = change.requireInt("position")
            if (position !in 1..old.size) change.fail("position must be between 1 and ${old.size}.")
            if (!seen.add(position)) change.fail("position $position is already changed; combine its fields.")
            val current = changed[position - 1]
            val swapped = if (change.has("exercise_id")) current.swappedTo(exercise(change)) else current
            val cleared = change.choices("clear", CLEARABLE_FIELDS).fold(swapped) { item, clear -> clear(item) }
            changed[position - 1] = cleared.withFields(change, unit)
        }
        return changed
    }

    private suspend fun delete(args: ToolArgs): PreparedWrite {
        val template = existing(args)
        val usedIn = plans.getAll().first().filter { plan -> plan.days.any { it.template?.id == template.id } }
        val rows = listOfNotNull(
            if (usedIn.isEmpty()) null else ApprovalRow("Leaves an empty slot in", usedIn.joinToString { it.name }),
            ApprovalRow("Workout history is kept"),
            ApprovalRow("This can't be undone"),
        )
        return PreparedWrite("Delete template", template.name, listOf(ApprovalSection(rows = rows)), ApprovalKind.Destructive, template) {
            templates.delete(template.id).toToolResult("delete the template") { toolResult { put("deleted", true) } }
        }
    }

    private suspend fun exercise(args: ToolArgs) = args.requireString("exercise_id").let { id ->
        (exercises.getById(id) as? AppResult.Success)?.data ?: args.fail("No exercise has id $id; get ids from search_exercises.")
    }

    private suspend fun newExercise(args: ToolArgs, unit: WeightUnit): ExerciseInTemplate =
        newTemplateExercise(exercise(args)).withFields(args, unit)

    private suspend fun requireFreeName(args: ToolArgs, name: String, ownId: String?) {
        if (name.length > MAX_NAME_LENGTH) args.fail("name can have at most $MAX_NAME_LENGTH characters.")
        templates.getAll().first().firstOrNull { it.id != ownId && it.name.trim().equals(name, ignoreCase = true) }?.let {
            args.fail("A template named ${it.name} already exists (id ${it.id}); use another name.")
        }
    }

    /** Checks the size, and that every superset number asked for in [entries] really groups neighbours. */
    private fun ToolArgs.checked(
        items: List<ExerciseInTemplate>,
        entries: List<ToolArgs>,
        allowed: Int = MAX_TEMPLATE_EXERCISES,
    ): List<ExerciseInTemplate> {
        if (items.size > allowed) fail("A template can have at most $MAX_TEMPLATE_EXERCISES exercises.")
        val requested = entries.mapNotNull { it.int("superset") }
        val normalized = items.withNormalizedSupersets()
        items.zip(normalized).firstOrNull { (item, result) -> item.supersetGroup in requested && result.supersetGroup == null }
            ?.let { (item, _) -> fail("superset ${item.supersetGroup} must be on two or more exercises next to each other.") }
        return normalized
    }
}

/** The full proposed template, one row per exercise. */
internal fun WorkoutTemplate.previewSection(unit: WeightUnit, heading: String?): ApprovalSection = ApprovalSection(
    heading = heading,
    rows = listOfNotNull(description?.let { ApprovalRow("Description", it) }) +
        exercises.mapIndexed { index, item -> ApprovalRow("${index + 1}. ${item.exercise.name}", exercises.describeLine(index, unit)) },
)

/** Only what differs between [old] and [new]. */
private fun changeRows(
    old: WorkoutTemplate,
    new: WorkoutTemplate,
    placed: List<Placed<ExerciseInTemplate>>,
    unit: WeightUnit,
): List<ApprovalRow> = buildList {
    if (new.name != old.name) add(ApprovalRow("Name", new.name, before = old.name))
    if (new.description != old.description) add(ApprovalRow("Description", new.description, before = old.description ?: "None"))
    val names = old.exercises.map { it.exercise.name }
    addAll(orderRows(placed, names))
    placed.forEachIndexed { index, entry ->
        val from = entry.from
        if (from == null) {
            add(ApprovalRow("Add ${index + 1}. ${new.exercises[index].exercise.name}", new.exercises.describeLine(index, unit)))
        } else {
            val before = old.exercises.describe(from, unit)
            new.exercises.describe(index, unit).filter { (field, value) -> value != before[field] }.forEach { (field, value) ->
                add(ApprovalRow("${names[from]}: ${field.lowercase()}", value ?: "None", before = before[field] ?: "None"))
            }
        }
    }
}

/** Removed entries, and the before and after sequence when the remaining ones were reordered. */
internal fun <T> orderRows(placed: List<Placed<T>>, names: List<String>): List<ApprovalRow> {
    val kept = placed.mapNotNull { it.from }
    val removed = names.indices.filter { it !in kept }.map { ApprovalRow("Remove ${it + 1}. ${names[it]}") }
    if (kept == kept.sorted()) return removed
    return removed + ApprovalRow("Order", kept.joinToString { names[it] }, before = kept.sorted().joinToString { names[it] })
}

internal suspend fun UserUseCases.weightUnit(): WeightUnit = preferencesOrDefault().user.weightUnit
