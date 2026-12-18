package com.massbim.massvoid.domain.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateSessionStateTest {

    @Test
    fun `postponing version suppresses prompt only within current process session`() {
        val session = UpdateSessionState()
        assertTrue(session.shouldShowAutoPrompt("v0.5.0"))
        assertNull(session.currentPostponedVersion())

        session.postponeForCurrentSession("v0.5.0")
        assertEquals("0.5.0", session.currentPostponedVersion())
        assertFalse(session.shouldShowAutoPrompt("0.5.0"))
        assertFalse(session.shouldShowAutoPrompt("V0.5.0"))

        // If an even newer release appears during the same session, prompt again.
        assertTrue(session.shouldShowAutoPrompt("v0.6.0"))

        // Simulates closing and restarting the app process with fresh in-memory state.
        val restartedSession = UpdateSessionState()
        assertTrue(restartedSession.shouldShowAutoPrompt("v0.5.0"))
    }
}
