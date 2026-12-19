package com.massbim.massvoid.core.util

import kotlinx.coroutines.CancellationException

/**
 * Menjalankan [block] dan melempar ulang [CancellationException]
 * agar pembatalan coroutine terstruktur tidak tertelan.
 */
@Suppress("TooGenericExceptionCaught")
suspend inline fun <T> suspendRunCatching(crossinline block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (ce: CancellationException) {
    throw ce
} catch (t: Throwable) {
    Result.failure(t)
}
