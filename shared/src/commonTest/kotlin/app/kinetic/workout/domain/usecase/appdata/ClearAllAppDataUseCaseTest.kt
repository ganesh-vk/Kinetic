package app.kinetic.workout.domain.usecase.appdata

import app.kinetic.workout.assistant.ChatItem
import app.kinetic.workout.assistant.MemoryConversationFiles
import app.kinetic.workout.assistant.history.ConversationStore
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.repository.AppDataRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class ClearAllAppDataUseCaseTest {
    private class FakeRepository(private val result: AppResult<Unit>) : AppDataRepository {
        override suspend fun clearAllAppData(): AppResult<Unit> = result
    }

    @Test
    fun `clearing app data also deletes assistant chats`() = runTest {
        val files = MemoryConversationFiles()
        val conversations = ConversationStore(files, dispatcher = UnconfinedTestDispatcher(testScheduler))
        conversations.save(null, listOf(ChatItem.User("Hi")))

        val result = ClearAllAppDataUseCase(FakeRepository(AppResult.Success(Unit)), conversations)()

        assertEquals(AppResult.Success(Unit), result)
        assertTrue(conversations.summaries.value.isEmpty())
        assertTrue(files.files.isEmpty())
    }

    @Test
    fun `chats stay when clearing app data fails`() = runTest {
        val files = MemoryConversationFiles()
        val conversations = ConversationStore(files, dispatcher = UnconfinedTestDispatcher(testScheduler))
        conversations.save(null, listOf(ChatItem.User("Hi")))
        val failure = AppResult.Error(DomainError.DataError.ClearFailed)

        assertEquals(failure, ClearAllAppDataUseCase(FakeRepository(failure), conversations)())
        assertEquals(1, conversations.summaries.value.size)
    }
}
