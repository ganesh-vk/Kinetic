package app.kinetic.workout.ui.screens.assistant

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kinetic.workout.assistant.ChatImage
import app.kinetic.workout.presentation.assistant.AssistantChatScreenModel
import app.kinetic.workout.presentation.assistant.AssistantChatUiState
import app.kinetic.workout.presentation.assistant.ChatActivity
import app.kinetic.workout.presentation.assistant.ChatBubble
import app.kinetic.workout.presentation.assistant.MAX_CHAT_IMAGES
import app.kinetic.workout.presentation.assistant.ToolCallView
import app.kinetic.workout.ui.components.KineticTopAppBar
import app.kinetic.workout.ui.platform.PHOTO_THUMBNAIL_EDGE
import app.kinetic.workout.ui.platform.ResizeForKeyboard
import app.kinetic.workout.ui.platform.rememberChatImageBitmap
import app.kinetic.workout.ui.platform.rememberChatImagePicker
import app.kinetic.workout.ui.screens.assistant.visual.VisualCard
import app.kinetic.workout.ui.screens.assistant.visual.VisualHandlers
import app.kinetic.workout.ui.screens.settings.settingsTextFieldColors
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Add_photo_alternate
import com.composables.icons.materialsymbols.outlined.Arrow_drop_down
import com.composables.icons.materialsymbols.outlined.Build
import com.composables.icons.materialsymbols.outlined.Close
import com.composables.icons.materialsymbols.outlined.Edit_square
import com.composables.icons.materialsymbols.outlined.History
import com.composables.icons.materialsymbols.outlined.Keyboard_arrow_down
import com.composables.icons.materialsymbols.outlined.Keyboard_arrow_up
import com.composables.icons.materialsymbols.outlined.Send
import com.composables.icons.materialsymbols.outlined.Stop

private const val INPUT_MAX_LINES = 5
private const val TOOL_DETAIL_MAX_LINES = 6
private const val DOT_COUNT = 3
private const val DOT_PULSE_MS = 600
private const val DOT_STAGGER_MS = 200
private const val DOT_MIN_ALPHA = 0.3f

