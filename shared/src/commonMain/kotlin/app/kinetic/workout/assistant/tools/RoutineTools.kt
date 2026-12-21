package app.kinetic.workout.assistant.tools

import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.application.WorkoutProgressionCoordinator
import app.kinetic.workout.application.movePlanProgress
import app.kinetic.workout.assistant.ApprovalKind
import app.kinetic.workout.assistant.ApprovalRow
import app.kinetic.workout.assistant.ApprovalSection
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.DEFAULT_PLAN_DURATION_WEEKS
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.model.renumberContiguously
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.first
import kotlinx.datetime.Clock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put

private const val MAX_ROUTINE_WORKOUTS = 7
private const val MAX_WEEKS = 520
private const val MAX_NAME_LENGTH = 200
private const val EMPTY_SLOT = "Empty slot"

private val ROUTINE_ID = "routine_id" to stringParam("Id from list_routines.")
private val EXISTING_TEMPLATE = "template_id" to stringParam("Id from list_templates.")
private val SCHEDULE_FIELDS: List<Pair<String, JsonObject>> = listOf(
    "weeks" to integerParam("Length in weeks, 1-$MAX_WEEKS."),
    "indefinite" to booleanParam("true for no end; instead of weeks."),
    "deload_weeks" to arrayParam("Week numbers to deload; needs a length in weeks.", INTEGER_ITEM),
    "deload_every_weeks" to integerParam("Deload every Nth week; instead of deload_weeks."),
)

