package io.github.illiadol.scramblelock

import io.github.illiadol.scramblelock.lock.LockoutEngine
import io.github.illiadol.scramblelock.lock.LockoutPolicy
import io.github.illiadol.scramblelock.lock.LockoutRecord
import io.github.illiadol.scramblelock.lock.LockoutStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockoutPolicyTest {
    private class FakeStorage : LockoutStorage {
        val records = mutableMapOf<String, LockoutRecord>()
        var writes = 0
        override fun read(lockId: String): LockoutRecord? = records[lockId]
        override fun write(lockId: String, record: LockoutRecord) {
            writes += 1
            records[lockId] = record
        }
        override fun remove(lockId: String) {
            records.remove(lockId)
        }
    }

    private class Clock(var now: Long = 0L)

    @Test
    fun firstWrongCodesHaveNoDelay() {
        for (attempts in 0 until LockoutPolicy.FREE_ATTEMPTS) {
            assertNull(LockoutPolicy.lockoutSeconds(attempts))
        }
    }

    @Test
    fun delayGrowsWithMoreWrongCodes() {
        assertEquals(30L, LockoutPolicy.lockoutSeconds(5))
        assertEquals(30L, LockoutPolicy.lockoutSeconds(6))
        assertEquals(60L, LockoutPolicy.lockoutSeconds(7))
        assertEquals(60L, LockoutPolicy.lockoutSeconds(8))
        assertEquals(300L, LockoutPolicy.lockoutSeconds(9))
        assertEquals(300L, LockoutPolicy.lockoutSeconds(11))
        assertEquals(900L, LockoutPolicy.lockoutSeconds(12))
        assertEquals(900L, LockoutPolicy.lockoutSeconds(19))
        assertEquals(3600L, LockoutPolicy.lockoutSeconds(20))
        assertEquals(3600L, LockoutPolicy.lockoutSeconds(29))
        assertEquals(21600L, LockoutPolicy.lockoutSeconds(30))
        assertEquals(21600L, LockoutPolicy.lockoutSeconds(50))
    }

    @Test
    fun attemptIsCountedAndCommittedBeforeVerificationAndPersists() {
        val storage = FakeStorage()
        val clock = Clock(1_000L)
        val engine = LockoutEngine(storage, { clock.now }, { 7 })

        repeat(4) { index ->
            val state = engine.beginAttempt("lock")
            assertEquals(index + 1, state.attempts)
            assertEquals(0L, state.lockedUntil)
            assertEquals(index + 1, storage.read("lock")?.attempts)
        }

        val fifth = engine.beginAttempt("lock")
        assertEquals(5, fifth.attempts)
        assertEquals(31_000L, fifth.lockedUntil)
        // The write happened during beginAttempt, before any verify call.
        assertEquals(5, storage.read("lock")?.attempts)
        assertEquals(31_000L, storage.read("lock")?.lockedUntil)

        // While locked out, a new attempt is refused and not counted.
        val refused = engine.beginAttempt("lock")
        assertEquals(5, refused.attempts)
        assertEquals(31_000L, refused.lockedUntil)

        // A new engine instance (app restart) sees the same saved lockout.
        val restarted = LockoutEngine(storage, { clock.now }, { 7 })
        assertEquals(5, restarted.attempts("lock"))
        assertTrue(restarted.isLockedOut("lock"))
        assertEquals(30_000L, restarted.remainingMs("lock"))

        // Counter is not reset by time passing; only a successful unlock clears it.
        clock.now = 100_000L
        assertFalse(restarted.isLockedOut("lock"))
        assertEquals(5, restarted.attempts("lock"))
        restarted.recordSuccess("lock")
        assertEquals(0, restarted.attempts("lock"))
        assertNull(storage.read("lock"))
    }

    @Test
    fun rebootReappliesFullPenaltyWithNewElapsedClock() {
        val storage = FakeStorage()
        val clock = Clock(10_000L)
        var boot = 3
        val engine = LockoutEngine(storage, { clock.now }, { boot })

        repeat(7) { index ->
            // Wait out each lockout window between tries, as a user must.
            clock.now = 100_000L + index * 200_000L
            engine.beginAttempt("lock")
        }
        val lastAttemptAt = 100_000L + 6 * 200_000L
        assertEquals(7, storage.read("lock")?.attempts)
        assertEquals(lastAttemptAt + 60_000L, storage.read("lock")?.lockedUntil)
        assertEquals(3, storage.read("lock")?.bootCount)

        // Reboot: elapsedRealtime starts near zero again and BOOT_COUNT changed.
        boot = 4
        clock.now = 500L
        val afterReboot = engine.state("lock")
        assertEquals(7, afterReboot.attempts)
        assertEquals(60_500L, afterReboot.lockedUntil)
        assertEquals(4, storage.read("lock")?.bootCount)

        // Only one penalty was applied; reading again does not extend it.
        clock.now = 1_500L
        assertEquals(60_500L, engine.state("lock").lockedUntil)
        assertEquals(59_000L, engine.remainingMs("lock"))
    }

    @Test
    fun rebootWithLongTierReappliesFullHourOrSixHours() {
        val storage = FakeStorage()
        val clock = Clock(1_000L)
        var boot = 1
        val engine = LockoutEngine(storage, { clock.now }, { boot })
        val step = 22_000_000L
        repeat(25) { index ->
            clock.now = 1_000L + (index + 1) * step
            engine.beginAttempt("lock")
        }
        val at25 = 1_000L + 25 * step
        assertEquals(25, storage.read("lock")?.attempts)
        assertEquals(at25 + 3600L * 1000L, storage.read("lock")?.lockedUntil)

        boot = 2
        clock.now = 10L
        val state = engine.state("lock")
        assertEquals(25, state.attempts)
        assertEquals(10L + 3600L * 1000L, state.lockedUntil)

        val storage30 = FakeStorage()
        val clock30 = Clock(1_000L)
        val engine30 = LockoutEngine(storage30, { clock30.now }, { 1 })
        repeat(30) { index ->
            clock30.now = 1_000L + (index + 1) * step
            engine30.beginAttempt("lock")
        }
        val at30 = 1_000L + 30 * step
        assertEquals(30, storage30.read("lock")?.attempts)
        assertEquals(at30 + 21600L * 1000L, storage30.read("lock")?.lockedUntil)
    }

    @Test
    fun clockGoingBackAppliesRebootPenaltyEvenWithoutBootCount() {
        val storage = FakeStorage()
        val clock = Clock(1_000L)
        // Boot count unreadable: always 0.
        val engine = LockoutEngine(storage, { clock.now }, { 0 })
        repeat(5) { index ->
            clock.now = 1_000L + (index + 1) * 10_000L
            engine.beginAttempt("lock")
        }
        val atFifth = 51_000L
        assertEquals(5, storage.read("lock")?.attempts)
        assertEquals(atFifth + 30_000L, storage.read("lock")?.lockedUntil)

        // Reboot: elapsedRealtime restarts near zero; BOOT_COUNT still reads as 0.
        clock.now = 100L
        val state = engine.state("lock")
        assertEquals(5, state.attempts)
        assertEquals(30_100L, state.lockedUntil)
        assertEquals(30_000L, engine.remainingMs("lock"))
        // A second read does not extend the penalty again.
        clock.now = 1_100L
        assertEquals(30_100L, engine.state("lock").lockedUntil)
        assertEquals(29_000L, engine.remainingMs("lock"))
    }

    @Test
    fun remainingTimeIsCappedAndLegacyRecordWithoutWriteTimeIsRepaired() {
        val storage = FakeStorage()
        val clock = Clock(100_000L)
        // Old record from a previous version: no write time, same boot count, deadline far away.
        storage.records["lock"] = LockoutRecord(attempts = 5, lockedUntil = 500_000L, bootCount = 0, writtenAt = 0L)
        val engine = LockoutEngine(storage, { clock.now }, { 0 })
        assertEquals(30_000L, engine.remainingMs("lock"))
        assertEquals(130_000L, storage.read("lock")?.lockedUntil)
        assertEquals(100_000L, storage.read("lock")?.writtenAt)
    }
}
