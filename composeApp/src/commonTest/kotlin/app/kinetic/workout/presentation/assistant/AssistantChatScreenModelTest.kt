package app.kinetic.workout.presentation.assistant

import app.kinetic.workout.assistant.AgentEvent
import app.kinetic.workout.assistant.ApprovalKind
import app.kinetic.workout.assistant.AssistantFailure
import app.kinetic.workout.assistant.AssistantState
import app.kinetic.workout.assistant.ChatImage
import app.kinetic.workout.assistant.ChatItem
import app.kinetic.workout.assistant.Conversation
import app.kinetic.workout.assistant.ModelRef
import app.kinetic.workout.assistant.ThinkingLevel
import app.kinetic.workout.assistant.ToolApproval
import app.kinetic.workout.assistant.ToolCall
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class AssistantChatScreenModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `send streams text then appends completed items with tool calls as one row`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val toolCall = ToolCall(id = "t1", name = "read_history", arguments = "{}")
        val agent = FakeAssistantAgent { _ ->
            emit(AgentEvent.TextDelta("Two "))
            emit(AgentEvent.ToolRunning("Reading history"))
            gate.await()
            emit(AgentEvent.TextDelta("workouts"))
            emit(
                AgentEvent.Completed(
                    listOf(
                        ChatItem.Assistant("", listOf(toolCall)),
                        ChatItem.ToolResult(callId = "t1", name = "read_history", output = "[]"),
                        ChatItem.Assistant("Two workouts"),
                    ),
                ),
            )
        }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), FakeAssistantConversations())
        advanceUntilIdle()

        model.send("  How many this week?  ")
        advanceUntilIdle()

        assertTrue(model.state.value.isRunning)
        assertEquals("Two ", model.state.value.streamingText)
        assertEquals(ChatActivity.Tool("Reading history"), model.state.value.activity)
        assertEquals(listOf(ChatBubble(fromUser = true, text = "How many this week?")), model.state.value.messages)

        gate.complete(Unit)
        advanceUntilIdle()

        val state = model.state.value
        assertFalse(state.isRunning)
        assertEquals("", state.streamingText)
        assertNull(state.activity)
        assertEquals(
            listOf(
                ChatBubble(true, "How many this week?"),
                ChatBubble(false, "", tools = listOf(ToolCallView("Read history", failed = false, arguments = "{}", output = "[]"))),
                ChatBubble(false, "Two workouts"),
            ),
            state.messages,
        )
        assertEquals(listOf<ChatItem>(ChatItem.User("How many this week?")), agent.histories.single())
        assertEquals(4, model.history.size)
        model.onDispose()
    }

    @Test
    fun `second send passes the full transcript as history`() = runTest {
        val agent = FakeAssistantAgent { _ -> emit(AgentEvent.Completed(listOf(ChatItem.Assistant("Ok")))) }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), FakeAssistantConversations())
        model.send("One")
        advanceUntilIdle()
        model.send("Two")
        advanceUntilIdle()

        assertEquals(
            listOf(ChatItem.User("One"), ChatItem.Assistant("Ok"), ChatItem.User("Two")),
            agent.histories.last(),
        )
        model.onDispose()
    }

    @Test
    fun `approval waits for approve`() = runTest {
        val request = ToolApproval(toolName = "log_bodyweight", summary = "Log bodyweight 80 kg")
        val agent = FakeAssistantAgent { approve ->
            val approved = approve(request)
            emit(AgentEvent.Completed(listOf(ChatItem.Assistant(if (approved) "Logged" else "Skipped"))))
        }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), FakeAssistantConversations())
        model.send("Log 80")
        advanceUntilIdle()

        assertEquals(request, model.state.value.approval?.request)
        assertTrue(model.state.value.isRunning)

        model.approve(requireNotNull(model.state.value.approval).id)
        advanceUntilIdle()

        assertNull(model.state.value.approval)
        assertEquals("Logged", model.state.value.messages.last().text)
        model.onDispose()
    }

    @Test
    fun `approval decline resumes run with false`() = runTest {
        val request = ToolApproval(toolName = "log_bodyweight", summary = "Log bodyweight 80 kg")
        val agent = FakeAssistantAgent { approve ->
            val approved = approve(request)
            emit(AgentEvent.Completed(listOf(ChatItem.Assistant(if (approved) "Logged" else "Skipped"))))
        }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), FakeAssistantConversations())
        model.send("Log 80")
        advanceUntilIdle()

        model.decline(requireNotNull(model.state.value.approval).id)
        advanceUntilIdle()

        assertNull(model.state.value.approval)
        assertEquals("Skipped", model.state.value.messages.last().text)
        model.onDispose()
    }

    @Test
    fun `stop cancels the run and keeps partial text`() = runTest {
        var cancelled = false
        val agent = FakeAssistantAgent { _ ->
            emit(AgentEvent.TextDelta("Partial"))
            try {
                awaitCancellation()
            } finally {
                cancelled = true
            }
        }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), FakeAssistantConversations())
        model.send("Long answer")
        advanceUntilIdle()

        model.stop()
        advanceUntilIdle()

        assertTrue(cancelled)
        assertFalse(model.state.value.isRunning)
        assertNull(model.state.value.error)
        assertEquals(ChatBubble(false, "Partial"), model.state.value.messages.last())

        agent.script = { _ -> emit(AgentEvent.Completed(listOf(ChatItem.Assistant("Done")))) }
        model.send("Again")
        advanceUntilIdle()
        assertEquals("Done", model.state.value.messages.last().text)
        model.onDispose()
    }

    @Test
    fun `a repeated tap never answers the next approval`() = runTest {
        val answers = mutableListOf<Boolean>()
        val agent = FakeAssistantAgent { approve ->
            answers += approve(ToolApproval("delete_template", "Push", "Delete template", ApprovalKind.Destructive))
            answers += approve(ToolApproval("delete_template", "Pull", "Delete template", ApprovalKind.Destructive))
            emit(AgentEvent.Completed(listOf(ChatItem.Assistant("Done"))))
        }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), FakeAssistantConversations())
        model.send("Delete both")
        advanceUntilIdle()

        val first = requireNotNull(model.state.value.approval)
        model.approve(first.id)
        model.approve(first.id)
        advanceUntilIdle()
        model.approve(first.id)
        advanceUntilIdle()

        val second = requireNotNull(model.state.value.approval)
        assertEquals("Pull", second.request.summary)
        assertEquals(listOf(true), answers)

        model.decline(second.id)
        advanceUntilIdle()
        assertEquals(listOf(true, false), answers)
        model.onDispose()
    }

    @Test
    fun `stop and new chat never approve and a late tap does nothing`() = runTest {
        for (leave in listOf(AssistantChatScreenModel::stop, AssistantChatScreenModel::newChat)) {
            var approved = false
            val agent = FakeAssistantAgent { approve ->
                approved = approve(ToolApproval("delete_routine", "PPL", "Delete routine", ApprovalKind.Destructive))
            }
            val model = chatModel(agent, FakeAssistantSettings(metaReady), FakeAssistantConversations())
            model.send("Delete it")
            advanceUntilIdle()
            val id = requireNotNull(model.state.value.approval).id

            leave(model)
            model.approve(id)
            advanceUntilIdle()

            assertFalse(approved)
            assertNull(model.state.value.approval)
            model.onDispose()
        }
    }

    @Test
    fun `tool labels read naturally and old names still work`() {
        assertEquals(
            listOf("Create routine", "Delete template", "Template", "Routines", "Routines"),
            listOf("create_routine", "delete_template", "get_template", "list_routines", "list_plans").map(::toolLabel),
        )
    }

    @Test
    fun `stop while awaiting approval clears the card`() = runTest {
        val agent = FakeAssistantAgent { approve ->
            approve(ToolApproval("log_bodyweight", "Log bodyweight 80 kg"))
            emit(AgentEvent.Completed(emptyList()))
        }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), FakeAssistantConversations())
        model.send("Log 80")
        advanceUntilIdle()

        model.stop()
        advanceUntilIdle()

        assertNull(model.state.value.approval)
        assertFalse(model.state.value.isRunning)
        model.onDispose()
    }

    @Test
    fun `failure appends completed items and maps message`() = runTest {
        val agent = FakeAssistantAgent { _ ->
            emit(AgentEvent.Failed(AssistantFailure.Unauthorized, listOf(ChatItem.Assistant("Partial answer"))))
        }
        val customModel = chatModel(agent, FakeAssistantSettings(customReady), FakeAssistantConversations())
        customModel.send("Hi")
        advanceUntilIdle()

        assertEquals("API key rejected", customModel.state.value.error)
        assertEquals("Partial answer", customModel.state.value.messages.last().text)
        assertFalse(customModel.state.value.isRunning)
        customModel.onDispose()
    }

    @Test
    fun `failure messages are short`() {
        assertEquals("No connection", chatFailureMessage(AssistantFailure.Network))
        assertEquals("Usage limit reached", chatFailureMessage(AssistantFailure.UsageLimit))
        assertEquals("Rate limited", chatFailureMessage(AssistantFailure.Provider("Rate limited")))
        assertNull(chatFailureMessage(AssistantFailure.Cancelled))
    }

    @Test
    fun `send is ignored without a model`() = runTest {
        val agent = FakeAssistantAgent { _ -> emit(AgentEvent.Completed(emptyList())) }
        val model = chatModel(agent, FakeAssistantSettings(AssistantState(enabled = true)), FakeAssistantConversations())
        advanceUntilIdle()

        assertNull(model.state.value.activeModelLabel)
        model.send("Hi")
        advanceUntilIdle()

        assertTrue(agent.histories.isEmpty())
        assertTrue(model.state.value.messages.isEmpty())
        model.onDispose()
    }

    @Test
    fun `active model label follows settings`() = runTest {
        val settings = FakeAssistantSettings(metaReady)
        val model = chatModel(FakeAssistantAgent(), settings, FakeAssistantConversations())
        advanceUntilIdle()
        assertEquals("Muse", model.state.value.activeModelLabel)

        settings.state.value = customReady
        advanceUntilIdle()
        assertEquals("openai/gpt-5", model.state.value.activeModelLabel)
        model.onDispose()
    }

    @Test
    fun `a new session starts on an empty unsaved chat and saved chats stay in history`() = runTest {
        val toolCall = ToolCall(id = "t1", name = "get_history", arguments = "{}")
        val items = listOf(
            ChatItem.User("Hi"),
            ChatItem.Assistant("", listOf(toolCall)),
            ChatItem.ToolResult(callId = "t1", name = "get_history", output = "[]"),
            ChatItem.Assistant("Hello"),
        )
        val conversations = FakeAssistantConversations(listOf(Conversation("recent", "Hi", items), Conversation("older", "Old", emptyList())))
        val agent = FakeAssistantAgent { _ -> emit(AgentEvent.Completed(listOf(ChatItem.Assistant("Ok")))) }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), conversations)
        advanceUntilIdle()

        assertTrue(model.state.value.messages.isEmpty())
        assertTrue(model.history.isEmpty())
        assertEquals(listOf("recent", "older"), model.summaries.value.map { it.id })
        assertTrue(conversations.saves.isEmpty())

        model.open("recent")
        advanceUntilIdle()
        model.send("More")
        advanceUntilIdle()

        assertEquals(items + ChatItem.User("More"), agent.histories.single())
        assertEquals("recent", conversations.saves.last().first)
        model.onDispose()
    }

    @Test
    fun `tool calls join the reply before them and report failures`() {
        val search = ToolCall(id = "a", name = "search_exercises", arguments = "{\"query\":\"squat\"}")
        val records = ToolCall(id = "b", name = "get_personal_records", arguments = "{}")
        val log = ToolCall(id = "c", name = "log_set", arguments = "{}")
        val bubbles = chatBubbles(
            listOf(
                ChatItem.User("Squat PR?"),
                ChatItem.Assistant("Checking.", listOf(search)),
                ChatItem.ToolResult(callId = "a", name = "search_exercises", output = "[1]"),
                ChatItem.Assistant("", listOf(records, log)),
                ChatItem.ToolResult(callId = "b", name = "get_personal_records", output = "{\"error\":\"Could not read\"}"),
                ChatItem.Assistant("Done"),
            ),
        )

        assertEquals(
            listOf(
                ChatBubble(true, "Squat PR?"),
                ChatBubble(
                    false,
                    "Checking.",
                    tools = listOf(
                        ToolCallView("Search exercises", failed = false, arguments = "{\"query\":\"squat\"}", output = "[1]"),
                        ToolCallView("Personal records", failed = true, arguments = "{}", output = "{\"error\":\"Could not read\"}"),
                        ToolCallView("Log set", failed = true, arguments = "{}", output = ""),
                    ),
                ),
                ChatBubble(false, "Done"),
            ),
            bubbles,
        )
    }

    @Test
    fun `send saves the user message at once and the reply when the run ends`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val conversations = FakeAssistantConversations()
        val agent = FakeAssistantAgent { _ ->
            gate.await()
            emit(AgentEvent.Completed(listOf(ChatItem.Assistant("Done"))))
        }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), conversations)
        advanceUntilIdle()

        model.send("Plan my week")
        advanceUntilIdle()
        assertEquals(listOf<Pair<String?, List<ChatItem>>>(null to listOf(ChatItem.User("Plan my week"))), conversations.saves)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("chat-1" to listOf(ChatItem.User("Plan my week"), ChatItem.Assistant("Done")), conversations.saves.last())
        assertEquals(1, conversations.stored.size)
        model.onDispose()
    }

    @Test
    fun `stop and failure save what the transcript holds`() = runTest {
        val conversations = FakeAssistantConversations()
        val agent = FakeAssistantAgent { _ ->
            emit(AgentEvent.TextDelta("Partial"))
            awaitCancellation()
        }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), conversations)
        model.send("Long answer")
        advanceUntilIdle()
        model.stop()
        advanceUntilIdle()
        assertEquals(listOf(ChatItem.User("Long answer"), ChatItem.Assistant("Partial")), conversations.stored.single().items)

        agent.script = { _ -> emit(AgentEvent.Failed(AssistantFailure.Network, listOf(ChatItem.Assistant("Half")))) }
        model.send("Again")
        advanceUntilIdle()
        assertEquals(ChatItem.Assistant("Half"), conversations.stored.single().items.last())
        model.onDispose()
    }

    @Test
    fun `new chat starts empty and is not saved until a message is sent`() = runTest {
        val conversations = FakeAssistantConversations(listOf(Conversation("recent", "Hi", listOf(ChatItem.User("Hi")))))
        val agent = FakeAssistantAgent { _ -> emit(AgentEvent.Completed(listOf(ChatItem.Assistant("Ok")))) }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), conversations)
        advanceUntilIdle()

        model.newChat()
        advanceUntilIdle()
        assertTrue(model.state.value.messages.isEmpty())
        assertTrue(conversations.saves.isEmpty())

        model.send("Fresh")
        advanceUntilIdle()
        assertEquals(listOf<ChatItem>(ChatItem.User("Fresh")), agent.histories.single())
        assertEquals(listOf("chat-1", "recent"), conversations.stored.map { it.id })
        model.onDispose()
    }

    @Test
    fun `open shows a saved conversation and later saves update it`() = runTest {
        val conversations = FakeAssistantConversations(
            listOf(
                Conversation("recent", "Recent", listOf(ChatItem.User("Recent"))),
                Conversation("older", "Older", listOf(ChatItem.User("Older"), ChatItem.Assistant("Reply"))),
            ),
        )
        val agent = FakeAssistantAgent { _ -> emit(AgentEvent.Completed(listOf(ChatItem.Assistant("Ok")))) }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), conversations)
        advanceUntilIdle()

        model.open("older")
        advanceUntilIdle()
        assertEquals(listOf(ChatBubble(true, "Older"), ChatBubble(false, "Reply")), model.state.value.messages)
        assertTrue(conversations.saves.isEmpty())

        model.send("Next")
        advanceUntilIdle()
        assertEquals(listOf("older"), conversations.saves.map { it.first }.distinct())
        model.onDispose()
    }

    @Test
    fun `deleting the open conversation starts a new chat`() = runTest {
        val conversations = FakeAssistantConversations(
            listOf(
                Conversation("recent", "Recent", listOf(ChatItem.User("Recent"))),
                Conversation("older", "Older", listOf(ChatItem.User("Older"))),
            ),
        )
        val model = chatModel(FakeAssistantAgent(), FakeAssistantSettings(metaReady), conversations)
        model.open("recent")
        advanceUntilIdle()

        model.delete("older")
        advanceUntilIdle()
        assertEquals(listOf(ChatBubble(true, "Recent")), model.state.value.messages)

        model.delete("recent")
        advanceUntilIdle()
        assertTrue(model.state.value.messages.isEmpty())
        assertTrue(model.summaries.value.isEmpty())
        assertTrue(conversations.saves.isEmpty())
        model.onDispose()
    }

    @Test
    fun `delete all clears the history and the open chat`() = runTest {
        val conversations = FakeAssistantConversations(listOf(Conversation("recent", "Recent", listOf(ChatItem.User("Recent")))))
        val model = chatModel(FakeAssistantAgent(), FakeAssistantSettings(metaReady), conversations)
        advanceUntilIdle()

        model.deleteAll()
        advanceUntilIdle()

        assertTrue(model.state.value.messages.isEmpty())
        assertTrue(model.summaries.value.isEmpty())
        model.onDispose()
    }

    @Test
    fun `a run keeps going after the chat screen model is disposed`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val conversations = FakeAssistantConversations()
        val agent = FakeAssistantAgent { _ ->
            emit(AgentEvent.TextDelta("Working"))
            gate.await()
            emit(AgentEvent.Completed(listOf(ChatItem.Assistant("Done"))))
        }
        val session = AssistantChatSession(agent, FakeAssistantSettings(metaReady), conversations, workDispatcher = Dispatchers.Main)
        val first = AssistantChatScreenModel(session)
        first.send("Plan my week")
        advanceUntilIdle()
        first.onDispose()

        gate.complete(Unit)
        advanceUntilIdle()

        val reopened = AssistantChatScreenModel(session)
        assertFalse(reopened.state.value.isRunning)
        assertEquals(ChatBubble(false, "Done"), reopened.state.value.messages.last())
        assertEquals(listOf(ChatItem.User("Plan my week"), ChatItem.Assistant("Done")), conversations.stored.single().items)
        reopened.onDispose()
    }

    @Test
    fun `a pending approval waits in the session and shows when the chat reopens`() = runTest {
        val request = ToolApproval(toolName = "log_bodyweight", summary = "Log bodyweight 80 kg")
        val agent = FakeAssistantAgent { approve ->
            val approved = approve(request)
            emit(AgentEvent.Completed(listOf(ChatItem.Assistant(if (approved) "Logged" else "Skipped"))))
        }
        val session = AssistantChatSession(agent, FakeAssistantSettings(metaReady), FakeAssistantConversations(), workDispatcher = Dispatchers.Main)
        val first = AssistantChatScreenModel(session)
        first.send("Log 80")
        advanceUntilIdle()
        first.onDispose()
        advanceUntilIdle()

        val reopened = AssistantChatScreenModel(session)
        assertEquals(request, reopened.state.value.approval?.request)
        reopened.approve(requireNotNull(reopened.state.value.approval).id)
        advanceUntilIdle()
        assertEquals("Logged", reopened.state.value.messages.last().text)
        reopened.onDispose()
    }

    @Test
    fun `text deltas are coalesced before reaching the state`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val agent = FakeAssistantAgent { _ ->
            emit(AgentEvent.TextDelta("Two "))
            emit(AgentEvent.TextDelta("work"))
            emit(AgentEvent.TextDelta("outs"))
            gate.await()
            emit(AgentEvent.Completed(listOf(ChatItem.Assistant("Two workouts"))))
        }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), FakeAssistantConversations())
        advanceUntilIdle()

        model.send("How many?")
        runCurrent()
        assertEquals("", model.state.value.streamingText)
        assertEquals(ChatActivity.Thinking(), model.state.value.activity)

        advanceTimeBy(TEXT_FLUSH_INTERVAL_MS + 1)
        assertEquals("Two workouts", model.state.value.streamingText)
        assertNull(model.state.value.activity)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("Two workouts", model.state.value.messages.last().text)
        model.onDispose()
    }

    @Test
    fun `stop keeps text that has not been shown yet`() = runTest {
        val agent = FakeAssistantAgent { _ ->
            emit(AgentEvent.TextDelta("Partial"))
            awaitCancellation()
        }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), FakeAssistantConversations())
        model.send("Long answer")
        runCurrent()
        assertEquals("", model.state.value.streamingText)

        model.stop()
        advanceUntilIdle()
        assertEquals(ChatBubble(false, "Partial"), model.state.value.messages.last())
        model.onDispose()
    }

    @Test
    fun `thinking shows until text arrives and tools share the activity row`() = runTest {
        val thinking = CompletableDeferred<Unit>()
        val tool = CompletableDeferred<Unit>()
        val nextRound = CompletableDeferred<Unit>()
        val agent = FakeAssistantAgent { _ ->
            emit(AgentEvent.Thinking())
            emit(AgentEvent.Thinking("**Checking history**\n\nLooking at recent sessions"))
            thinking.await()
            emit(AgentEvent.ToolRunning("Reading history"))
            tool.await()
            emit(AgentEvent.Thinking())
            nextRound.await()
            emit(AgentEvent.TextDelta("Done"))
            awaitCancellation()
        }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), FakeAssistantConversations())
        model.send("Hi")
        runCurrent()
        assertEquals(ChatActivity.Thinking("Checking history"), model.state.value.activity)

        thinking.complete(Unit)
        runCurrent()
        assertEquals(ChatActivity.Tool("Reading history"), model.state.value.activity)

        tool.complete(Unit)
        runCurrent()
        assertEquals(ChatActivity.Thinking(), model.state.value.activity)

        nextRound.complete(Unit)
        advanceTimeBy(TEXT_FLUSH_INTERVAL_MS + 1)
        assertNull(model.state.value.activity)
        assertEquals("Done", model.state.value.streamingText)

        model.stop()
        advanceUntilIdle()
        assertNull(model.state.value.activity)
        model.onDispose()
    }

    @Test
    fun `thinking headline prefers a leading bold heading then the last line`() {
        assertEquals("Checking history", thinkingHeadline("**Checking history**\n\nLooking at sessions"))
        assertEquals("Second line", thinkingHeadline("First line\nSecond line\n\n"))
        assertNull(thinkingHeadline("   "))
    }

    @Test
    fun `attachments are limited, removable and sent with the message`() = runTest {
        val agent = FakeAssistantAgent { _ -> emit(AgentEvent.Completed(listOf(ChatItem.Assistant("Nice form")))) }
        val conversations = FakeAssistantConversations()
        val model = chatModel(agent, FakeAssistantSettings(metaReady), conversations)
        advanceUntilIdle()
        val images = (1..MAX_CHAT_IMAGES + 1).map { ChatImage("image/jpeg", byteArrayOf(it.toByte())) }

        model.addImages(images)
        assertEquals(images.take(MAX_CHAT_IMAGES), model.state.value.attachments)

        model.removeImage(0)
        assertEquals(images.subList(1, MAX_CHAT_IMAGES), model.state.value.attachments)

        model.send("  ")
        advanceUntilIdle()

        val sent = ChatItem.User("", images.subList(1, MAX_CHAT_IMAGES))
        assertEquals(listOf<ChatItem>(sent), agent.histories.single())
        assertTrue(model.state.value.attachments.isEmpty())
        assertEquals(ChatBubble(true, "", images.subList(1, MAX_CHAT_IMAGES)), model.state.value.messages.first())
        assertEquals(sent, conversations.stored.single().items.first())
        model.onDispose()
    }

    @Test
    fun `send without text or images is ignored`() = runTest {
        val agent = FakeAssistantAgent { _ -> emit(AgentEvent.Completed(emptyList())) }
        val model = chatModel(agent, FakeAssistantSettings(metaReady), FakeAssistantConversations())
        model.send("   ")
        advanceUntilIdle()
        assertTrue(agent.histories.isEmpty())
        model.onDispose()
    }

    @Test
    fun `model switcher exposes grouped models, selects models and updates thinking level`() = runTest {
        val settings = FakeAssistantSettings(customReady.copy(providers = customReady.providers + metaReady.providers))
        val model = chatModel(FakeAssistantAgent(), settings, FakeAssistantConversations())
        advanceUntilIdle()

        assertEquals(listOf("OpenRouter", "Meta"), model.state.value.modelGroups.map { it.title })
        assertEquals("openai/gpt-5", model.state.value.activeModelPillLabel)

        model.selectModel(ModelRef.Provider("p2", "muse"))
        advanceUntilIdle()
        assertEquals(ModelRef.Provider("p2", "muse"), model.state.value.activeModel)
        assertEquals("Muse", model.state.value.activeModelPillLabel)
        assertTrue(model.state.value.modelGroups.last().models.single().selected)

        model.setThinkingLevel(ThinkingLevel.High)
        advanceUntilIdle()
        assertEquals(ThinkingLevel.High, model.state.value.thinkingLevel)
        assertEquals("Muse · High", model.state.value.activeModelPillLabel)
        model.onDispose()
    }
}

private fun chatModel(
    agent: FakeAssistantAgent,
    settings: FakeAssistantSettings,
    conversations: FakeAssistantConversations,
) = AssistantChatScreenModel(AssistantChatSession(agent, settings, conversations, workDispatcher = Dispatchers.Main))
