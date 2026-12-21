package app.kinetic.workout.presentation.assistant

import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.assistant.AgentEvent
import app.kinetic.workout.assistant.AssistantFailure
import app.kinetic.workout.assistant.ChatItem
import app.kinetic.workout.assistant.Conversation
import app.kinetic.workout.assistant.ToolApproval
import app.kinetic.workout.assistant.ToolCall
import app.kinetic.workout.assistant.visual.Visual
import app.kinetic.workout.assistant.visual.VisualAction
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.repository.WorkoutPlanRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.plan.CreatePlanUseCase
import app.kinetic.workout.domain.usecase.plan.DeletePlanUseCase
import app.kinetic.workout.domain.usecase.plan.GetAllPlansUseCase
import app.kinetic.workout.domain.usecase.plan.GetPlanByIdUseCase
import app.kinetic.workout.domain.usecase.plan.UpdatePlanUseCase
import app.kinetic.workout.domain.usecase.session.CompleteSessionUseCase
import app.kinetic.workout.domain.usecase.session.DeleteSessionUseCase
import app.kinetic.workout.domain.usecase.session.GetActiveSessionUseCase
import app.kinetic.workout.domain.usecase.session.GetHistoryUseCase
import app.kinetic.workout.domain.usecase.session.GetSessionByIdUseCase
import app.kinetic.workout.domain.usecase.session.LogSetUseCase
import app.kinetic.workout.domain.usecase.session.ObserveActiveSessionUseCase
import app.kinetic.workout.domain.usecase.session.StartSessionUseCase
import app.kinetic.workout.domain.usecase.session.UpdateExerciseNotesUseCase
import app.kinetic.workout.domain.usecase.session.UpdateSessionUseCase
import app.kinetic.workout.domain.usecase.template.CreateTemplateUseCase
import app.kinetic.workout.domain.usecase.template.DeleteTemplateUseCase
import app.kinetic.workout.domain.usecase.template.GetAllTemplatesUseCase
import app.kinetic.workout.domain.usecase.template.GetTemplateByIdUseCase
import app.kinetic.workout.domain.usecase.template.UpdateTemplateUseCase
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class AssistantVisualsTest {
    @BeforeTest
    fun setup() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun shown(id: String, title: String) =
        ChatItem.ToolResult(id, "show", "{\"shown\":true}\n{\"title\":\"$title\",\"rows\":[[{\"type\":\"stat\",\"label\":\"A\",\"value\":\"1\"}]]}")

    private val showA = ToolCall("a", "show", "{}")
    private val search = ToolCall("s", "search_exercises", "{}")
    private val log = ToolCall("l", "log_set", "{}")
    private val firstReply = ChatItem.Assistant("Here is A.", listOf(search, showA))
    private val found = ChatItem.ToolResult("s", "search_exercises", "[1]")

    private fun session(agent: FakeAssistantAgent, conversations: FakeAssistantConversations) =
        AssistantChatSession(agent, FakeAssistantSettings(metaReady), conversations, workDispatcher = Dispatchers.Main)

    /** One line per bubble: text, tool labels or visual title. */
    private fun AssistantChatSession.outline(): List<String> = state.value.messages.map { bubble ->
        listOfNotNull(bubble.text.ifEmpty { null }, bubble.tools.joinToString { it.label }.ifEmpty { null }, bubble.visual?.let { "<${it.title}>" }).joinToString("|")
    }

    @Test
    fun `visuals show in order while the run continues and stay the same afterwards and when reopened`() = runTest {
        val conversations = FakeAssistantConversations()
        val gate = CompletableDeferred<Unit>()
        val items = listOf(firstReply, found, shown("a", "A"), ChatItem.Assistant("After."))
        val agent = FakeAssistantAgent { _ ->
            emit(AgentEvent.TextDelta("Here is A."))
            emit(AgentEvent.ItemsAdded(listOf(firstReply)))
            emit(AgentEvent.ToolRunning("Searching exercises"))
            emit(AgentEvent.ItemsAdded(listOf(found)))
            emit(AgentEvent.ItemsAdded(listOf(shown("a", "A"))))
            emit(AgentEvent.TextDelta("After."))
            gate.await()
            emit(AgentEvent.Completed(items))
        }
        val session = session(agent, conversations)
        session.send("Show A")
        advanceUntilIdle()

        assertTrue(session.state.value.isRunning)
        assertEquals(listOf("Show A", "Here is A.|Search exercises", "<A>"), session.outline())
        assertEquals("After.", session.state.value.streamingText)
        val live = session.state.value.messages.last().visual

        gate.complete(Unit)
        advanceUntilIdle()
        val expected = listOf("Show A", "Here is A.|Search exercises", "<A>", "After.")
        assertEquals(expected, session.outline())
        assertSame(live, session.state.value.messages[2].visual)
        assertEquals(listOf(ChatItem.User("Show A")) + items, conversations.stored.single().items)

        val reopened = session(FakeAssistantAgent(), conversations)
        reopened.open("chat-1")
        advanceUntilIdle()
        assertEquals(expected, reopened.outline())
    }

    @Test
    fun `stop keeps shown visuals and text and answers the calls it cut off`() = runTest {
        val conversations = FakeAssistantConversations()
        val reply = ChatItem.Assistant("Here is A.", listOf(showA, log))
        val agent = FakeAssistantAgent { _ ->
            emit(AgentEvent.TextDelta("Here is A."))
            emit(AgentEvent.ItemsAdded(listOf(reply)))
            emit(AgentEvent.ItemsAdded(listOf(shown("a", "A"))))
            emit(AgentEvent.ToolRunning("Logging set"))
            awaitCancellation()
        }
        val session = session(agent, conversations)
        session.send("Go")
        advanceUntilIdle()
        assertEquals(listOf("Go", "Here is A.", "<A>"), session.outline())

        session.stop()
        advanceUntilIdle()

        assertEquals(listOf("Go", "Here is A.", "<A>", "Log set"), session.outline())
        assertTrue(session.state.value.messages.last().tools.single().failed)
        val saved = conversations.stored.single().items
        assertEquals(listOf("a", "l"), saved.filterIsInstance<ChatItem.ToolResult>().map { it.callId })

        // The next run starts clean: nothing from the stopped one is added twice.
        agent.script = { _ -> emit(AgentEvent.Completed(listOf(ChatItem.Assistant("Ok")))) }
        session.send("Next")
        advanceUntilIdle()
        assertEquals(saved + ChatItem.User("Next"), agent.histories.last())
        assertEquals(listOf("Next", "Ok"), session.outline().takeLast(2))
    }

    @Test
    fun `stopping mid-sentence after a visual keeps both once`() = runTest {
        val agent = FakeAssistantAgent { _ ->
            emit(AgentEvent.TextDelta("Here is A."))
            emit(AgentEvent.ItemsAdded(listOf(ChatItem.Assistant("Here is A.", listOf(showA)))))
            emit(AgentEvent.ItemsAdded(listOf(shown("a", "A"))))
            emit(AgentEvent.TextDelta("And th"))
            awaitCancellation()
        }
        val session = session(agent, FakeAssistantConversations())
        session.send("Go")
        advanceUntilIdle()
        session.stop()

        assertEquals(listOf("Go", "Here is A.", "<A>", "And th"), session.outline())
    }

    @Test
    fun `failure keeps what was shown`() = runTest {
        val items = listOf(ChatItem.Assistant("", listOf(showA)), shown("a", "A"), ChatItem.Assistant("Par"))
        val agent = FakeAssistantAgent { _ ->
            emit(AgentEvent.ItemsAdded(items.take(1)))
            emit(AgentEvent.ItemsAdded(items.subList(1, 2)))
            emit(AgentEvent.TextDelta("Par"))
            emit(AgentEvent.Failed(AssistantFailure.Network, items))
        }
        val session = session(agent, FakeAssistantConversations())
        session.send("Go")
        advanceUntilIdle()

        assertEquals(listOf("Go", "<A>", "Par"), session.outline())
        assertEquals("No connection", session.state.value.error)
    }

    @Test
    fun `failed or unreadable visuals stay in the tools row without the snapshot`() {
        fun tool(output: String) = chatBubbles(listOf(ChatItem.Assistant("", listOf(showA)), ChatItem.ToolResult("a", "show", output))).single().tools.single()

        val failed = tool("{\"error\":\"No data\"}")
        assertTrue(failed.failed)
        assertEquals("Show", failed.label)
        val unreadable = tool("{\"shown\":true}\n{\"title\":")
        assertFalse(unreadable.failed)
        assertEquals("{\"shown\":true}", unreadable.output)
    }

    @Test
    fun `rejected attempts disappear once the visual is shown`() {
        val items = listOf(
            ChatItem.Assistant("", listOf(search, showA)), found, ChatItem.ToolResult("a", "show", "{\"error\":\"Bad\"}"),
            ChatItem.Assistant("", listOf(showA)), ChatItem.ToolResult("a", "show", "{}"),
        )
        val visual = Visual("A", emptyList())
        val bubbles = chatBubbles(items) { output -> visual.takeIf { output == "{}" } }

        assertEquals(listOf("Search exercises"), bubbles.first().tools.map { it.label })
        assertEquals(listOf(null, visual), bubbles.map { it.visual })
    }

    @Test
    fun `an old chat without visuals opens unchanged`() = runTest {
        val old = listOf(ChatItem.User("Hi"), ChatItem.Assistant("", listOf(search)), found, ChatItem.Assistant("Hello"))
        val session = session(FakeAssistantAgent(), FakeAssistantConversations(listOf(Conversation("old", "Hi", old))))
        session.open("old")
        advanceUntilIdle()

        assertEquals(listOf("Hi", "Search exercises", "Hello"), session.outline())
        assertEquals(old, session.history)
    }

    @Test
    fun `an approval during a run keeps earlier visuals on screen`() = runTest {
        val agent = FakeAssistantAgent { approve ->
            emit(AgentEvent.ItemsAdded(listOf(ChatItem.Assistant("", listOf(showA, log)))))
            emit(AgentEvent.ItemsAdded(listOf(shown("a", "A"))))
            approve(ToolApproval("log_set", "Log set"))
        }
        val session = session(agent, FakeAssistantConversations())
        session.send("Go")
        advanceUntilIdle()

        assertEquals(listOf("Go", "<A>"), session.outline())
        assertEquals("Log set", session.state.value.approval?.request?.summary)
        session.stop()
        assertNull(session.state.value.approval)
    }

    @Test
    fun `buttons check their target and never start a second workout`() = runTest {
        val sessions = FakeStarts()
        val actions = VisualActions(templateUseCases(FakeTemplateLookup), planUseCases(FakePlanLookup), sessionUseCases(sessions), UserDataWriteCoordinator())

        assertEquals(VisualActionResult.Send("Hi"), actions.run(VisualAction.Send("Hi")))
        assertEquals(VisualActionResult.OpenTemplate("t1"), actions.run(VisualAction.OpenTemplate("t1")))
        assertEquals(VisualActionResult.OpenRoutine("r1"), actions.run(VisualAction.OpenRoutine("r1")))
        assertIs<VisualActionResult.Refused>(actions.run(VisualAction.OpenTemplate("gone")))
        assertIs<VisualActionResult.Refused>(actions.run(VisualAction.OpenRoutine("gone")))
        assertIs<VisualActionResult.Refused>(actions.run(VisualAction.StartTemplate("gone")))
        assertTrue(sessions.started.isEmpty())

        assertEquals(VisualActionResult.OpenActiveWorkout, actions.run(VisualAction.StartTemplate("t1")))
        assertEquals(VisualActionResult.Refused("Finish or discard the current workout first."), actions.run(VisualAction.StartTemplate("t1")))
        assertEquals(listOf<Pair<String?, String>>("t1" to "Push"), sessions.started)
    }
}

