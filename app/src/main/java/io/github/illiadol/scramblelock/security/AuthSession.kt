package io.github.illiadol.scramblelock.security

import android.os.SystemClock

/**
 * Short-lived owner session. It lives in memory only and is cleared when the app goes to the
 * background or the screen turns off. While the owner keeps interacting with the app,
 * [touch] extends a valid session (sliding idle timeout).
 */
object AuthSession {
    const val TIMEOUT_MS = 60_000L

    @Volatile
    private var expiresAt: Long = 0L

    @Synchronized
    fun start(now: Long = SystemClock.elapsedRealtime()) {
        expiresAt = now + TIMEOUT_MS
    }

    /** Extends a valid session after user interaction. An expired session stays expired. */
    @Synchronized
    fun touch(now: Long = SystemClock.elapsedRealtime()) {
        if (expiresAt > now) expiresAt = now + TIMEOUT_MS
    }

    @Synchronized
    fun valid(now: Long = SystemClock.elapsedRealtime()): Boolean = expiresAt > now

    @Synchronized
    fun clear() {
        expiresAt = 0L
    }
}