@Composable
fun AssistantChatScreen(
    screenModel: AssistantChatScreenModel,
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenHistory: () -> Unit,
    visualHandlers: VisualHandlers,
    modifier: Modifier = Modifier,
) {
    val state by screenModel.state.collectAsState()
    var input by rememberSaveable { mutableStateOf("") }
    var preview by remember { mutableStateOf<ChatImage?>(null) }
    var showModelSwitcher by remember { mutableStateOf(false) }
    val pickImages = rememberChatImagePicker(
        maxItems = MAX_CHAT_IMAGES,
        onImagesPicked = screenModel::addImages,
        onError = screenModel::reportImageError,
    )
    ResizeForKeyboard()

    // The app scaffold already pads for the navigation bar, which the keyboard inset includes.
    Column(modifier = modifier.fillMaxSize().windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars))) {
        KineticTopAppBar(
            title = "Assistant",
            onBack = onBack,
        ) {
            IconButton(onClick = screenModel::newChat, enabled = state.messages.isNotEmpty()) {
                Icon(MaterialSymbols.Outlined.Edit_square, contentDescription = "New chat")
            }
            IconButton(onClick = onOpenHistory) {
                Icon(MaterialSymbols.Outlined.History, contentDescription = "History")
            }
        }
        // The keyboard would leave little room to read what is being approved.
        val focusManager = LocalFocusManager.current
        LaunchedEffect(state.approval?.id) {
            if (state.approval != null) focusManager.clearFocus()
        }
        // The card sits below the transcript so its buttons stay in view; the transcript gives up the height it needs.
        Column(modifier = Modifier.weight(1f)) {
            ChatTranscript(
                state = state,
                onOpenImage = { preview = it },
                visualHandlers = visualHandlers,
                modifier = Modifier.weight(1f),
            )
            state.approval?.let { pending ->
                key(pending.id) {
                    ApprovalCard(
                        approval = pending.request,
                        onApprove = { screenModel.approve(pending.id) },
                        onDecline = { screenModel.decline(pending.id) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
        val modelLabel = state.activeModelPillLabel
        if (modelLabel == null) {
            Button(
                onClick = onOpenModels,
                modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp),
            ) {
                Text("Add a provider")
            }
        } else {
            ChatInput(
                value = input,
                onValueChange = { input = it },
                modelLabel = modelLabel,
                onOpenModels = { showModelSwitcher = true },
                attachments = state.attachments,
                isRunning = state.isRunning,
                onAttach = pickImages,
                onRemoveImage = screenModel::removeImage,
                onSend = {
                    screenModel.send(input)
                    input = ""
                },
                onStop = screenModel::stop,
            )
        }
    }
    if (showModelSwitcher) {
        ModelSwitcherSheet(
            modelGroups = state.modelGroups,
            thinkingLevel = state.thinkingLevel,
            onSelectModel = screenModel::selectModel,
            onSelectThinkingLevel = screenModel::setThinkingLevel,
            onManageProviders = onOpenModels,
            onDismiss = { showModelSwitcher = false },
        )
    }
    preview?.let { image -> ImagePreview(image, onDismiss = { preview = null }) }
}

@Composable
private fun ChatTranscript(
    state: AssistantChatUiState,
    onOpenImage: (ChatImage) -> Unit,
    visualHandlers: VisualHandlers,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val activity = state.activity.takeIf { state.approval == null }
    val extraItems = listOf(
        state.streamingText.isNotEmpty(),
        activity != null,
        state.error != null,
    ).count { it }
    val itemCount = state.messages.size + extraItems

    // Follow new output only while the user is at the bottom; dragging away stops following until they return.
    var following by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.canScrollForward }.collect { canScrollForward -> if (!canScrollForward) following = true }
    }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> following = false
                is DragInteraction.Stop, is DragInteraction.Cancel -> following = !listState.canScrollForward
            }
        }
    }
    val firstScroll = remember { mutableStateOf(true) }
    LaunchedEffect(itemCount, state.approval?.id) {
        if (itemCount == 0 || !following) return@LaunchedEffect
        if (firstScroll.value) {
            firstScroll.value = false
            listState.scrollToItem(itemCount - 1, Int.MAX_VALUE)
        } else {
            listState.animateScrollToItem(itemCount - 1)
        }
    }
    LaunchedEffect(state.streamingText.length) {
        if (state.streamingText.isNotEmpty() && following) listState.scrollToItem(itemCount - 1, Int.MAX_VALUE)
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(
            items = state.messages,
            key = { index, _ -> "message-$index" },
            contentType = { _, message -> if (message.visual == null) "message" else "visual" },
        ) { _, message ->
            val visual = message.visual
            if (visual == null) {
                MessageBubble(message, onOpenImage = onOpenImage)
            } else {
                VisualCard(visual, canSend = !state.isRunning, handlers = visualHandlers)
            }
        }
        if (state.streamingText.isNotEmpty()) {
            // Shares the key of the message it becomes, so finishing the run does not move the list.
            item(key = "message-${state.messages.size}", contentType = "message") {
                MessageBubble(ChatBubble(fromUser = false, text = state.streamingText), onOpenImage = onOpenImage, streaming = true)
            }
        }
        activity?.let { current ->
            item(key = "activity") { ActivityRow(current) }
        }
        state.error?.let { error ->
            item(key = "error") {
                Text(text = error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** The active model in the composer; opens the model list. */
@Composable
private fun ModelPicker(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClickLabel = "Change model", role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(
            MaterialSymbols.Outlined.Arrow_drop_down,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun MessageBubble(message: ChatBubble, onOpenImage: (ChatImage) -> Unit, streaming: Boolean = false) {
    if (!message.fromUser) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (message.text.isNotEmpty()) {
                SelectionContainer {
                    AssistantMarkdown(text = message.text, modifier = Modifier.fillMaxWidth(), streaming = streaming)
                }
            }
            if (message.tools.isNotEmpty()) ToolCalls(message.tools)
        }
        return
    }
    Box(modifier = Modifier.fillMaxWidth().padding(start = 48.dp), contentAlignment = Alignment.CenterEnd) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (message.images.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        message.images.forEach { image ->
                            ChatThumbnail(image, modifier = Modifier.size(88.dp).clickable { onOpenImage(image) })
                        }
                    }
                }
                if (message.text.isNotEmpty()) {
                    SelectionContainer {
                        Text(text = message.text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatThumbnail(image: ChatImage, modifier: Modifier = Modifier) {
    val bitmap by rememberChatImageBitmap(image, maxEdge = PHOTO_THUMBNAIL_EDGE)
    Box(modifier = modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        bitmap?.let {
            Image(it, contentDescription = "Attached image", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun ImagePreview(image: ChatImage, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            val bitmap by rememberChatImageBitmap(image)
            bitmap?.let {
                Image(it, contentDescription = "Attached image", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** A reply's tool calls as one compact row; tapping it shows each call's input and result. */
@Composable
private fun ToolCalls(tools: List<ToolCallView>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val byLabel = tools.groupBy { it.label }
    // A call the assistant went on to correct is not worth alarming anyone about.
    val failed = byLabel.values.any { it.last().failed }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .clickable(onClickLabel = if (expanded) "Hide details" else "Show details") { expanded = !expanded }
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    MaterialSymbols.Outlined.Build,
                    contentDescription = if (failed) "Failed" else null,
                    tint = if (failed) MaterialTheme.colorScheme.error else LocalContentColor.current,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = byLabel.entries.joinToString(" · ") { (label, calls) -> if (calls.size == 1) label else "$label ×${calls.size}" },
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    if (expanded) MaterialSymbols.Outlined.Keyboard_arrow_up else MaterialSymbols.Outlined.Keyboard_arrow_down,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (expanded) {
                Column(
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    tools.forEach { tool -> ToolCallDetails(tool) }
                }
            }
        }
    }
}

@Composable
private fun ToolCallDetails(tool: ToolCallView) {
    val code = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tool.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
            if (tool.failed) {
                Spacer(modifier = Modifier.width(8.dp))
                Text("Failed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
        }
        if (tool.arguments.isNotBlank() && tool.arguments.trim() != "{}") {
            Text(tool.arguments, style = code, maxLines = TOOL_DETAIL_MAX_LINES, overflow = TextOverflow.Ellipsis)
        }
        if (tool.output.isNotEmpty()) {
            Text(tool.output, style = code, maxLines = TOOL_DETAIL_MAX_LINES, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Thinking and tool progress share one compact row at the end of the transcript. */
@Composable
private fun ActivityRow(activity: ChatActivity) {
    val label = when (activity) {
        is ChatActivity.Thinking -> activity.headline ?: "Thinking"
        is ChatActivity.Tool -> activity.label
    }
    Row(modifier = Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        PulsingDots()
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PulsingDots() {
    val transition = rememberInfiniteTransition(label = "thinking")
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(DOT_COUNT) { index ->
            val dotAlpha by transition.animateFloat(
                initialValue = DOT_MIN_ALPHA,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(DOT_PULSE_MS),
                    repeatMode = RepeatMode.Reverse,
                    initialStartOffset = StartOffset(index * DOT_STAGGER_MS),
                ),
                label = "dot",
            )
            Box(modifier = Modifier.size(5.dp).graphicsLayer { alpha = dotAlpha }.background(color, CircleShape))
        }
    }
}

@Composable
private fun ChatInput(
    value: String,
    onValueChange: (String) -> Unit,
    modelLabel: String,
    onOpenModels: () -> Unit,
    attachments: List<ChatImage>,
    isRunning: Boolean,
    onAttach: () -> Unit,
    onRemoveImage: (Int) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (attachments.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                attachments.forEachIndexed { index, image ->
                    Box(modifier = Modifier.size(64.dp)) {
                        ChatThumbnail(image, modifier = Modifier.fillMaxSize())
                        Surface(
                            onClick = { onRemoveImage(index) },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(20.dp),
                        ) {
                            Icon(MaterialSymbols.Outlined.Close, contentDescription = "Remove image", modifier = Modifier.padding(3.dp))
                        }
                    }
                }
            }
        }
        // One rounded composer: message on top, attach / model / send below.
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
        ) {
            Column {
                TextField(
                    value = value,
                    onValueChange = onValueChange,
                    placeholder = { Text("Message") },
                    maxLines = INPUT_MAX_LINES,
                    modifier = Modifier.fillMaxWidth(),
                    colors = settingsTextFieldColors(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onAttach, enabled = attachments.size < MAX_CHAT_IMAGES) {
                        Icon(MaterialSymbols.Outlined.Add_photo_alternate, contentDescription = "Attach image")
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    ModelPicker(modelLabel, onClick = onOpenModels, modifier = Modifier.widthIn(max = 200.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    if (isRunning) {
                        FilledIconButton(onClick = onStop) {
                            Icon(MaterialSymbols.Outlined.Stop, contentDescription = "Stop")
                        }
                    } else {
                        FilledIconButton(onClick = onSend, enabled = value.isNotBlank() || attachments.isNotEmpty()) {
                            Icon(MaterialSymbols.Outlined.Send, contentDescription = "Send")
                        }
                    }
                }
            }
        }
    }
}
