package com.massbim.massvoid.domain.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

class ShizukuBridgeSafetyTest {

    @Test
    fun sanitizeAbsolutePath_rejectsBlankRelativeAndControlChars() {
        assertNull(ShizukuBridge.sanitizeAbsolutePath(""))
        assertNull(ShizukuBridge.sanitizeAbsolutePath("relative/path"))
        assertNull(ShizukuBridge.sanitizeAbsolutePath("/storage/emulated/0/\u0000evil"))
        assertNull(ShizukuBridge.sanitizeAbsolutePath("/storage/emulated/0/\nrm -rf /"))
        assertNotNull(ShizukuBridge.sanitizeAbsolutePath("/storage/emulated/0/Android/data"))
    }

    @Test
    fun singleQuoteShellArg_escapesEmbeddedSingleQuotesAndSpecialChars() {
        val raw = "/storage/emulated/0/dir'name; $(id) \"test\""
        val quoted = ShizukuBridge.singleQuoteShellArg(raw)
        assertEquals("'/storage/emulated/0/dir'\"'\"'name; $(id) \"test\"'", quoted)
    }

    @Test
    fun isValidPackageName_allowsOnlySafeCharacters() {
        assertTrue(ShizukuBridge.isValidPackageName("com.massbim.massvoid"))
        assertTrue(ShizukuBridge.isValidPackageName("org.example_app.v2"))
        assertFalse(ShizukuBridge.isValidPackageName("com.evil;rm -rf /"))
        assertFalse(ShizukuBridge.isValidPackageName("../secret"))
    }

    @Test
    fun awaitProcessResult_reportsNonZeroExitCodeAsFailure() {
        val result = ShizukuBridge.awaitProcessResult(
            process = FakeProcess(exitCode = 1, stdout = "failed\n", waitCompletes = true),
            timeoutSeconds = 2L,
        )
        assertFalse(result.timedOut)
        assertFalse(result.isSuccess)
        assertEquals(1, result.exitCode)
        assertEquals(listOf("failed"), result.outputLines)
    }

    @Test
    fun awaitProcessResult_destroysProcessOnTimeout() {
        val fake = FakeProcess(exitCode = 0, stdout = "", waitCompletes = false)
        val result = ShizukuBridge.awaitProcessResult(
            process = fake,
            timeoutSeconds = 1L,
        )
        assertTrue(result.timedOut)
        assertFalse(result.isSuccess)
        assertTrue(fake.destroyed)
    }

    private class FakeProcess(
        private val exitCode: Int,
        stdout: String,
        private val waitCompletes: Boolean,
    ) : Process() {
        var destroyed: Boolean = false
        private val input = ByteArrayInputStream(stdout.toByteArray(Charsets.UTF_8))

        override fun getOutputStream(): OutputStream = OutputStream.nullOutputStream()
        override fun getInputStream(): InputStream = input
        override fun getErrorStream(): InputStream = ByteArrayInputStream(ByteArray(0))
        override fun waitFor(): Int = exitCode
        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean = waitCompletes
        override fun exitValue(): Int = exitCode
        override fun isAlive(): Boolean = !destroyed && !waitCompletes
        override fun destroy() {
            destroyed = true
        }
        override fun destroyForcibly(): Process {
            destroyed = true
            return this
        }
    }
}
