package app.kinetic.workout.presentation.assistant

import app.kinetic.workout.assistant.AgentEvent
import app.kinetic.workout.assistant.AssistantAgent
import app.kinetic.workout.assistant.AssistantConversations
import app.kinetic.workout.assistant.AssistantFailure
import app.kinetic.workout.assistant.AssistantSettings
import app.kinetic.workout.assistant.AssistantState
import app.kinetic.workout.assistant.ChatImage
import app.kinetic.workout.assistant.ChatItem
import app.kinetic.workout.assistant.ConversationSummary
import app.kinetic.workout.assistant.ModelRef
import app.kinetic.workout.assistant.ThinkingLevel
import app.kinetic.workout.assistant.ToolApproval
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Streamed text reaches the screen at most this often. */
const val TEXT_FLUSH_INTERVAL_MS = 50L

const val MAX_CHAT_IMAGES = 4

data class ChatBubble(
    val fromUser: Boolean,
    val text: String,
    val images: List<ChatImage> = emptyList(),
    val tools: List<ToolCallView> = emptyList(),
)

/** A finished tool call: [label] is short display copy; [arguments] and [output] are the raw JSON. */
data class ToolCallView(val label: String, val failed: Boolean, val arguments: String, val output: String)

/** What the run is doing while nothing visible streams. */
sealed interface ChatActivity {
    /** [headline] is a one-line reasoning summary, when the provider streams one. */
    data class Thinking(val headline: String? = null) : ChatActivity

    data class Tool(val label: String) : ChatActivity
}

/** One approval card. Decisions carry its [id], so a late or repeated tap never answers another request. */
data class PendingApproval(val id: Long, val request: ToolApproval)

data class ModelGroupItem(
    val ref: ModelRef,
    val label: String,
    val selected: Boolean,
)

data class ModelGroup(
    val title: String,
    val models: List<ModelGroupItem>,
)

data class AssistantChatUiState(
    val messages: List<ChatBubble> = emptyList(),
    val streamingText: String = "",
    val activity: ChatActivity? = null,
    val approval: PendingApproval? = null,
    val isRunning: Boolean = false,
    val error: String? = null,
    val activeModelLabel: String? = null,
    val activeModel: ModelRef? = null,
    val thinkingLevel: ThinkingLevel = ThinkingLevel.Default,
    val modelGroups: List<ModelGroup> = emptyList(),
    val attachments: List<ChatImage> = emptyList(),
) {
    val activeModelPillLabel: String?
        get() = activeModelLabel?.let { label ->
            if (thinkingLevel == ThinkingLevel.Default) label else "$label · ${thinkingLevel.label}"
        }
}

/** A chat on screen; [id] is set once saved. Saves already queued for a chat still reach it after another opens. */
private class OpenChat(var id: String?)

/**
 * App-scoped chat: owns the transcript, the running agent job and pending approvals, so a run keeps streaming
 * and saving while the chat screen is closed. Runs stop only on [stop], [newChat] or [open].
 * Each app process starts on a new, unsaved chat; saved chats open from history.
 */
