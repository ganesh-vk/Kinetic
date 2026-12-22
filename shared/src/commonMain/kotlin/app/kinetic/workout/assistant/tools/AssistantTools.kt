package app.kinetic.workout.assistant.tools

import app.kinetic.workout.assistant.ApprovalKind
import app.kinetic.workout.assistant.ApprovalSection
import app.kinetic.workout.assistant.RoutinePreview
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** What a tool decided to do with its arguments. */
internal sealed interface ToolAction {
    data class Done(val output: String) : ToolAction

    /** A write that runs [commit] only after the user approves [summary]. */
    data class NeedsApproval(
        val summary: String,
        val title: String? = null,
        val kind: ApprovalKind = ApprovalKind.Normal,
        val preview: List<ApprovalSection> = emptyList(),
        val routine: RoutinePreview? = null,
        val commit: suspend () -> String,
    ) : ToolAction
}

internal class AssistantTool(
    val spec: ToolSpec,
    /** Short user-facing progress copy, e.g. "Reading history". */
    val label: String,
    val run: suspend (ToolArgs) -> ToolAction,
)

internal class ToolArgumentException(message: String) : IllegalArgumentException(message)

/** Names used by earlier versions, which saved chats still contain and models may repeat. */
private val RENAMED_TOOLS = mapOf("list_plans" to "list_routines")

/** Runs tool calls; bad arguments and storage failures become short error results instead of crashes. */
internal class AssistantTools(tools: List<AssistantTool>) {
    private val byName = tools.associateBy { it.spec.name }

    val specs: List<ToolSpec> = tools.map { it.spec }

    fun label(name: String): String = find(name)?.label ?: "Working"

    private fun find(name: String): AssistantTool? = byName[name] ?: byName[RENAMED_TOOLS[name]]

