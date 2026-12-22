package app.kinetic.workout.assistant

import app.kinetic.workout.assistant.agent.DefaultAssistantAgent
import app.kinetic.workout.assistant.agent.assistantInstructions
import app.kinetic.workout.assistant.agent.MAX_TOOL_ROUNDS
import app.kinetic.workout.assistant.model.ChatModel
import app.kinetic.workout.assistant.model.ModelEvent
import app.kinetic.workout.assistant.model.ModelResolver
import app.kinetic.workout.assistant.model.ToolSpec
import app.kinetic.workout.assistant.tools.AssistantTools
import app.kinetic.workout.assistant.tools.ToolAction
import app.kinetic.workout.assistant.tools.parameters
import app.kinetic.workout.assistant.tools.stringParam
import app.kinetic.workout.assistant.tools.tool
import app.kinetic.workout.assistant.tools.toolResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.put

class AssistantAgentTest {
    /** Plays one scripted round per call; the last round repeats. Records the history each call saw. */
    private class ScriptedModel(private val rounds: List<List<ModelEvent>>) : ChatModel {
        val histories = mutableListOf<List<ChatItem>>()

        override fun stream(instructions: String, history: List<ChatItem>, tools: List<ToolSpec>): Flow<ModelEvent> = flow {
            histories += history
            rounds[minOf(histories.size, rounds.size) - 1].forEach { emit(it) }
        }
    }

    private var committed = false

    private val tools = AssistantTools(
        listOf(
            tool("echo", "Echo text.", "Echoing", parameters("text" to stringParam("Text."))) { args ->
                ToolAction.Done(toolResult { put("echo", args.requireString("text")) })
            },
            tool("log_bodyweight", "Log bodyweight.", "Logging bodyweight") {
                ToolAction.NeedsApproval("Log bodyweight 80 kg") {
                    committed = true
                    toolResult { put("logged", true) }
                }
            },
        ),
    )

    private fun agent(model: ChatModel) = DefaultAssistantAgent(ModelResolver { AssistantOutcome.Success(model) }, tools, { "Weights are in kg." })

    private fun call(name: String, arguments: String = "{}") = ModelEvent.ToolCallDone(ToolCall("call-$name", name, arguments))

    @Test
    fun `only the last line of the instructions varies so the rest can be cached`() {
        val metric = assistantInstructions(LocalDate(2026, 8, 12), "Weights are in kg.").lines()
        val imperial = assistantInstructions(LocalDate(2026, 8, 13), "Weights are in lb.").lines()

        assertEquals(metric.dropLast(1), imperial.dropLast(1))
        assertEquals("Today is 2026-08-12. Weights are in kg.", metric.last())
    }

    @Test
    fun `tool calls run in order and their results feed the next round`() = runTest {
        val model = ScriptedModel(
            listOf(
                listOf(ModelEvent.TextDelta("Let me check."), call("echo", """{"text":"hi"}"""), ModelEvent.Done),
                listOf(ModelEvent.TextDelta("You said hi."), ModelEvent.Done),
            ),
        )

        val events = agent(model).run(listOf(ChatItem.User("Echo hi")), approve = { true }).toList()

        val expectedItems = listOf(
            ChatItem.Assistant("Let me check.", listOf(ToolCall("call-echo", "echo", """{"text":"hi"}"""))),
            ChatItem.ToolResult("call-echo", "echo", """{"echo":"hi"}"""),
            ChatItem.Assistant("You said hi."),
        )
        assertEquals(
            listOf(
                AgentEvent.Thinking(),
                AgentEvent.TextDelta("Let me check."),
                AgentEvent.ItemsAdded(expectedItems.take(1)),
                AgentEvent.ToolRunning("Echoing"),
                AgentEvent.ItemsAdded(expectedItems.subList(1, 2)),
                AgentEvent.Thinking(),
                AgentEvent.TextDelta("You said hi."),
                AgentEvent.Completed(expectedItems),
            ),
            events,
        )
        assertEquals(listOf(ChatItem.User("Echo hi")) + expectedItems.take(2), model.histories[1])
    }

    @Test
    fun `each round starts thinking and reasoning summaries become thinking events`() = runTest {
        val model = ScriptedModel(
            listOf(
                listOf(ModelEvent.Reasoning("Look"), ModelEvent.Reasoning("Looking up"), call("echo", """{"text":"x"}"""), ModelEvent.Done),
                listOf(ModelEvent.Reasoning("Done"), ModelEvent.TextDelta("Ok"), ModelEvent.Done),
            ),
        )

        val events = agent(model).run(emptyList(), approve = { true }).toList()

        assertEquals(
            listOf(
                AgentEvent.Thinking(),
                AgentEvent.Thinking("Look"),
                AgentEvent.Thinking("Looking up"),
                AgentEvent.ToolRunning("Echoing"),
                AgentEvent.Thinking(),
                AgentEvent.Thinking("Done"),
                AgentEvent.TextDelta("Ok"),
            ),
            events.dropLast(1).filterNot { it is AgentEvent.ItemsAdded },
        )
        assertIs<AgentEvent.Completed>(events.last())
    }

