package app.kinetic.workout.assistant.tools

import app.kinetic.workout.core.display.cmToDisplayHeight
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.preferences.HeightUnit
import app.kinetic.workout.domain.usecase.BodyweightUseCases
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.measurement.MeasurementUseCases
import kotlin.math.roundToLong
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val DEFAULT_LIST_LIMIT = 10
private const val MAX_LIST_LIMIT = 50
private const val DEFAULT_TEMPLATE_LIMIT = 20
private const val DEFAULT_MEASUREMENT_LIMIT = 5
private const val MAX_MEASUREMENT_LIMIT = 20
private const val LENGTH_DECIMAL_SCALE = 10.0

/** Read-only tools over the profile, templates, routines and body tracking. */
internal class LibraryTools(
    private val user: UserUseCases,
    private val templates: TemplateUseCases,
    private val plans: PlanUseCases,
    private val bodyweight: BodyweightUseCases,
    private val measurements: MeasurementUseCases,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    fun tools(): List<AssistantTool> = listOf(
        tool("get_profile", "The user's profile, units and training settings.", "Reading profile") { profile() },
        tool(
            "list_templates",
            "Saved templates (single workouts) with their exercises and set/rep targets. get_template has the full details.",
            "Reading templates",
            parameters("limit" to integerParam("Max templates, default 20, max 50.")),
        ) { args -> listTemplates(args.limit(DEFAULT_TEMPLATE_LIMIT, MAX_LIST_LIMIT)) },
        tool("list_routines", "Routines: templates done in order. Shows length, deloads and which one is active.", "Reading routines") { listRoutines() },
        tool(
            "get_bodyweight_history",
            "Recent bodyweight entries, newest first.",
            "Reading bodyweight",
            parameters("limit" to integerParam("Max entries, default 10, max 50.")),
        ) { args -> bodyweightHistory(args.limit(DEFAULT_LIST_LIMIT, MAX_LIST_LIMIT)) },
        tool(
            "get_measurements",
            "Recent body measurement check-ins, newest first.",
            "Reading measurements",
            parameters("limit" to integerParam("Max check-ins, default 5, max 20.")),
        ) { args -> measurementHistory(args.limit(DEFAULT_MEASUREMENT_LIMIT, MAX_MEASUREMENT_LIMIT)) },
    )

    /** One line for the instructions, e.g. "Weights are in kg; lengths in cm." */
    suspend fun unitsLine(): String {
        val preferences = user.preferencesOrDefault().user
        return "Weights are in ${preferences.weightUnit.label()}; lengths in ${preferences.heightUnit.label()}."
    }

    private suspend fun profile(): ToolAction {
        val profile = (user.getUser() as? AppResult.Success)?.data ?: return ToolAction.Done(toolError("No profile yet."))
        val preferences = profile.preferences
        val unit = preferences.user.weightUnit
        val latest = bodyweight.getHistory().first().maxByOrNull { it.recordedAt }
        return ToolAction.Done(
            toolResult {
                put("name", profile.displayName)
                put("weight_unit", unit.label())
                put("length_unit", preferences.user.heightUnit.label())
                put("experience", profile.experienceLevel.name.lowercase())
                profile.height?.let { put("height", it.length(preferences.user.heightUnit)) }
                putWeight("latest_bodyweight", latest?.weightKg, unit)
                put("one_rep_max_formula", preferences.workout.oneRepMaxCalculation.name.lowercase())
                putWeight("default_bar_weight", preferences.workout.defaultBarWeightKg, unit)
                put("training_days_per_week", preferences.workout.expectedTrainingDaysPerWeek)
            },
        )
    }

    private suspend fun listTemplates(limit: Int): ToolAction {
        val all = templates.getAll().first()
        return ToolAction.Done(
            toolResult {
                put("count", all.size)
                putJsonArray("templates") {
                    all.take(limit).forEach { template ->
                        addJsonObject {
                            put("id", template.id)
                            put("name", template.name)
                            putJsonArray("exercises") {
                                template.exercises.sortedBy { it.order }.forEach { entry ->
                                    addJsonObject {
                                        put("exercise_id", entry.exercise.id)
                                        put("name", entry.exercise.name)
                                        put("sets", entry.setTargets.size)
                                        entry.targetReps?.let { put("reps", it) }
                                    }
                                }
                            }
                        }
                    }
                }
            },
        )
    }

    private suspend fun listRoutines(): ToolAction {
        val all = plans.getAll().first()
        val activeId = activeRoutine(all, user.preferencesOrDefault().workout.selectedPlanId)?.id
        return ToolAction.Done(
            toolResult {
                putJsonArray("routines") {
                    all.forEach { plan ->
                        addJsonObject {
                            put("id", plan.id)
                            put("name", plan.name)
                            plan.description?.let { put("description", it) }
                            if (plan.id == activeId) put("active", true)
                            if (plan.isArchived) put("archived", true)
                            plan.durationWeeks?.let { put("weeks", it) } ?: put("indefinite", true)
                            if (plan.deloadWeeks.isNotEmpty()) putJsonArray("deload_weeks") { plan.deloadWeeks.sorted().forEach { add(it) } }
                            plan.periodicDeloadEveryWeeks?.let { put("deload_every_weeks", it) }
                            putJsonArray("workouts") {
                                plan.days.forEach { day ->
                                    addJsonObject {
                                        put("position", day.dayNumber)
                                        day.template?.let { put("template_id", it.id) }
                                        put("name", day.template?.name ?: "Empty slot")
                                    }
                                }
                            }
                        }
                    }
                }
            },
        )
    }

    private suspend fun bodyweightHistory(limit: Int): ToolAction {
        val unit = user.preferencesOrDefault().user.weightUnit
        val entries = bodyweight.getHistory().first().sortedByDescending { it.recordedAt }
        return ToolAction.Done(
            toolResult {
                put("unit", unit.label())
                putJsonArray("entries") {
                    entries.take(limit).forEach { entry ->
                        addJsonObject {
                            put("date", entry.recordedAt.localDate(zone()))
                            putWeight("weight", entry.weightKg, unit)
                        }
                    }
                }
            },
        )
    }

    private suspend fun measurementHistory(limit: Int): ToolAction {
        val preferences = user.preferencesOrDefault().user
        val data = measurements.observe().first()
        val names = data.definitions.associate { it.id to it.name }
        return ToolAction.Done(
            toolResult {
                put("length_unit", preferences.heightUnit.label())
                putJsonArray("check_ins") {
                    data.checkIns.sortedByDescending { it.recordedAt }.take(limit).forEach { checkIn ->
                        addJsonObject {
                            put("date", checkIn.recordedAt.localDate(zone()))
                            putWeight("weight", checkIn.weightKg, preferences.weightUnit)
                            putJsonObject("values") {
                                checkIn.values.forEach { value ->
                                    put(names[value.definitionId] ?: value.definitionId, value.valueCm.length(preferences.heightUnit))
                                }
                            }
                        }
                    }
                }
            },
        )
    }
}

internal fun HeightUnit.label(): String = if (this == HeightUnit.IN) "in" else "cm"

private fun Double.length(unit: HeightUnit): Double =
    (cmToDisplayHeight(unit) * LENGTH_DECIMAL_SCALE).roundToLong() / LENGTH_DECIMAL_SCALE
