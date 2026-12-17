package app.kinetic.workout.assistant.tools

import app.kinetic.workout.assistant.ToolApproval
import app.kinetic.workout.assistant.ToolCall
import app.kinetic.workout.assistant.model.ToolSpec
import app.kinetic.workout.assistant.model.parseJsonObject
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** What a tool decided to do with its arguments. */
internal sealed interface ToolAction {
    data class Done(val output: String) : ToolAction

    /** A write that runs [commit] only after the user approves [summary]. */
    data class NeedsApproval(val summary: String, val commit: suspend () -> String) : ToolAction
}

internal class AssistantTool(
    val spec: ToolSpec,
    /** Short user-facing progress copy, e.g. "Reading history". */
    val label: String,
    val run: suspend (ToolArgs) -> ToolAction,
)

internal class ToolArgumentException(message: String) : IllegalArgumentException(message)

/** Runs tool calls; bad arguments and storage failures become short error results instead of crashes. */
internal class AssistantTools(tools: List<AssistantTool>) {
    private val byName = tools.associateBy { it.spec.name }

    val specs: List<ToolSpec> = tools.map { it.spec }

    fun label(name: String): String = byName[name]?.label ?: "Working"

    suspend fun execute(call: ToolCall, approve: suspend (ToolApproval) -> Boolean): String {
        val tool = byName[call.name] ?: return toolError("Unknown tool ${call.name}.")
        val arguments = (if (call.arguments.isBlank()) JsonObject(emptyMap()) else parseJsonObject(call.arguments))
            ?: return toolError("Arguments must be a JSON object.")
        return guarded {
            when (val action = tool.run(ToolArgs(arguments))) {
                is ToolAction.Done -> action.output
                is ToolAction.NeedsApproval ->
                    if (approve(ToolApproval(call.name, action.summary))) {
                        action.commit()
                    } else {
                        toolError("The user declined: ${action.summary}. Nothing was changed.")
                    }
            }
        }
    }

    private suspend fun guarded(block: suspend () -> String): String =
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: ToolArgumentException) {
            toolError(error.message ?: "Invalid arguments.")
        } catch (error: IllegalArgumentException) {
            toolError("Invalid arguments (${error::class.simpleName}).")
        } catch (error: IllegalStateException) {
            // Includes stale writes rejected after Clear All, and storage failures surfaced by repositories.
            toolError("Could not complete this (${error::class.simpleName}). Nothing more was changed.")
        }
}

internal fun toolResult(block: JsonObjectBuilder.() -> Unit): String = buildJsonObject(block).toString()

internal fun toolError(message: String): String = buildJsonObject { put("error", message) }.toString()

internal fun DomainError.toolError(action: String): String = toolError("Could not $action (${this::class.simpleName}).")

/** Typed access to model-supplied arguments; invalid values throw [ToolArgumentException]. */
internal class ToolArgs(private val json: JsonObject) {
    fun string(name: String): String? = (json[name] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.ifEmpty { null }

    fun requireString(name: String): String = string(name) ?: throw ToolArgumentException("$name is required.")

    fun double(name: String): Double? {
        val value = json[name] ?: return null
        val number = (value as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }
        return number ?: throw ToolArgumentException("$name must be a number.")
    }

    fun requireDouble(name: String): Double = double(name) ?: throw ToolArgumentException("$name is required.")

    fun int(name: String): Int? = double(name)?.let { value ->
        value.toInt().takeIf { it.toDouble() == value } ?: throw ToolArgumentException("$name must be a whole number.")
    }

    fun requireInt(name: String): Int = int(name) ?: throw ToolArgumentException("$name is required.")

    fun limit(default: Int, max: Int): Int = (int("limit") ?: default).coerceIn(1, max)

    fun objects(name: String): List<ToolArgs> = (json[name] as? JsonArray).orEmpty().map { element ->
        ToolArgs(element as? JsonObject ?: throw ToolArgumentException("$name must contain objects."))
    }

    /** ISO `YYYY-MM-DD` date at the start of that local day. */
    fun dayStart(name: String, zone: TimeZone): Instant? = string(name)?.let { text ->
        val date = try {
            LocalDate.parse(text)
        } catch (ignored: IllegalArgumentException) {
            throw ToolArgumentException("$name must be a YYYY-MM-DD date.")
        }
        date.atStartOfDayIn(zone)
    }
}

internal fun Instant.localDate(zone: TimeZone): String = toLocalDateTime(zone).date.toString()

internal fun WeightUnit.label(): String = if (this == WeightUnit.LBS) "lb" else "kg"

/** Canonical kilograms as a rounded number in the user's unit. */
internal fun Double.inUnit(unit: WeightUnit): Double = kgToDisplay(unit).toDouble()

internal fun JsonObjectBuilder.putWeight(name: String, kg: Double?, unit: WeightUnit) {
    if (kg != null) put(name, kg.inUnit(unit))
}

/** A compact JSON schema object for tool parameters. */
internal fun parameters(vararg properties: Pair<String, JsonObject>, required: List<String> = emptyList()): JsonObject =
    buildJsonObject {
        put("type", "object")
        putJsonObject("properties") { properties.forEach { (name, schema) -> put(name, schema) } }
        if (required.isNotEmpty()) putJsonArray("required") { required.forEach { add(JsonPrimitive(it)) } }
    }

internal fun stringParam(description: String): JsonObject = typed("string", description)

internal fun numberParam(description: String): JsonObject = typed("number", description)

internal fun integerParam(description: String): JsonObject = typed("integer", description)

internal fun arrayParam(description: String, items: JsonElement): JsonObject = buildJsonObject {
    put("type", "array")
    put("description", description)
    put("items", items)
}

private fun typed(type: String, description: String): JsonObject = buildJsonObject {
    put("type", type)
    put("description", description)
}

internal fun tool(
    name: String,
    description: String,
    label: String,
    schema: JsonObject = parameters(),
    run: suspend (ToolArgs) -> ToolAction,
): AssistantTool = AssistantTool(ToolSpec(name, description, schema), label, run)

internal suspend fun UserUseCases.preferencesOrDefault(): KineticPreferences =
    (getUser() as? AppResult.Success)?.data?.preferences ?: KineticPreferences()