/** Creates, edits, activates and deletes routines (ordered collections of templates; [WorkoutPlan] in code). */
internal class RoutineTools(
    private val user: UserUseCases,
    private val plans: PlanUseCases,
    private val templateTools: TemplateTools,
    private val progressionCoordinator: WorkoutProgressionCoordinator,
    private val writeCoordinator: UserDataWriteCoordinator,
    private val clock: Clock = Clock.System,
) {
    fun tools(): List<AssistantTool> = listOf(
        writeTool(
            "create_routine",
            "Create a routine: 1-$MAX_ROUTINE_WORKOUTS workouts done in order, each an existing template or a new one defined " +
                "here. Saves everything in one step, so don't call create_template first. Default length 8 weeks. Workouts have no days: name them by focus, e.g. Push, not Push Day. " +
                "Needs user approval.",
            "Creating routine",
            parameters(
                listOf(
                    "name" to stringParam("Unique routine name."),
                    "description" to stringParam("Optional."),
                    "workouts" to arrayParam(
                        "Workouts in order. Give each either template_id or new_template.",
                        parameters(EXISTING_TEMPLATE, "new_template" to NEW_TEMPLATE_PARAMETERS),
                    ),
                ) + SCHEDULE_FIELDS + ("make_active" to booleanParam("true to switch the user to this routine.")),
                required = listOf("name", "workouts"),
            ),
        ) { args -> approvedWrite(writeCoordinator) { create(args) } },
        writeTool(
            "update_routine",
            "Edit a routine; anything you omit stays as it is. All positions are the ones list_routines returned, even when " +
                "one call makes several edits. Needs user approval.",
            "Editing routine",
            parameters(
                listOf(
                    ROUTINE_ID,
                    "name" to stringParam("New name."),
                    "description" to stringParam("New description."),
                    "replace" to arrayParam(
                        "Workouts to swap for another template.",
                        parameters("position" to integerParam("Which workout."), EXISTING_TEMPLATE, required = listOf("position", "template_id")),
                    ),
                ) + listEditParams(listOf(EXISTING_TEMPLATE), addRequired = "template_id") +
                    SCHEDULE_FIELDS + ("clear_deloads" to booleanParam("true to remove all deloads.")),
                required = listOf("routine_id"),
            ),
        ) { args -> approvedWrite(writeCoordinator) { update(args) } },
        writeTool(
            "set_active_routine",
            "Switch the user to a routine. Needs user approval.",
            "Switching routine",
            parameters(ROUTINE_ID, required = listOf("routine_id")),
        ) { args -> approvedWrite(writeCoordinator) { activate(args) } },
        writeTool(
            "delete_routine",
            "Delete one routine; its templates are kept. The user must tap Delete.",
            "Deleting routine",
            parameters(ROUTINE_ID, required = listOf("routine_id")),
        ) { args -> approvedWrite(writeCoordinator) { delete(args) } },
    )

    private suspend fun create(args: ToolArgs): PreparedWrite {
        val name = args.requireString("name")
        val all = plans.getAll().first()
        args.requireFreeName(name, all, ownId = null)
        val unit = user.weightUnit()
        val workouts = args.objects("workouts")
        args.requireWorkoutCount(workouts.size)
        val newIds = mutableSetOf<String>()
        val templates = workouts.map { workout -> workoutTemplate(workout, unit, newIds) }
        val newTemplates = templates.filter { it.id in newIds }
        newTemplates.groupBy { it.name.lowercase() }.values.firstOrNull { it.size > 1 }?.let {
            args.fail("Two new templates are named ${it.first().name}; give each its own name.")
        }
        val schedule = args.schedule(RoutineSchedule())
        // Without a valid selection the app would switch to the newest routine anyway.
        val becomesActive = args.boolean("make_active") || all.none { it.id == selectedRoutineId() && !it.isArchived }
        val now = clock.now()
        val plan = WorkoutPlan(
            id = Uuid.random().toString(),
            name = name,
            description = args.string("description"),
            days = templates.map { WorkoutPlanDay(dayNumber = 1, template = it) }.renumberContiguously(),
            createdAt = now,
            updatedAt = now,
        ).with(schedule)
        val facts = listOfNotNull(
            plan.description?.let { ApprovalRow("Description", it) },
            ApprovalRow("Length", schedule.length),
            ApprovalRow("Deloads", schedule.deloads),
            if (becomesActive) ApprovalRow("Becomes your active routine") else null,
        )
        val sections = templates.mapIndexed { index, template ->
            val origin = if (template.id in newIds) "new template" else "existing template"
            template.previewSection(unit, heading = "${index + 1}. ${template.name} ($origin)")
        }
        return PreparedWrite("Create routine", name, listOf(ApprovalSection(rows = facts)) + sections, basedOn = templates.map { it.name }) { generation ->
            plans.create(plan, newTemplates).toToolResult("create the routine") {
                val activated = becomesActive && select(plan.id, generation) is AppResult.Success
                toolResult {
                    put("routine_id", plan.id)
                    put("active", activated)
                    if (becomesActive && !activated) put("warning", "Saved, but it could not be made active; use set_active_routine.")
                }
            }
        }
    }

    private suspend fun workoutTemplate(args: ToolArgs, unit: WeightUnit, newIds: MutableSet<String>): WorkoutTemplate {
        val inline = args.child("new_template")
        return when {
            inline == null -> {
                if (!args.has("template_id")) args.fail("give template_id or new_template.")
                templateTools.existing(args)
            }
            args.has("template_id") -> args.fail("give either template_id or new_template, not both.")
            else -> templateTools.newTemplate(inline, unit).also { newIds += it.id }
        }
    }

    private suspend fun update(args: ToolArgs): PreparedWrite {
        val all = plans.getAll().first()
        val plan = args.routine(all)
        val name = args.string("name")?.also { args.requireFreeName(it, all, plan.id) }
        val placed = args.arrange(plan.days.size) { entry -> templateTools.existing(entry) }
        val replaced = replaceWorkouts(plan, args.objects("replace"))
        val days = placed.map { entry -> entry.added?.let { WorkoutPlanDay(1, template = it) } ?: replaced[requireNotNull(entry.from)] }
        if (days.size > plan.days.size || days.isEmpty()) args.requireWorkoutCount(days.size)
        val updated = plan.copy(
            name = name ?: plan.name,
            description = args.string("description") ?: plan.description,
            days = days.renumberContiguously(),
        ).with(args.schedule(plan.schedule()))
        if (updated == plan) args.fail("This changes nothing; pass the fields to change.")
        val origins = placed.map { it.from }
        val saved = updated.copy(updatedAt = clock.now(), version = plan.version + 1)
        val sections = listOf(ApprovalSection(rows = changeRows(plan, updated, placed, replaced)))
        return PreparedWrite("Edit routine", plan.name, sections, basedOn = plan.id to plan.version) { generation ->
            plans.update(saved).toToolResult("edit the routine") {
                val moved = origins == plan.days.indices.toList() ||
                    user.movePlanProgress(plan.id, origins, progressionCoordinator, generation) is AppResult.Success
                toolResult {
                    put("updated", true)
                    if (!moved) put("warning", "Saved, but the Up next position could not be updated.")
                }
            }
        }
    }

    private suspend fun replaceWorkouts(plan: WorkoutPlan, replacements: List<ToolArgs>): List<WorkoutPlanDay> {
        val days = plan.days.toMutableList()
        for (entry in replacements) {
            val position = entry.requireInt("position")
            if (position !in 1..days.size) entry.fail("position must be between 1 and ${days.size}.")
            days[position - 1] = days[position - 1].copy(template = templateTools.existing(entry))
        }
        return days
    }

    private suspend fun activate(args: ToolArgs): PreparedWrite {
        val plan = args.routine(plans.getAll().first())
        if (plan.isArchived) args.fail("${plan.name} is archived and can't be active; pick another routine.")
        if (plan.id == selectedRoutineId()) args.fail("${plan.name} is already the active routine.")
        return PreparedWrite("Set active routine", plan.name, emptyList(), basedOn = plan.id) { generation ->
            select(plan.id, generation).toToolResult("switch the routine") { toolResult { put("active", true) } }
        }
    }

    private suspend fun delete(args: ToolArgs): PreparedWrite {
        val all = plans.getAll().first()
        val plan = args.routine(all)
        val active = activeRoutine(all, selectedRoutineId())
        val next = activeRoutine(all - plan, active?.id)
        val rows = listOfNotNull(
            when {
                active?.id != plan.id -> null
                next == null -> ApprovalRow("This is your active routine", "You will have no active routine")
                else -> ApprovalRow("This is your active routine", "${next.name} becomes active")
            },
            ApprovalRow("Its templates are kept"),
            ApprovalRow("Workout history is kept"),
            ApprovalRow("This can't be undone"),
        )
        val sections = listOf(ApprovalSection(rows = rows))
        return PreparedWrite("Delete routine", plan.name, sections, ApprovalKind.Destructive, plan.id to plan.version) { generation ->
            plans.delete(plan.id).toToolResult("delete the routine") {
                user.movePlanProgress(plan.id, emptyList(), progressionCoordinator, generation)
                if (active?.id == plan.id) select(next?.id, generation)
                toolResult { put("deleted", true) }
            }
        }
    }

    private suspend fun select(id: String?, generation: Long) = user.updatePreferences(
        { preferences -> preferences.copy(workout = preferences.workout.copy(selectedPlanId = id)) },
        generation,
    )

    private suspend fun selectedRoutineId(): String? = user.preferencesOrDefault().workout.selectedPlanId
}

