package io.github.illiadol.scramblelock.security

import android.os.SystemClock

/**
 * Short-lived owner session. It lives in memory only and is cleared when the app goes to the
 * background or the screen turns off. While it is valid, Permuta accepts changes to locks.
 */
object AuthSession {
    const val TIMEOUT_MS = 60_000L

    @Volatile
    private var expiresAt: Long = 0L

    @Synchronized
    fun start(now: Long = SystemClock.elapsedRealtime()) {
        expiresAt = now + TIMEOUT_MS
    }

    @Synchronized
    fun valid(now: Long = SystemClock.elapsedRealtime()): Boolean = expiresAt > now

    @Synchronized
    fun clear() {
        expiresAt = 0L
    }
}
