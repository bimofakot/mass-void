package com.massbim.massvoid.core.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoroutineUtilsTest {

    @Test
    fun `suspendRunCatching returns success result when block succeeds`() = runTest {
        val result = suspendRunCatching {
            delay(10L)
            42
        }

        assertTrue(result.isSuccess)
        assertEquals(42, result.getOrNull())
    }

    @Test
    fun `suspendRunCatching wraps non-cancellation exceptions in failure result`() = runTest {
        val result = suspendRunCatching<String> {
            error("boom")
        }

        assertTrue(result.isFailure)
        assertEquals("boom", result.exceptionOrNull()?.message)
    }

    @Test
    fun `suspendRunCatching rethrows CancellationException and preserves structured cancellation`() = runTest {
        var reachedCatchBranch = false
        val started = CompletableDeferred<Unit>()

        val job = launch {
            val result = suspendRunCatching {
                started.complete(Unit)
                delay(10_000L)
            }
            if (result.isFailure) {
                reachedCatchBranch = true
            }
        }

        started.await()
        job.cancel()
        job.join()

        assertTrue(job.isCancelled)
        assertFalse(reachedCatchBranch)

        var directCancellationThrown = false
        try {
            val _ = suspendRunCatching {
                throw CancellationException("cancelled directly")
            }
        } catch (_: CancellationException) {
            directCancellationThrown = true
        }
        assertTrue(directCancellationThrown)
    }
}
