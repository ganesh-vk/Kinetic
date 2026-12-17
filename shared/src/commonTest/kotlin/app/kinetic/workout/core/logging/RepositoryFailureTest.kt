package app.kinetic.workout.core.logging

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RepositoryFailureTest {
    @Test
    fun `failure diagnostics include type but never exception content cause or suppressed values`() {
        val logger = RecordingRepositoryLogger()
        val error = IllegalStateException("private note and photo bytes", IllegalArgumentException("secret cause"))
        error.addSuppressed(IllegalArgumentException("secret suppressed"))
        logger.repositoryFailure("Repository", "Failed to save", error)
        assertEquals(listOf("Failed to save (IllegalStateException)"), logger.messages)
        assertNull(logger.throwables.single())
    }
}

class RecordingRepositoryLogger : Logger {
    val messages = mutableListOf<String>()
    val throwables = mutableListOf<Throwable?>()
    override fun d(tag: String, message: String) = Unit
    override fun i(tag: String, message: String) = Unit
    override fun w(tag: String, message: String, throwable: Throwable?) = e(tag, message, throwable)
    override fun e(tag: String, message: String, throwable: Throwable?) {
        messages += message
        throwables += throwable
    }
}
