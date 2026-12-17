package app.kinetic.workout.application

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Serializes user-data writes and invalidates writes that were queued before a clear. */
class UserDataWriteCoordinator {
    private val writeMutex = Mutex()
    private val generation = MutableStateFlow(0L)

    fun currentGeneration(): Long = generation.value

    fun isCurrent(token: Long): Boolean = generation.value == token

    suspend fun <T> withWrite(
        token: Long = currentGeneration(),
        block: suspend () -> T,
    ): T = writeMutex.withLock {
        if (!isCurrent(token)) {
            throw StaleUserDataWriteException()
        }
        block()
    }

    suspend fun <T> withClear(block: suspend () -> T): T {
        advanceGeneration()
        return writeMutex.withLock {
            try {
                block()
            } finally {
                // Reject work that started while the clear was waiting or running.
                advanceGeneration()
            }
        }
    }

    private fun advanceGeneration() {
        while (true) {
            val current = generation.value
            if (generation.compareAndSet(current, current + 1)) return
        }
    }
}

class StaleUserDataWriteException : IllegalStateException(
    "User-data write superseded by Clear All",
)
