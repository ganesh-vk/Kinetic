package app.kinetic.workout.core.logging

class IosLogger : Logger {
    override fun d(tag: String, message: String) {
        println("[$tag] DEBUG: $message")
    }

    override fun i(tag: String, message: String) {
        println("[$tag] INFO: $message")
    }

    override fun w(tag: String, message: String, throwable: Throwable?) {
        println("[$tag] WARN: $message")
        throwable?.let { println("[$tag] ${it.stackTraceToString()}") }
    }

    override fun e(tag: String, message: String, throwable: Throwable?) {
        println("[$tag] ERROR: $message")
        throwable?.let { println("[$tag] ${it.stackTraceToString()}") }
    }
}
