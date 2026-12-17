package app.kinetic.workout.data.coordination

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.coroutines.test.runTest
import kotlin.test.assertIs
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.application.StaleUserDataWriteException

class UserDataWriteCoordinatorTest {
    @Test
    fun `write queued before clear is rejected after generation advances`() = runTest {
        val coordinator = UserDataWriteCoordinator()
        val writeStarted = CompletableDeferred<Unit>()
        val releaseWrite = CompletableDeferred<Unit>()

        val activeWrite = launch {
            coordinator.withWrite {
                writeStarted.complete(Unit)
                releaseWrite.await()
            }
        }
        writeStarted.await()

        val queuedFailure = CompletableDeferred<Throwable?>()
        val queuedWrite = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                coordinator.withWrite { Unit }
                queuedFailure.complete(null)
            } catch (error: Throwable) {
                queuedFailure.complete(error)
            }
        }
        val clear = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withClear { Unit }
        }

        releaseWrite.complete(Unit)
        activeWrite.join()
        clear.join()
        queuedWrite.join()

        assertIs<StaleUserDataWriteException>(queuedFailure.await())
    }

    @Test
    fun `cancellation while waiting is not converted to stale write`() = runTest {
        val coordinator = UserDataWriteCoordinator()
        val releaseWrite = CompletableDeferred<Unit>()
        val activeWrite = launch {
            coordinator.withWrite {
                releaseWrite.await()
            }
        }
        yield()

        val cancelledWrite = async(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withWrite { Unit }
        }
        cancelledWrite.cancel()

        assertFailsWith<CancellationException> {
            cancelledWrite.await()
        }
        releaseWrite.complete(Unit)
        activeWrite.join()
    }

    @Test
    fun `write started during clear is rejected after clear completes`() = runTest {
        val coordinator = UserDataWriteCoordinator()
        val clearStarted = CompletableDeferred<Unit>()
        val releaseClear = CompletableDeferred<Unit>()
        val clear = launch(start = CoroutineStart.UNDISPATCHED) {
            coordinator.withClear {
                clearStarted.complete(Unit)
                releaseClear.await()
            }
        }
        clearStarted.await()

        val queuedFailure = CompletableDeferred<Throwable?>()
        val queuedWrite = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                coordinator.withWrite { Unit }
                queuedFailure.complete(null)
            } catch (error: Throwable) {
                queuedFailure.complete(error)
            }
        }
        releaseClear.complete(Unit)
        clear.join()
        queuedWrite.join()

        assertIs<StaleUserDataWriteException>(queuedFailure.await())
        coordinator.withWrite { Unit }
    }

    @Test
    fun `write started during failed clear is rejected`() = runTest {
        val coordinator = UserDataWriteCoordinator()
        val clearStarted = CompletableDeferred<Unit>()
        val releaseClear = CompletableDeferred<Unit>()
        val clearFailure = CompletableDeferred<Throwable?>()
        val clear = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                coordinator.withClear {
                    clearStarted.complete(Unit)
                    releaseClear.await()
                    error("clear failed")
                }
                clearFailure.complete(null)
            } catch (error: Throwable) {
                clearFailure.complete(error)
            }
        }
        clearStarted.await()

        val queuedFailure = CompletableDeferred<Throwable?>()
        val queuedWrite = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                coordinator.withWrite { Unit }
                queuedFailure.complete(null)
            } catch (error: Throwable) {
                queuedFailure.complete(error)
            }
        }
        releaseClear.complete(Unit)
        clear.join()
        queuedWrite.join()

        assertIs<IllegalStateException>(clearFailure.await())
        assertIs<StaleUserDataWriteException>(queuedFailure.await())
        coordinator.withWrite { Unit }
    }
}