/** The routine the app treats as active: the selected one, else the newest that isn't archived. */
internal fun activeRoutine(plans: List<WorkoutPlan>, selectedId: String?): WorkoutPlan? =
    plans.firstOrNull { it.id == selectedId && !it.isArchived } ?: plans.firstOrNull { !it.isArchived }

private fun ToolArgs.routine(all: List<WorkoutPlan>): WorkoutPlan = requireString("routine_id").let { id ->
    all.firstOrNull { it.id == id } ?: fail("No routine has id $id; get ids from list_routines.")
}

private fun ToolArgs.requireFreeName(name: String, all: List<WorkoutPlan>, ownId: String?) {
    if (name.length > MAX_NAME_LENGTH) fail("name can have at most $MAX_NAME_LENGTH characters.")
    all.firstOrNull { it.id != ownId && it.name.trim().equals(name, ignoreCase = true) }?.let {
        fail("A routine named ${it.name} already exists (id ${it.id}); use another name.")
    }
}

private fun ToolArgs.requireWorkoutCount(count: Int) {
    if (count !in 1..MAX_ROUTINE_WORKOUTS) fail("A routine needs 1 to $MAX_ROUTINE_WORKOUTS workouts; this would make $count.")
}

/** Block length and deloads; null [weeks] is indefinite. */
private data class RoutineSchedule(
    val weeks: Int? = DEFAULT_PLAN_DURATION_WEEKS,
    val deloadWeeks: Set<Int> = emptySet(),
    val deloadEvery: Int? = null,
) {
    val length: String get() = weeks?.let(::weekCount) ?: "No end"

    val deloads: String
        get() = when {
            deloadEvery != null -> "Every ${weekCount(deloadEvery)}"
            deloadWeeks.isNotEmpty() -> "Week ${deloadWeeks.sorted().joinToString()}"
            else -> "None"
        }
}