private fun templateUseCases(repository: WorkoutTemplateRepository) = TemplateUseCases(
    GetAllTemplatesUseCase(repository), GetTemplateByIdUseCase(repository), CreateTemplateUseCase(repository),
    UpdateTemplateUseCase(repository), DeleteTemplateUseCase(repository),
)

private fun planUseCases(repository: WorkoutPlanRepository) = PlanUseCases(
    GetAllPlansUseCase(repository), GetPlanByIdUseCase(repository), CreatePlanUseCase(repository), UpdatePlanUseCase(repository), DeletePlanUseCase(repository),
)

private fun sessionUseCases(repository: WorkoutSessionRepository) = SessionUseCases(
    StartSessionUseCase(repository), LogSetUseCase(repository), CompleteSessionUseCase(repository), GetActiveSessionUseCase(repository),
    GetSessionByIdUseCase(repository), ObserveActiveSessionUseCase(repository), GetHistoryUseCase(repository), DeleteSessionUseCase(repository),
    UpdateExerciseNotesUseCase(repository), UpdateSessionUseCase(repository),
)

private fun unused(): Nothing = error("Not used by visual buttons.")

private object FakeTemplateLookup : WorkoutTemplateRepository {
    override fun getAllTemplates(): Flow<List<WorkoutTemplate>> = unused()
    override suspend fun getTemplateById(id: String): AppResult<WorkoutTemplate> =
        if (id == "t1") AppResult.Success(WorkoutTemplate("t1", "Push")) else AppResult.Error(DomainError.TemplateError.NotFound)
    override suspend fun createTemplate(template: WorkoutTemplate): AppResult<Unit> = unused()
    override suspend fun updateTemplate(template: WorkoutTemplate): AppResult<Unit> = unused()
    override suspend fun deleteTemplate(id: String): AppResult<Unit> = unused()
}

