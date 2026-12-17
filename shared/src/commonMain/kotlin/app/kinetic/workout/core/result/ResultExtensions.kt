package app.kinetic.workout.core.result

import kotlinx.coroutines.CancellationException

suspend inline fun <T> runCatchingCancellable(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        Result.failure(error)
    }

inline fun <T, R> AppResult<T>.fold(onSuccess: (T) -> R, onError: (DomainError) -> R): R =
    when (this) {
        is AppResult.Success -> onSuccess(data)
        is AppResult.Error -> onError(error)
    }

inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R> =
    when (this) {
        is AppResult.Success -> AppResult.Success(transform(data))
        is AppResult.Error -> AppResult.Error(error)
    }

fun <T> AppResult<T>.getOrThrow(): T =
    when (this) {
        is AppResult.Success -> data
        is AppResult.Error -> error("AppResult.Error: $error")
    }

inline fun <T> AppResult<T>.onSuccess(action: (T) -> Unit): AppResult<T> {
    if (this is AppResult.Success) action(data)
    return this
}

inline fun <T> AppResult<T>.onError(action: (DomainError) -> Unit): AppResult<T> {
    if (this is AppResult.Error) action(error)
    return this
}
