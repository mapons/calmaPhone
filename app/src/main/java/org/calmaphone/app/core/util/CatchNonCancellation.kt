package org.calmaphone.app.core.util

import android.util.Log
import kotlin.coroutines.cancellation.CancellationException

/**
 * T-172 / I-13: Cancellation-safe exception handling helpers.
 *
 * In Kotlin coroutines, `CancellationException` is used for cooperative cancellation.
 * A plain `catch (e: Exception)` catches `CancellationException`
 * (since it extends `IllegalStateException` -> `RuntimeException` -> `Exception`),
 * which breaks structured concurrency and swallows job cancellation mid-flight.
 *
 * These helpers execute the block and catch any `Exception` EXCEPT `CancellationException`
 * (which is immediately rethrown).
 */
inline fun <T> runCatchingNonCancellation(
    tag: String? = null,
    message: String = "Operation failed",
    block: () -> T
): Result<T> {
    return try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (tag != null) {
            Log.w(tag, message, e)
        }
        Result.failure(e)
    }
}

/**
 * Convenience helper to execute a block and return null on failure, rethrowing CancellationException.
 */
inline fun <T> catchNonCancellation(
    tag: String? = null,
    message: String = "Operation failed",
    block: () -> T
): T? {
    return try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (tag != null) {
            Log.w(tag, message, e)
        }
        null
    }
}

/**
 * Suspend variant of runCatchingNonCancellation.
 */
suspend inline fun <T> runSuspendCatchingNonCancellation(
    tag: String? = null,
    message: String = "Operation failed",
    block: () -> T
): Result<T> {
    return try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (tag != null) {
            Log.w(tag, message, e)
        }
        Result.failure(e)
    }
}

/**
 * Suspend variant of catchNonCancellation.
 */
suspend inline fun <T> catchSuspendNonCancellation(
    tag: String? = null,
    message: String = "Operation failed",
    block: () -> T
): T? {
    return try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (tag != null) {
            Log.w(tag, message, e)
        }
        null
    }
}