private object FakePlanLookup : WorkoutPlanRepository {
    override fun getAllPlans(): Flow<List<WorkoutPlan>> = unused()
    override suspend fun getPlanById(id: String): AppResult<WorkoutPlan> =
        if (id == "r1") AppResult.Success(WorkoutPlan("r1", "Strength")) else AppResult.Error(DomainError.StorageError)
    override suspend fun createPlan(plan: WorkoutPlan): AppResult<Unit> = unused()
    override suspend fun updatePlan(plan: WorkoutPlan): AppResult<Unit> = unused()
    override suspend fun deletePlan(id: String): AppResult<Unit> = unused()
}

/** Refuses a second start, as storage does. */
private class FakeStarts : WorkoutSessionRepository {
    val started = mutableListOf<Pair<String?, String>>()

    override suspend fun startSession(templateId: String?, name: String, description: String?, startedAt: Instant?, planId: String?): AppResult<WorkoutSession> {
        if (started.isNotEmpty()) return AppResult.Error(DomainError.SessionError.AlreadyActive)
        started += templateId to name
        return AppResult.Success(WorkoutSession(sessionId = "s", name = name, startedAt = Instant.fromEpochMilliseconds(0)))
    }

    override suspend fun getActiveSession(): WorkoutSession? = null
    override suspend fun getSessionById(sessionId: String) = unused()
    override fun observeActiveSession(): Flow<WorkoutSession?> = flowOf(null)
    override fun observeHistory(filter: HistoryFilter): Flow<List<WorkoutSession>> = unused()
    override suspend fun logSet(sessionId: String, exerciseOrder: Int, set: RecordedSet) = unused()
    override suspend fun deleteSet(sessionId: String, exerciseOrder: Int, setOrder: Int) = unused()
    override suspend fun completeSession(sessionId: String, endedAt: Instant?) = unused()
    override suspend fun updateSession(session: WorkoutSession) = unused()
    override suspend fun importCompletedSessions(sessions: List<WorkoutSession>) = unused()
    override suspend fun importCompletedSessionsAndTemplates(sessions: List<WorkoutSession>, templates: List<WorkoutTemplate>) = unused()
    override suspend fun deleteSession(sessionId: String) = unused()
    override suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSet> = unused()
    override suspend fun addExerciseToSession(sessionId: String, exerciseId: String, order: Int) = unused()
    override suspend fun swapExerciseInSession(sessionId: String, oldExerciseOrder: Int, newExerciseId: String) = unused()
    override suspend fun reorderExercises(sessionId: String, sessionExerciseIds: List<Long>) = unused()
    override suspend fun updateExerciseNotes(sessionId: String, exerciseOrder: Int, notes: String?) = unused()
    override suspend fun getLastExerciseNotes(exerciseId: String): String? = unused()
}
