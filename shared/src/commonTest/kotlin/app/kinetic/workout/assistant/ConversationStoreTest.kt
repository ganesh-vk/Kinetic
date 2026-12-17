package app.kinetic.workout.assistant

import app.kinetic.workout.assistant.history.ConversationStore
import app.kinetic.workout.assistant.history.TITLE_MAX_LENGTH
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationStoreTest {
    private var clock = 1_000L

    private fun TestScope.store(files: MemoryConversationFiles = MemoryConversationFiles()) =
        ConversationStore(files, now = { Instant.fromEpochMilliseconds(clock++) }, dispatcher = UnconfinedTestDispatcher(testScheduler))

    private val toolCall = ToolCall(id = "t1", name = "read_history", arguments = "{\"days\":7}")
    private val transcript = listOf(
        ChatItem.User("  How many workouts\nthis week?  "),
        ChatItem.Assistant("", listOf(toolCall)),
        ChatItem.ToolResult(callId = "t1", name = "read_history", output = "[]"),
        ChatItem.Assistant("None yet"),
    )

    @Test
    fun `save creates a conversation that a new store reads back with every item`() = runTest {
        val files = MemoryConversationFiles()
        val id = store(files).save(null, transcript)

        val reopened = store(files)
        assertEquals(listOf(ConversationSummary(id, "How many workouts", Instant.fromEpochMilliseconds(1_000))), reopened.summaries.value)
        assertEquals(Conversation(id, "How many workouts", transcript), reopened.load(id))
        assertEquals(Conversation(id, "How many workouts", transcript), reopened.latest())
    }

    @Test
    fun `images are stored once in their own files and read back`() = runTest {
        val files = MemoryConversationFiles()
        val store = store(files)
        val photo = ChatImage("image/jpeg", byteArrayOf(1, 2, 3))
        val chart = ChatImage("image/png", byteArrayOf(4, 5))
        val first = listOf(ChatItem.User("Form check", listOf(photo, chart)), ChatItem.Assistant("Looks good"))
        val id = store.save(null, first)
        store.save(id, first + ChatItem.User("And this?", listOf(photo)))

        assertEquals(2, files.imageWrites.size)
        assertEquals(2, files.images.getValue(id).size)
        assertEquals(first + ChatItem.User("And this?", listOf(photo)), store(files).load(id)?.items)

        store.save(id, listOf(ChatItem.User("Form check", listOf(chart))))
        assertEquals(1, files.images.getValue(id).size)
        assertEquals(listOf(ChatItem.User("Form check", listOf(chart))), store.latest()?.items)
    }

    @Test
    fun `conversations saved before images still load`() = runTest {
        val files = MemoryConversationFiles()
        files.files["old"] =
            """{"id":"old","title":"Hi","updatedAt":"2024-01-01T00:00:00Z","items":[{"type":"user","text":"Hi"},{"type":"assistant","text":"Hey"}]}"""

        assertEquals(listOf(ChatItem.User("Hi"), ChatItem.Assistant("Hey")), store(files).load("old")?.items)
    }

    @Test
    fun `deleting conversations deletes their images`() = runTest {
        val files = MemoryConversationFiles()
        val store = store(files)
        val image = ChatImage("image/jpeg", byteArrayOf(1))
        val first = store.save(null, listOf(ChatItem.User("First", listOf(image))))
        val second = store.save(null, listOf(ChatItem.User("Second", listOf(image))))

        store.delete(first)
        assertNull(files.images[first])
        assertEquals(1, files.images.getValue(second).size)

        store.deleteAll()
        assertTrue(files.images.isEmpty())
    }

    @Test
    fun `title is the first user message trimmed to the maximum length`() = runTest {
        val store = store()
        val long = "a".repeat(TITLE_MAX_LENGTH + 10)
        val id = store.save(null, listOf(ChatItem.Assistant("Hi"), ChatItem.User(long), ChatItem.User("Second")))

        assertEquals("a".repeat(TITLE_MAX_LENGTH), store.load(id)?.title)
    }

    @Test
    fun `saving an existing id replaces it and moves it to the top`() = runTest {
        val store = store()
        val first = store.save(null, listOf(ChatItem.User("First")))
        val second = store.save(null, listOf(ChatItem.User("Second")))
        assertEquals(listOf(second, first), store.summaries.value.map { it.id })

        val updated = listOf(ChatItem.User("First"), ChatItem.Assistant("Reply"))
        assertEquals(first, store.save(first, updated))

        assertEquals(listOf(first, second), store.summaries.value.map { it.id })
        assertEquals(updated, store.load(first)?.items)
    }

    @Test
    fun `summaries load newest first`() = runTest {
        val files = MemoryConversationFiles()
        val writer = store(files)
        val old = writer.save(null, listOf(ChatItem.User("Old")))
        val new = writer.save(null, listOf(ChatItem.User("New")))
        writer.save(old, listOf(ChatItem.User("Old"), ChatItem.Assistant("Again")))

        assertEquals(listOf(old, new), store(files).summaries.value.map { it.id })
    }

    @Test
    fun `delete removes one conversation and deleteAll removes every file`() = runTest {
        val files = MemoryConversationFiles()
        val store = store(files)
        val first = store.save(null, listOf(ChatItem.User("First")))
        val second = store.save(null, listOf(ChatItem.User("Second")))
        files.files["corrupt"] = "not json"

        store.delete(first)
        assertEquals(listOf(second), store.summaries.value.map { it.id })
        assertNull(store.load(first))

        store.deleteAll()
        assertTrue(store.summaries.value.isEmpty())
        assertTrue(files.files.isEmpty())
        assertNull(store.latest())
    }

    @Test
    fun `unreadable files are skipped`() = runTest {
        val files = MemoryConversationFiles()
        val id = store(files).save(null, listOf(ChatItem.User("Kept")))
        files.files["corrupt"] = "{\"id\":\"corrupt\""
        files.files["blank"] = ""

        val reopened = store(files)
        assertEquals(listOf(id), reopened.summaries.value.map { it.id })
        assertNull(reopened.load("corrupt"))
    }
}