class AssistantChatSession(
    private val agent: AssistantAgent,
    private val settings: AssistantSettings,
    private val conversations: AssistantConversations,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
) {
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val _state = MutableStateFlow(AssistantChatUiState().withSettings(settings.state.value))
    val state: StateFlow<AssistantChatUiState> = _state.asStateFlow()

    /** Full in-memory transcript, including tool items that are not shown. */
    private val transcript = mutableListOf<ChatItem>()
    private var runJob: Job? = null
    private var pendingDecision: CompletableDeferred<Boolean>? = null
    private var lastApprovalId = 0L
    private var chat = OpenChat(id = null)

    /** Text deltas not yet shown; flushed by [flushJob] at most every [TEXT_FLUSH_INTERVAL_MS]. */
    private val pendingText = StringBuilder()
    private var flushJob: Job? = null

    /** Saves and deletes run in order. */
    private val storageLock = Mutex()

    val history: List<ChatItem> get() = transcript.toList()

    /** Saved chats, newest first. */
    val summaries: StateFlow<List<ConversationSummary>> = conversations.summaries

    init {
        scope.launch {
            settings.state.collect { assistant ->
                _state.update { it.withSettings(assistant) }
            }
        }
    }

    fun selectModel(ref: ModelRef) {
        scope.launch { settings.select(ref) }
    }

    fun setThinkingLevel(level: ThinkingLevel) {
        scope.launch { settings.setThinkingLevel(level) }
    }

    fun send(text: String) {
        val message = text.trim()
        val current = _state.value
        if (message.isEmpty() && current.attachments.isEmpty()) return
        if (current.isRunning || current.activeModelLabel == null) return
        transcript += ChatItem.User(message, current.attachments)
        _state.update {
            it.copy(
                messages = visibleMessages(),
                streamingText = "",
                activity = ChatActivity.Thinking(),
                isRunning = true,
                error = null,
                attachments = emptyList(),
            )
        }
        save()
        val snapshot = transcript.toList()
        runJob = scope.launch {
            agent.run(snapshot, ::awaitApproval).collect { event -> onEvent(event) }
            if (_state.value.isRunning) finishRun(emptyList(), error = null)
        }
    }

    fun stop() {
        val job = runJob ?: return
        runJob = null
        job.cancel()
        if (!_state.value.isRunning) return
        val partial = (_state.value.streamingText + pendingText).trim()
        finishRun(if (partial.isEmpty()) emptyList() else listOf(ChatItem.Assistant(partial)), error = null)
    }

    /** Leaves the current chat (stopping any run, which saves it) for an empty, unsaved one. */
    fun newChat() {
        stop()
        showChat(id = null, items = emptyList())
    }

    fun open(id: String) {
        if (id == chat.id) return
        newChat()
        val target = chat
        scope.launch {
            val conversation = conversations.load(id) ?: return@launch
            if (chat === target && transcript.isEmpty()) showChat(conversation.id, conversation.items)
        }
    }

    fun delete(id: String) {
        if (id == chat.id) newChat()
        scope.launch { storageLock.withLock { conversations.delete(id) } }
    }

    fun deleteAll() {
        newChat()
        scope.launch { storageLock.withLock { conversations.deleteAll() } }
    }

    fun approve(id: Long) = resolveApproval(id, approved = true)

    fun decline(id: Long) = resolveApproval(id, approved = false)

    /** Adds picked images to the next message, keeping at most [MAX_CHAT_IMAGES]. */
    fun addImages(images: List<ChatImage>) {
        _state.update { it.copy(attachments = (it.attachments + images).take(MAX_CHAT_IMAGES)) }
    }

    fun removeImage(index: Int) {
        _state.update { current -> current.copy(attachments = current.attachments.filterIndexed { i, _ -> i != index }) }
    }

    fun reportImageError() {
        _state.update { it.copy(error = "Could not add all images") }
    }

    private fun resolveApproval(id: Long, approved: Boolean) {
        if (_state.value.approval?.id == id) pendingDecision?.complete(approved)
    }

    private suspend fun awaitApproval(request: ToolApproval): Boolean {
        flushText()
        val decision = CompletableDeferred<Boolean>()
        val pending = PendingApproval(++lastApprovalId, request)
        pendingDecision = decision
        _state.update { it.copy(approval = pending, activity = null) }
        return try {
            decision.await()
        } finally {
            // A stopped run ends here late; it must not clear a newer request.
            if (pendingDecision === decision) {
                pendingDecision = null
                _state.update { it.copy(approval = null, activity = if (it.isRunning) ChatActivity.Thinking() else null) }
            }
        }
    }

    private fun onEvent(event: AgentEvent) {
        when (event) {
            is AgentEvent.TextDelta -> bufferText(event.text)
            is AgentEvent.Thinking -> {
                flushText()
                _state.update { it.copy(activity = ChatActivity.Thinking(event.summary?.let(::thinkingHeadline))) }
            }
            is AgentEvent.ToolRunning -> {
                flushText()
                _state.update { it.copy(activity = ChatActivity.Tool(event.label)) }
            }
            is AgentEvent.Completed -> finishRun(event.items, error = null)
            is AgentEvent.Failed -> finishRun(event.items, error = failureMessage(event.reason))
        }
    }

    private fun bufferText(text: String) {
        pendingText.append(text)
        if (flushJob != null) return
        flushJob = scope.launch {
            delay(TEXT_FLUSH_INTERVAL_MS)
            flushJob = null
            flushText()
        }
    }

    /** Shows buffered text now; streamed text replaces the thinking or tool row. */
    private fun flushText() {
        flushJob?.cancel()
        flushJob = null
        if (pendingText.isEmpty()) return
        val text = pendingText.toString()
        pendingText.clear()
        _state.update { it.copy(streamingText = it.streamingText + text, activity = null) }
    }

    private fun finishRun(items: List<ChatItem>, error: String?) {
        flushJob?.cancel()
        flushJob = null
        pendingText.clear()
        transcript += items
        _state.update {
            it.copy(
                messages = visibleMessages(),
                streamingText = "",
                activity = null,
                approval = null,
                isRunning = false,
                error = error,
            )
        }
        save()
    }

    private fun showChat(id: String?, items: List<ChatItem>) {
        chat = OpenChat(id)
        transcript.clear()
        transcript += items
        _state.update {
            it.copy(messages = visibleMessages(), streamingText = "", activity = null, approval = null, isRunning = false, error = null)
        }
    }

    /** Saves the whole transcript, tool items included, so a resumed chat keeps its context. Empty chats are not saved. */
    private fun save() {
        val items = transcript.toList()
        if (items.none { it is ChatItem.User }) return
        val target = chat
        scope.launch { storageLock.withLock { target.id = conversations.save(target.id, items) } }
    }

    private fun failureMessage(reason: AssistantFailure): String? =
        chatFailureMessage(reason)

    private fun visibleMessages(): List<ChatBubble> = chatBubbles(transcript)
}

