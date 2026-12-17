package app.kinetic.workout.core.logging

interface Logger {
    fun d(tag: String, message: String)

    fun i(tag: String, message: String)

    fun w(tag: String, message: String, throwable: Throwable? = null)

    fun e(tag: String, message: String, throwable: Throwable? = null)
}

/** Database/decoder exceptions may contain SQL values, notes or photo references. */
fun Logger.repositoryFailure(tag: String, operation: String, error: Throwable) {
    e(tag, "$operation (${error::class.simpleName ?: "Throwable"})")
}