private fun weekCount(weeks: Int): String = if (weeks == 1) "1 week" else "$weeks weeks"

private fun WorkoutPlan.schedule() = RoutineSchedule(durationWeeks, deloadWeeks, periodicDeloadEveryWeeks)

private fun WorkoutPlan.with(schedule: RoutineSchedule): WorkoutPlan =
    copy(durationWeeks = schedule.weeks, deloadWeeks = schedule.deloadWeeks, periodicDeloadEveryWeeks = schedule.deloadEvery)

/** Applies the [SCHEDULE_FIELDS] present. As in the editor, a shorter length drops the deload weeks beyond it. */
private fun ToolArgs.schedule(current: RoutineSchedule): RoutineSchedule {
    val weeks = int("weeks", 1..MAX_WEEKS)
    val indefinite = boolean("indefinite")
    if (weeks != null && indefinite) fail("Use either weeks or indefinite.")
    val length = if (indefinite) null else weeks ?: current.weeks
    val fixed = ints("deload_weeks").toSet()
    val every = int("deload_every_weeks", 1..MAX_WEEKS)
    val clear = boolean("clear_deloads")
    if (listOf(fixed.isNotEmpty(), every != null, clear).count { it } > 1) {
        fail("Use only one of deload_weeks, deload_every_weeks and clear_deloads.")
    }
    if (fixed.isNotEmpty() && length == null) fail("deload_weeks needs a length in weeks; use deload_every_weeks for an indefinite routine.")
    if (length != null && fixed.any { it !in 1..length }) fail("deload_weeks must be between 1 and $length.")
    return when {
        clear -> RoutineSchedule(length)
        every != null -> RoutineSchedule(length, deloadEvery = every)
        fixed.isNotEmpty() -> RoutineSchedule(length, deloadWeeks = fixed)
        length == current.weeks -> current
        else -> RoutineSchedule(length, current.deloadWeeks.filter { length != null && it <= length }.toSet(), current.deloadEvery)
    }
}

/** Only what differs between [old] and [new]. */
private fun changeRows(
    old: WorkoutPlan,
    new: WorkoutPlan,
    placed: List<Placed<WorkoutTemplate>>,
    replaced: List<WorkoutPlanDay>,
): List<ApprovalRow> = buildList {
    if (new.name != old.name) add(ApprovalRow("Name", new.name, before = old.name))
    if (new.description != old.description) add(ApprovalRow("Description", new.description, before = old.description ?: "None"))
    val names = old.days.map { it.template?.name ?: EMPTY_SLOT }
    addAll(orderRows(placed, names))
    placed.forEachIndexed { index, entry ->
        val from = entry.from
        if (entry.added != null) {
            add(ApprovalRow("Add ${index + 1}. ${entry.added.name}"))
        } else if (from != null && replaced[from] != old.days[from]) {
            add(ApprovalRow("Workout ${from + 1}", replaced[from].template?.name, before = names[from]))
        }
    }
    val before = old.schedule()
    val after = new.schedule()
    if (after.length != before.length) add(ApprovalRow("Length", after.length, before = before.length))
    if (after.deloads != before.deloads) add(ApprovalRow("Deloads", after.deloads, before = before.deloads))
}