/** Tool errors are JSON objects whose first key is `error`. */
private const val TOOL_ERROR_PREFIX = "{\"error\""

/**
 * Bubbles for [items]: tool results attach to the calls that made them, and tool-only replies join the reply
 * before them, so a run's tool calls show as one group.
 */
fun chatBubbles(items: List<ChatItem>): List<ChatBubble> {
    val outputs = items.filterIsInstance<ChatItem.ToolResult>().associate { it.callId to it.output }
    val bubbles = mutableListOf<ChatBubble>()
    items.forEach { item ->
        when (item) {
            is ChatItem.User -> bubbles += ChatBubble(fromUser = true, text = item.text, images = item.images)
            is ChatItem.Assistant -> {
                val tools = item.toolCalls.map { call ->
                    val output = outputs[call.id]
                    ToolCallView(
                        label = toolLabel(call.name),
                        failed = output == null || output.startsWith(TOOL_ERROR_PREFIX),
                        arguments = call.arguments,
                        output = output.orEmpty(),
                    )
                }
                val previous = bubbles.lastOrNull()
                when {
                    item.text.isNotBlank() -> bubbles += ChatBubble(fromUser = false, text = item.text, tools = tools)
                    tools.isEmpty() -> Unit
                    previous != null && !previous.fromUser -> bubbles[bubbles.lastIndex] = previous.copy(tools = previous.tools + tools)
                    else -> bubbles += ChatBubble(fromUser = false, text = "", tools = tools)
                }
            }
            is ChatItem.ToolResult -> Unit
        }
    }
    return bubbles
}

/** Display name for a tool: `get_personal_records` reads "Personal records", `log_set` reads "Log set". */
fun toolLabel(name: String): String =
    // Saved chats still contain the old name of list_routines.
    (if (name == "list_plans") "list_routines" else name).removePrefix("get_").removePrefix("list_").replace('_', ' ').replaceFirstChar { it.uppercaseChar() }

/** One line for a reasoning summary: its leading `**Heading**` when present, otherwise its last non-blank line. */
fun thinkingHeadline(summary: String): String? {
    val trimmed = summary.trim()
    if (trimmed.startsWith("**")) {
        val heading = trimmed.removePrefix("**").substringBefore("**").trim()
        if (heading.isNotEmpty() && '\n' !in heading) return heading
    }
    return trimmed.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }
}

private fun AssistantChatUiState.withSettings(assistant: AssistantState): AssistantChatUiState = copy(
    activeModelLabel = assistant.activeModelLabel(),
    activeModel = assistant.active,
    thinkingLevel = assistant.thinkingLevel,
    modelGroups = assistant.toModelGroups(),
)

internal fun AssistantState.toModelGroups(): List<ModelGroup> = buildList {
    providers.forEach { provider ->
        if (provider.models.isNotEmpty()) {
            add(
                ModelGroup(
                    title = provider.name,
                    models = provider.models.map { option ->
                        val ref = ModelRef.Provider(provider.id, option.id)
                        ModelGroupItem(ref = ref, label = option.label, selected = ref == active)
                    },
                ),
            )
        }
    }
}
