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
import app.kinetic.workout.assistant.TOOL_ERROR_PREFIX
import app.kinetic.workout.assistant.ToolApproval
import app.kinetic.workout.assistant.ToolCall
import app.kinetic.workout.assistant.resultsAfter
import app.kinetic.workout.assistant.visual.SHOW_TOOL
import app.kinetic.workout.assistant.visual.Visual
import app.kinetic.workout.assistant.visual.modelOutput
import app.kinetic.workout.assistant.visual.shownVisual
import app.kinetic.workout.assistant.withAnsweredCalls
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
import kotlinx.coroutines.withContext

/** Streamed text reaches the screen at most this often. */
const val TEXT_FLUSH_INTERVAL_MS = 50L

const val MAX_CHAT_IMAGES = 4

data class ChatBubble(
    val fromUser: Boolean,
    val text: String,
    val images: List<ChatImage> = emptyList(),
    val tools: List<ToolCallView> = emptyList(),
    /** A visual fills its own bubble, so the list composes it only while it is on screen. */
    val visual: Visual? = null,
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
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val _state = MutableStateFlow(AssistantChatUiState().withSettings(settings.state.value))
    val state: StateFlow<AssistantChatUiState> = _state.asStateFlow()

    /** Full in-memory transcript, including tool items that are not shown. */
    private val transcript = mutableListOf<ChatItem>()

    /** Items the current run has finished; they join [transcript] when it ends. */
    private val runItems = mutableListOf<ChatItem>()

    /** Visuals of the open chat by tool output, so each snapshot is read once and keeps its identity. */
    private val visuals = mutableMapOf<String, Visual?>()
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
            if (_state.value.isRunning) finishRun(runItems.toList(), error = null)
        }
    }

    fun stop() {
        val job = runJob ?: return
        runJob = null
        job.cancel()
        if (!_state.value.isRunning) return
        val partial = (_state.value.streamingText + pendingText).trim()
        val shown = runItems.withAnsweredCalls()
        finishRun(if (partial.isEmpty()) shown else shown + ChatItem.Assistant(partial), error = null)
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
            val loaded = withContext(workDispatcher) { readVisuals(conversation.items) }
            if (chat === target && transcript.isEmpty()) showChat(conversation.id, conversation.items, loaded)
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

    private suspend fun onEvent(event: AgentEvent) {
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
            is AgentEvent.ItemsAdded -> showRunItems(event.items)
            is AgentEvent.Completed -> finishRun(event.items, error = null)
            is AgentEvent.Failed -> finishRun(event.items, error = failureMessage(event.reason))
        }
    }

    /** Moves finished items into the message list in one update, so streamed text never shows twice or jumps. */
    private suspend fun showRunItems(items: List<ChatItem>) {
        flushText()
        runItems += items
        if (items.any { it is ChatItem.ToolResult && it.name == SHOW_TOOL }) visuals += withContext(workDispatcher) { readVisuals(items) }
        val replaced = items.any { it is ChatItem.Assistant }
        _state.update {
            it.copy(
                messages = chatBubbles(transcript + runItems, running = true, visual = ::visualFor),
                streamingText = if (replaced) "" else it.streamingText,
            )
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
        runItems.clear()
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

    private fun showChat(id: String?, items: List<ChatItem>, loadedVisuals: Map<String, Visual?> = emptyMap()) {
        chat = OpenChat(id)
        visuals.clear()
        visuals += loadedVisuals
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

    private fun visibleMessages(): List<ChatBubble> = chatBubbles(transcript, visual = ::visualFor)

    private fun visualFor(output: String): Visual? = visuals.getOrPut(output) { shownVisual(output) }
}

private fun readVisuals(items: List<ChatItem>): Map<String, Visual?> =
    items.filterIsInstance<ChatItem.ToolResult>().filter { it.name == SHOW_TOOL }.associate { it.output to shownVisual(it.output) }

/**
 * Bubbles for [items] in the order they happened: each visual gets its own, other tool results attach to the
 * calls that made them, and tool-only replies join the reply before them, so consecutive tool calls show as one
 * group. While [running], calls still waiting for a result are left out; afterwards they count as failed.
 */
fun chatBubbles(
    items: List<ChatItem>,
    running: Boolean = false,
    visual: (output: String) -> Visual? = ::shownVisual,
): List<ChatBubble> {
    val bubbles = mutableListOf<ChatBubble>()
    items.forEachIndexed { index, item ->
        when (item) {
            is ChatItem.User -> bubbles += ChatBubble(fromUser = true, text = item.text, images = item.images)
            is ChatItem.Assistant -> {
                if (item.text.isNotBlank()) bubbles += ChatBubble(fromUser = false, text = item.text)
                val results = if (item.toolCalls.isEmpty()) emptyList() else items.resultsAfter(index)
                item.toolCalls.forEach { call ->
                    val result = results.firstOrNull { it.callId == call.id }
                    val shown = result?.takeIf { it.name == SHOW_TOOL }?.let { visual(it.output) }
                    when {
                        shown != null -> {
                            bubbles.dropFailedShows()
                            bubbles += ChatBubble(fromUser = false, text = "", visual = shown)
                        }
                        result != null || !running -> bubbles.addTool(toolCallView(call, result))
                    }
                }
            }
            is ChatItem.ToolResult -> Unit
        }
    }
    return bubbles
}

private fun toolCallView(call: ToolCall, result: ChatItem.ToolResult?): ToolCallView = ToolCallView(
    label = toolLabel(call.name),
    failed = result == null || result.output.startsWith(TOOL_ERROR_PREFIX),
    arguments = call.arguments,
    output = result?.modelOutput().orEmpty(),
)

/** Once a visual appears, the rejected attempts right before it are only noise. */
private fun MutableList<ChatBubble>.dropFailedShows() {
    val previous = lastOrNull() ?: return
    val kept = previous.tools.filterNot { it.failed && it.label == toolLabel(SHOW_TOOL) }
    if (kept.size == previous.tools.size) return
    if (kept.isEmpty() && previous.text.isEmpty()) removeAt(lastIndex) else this[lastIndex] = previous.copy(tools = kept)
}

private fun MutableList<ChatBubble>.addTool(tool: ToolCallView) {
    val previous = lastOrNull()
    if (previous == null || previous.fromUser || previous.visual != null) {
        add(ChatBubble(fromUser = false, text = "", tools = listOf(tool)))
    } else {
        this[lastIndex] = previous.copy(tools = previous.tools + tool)
    }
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
