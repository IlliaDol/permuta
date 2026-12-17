package io.github.illiadol.scramblelock.security

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthSessionTest {
    @After
    fun clearSession() {
        AuthSession.clear()
    }

    @Test
    fun touchExtendsSlidingIdleTimeout() {
        AuthSession.start(now = 1_000L)
        assertTrue(AuthSession.valid(60_999L))
        AuthSession.touch(now = 50_000L)
        assertTrue(AuthSession.valid(109_999L))
        assertFalse(AuthSession.valid(110_000L))
    }

    @Test
    fun touchDoesNotReviveExpiredSession() {
        AuthSession.start(now = 1_000L)
        assertFalse(AuthSession.valid(61_000L))
        AuthSession.touch(now = 61_000L)
        assertFalse(AuthSession.valid(61_000L))
        assertFalse(AuthSession.valid(61_001L))
    }

    @Test
    fun clearEndsSessionImmediately() {
        AuthSession.start(now = 1_000L)
        AuthSession.clear()
        assertFalse(AuthSession.valid(1_000L))
        AuthSession.touch(now = 1_000L)
        assertFalse(AuthSession.valid(1_000L))
    }
}
