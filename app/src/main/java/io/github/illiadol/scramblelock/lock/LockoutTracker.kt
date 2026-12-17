package io.github.illiadol.scramblelock.lock

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/**
 * Delay policy after wrong codes. The first [FREE_ATTEMPTS] wrong codes have no delay.
 * After that the delay grows with each wrong code.
 */
object LockoutPolicy {
    const val FREE_ATTEMPTS = 5

    fun lockoutSeconds(attempts: Int): Long? = when {
        attempts < FREE_ATTEMPTS -> null
        attempts <= 6 -> 30L
        attempts <= 8 -> 60L
        attempts <= 11 -> 300L
        attempts <= 19 -> 900L
        attempts < 30 -> 3600L
        else -> 21600L
    }
}

data class LockoutState(val attempts: Int, val lockedUntil: Long)

/**
 * Saved lockout record for one lock. [lockedUntil] uses elapsedRealtime. [writtenAt] is the
 * elapsedRealtime value when the record was saved; a smaller clock later means the phone
 * rebooted, even if the boot count could not be read.
 */
data class LockoutRecord(
    val attempts: Int,
    val lockedUntil: Long,
    val bootCount: Int,
    val writtenAt: Long = 0L,
)

interface LockoutStorage {
    fun read(lockId: String): LockoutRecord?
    fun write(lockId: String, record: LockoutRecord)
    fun remove(lockId: String)

    class Memory : LockoutStorage {
        private val records = mutableMapOf<String, LockoutRecord>()
        override fun read(lockId: String): LockoutRecord? = records[lockId]
        override fun write(lockId: String, record: LockoutRecord) {
            records[lockId] = record
        }
        override fun remove(lockId: String) {
            records.remove(lockId)
        }
    }
}

/**
 * Persistent wrong-code counter. The attempt is counted and saved before the code is checked.
 * The deadline uses elapsedRealtime, so the boot count and write time are stored with it. After
 * a reboot (boot count changed, elapsed clock went backwards, or the remaining time exceeds the
 * policy maximum) the full penalty for the current attempt count starts again. The remaining
 * time is always capped at the policy maximum. The counter stays until a correct code clears it.
 */
class LockoutEngine(
    private val storage: LockoutStorage,
    private val elapsedRealtime: () -> Long,
    private val bootCount: () -> Int,
) {
    @Synchronized
    fun state(lockId: String): LockoutState = normalized(lockId).let { LockoutState(it.attempts, it.lockedUntil) }

    @Synchronized
    fun attempts(lockId: String): Int = normalized(lockId).attempts

    @Synchronized
    fun lockedUntil(lockId: String): Long = normalized(lockId).lockedUntil

    @Synchronized
    fun remainingMs(lockId: String): Long {
        val record = normalized(lockId)
        val maxMs = maxLockoutMs(record.attempts)
        return (record.lockedUntil - elapsedRealtime()).coerceIn(0L, maxMs)
    }

    @Synchronized
    fun isLockedOut(lockId: String): Boolean = remainingMs(lockId) > 0L

    /**
     * Counts one attempt and commits it synchronously before the caller verifies the code.
     * If the lock is still in a lockout window, the attempt is not counted and the current
     * state is returned, so the caller must not verify.
     */
    @Synchronized
    fun beginAttempt(lockId: String): LockoutState {
        val current = normalized(lockId)
        val now = elapsedRealtime()
        if (current.lockedUntil > now) return LockoutState(current.attempts, current.lockedUntil)

        val count = current.attempts + 1
        val delay = LockoutPolicy.lockoutSeconds(count)
        val until = if (delay != null) now + delay * 1000L else 0L
        storage.write(lockId, LockoutRecord(count, until, bootCount(), now))
        return LockoutState(count, until)
    }

    fun recordFailure(lockId: String): LockoutState = beginAttempt(lockId)

    @Synchronized
    fun recordSuccess(lockId: String) {
        storage.remove(lockId)
    }

    /** Applies a pending reboot penalty and updates the stored boot count once. */
    private fun normalized(lockId: String): LockoutRecord {
        val currentBoot = bootCount()
        val now = elapsedRealtime()
        val record = storage.read(lockId) ?: return LockoutRecord(0, 0L, currentBoot, now)
        val maxMs = maxLockoutMs(record.attempts)
        val bootChanged = record.bootCount != currentBoot
        val clockWentBack = record.writtenAt > 0L && now < record.writtenAt
        // A valid deadline is never further away than the policy maximum. More than that
        // means the elapsed clock restarted (reboot), even when the boot count is unreadable.
        val overPolicyMaximum = record.lockedUntil > 0L && record.lockedUntil - now > maxMs
        if (!bootChanged && !clockWentBack && !overPolicyMaximum) return record

        val until = if (maxMs > 0L) now + maxMs else 0L
        val updated = LockoutRecord(record.attempts, until, currentBoot, now)
        storage.write(lockId, updated)
        return updated
    }

    private fun maxLockoutMs(attempts: Int): Long = (LockoutPolicy.lockoutSeconds(attempts) ?: 0L) * 1000L
}

