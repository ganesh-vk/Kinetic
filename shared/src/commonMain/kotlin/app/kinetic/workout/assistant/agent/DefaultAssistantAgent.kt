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
import app.kinetic.workout.assistant.tools.AssistantTools
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Model calls per run; a run still calling tools after this many rounds stops with a failure. */
internal const val MAX_TOOL_ROUNDS = 8

/** The date and units come last so everything before them stays the same between requests and can be cached. */
internal fun assistantInstructions(today: LocalDate, units: String): String = """
    You are the training assistant in Kinetic, a workout tracker.
    Base anything about the user's training, exercises, templates, routines or body on tool results. Never invent data; if a lookup finds nothing, say so.
    A template is one workout. A routine is an ordered list of workouts, done in order at the user's own pace.
    When the user asks to add, change or delete something, look up what you need and call the tool. The app then shows an approval card, so don't ask for confirmation in text. Delete items with one call each. If the user declines, don't try again unless they ask.
    Keep replies short and practical. Prefer the show tool for trends, comparisons, routines and anything spatial; answer simple questions in plain text.
    Today is $today. $units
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
        model.stream(instructions, history + items, tools.specs).collect { event ->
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
        if (failed != null) return AgentEvent.Failed(failed, items.toList())
        items += ChatItem.Assistant(text.toString(), calls.toList())
        if (calls.isEmpty()) return AgentEvent.Completed(items.toList())
        for (call in calls) {
            emit(AgentEvent.ToolRunning(tools.label(call.name)))
            items += ChatItem.ToolResult(call.id, call.name, tools.execute(call, approve))
        }
        return null
    }
}