    @Test
    fun `writes wait for approval and a decline is reported to the model`() = runTest {
        val model = ScriptedModel(listOf(listOf(call("log_bodyweight"), ModelEvent.Done), listOf(ModelEvent.TextDelta("Okay."), ModelEvent.Done)))
        val approvals = mutableListOf<ToolApproval>()

        val events = agent(model).run(listOf(ChatItem.User("Log 80")), approve = { approvals += it; false }).toList()

        assertEquals(listOf(ToolApproval("log_bodyweight", "Log bodyweight 80 kg")), approvals)
        assertFalse(committed)
        val result = assertIs<AgentEvent.Completed>(events.last()).items.filterIsInstance<ChatItem.ToolResult>().single()
        assertTrue("declined" in result.output)
    }

    @Test
    fun `approved writes commit`() = runTest {
        val model = ScriptedModel(listOf(listOf(call("log_bodyweight"), ModelEvent.Done), listOf(ModelEvent.Done)))

        agent(model).run(emptyList(), approve = { true }).toList()

        assertTrue(committed)
    }

    @Test
    fun `rounds are capped`() = runTest {
        val model = ScriptedModel(listOf(listOf(call("echo", """{"text":"again"}"""), ModelEvent.Done)))

        val last = agent(model).run(emptyList(), approve = { true }).toList().last()

        val failed = assertIs<AgentEvent.Failed>(last)
        assertIs<AssistantFailure.Provider>(failed.reason)
        assertEquals(MAX_TOOL_ROUNDS, model.histories.size)
        assertEquals(MAX_TOOL_ROUNDS * 2, failed.items.size)
    }

    @Test
    fun `a failure keeps the items and text shown before it but not incomplete calls`() = runTest {
        val model = ScriptedModel(
            listOf(
                listOf(call("echo", """{"text":"one"}"""), ModelEvent.Done),
                listOf(ModelEvent.TextDelta("Par"), call("echo", """{"te"""), ModelEvent.Failed(AssistantFailure.Network)),
            ),
        )

        val last = agent(model).run(emptyList(), approve = { true }).toList().last()

        assertEquals(AssistantFailure.Network, assertIs<AgentEvent.Failed>(last).reason)
        assertEquals(3, last.items.size)
        assertEquals(ChatItem.Assistant("Par"), last.items.last())
    }

    @Test
    fun `bad tool arguments and unknown tools become error results`() = runTest {
        val model = ScriptedModel(
            listOf(
                listOf(call("echo", "{}"), call("nope"), call("echo", "not json"), ModelEvent.Done),
                listOf(ModelEvent.Done),
            ),
        )

        val completed = assertIs<AgentEvent.Completed>(agent(model).run(emptyList(), approve = { true }).toList().last())

        val outputs = completed.items.filterIsInstance<ChatItem.ToolResult>().map { it.output }
        assertEquals(3, outputs.size)
        assertTrue(outputs.all { it.startsWith("{\"error\"") }, outputs.toString())
    }

    @Test
    fun `providers only see answered calls, valid arguments and no snapshots`() = runTest {
        val model = ScriptedModel(listOf(listOf(ModelEvent.Done)))
        val shown = ChatItem.ToolResult("b", "show", "{\"shown\":true}\n{\"title\":\"Big\",\"rows\":[]}")
        val history = listOf(
            ChatItem.User("Hi"),
            ChatItem.Assistant("", listOf(ToolCall("a", "echo", "{\"text"), ToolCall("b", "show", "{}"))),
            shown,
            ChatItem.ToolResult("lost", "echo", "{}"),
            ChatItem.Assistant(""),
            ChatItem.User("Again"),
        )

        agent(model).run(history, approve = { true }).toList()

        assertEquals(
            listOf(
                ChatItem.User("Hi"),
                ChatItem.Assistant("", listOf(ToolCall("a", "echo", "{}"), ToolCall("b", "show", "{}"))),
                ChatItem.ToolResult("a", "echo", STOPPED_CALL_OUTPUT),
                shown.copy(output = "{\"shown\":true}"),
                ChatItem.User("Again"),
            ),
            model.histories.single(),
        )
    }

    @Test
    fun `call ids reused between rounds keep their own results`() {
        val items = listOf("one", "two").flatMap {
            listOf(ChatItem.Assistant("", listOf(ToolCall("call_0", "echo", "{}"))), ChatItem.ToolResult("call_0", "echo", it))
        }

        assertEquals(items, items.withAnsweredCalls())
    }

    @Test
    fun `an oversized visual is refused and not sent back`() = runTest {
        val huge = """{"title":"${"x".repeat(30_000)}"}"""
        val model = ScriptedModel(listOf(listOf(call("show", huge), ModelEvent.Done), listOf(ModelEvent.Done)))

        agent(model).run(emptyList(), approve = { true }).toList()

        val (call, result) = model.histories[1]
        assertEquals("{}", assertIs<ChatItem.Assistant>(call).toolCalls.single().arguments)
        assertTrue("Too large" in assertIs<ChatItem.ToolResult>(result).output)
    }

    @Test
    fun `a missing model fails before any request`() = runTest {
        val agent = DefaultAssistantAgent(ModelResolver { AssistantOutcome.Failure(AssistantFailure.NoModel) }, tools, { "" })

        assertEquals(listOf<AgentEvent>(AgentEvent.Failed(AssistantFailure.NoModel, emptyList())), agent.run(emptyList()) { true }.toList())
    }
}