class SharedPreferencesLockoutStorage(context: Context) : LockoutStorage {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun read(lockId: String): LockoutRecord? {
        if (!prefs.contains(key(lockId, "attempts"))) return null
        return LockoutRecord(
            attempts = prefs.getInt(key(lockId, "attempts"), 0),
            lockedUntil = prefs.getLong(key(lockId, "until"), 0L),
            bootCount = prefs.getInt(key(lockId, "boot"), 0),
            writtenAt = prefs.getLong(key(lockId, "writtenAt"), 0L),
        )
    }

    override fun write(lockId: String, record: LockoutRecord) {
        prefs.edit()
            .putInt(key(lockId, "attempts"), record.attempts)
            .putLong(key(lockId, "until"), record.lockedUntil)
            .putInt(key(lockId, "boot"), record.bootCount)
            .putLong(key(lockId, "writtenAt"), record.writtenAt)
            .commit()
    }

    override fun remove(lockId: String) {
        prefs.edit()
            .remove(key(lockId, "attempts"))
            .remove(key(lockId, "until"))
            .remove(key(lockId, "boot"))
            .remove(key(lockId, "writtenAt"))
            .commit()
    }

    private fun key(lockId: String, field: String): String = "$lockId.$field"

    companion object {
        const val PREFS_NAME = "scramblelock_lockout"

        fun clear(context: Context) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
    }
}

/** App-wide lockout tracker. Call [init] once with a Context to enable persistent storage. */
object LockoutTracker {
    private val memoryEngine = LockoutEngine(
        storage = LockoutStorage.Memory(),
        elapsedRealtime = SystemClock::elapsedRealtime,
        bootCount = { 0 },
    )

    @Volatile
    private var engine: LockoutEngine = memoryEngine

    @Volatile
    private var initialized = false

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val app = context.applicationContext
        val boot = { runCatching { Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, 0) }.getOrDefault(0) }
        engine = LockoutEngine(
            storage = SharedPreferencesLockoutStorage(app),
            elapsedRealtime = SystemClock::elapsedRealtime,
            bootCount = boot,
        )
        initialized = true
    }

    fun state(lockId: String): LockoutState = engine.state(lockId)

    fun attempts(lockId: String): Int = engine.attempts(lockId)

    fun lockedUntil(lockId: String): Long = engine.lockedUntil(lockId)

    fun remainingMs(lockId: String): Long = engine.remainingMs(lockId)

    fun isLockedOut(lockId: String): Boolean = engine.isLockedOut(lockId)

    /** Counts and commits the attempt before the code check. */
    fun beginAttempt(lockId: String): LockoutState = engine.beginAttempt(lockId)

    fun recordFailure(lockId: String): LockoutState = engine.recordFailure(lockId)

    fun recordSuccess(lockId: String) = engine.recordSuccess(lockId)

    /** Removes all saved lockout records. Used only by the explicit erase action. */
    fun eraseAll(context: Context) {
        SharedPreferencesLockoutStorage.clear(context)
    }
}
