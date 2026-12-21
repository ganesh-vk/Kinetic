package app.kinetic.workout.assistant.agent

import app.kinetic.workout.assistant.AgentEvent
import app.kinetic.workout.assistant.AssistantAgent
import app.kinetic.workout.assistant.AssistantFailure
import app.kinetic.workout.assistant.AssistantOutcome
import app.kinetic.workout.assistant.ChatItem
import app.kinetic.workout.assistant.ToolApproval
import app.kinetic.workout.assistant.ToolCall
import app.kinetic.workout.assistant.model.ChatModel
import app.kinetic.workout.assistant.model.ModelEvent
import app.kinetic.workout.assistant.model.ModelResolver
import app.kinetic.workout.assistant.model.parseJsonObject
import app.kinetic.workout.assistant.tools.AssistantTools
import app.kinetic.workout.assistant.tools.toolError
import app.kinetic.workout.assistant.visual.SHOW_TOOL
import app.kinetic.workout.assistant.visual.modelOutput
import app.kinetic.workout.assistant.visual.showArgumentsError
import app.kinetic.workout.assistant.withAnsweredCalls
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Model calls per run; a run still calling tools after this many rounds stops with a failure. */
internal const val MAX_TOOL_ROUNDS = 24

internal fun assistantInstructions(today: LocalDate, units: String): String = """
    You are the assistant inside Kinetic, a workout tracker. Today is $today. $units
    Use the tools to look up the user's workouts, exercises, templates, plans and body data instead of guessing.
    Never invent workouts, sets, weights or records; if the data isn't there, say so.
    Changes happen only through the write tools, and each one waits for the user's approval. If the user declines, don't retry unless asked.
    Keep answers short and practical.
""".trimIndent()

internal class DefaultAssistantAgent(
    private val resolver: ModelResolver,
    private val tools: AssistantTools,
    private val unitsLine: suspend () -> String,
    private val clock: Clock = Clock.System,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : AssistantAgent {
    override fun run(history: List<ChatItem>, approve: suspend (ToolApproval) -> Boolean): Flow<AgentEvent> = flow {
        when (val resolved = resolver.activeModel()) {
            is AssistantOutcome.Failure -> emit(AgentEvent.Failed(resolved.reason, emptyList()))
            is AssistantOutcome.Success -> {
                val instructions = assistantInstructions(clock.now().toLocalDateTime(zone()).date, unitsLine())
                emit(runRounds(resolved.value, instructions, history, approve))
            }
        }
    }

    private suspend fun FlowCollector<AgentEvent>.runRounds(
        model: ChatModel,
        instructions: String,
        history: List<ChatItem>,
        approve: suspend (ToolApproval) -> Boolean,
    ): AgentEvent {
        val items = mutableListOf<ChatItem>()
        repeat(MAX_TOOL_ROUNDS) {
            runRound(model, instructions, history, items, approve)?.let { return it }
        }
        return AgentEvent.Failed(AssistantFailure.Provider("Stopped after too many steps."), items.toList())
    }

    /** Streams one model turn and runs its tool calls in order. Returns the final event, or null to continue. */
    private suspend fun FlowCollector<AgentEvent>.runRound(
        model: ChatModel,
        instructions: String,
        history: List<ChatItem>,
        items: MutableList<ChatItem>,
        approve: suspend (ToolApproval) -> Boolean,
    ): AgentEvent? {
        val text = StringBuilder()
        val calls = mutableListOf<ToolCall>()
        var failure: AssistantFailure? = null
        emit(AgentEvent.Thinking())
        model.stream(instructions, modelHistory(history + items), tools.specs).collect { event ->
            when (event) {
                is ModelEvent.TextDelta -> {
                    text.append(event.text)
                    emit(AgentEvent.TextDelta(event.text))
                }
                is ModelEvent.Reasoning -> emit(AgentEvent.Thinking(event.summary))
                is ModelEvent.ToolCallDone -> calls += event.call
                is ModelEvent.Failed -> failure = event.reason
                ModelEvent.Done -> Unit
            }
        }
        val failed = failure
        if (failed != null) {
            // Keep the text already on screen, but not its calls: they may be incomplete and never ran.
            if (text.isNotBlank()) items += ChatItem.Assistant(text.toString())
            return AgentEvent.Failed(failed, items.toList())
        }
        val reply = ChatItem.Assistant(text.toString(), calls.toList())
        items += reply
        if (calls.isEmpty()) return AgentEvent.Completed(items.toList())
        emit(AgentEvent.ItemsAdded(listOf(reply)))
        for (call in calls) {
            emit(AgentEvent.ToolRunning(tools.label(call.name)))
            val refused = if (call.name == SHOW_TOOL) showArgumentsError(call.arguments) else null
            val result = ChatItem.ToolResult(call.id, call.name, refused?.let(::toolError) ?: tools.execute(call, approve))
            items += result
            emit(AgentEvent.ItemsAdded(listOf(result)))
        }
        return null
    }
}

/**
 * What the model is sent: every call answered with valid JSON arguments, as providers reject anything else, and
 * visuals reduced to their short confirmation.
 */
internal fun modelHistory(items: List<ChatItem>): List<ChatItem> = items.withAnsweredCalls().mapNotNull { item ->
    when (item) {
        is ChatItem.User -> item
        is ChatItem.Assistant -> item.copy(toolCalls = item.toolCalls.map(::withValidArguments)).takeIf { it.text.isNotBlank() || it.toolCalls.isNotEmpty() }
        is ChatItem.ToolResult -> item.copy(output = item.modelOutput())
    }
}

private fun withValidArguments(call: ToolCall): ToolCall {
    val valid = (call.name != SHOW_TOOL || showArgumentsError(call.arguments) == null) && parseJsonObject(call.arguments) != null
    return if (valid) call else call.copy(arguments = "{}")
}
