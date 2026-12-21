package app.kinetic.workout.presentation.assistant

import app.kinetic.workout.assistant.ChatImage
import app.kinetic.workout.assistant.ChatItem
import app.kinetic.workout.assistant.ConversationSummary
import app.kinetic.workout.assistant.ModelRef
import app.kinetic.workout.assistant.ThinkingLevel
import cafe.adriel.voyager.core.model.ScreenModel
import kotlinx.coroutines.flow.StateFlow

/** The chat screen's view of the app-scoped [AssistantChatSession]; disposing it leaves any run going. */
class AssistantChatScreenModel(private val session: AssistantChatSession) : ScreenModel {
    val state: StateFlow<AssistantChatUiState> = session.state

    /** Saved chats, newest first. */
    val summaries: StateFlow<List<ConversationSummary>> = session.summaries

    val history: List<ChatItem> get() = session.history

    fun send(text: String) = session.send(text)

    fun stop() = session.stop()

    fun newChat() = session.newChat()

    fun open(id: String) = session.open(id)

    fun delete(id: String) = session.delete(id)

    fun deleteAll() = session.deleteAll()

    fun approve(id: Long) = session.approve(id)

    fun decline(id: Long) = session.decline(id)

    fun addImages(images: List<ChatImage>) = session.addImages(images)

    fun removeImage(index: Int) = session.removeImage(index)

    fun reportImageError() = session.reportImageError()

    fun selectModel(ref: ModelRef) = session.selectModel(ref)

    fun setThinkingLevel(level: ThinkingLevel) = session.setThinkingLevel(level)
}
