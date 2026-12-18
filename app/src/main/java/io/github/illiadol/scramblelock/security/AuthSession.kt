package io.github.illiadol.scramblelock.security

import android.os.SystemClock

object AuthSession {
    const val TIMEOUT_MS = 60_000L

    @Volatile
    private var expiresAt: Long = 0L

    @Synchronized
    fun start(now: Long = SystemClock.elapsedRealtime()) {
        expiresAt = now + TIMEOUT_MS
    }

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