    suspend fun execute(call: ToolCall, approve: suspend (ToolApproval) -> Boolean): String {
        val tool = find(call.name) ?: return toolError("Unknown tool ${call.name}.")
        val arguments = (if (call.arguments.isBlank()) JsonObject(emptyMap()) else parseJsonObject(call.arguments))
            ?: return toolError("Arguments must be a JSON object.")
        return guarded {
            when (val action = tool.run(ToolArgs(arguments))) {
                is ToolAction.Done -> action.output
                is ToolAction.NeedsApproval ->
                    if (approve(ToolApproval(call.name, action.summary, action.title, action.kind, action.preview, action.routine))) {
                        // Once approved, a write finishes whole even if the run is stopped during it.
                        withContext(NonCancellable) { action.commit() }
                    } else {
                        val declined = listOfNotNull(action.title, action.summary).joinToString(": ")
                        toolError("The user declined: $declined. Nothing was changed.")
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

/**
 * Typed access to model-supplied arguments; invalid values throw [ToolArgumentException]. An explicit null counts as
 * omitted, because some models fill in every optional field. [path] says which nested object an error is about.
 */
internal class ToolArgs(val json: JsonObject, private val path: String = "") {
    fun fail(message: String): Nothing = throw ToolArgumentException(path + message)

    private fun value(name: String): JsonElement? = json[name]?.takeUnless { it is JsonNull }

    /** Blank text counts as omitted too; some models send "" for fields they don't use. */
    fun has(name: String): Boolean = value(name)?.let { it !is JsonPrimitive || !it.isString || it.content.isNotBlank() } ?: false

    fun string(name: String): String? {
        val value = value(name) ?: return null
        val text = (value as? JsonPrimitive)?.takeIf { it.isString } ?: fail("$name must be text.")
        return text.content.trim().ifEmpty { null }
    }

    fun requireString(name: String): String = string(name) ?: fail("$name is required.")

    fun double(name: String): Double? {
        val value = value(name) ?: return null
        val number = (value as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }
        return number ?: fail("$name must be a number.")
    }

    fun requireDouble(name: String): Double = double(name) ?: fail("$name is required.")

    fun int(name: String): Int? = double(name)?.let { value ->
        value.toInt().takeIf { it.toDouble() == value } ?: fail("$name must be a whole number.")
    }

    fun int(name: String, range: IntRange): Int? = int(name)?.also { value ->
        if (value !in range) fail("$name must be between ${range.first} and ${range.last}.")
    }

    fun requireInt(name: String): Int = int(name) ?: fail("$name is required.")

    fun boolean(name: String): Boolean = value(name)?.let { value ->
        (value as? JsonPrimitive)?.booleanOrNull ?: fail("$name must be true or false.")
    } ?: false

    fun <T> choice(name: String, options: Map<String, T>): T? = string(name)?.let { text -> option(name, text, options) }

    fun <T> choices(name: String, options: Map<String, T>): List<T> = array(name).map { element ->
        val text = (element as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim() ?: fail("$name must contain text.")
        option(name, text, options)
    }

    private fun <T> option(name: String, text: String, options: Map<String, T>): T =
        options[text.lowercase()] ?: fail("$name must be one of: ${options.keys.joinToString()}.")

    fun limit(default: Int, max: Int): Int = (int("limit") ?: default).coerceIn(1, max)

    private fun array(name: String): List<JsonElement> {
        val value = value(name) ?: return emptyList()
        return value as? JsonArray ?: fail("$name must be an array.")
    }

    fun ints(name: String): List<Int> = array(name).map { element ->
        (element as? JsonPrimitive)?.intOrNull ?: fail("$name must contain whole numbers.")
    }

    fun objects(name: String): List<ToolArgs> = array(name).mapIndexed { index, element ->
        ToolArgs(element as? JsonObject ?: fail("$name must contain objects."), "$path$name ${index + 1}: ")
    }

    fun child(name: String): ToolArgs? = value(name)?.let { value ->
        ToolArgs(value as? JsonObject ?: fail("$name must be an object."), "$path$name: ")
    }

    /** Fails on arguments [schema] does not define, at any depth, so a misspelled field is never silently dropped. */
    fun requireKnown(schema: JsonObject) {
        val properties = schema["properties"] as? JsonObject ?: return
        json.keys.firstOrNull { it !in properties }?.let { name ->
            fail("Unknown argument $name. Use: ${properties.keys.joinToString()}.")
        }
        properties.forEach { (name, property) ->
            val nested = property as? JsonObject ?: return@forEach
            when {
                !has(name) -> Unit
                nested["items"].let { it is JsonObject && "properties" in it } ->
                    objects(name).forEach { it.requireKnown(nested.getValue("items").jsonObject) }
                "properties" in nested -> child(name)?.requireKnown(nested)
            }
        }
    }

    /** ISO `YYYY-MM-DD` date at the start of that local day. */
    fun dayStart(name: String, zone: TimeZone): Instant? = string(name)?.let { text ->
        val date = try {
            LocalDate.parse(text)
        } catch (ignored: IllegalArgumentException) {
            fail("$name must be a YYYY-MM-DD date.")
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
    parameters(properties.toList(), required)

internal fun parameters(properties: List<Pair<String, JsonObject>>, required: List<String> = emptyList()): JsonObject =
    buildJsonObject {
        put("type", "object")
        putJsonObject("properties") { properties.forEach { (name, schema) -> put(name, schema) } }
        if (required.isNotEmpty()) putJsonArray("required") { required.forEach { add(JsonPrimitive(it)) } }
    }

internal fun stringParam(description: String): JsonObject = typed("string", description)

internal fun numberParam(description: String): JsonObject = typed("number", description)

internal fun integerParam(description: String): JsonObject = typed("integer", description)

internal fun booleanParam(description: String): JsonObject = typed("boolean", description)

internal fun enumParam(values: Collection<String>, description: String? = null): JsonObject = buildJsonObject {
    put("type", "string")
    if (description != null) put("description", description)
    putJsonArray("enum") { values.forEach { add(JsonPrimitive(it)) } }
}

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

/** A tool that saves something: it also rejects arguments its schema does not define. */
internal fun writeTool(
    name: String,
    description: String,
    label: String,
    schema: JsonObject,
    run: suspend (ToolArgs) -> ToolAction,
): AssistantTool = tool(name, description, label, schema) { args ->
    args.requireKnown(schema)
    run(args)
}

internal suspend fun UserUseCases.preferencesOrDefault(): KineticPreferences =
    (getUser() as? AppResult.Success)?.data?.preferences ?: KineticPreferences()
