package de.mm20.launcher2.ktx

import kotlin.coroutines.cancellation.CancellationException

inline fun <T> Result<T>.orRunCatching(block: () -> T): Result<T> = this.fold(
    onSuccess = { this },
    onFailure = {
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            // Never swallow cancellation into a failure Result: it would
            // break structured concurrency for suspending callers.
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }
)
