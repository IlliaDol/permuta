package io.github.illiadol.scramblelock.data

import android.app.KeyguardManager
import android.content.Context
import android.util.Base64
import io.github.illiadol.scramblelock.keypad.KeypadLayouts
import io.github.illiadol.scramblelock.keypad.SymbolSets
import io.github.illiadol.scramblelock.notifications.Notifications
import io.github.illiadol.scramblelock.security.AuthSession
import io.github.illiadol.scramblelock.security.CodeHasher
import io.github.illiadol.scramblelock.security.RecoveryCode
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class VaultStatus { OK, UNREADABLE, RETRY_LATER }

data class FailedAttempt(val lockId: String, val lockName: String, val timestamp: Long)

private data class RecoveryCheck(val salt: ByteArray, val expected: ByteArray, val iterations: Int)

/**
 * Single source of truth for lock profiles and app assignments.
 *
 * The whole vault (locks and assignments) is saved as one encrypted JSON value in private
 * SharedPreferences. The vault is fail-closed: if decryption fails after the phone is unlocked,
 * the store enters [VaultStatus.UNREADABLE], refuses all writes and keeps a small plaintext list
 * of protected package names so those apps still go to the home screen.
 *
 * Owner code: an admin LockProfile protects the app UI. Changes to locks need
 * [AuthSession.valid], except on first run and when assigning a new, unassigned app.
 */
class LockStore private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var locks: List<LockProfile> = emptyList()
    private var assignments: Map<String, String> = emptyMap()
    private var recoverySalt: String? = null
    private var recoveryHash: String? = null
    private var recoveryIterations: Int = CodeHasher.DEFAULT_ITERATIONS
    private var recoveryToken: String? = null
    private val failedAttempts = ArrayDeque<FailedAttempt>()

    @Volatile
    private var status: VaultStatus = VaultStatus.RETRY_LATER

    init {
        load()
    }

    @Synchronized
    fun vaultStatus(): VaultStatus {
        ensureLoaded()
        return status
    }

    @Synchronized
    fun isUnreadable(): Boolean = vaultStatus() == VaultStatus.UNREADABLE

    /** Non-admin locks shown in the app. */
    @Synchronized
    fun locks(): List<LockProfile> {
        ensureLoaded()
        if (status != VaultStatus.OK) return emptyList()
        return locks.filterNot { it.admin }
    }

    @Synchronized
    fun adminLock(): LockProfile? {
        ensureLoaded()
        if (status != VaultStatus.OK) return null
        return locks.firstOrNull { it.admin }
    }

    @Synchronized
    fun assignments(): Map<String, String> {
        ensureLoaded()
        if (status != VaultStatus.OK) return emptyMap()
        return assignments.toMap()
    }

    /** All lock ids including the admin lock. */
    @Synchronized
    fun lock(lockId: String): LockProfile? {
        ensureLoaded()
        if (status != VaultStatus.OK) return null
        return locks.firstOrNull { it.id == lockId }
    }

    @Synchronized
    fun lockForPackage(packageName: String): LockProfile? {
        ensureLoaded()
        if (status != VaultStatus.OK) return null
        val lockId = assignments[packageName] ?: return null
        return locks.firstOrNull { it.id == lockId && !it.admin }
    }

    /**
     * Plaintext package names to block when the vault cannot be read. Package names are not
     * secret; the encrypted vault holds the codes and all other data.
     */
    @Synchronized
    fun protectedPackages(): Set<String> {
        ensureLoaded()
        if (status == VaultStatus.OK) return assignments.keys.toSet()
        return prefs.getStringSet(KEY_PROTECTED_PACKAGES, emptySet()).orEmpty().toSet()
    }

    /**
     * Adds or replaces [profile]. Apps in [assignedPackages] move to this lock; apps that were
     * in this lock but are not in the set become unlocked.
     */
    @Synchronized
    fun saveLock(profile: LockProfile, assignedPackages: Set<String>): Boolean {
        ensureLoaded()
        if (status != VaultStatus.OK) return false
        if (profile.admin) return false
        if (!authorized()) return false

        val oldLocks = locks
        val oldAssignments = assignments
        val exists = locks.any { it.id == profile.id }
        locks = if (exists) {
            locks.map { if (it.id == profile.id) profile else it }
        } else {
            locks + profile
        }
        val updated = assignments.toMutableMap()
        updated.entries.removeAll { (pkg, lockId) -> lockId == profile.id && pkg !in assignedPackages }
        assignedPackages.forEach { pkg -> updated[pkg] = profile.id }
        assignments = updated
        if (!persist()) {
            locks = oldLocks
            assignments = oldAssignments
            return false
        }
        return true
    }

    @Synchronized
    fun deleteLock(lockId: String): Boolean {
        ensureLoaded()
        if (status != VaultStatus.OK) return false
        if (!authorized()) return false
        val target = locks.firstOrNull { it.id == lockId } ?: return true
        if (target.admin) return false

        val oldLocks = locks
        val oldAssignments = assignments
        locks = locks.filterNot { it.id == lockId }
        assignments = assignments.filterValues { it != lockId }
        if (!persist()) {
            locks = oldLocks
            assignments = oldAssignments
            return false
        }
        return true
    }

    /**
     * Assigns or removes an app lock. New unassigned apps can be added without an owner
     * session; removing or moving an already assigned app needs [AuthSession.valid].
     */
    @Synchronized
    fun assign(packageName: String, lockId: String?): Boolean {
        ensureLoaded()
        if (status != VaultStatus.OK) return false
        if (lockId != null && locks.none { it.id == lockId && !it.admin }) return false

        val wasAssigned = assignments.containsKey(packageName)
        if (!authorized() && wasAssigned) return false
        if (!authorized() && lockId == null) return false

        val oldAssignments = assignments
        val updated = assignments.toMutableMap()
        if (lockId == null) {
            updated.remove(packageName)
        } else {
            updated[packageName] = lockId
        }
        assignments = updated
        if (!persist()) {
            assignments = oldAssignments
            return false
        }
        return true
    }

    /** Checks [code] against the lock's PBKDF2 hash. Call this off the main thread. */
    fun verify(lockId: String, code: CharArray): Boolean {
        val profile = synchronized(this) {
            ensureLoaded()
            if (status != VaultStatus.OK) null else locks.firstOrNull { it.id == lockId }
        } ?: return false
        if (code.size != profile.length) {
            logFailedAttempt(profile)
            return false
        }
        val salt = decode(profile.salt) ?: return false
        val expected = decode(profile.hash) ?: return false
        val correct = CodeHasher.verify(code, salt, expected, profile.iterations)
        if (!correct) {
            logFailedAttempt(profile)
            return false
        }
        upgradeProfileIfNeeded(profile, code)
        return true
    }

    @Synchronized
    fun consumeFailedAttempts(): List<FailedAttempt> {
        if (failedAttempts.isEmpty()) return emptyList()
        val copy = failedAttempts.toList()
        failedAttempts.clear()
        if (status == VaultStatus.OK) persist()
        return copy
    }

    /** Creates the admin (owner code) lock on first run. Returns false if one already exists. */
    @Synchronized
    fun createAdminLock(
        profile: LockProfile,
        recoverySalt: ByteArray,
        recoveryHash: ByteArray,
        recoveryIterations: Int,
    ): Boolean {
        ensureLoaded()
        if (status != VaultStatus.OK) return false
        if (locks.any { it.admin }) return false
        locks = locks + profile.copy(admin = true)
        this.recoverySalt = Base64.encodeToString(recoverySalt, Base64.NO_WRAP)
        this.recoveryHash = Base64.encodeToString(recoveryHash, Base64.NO_WRAP)
        this.recoveryIterations = recoveryIterations
        if (!persist()) {
            locks = locks.filterNot { it.id == profile.id && it.admin }
            this.recoverySalt = null
            this.recoveryHash = null
            return false
        }
        return true
    }

    /**
     * Checks a recovery code against the stored hash. Call off the main thread.
     * The PBKDF2 work runs outside the store monitor. Returns a one-shot in-memory token on
     * success, or null on failure. Only that token can be used with [completeRecoveryReset].
     */
    fun verifyRecovery(code: CharArray): String? {
        val check = synchronized(this) {
            ensureLoaded()
            if (status != VaultStatus.OK) return null
            val salt = recoverySalt?.let(::decode) ?: return null
            val expected = recoveryHash?.let(::decode) ?: return null
            RecoveryCheck(salt, expected, recoveryIterations)
        }
        if (code.size != RecoveryCode.LENGTH) return null
        val correct = CodeHasher.verify(code, check.salt, check.expected, check.iterations)
        if (!correct) return null
        return synchronized(this) {
            if (status != VaultStatus.OK) return null
            val token = UUID.randomUUID().toString()
            recoveryToken = token
            token
        }
    }

    /**
     * Replaces the admin code and recovery code. Requires the one-shot token returned by a
     * successful [verifyRecovery]. Callers must zero code arrays after this call.
     */
    @Synchronized
    fun completeRecoveryReset(
        token: String,
        newProfile: LockProfile,
        newRecoverySalt: ByteArray,
        newRecoveryHash: ByteArray,
        newRecoveryIterations: Int,
    ): Boolean {
        ensureLoaded()
        if (status != VaultStatus.OK) return false
        val expectedToken = recoveryToken ?: return false
        if (token != expectedToken) return false
        recoveryToken = null
        val admin = locks.firstOrNull { it.admin } ?: return false
        val oldLocks = locks
        val oldSalt = recoverySalt
        val oldHash = recoveryHash
        val oldIterations = recoveryIterations
        val replacement = newProfile.copy(id = admin.id, admin = true)
        locks = locks.map { if (it.id == admin.id) replacement else it }
        recoverySalt = Base64.encodeToString(newRecoverySalt, Base64.NO_WRAP)
        recoveryHash = Base64.encodeToString(newRecoveryHash, Base64.NO_WRAP)
        recoveryIterations = newRecoveryIterations
        if (!persist()) {
            locks = oldLocks
            recoverySalt = oldSalt
            recoveryHash = oldHash
            recoveryIterations = oldIterations
            return false
        }
        return true
    }

    /** Drops a recovery verification token when the user leaves the recovery flow. */
    @Synchronized
    fun cancelRecoveryReset() {
        recoveryToken = null
    }

    /**
     * Erases all Permuta data: vault, package mirror list, settings, failed attempts and the
     * Keystore key. Used only by the hold-to-confirm action on the unreadable vault screen.
     */
    @Synchronized
    fun eraseAll() {
        prefs.edit().clear().commit()
        runCatching { VaultCipher.deleteKey() }
        locks = emptyList()
        assignments = emptyMap()
        failedAttempts.clear()
        recoverySalt = null
        recoveryHash = null
        recoveryIterations = CodeHasher.DEFAULT_ITERATIONS
        recoveryToken = null
        status = VaultStatus.RETRY_LATER
        load()
    }

    private fun authorized(): Boolean = AuthSession.valid() || locks.none { it.admin }

    private fun logFailedAttempt(profile: LockProfile) {
        synchronized(this) {
            failedAttempts.addLast(FailedAttempt(profile.id, profile.name, System.currentTimeMillis()))
            while (failedAttempts.size > MAX_FAILED_ATTEMPTS) failedAttempts.removeFirst()
            if (status == VaultStatus.OK) persist()
        }
    }

    private fun upgradeProfileIfNeeded(profile: LockProfile, code: CharArray) {
        if (!CodeHasher.needsUpgrade(profile.iterations, profile.kdfVersion)) return
        val newSalt = CodeHasher.newSalt()
        val newHash = runCatching { CodeHasher.hash(code, newSalt, CodeHasher.ITERATIONS_CURRENT) }.getOrNull() ?: return
        synchronized(this) {
            if (status != VaultStatus.OK) return
            if (locks.none { it.id == profile.id }) return
            val oldLocks = locks
            locks = locks.map {
                if (it.id == profile.id && it.hash == profile.hash) {
                    it.copy(
                        salt = Base64.encodeToString(newSalt, Base64.NO_WRAP),
                        hash = Base64.encodeToString(newHash, Base64.NO_WRAP),
                        iterations = CodeHasher.ITERATIONS_CURRENT,
                        kdfVersion = CodeHasher.KDF_VERSION_CURRENT,
                    )
                } else {
                    it
                }
            }
            if (!persist()) locks = oldLocks
        }
    }

    private fun decode(value: String): ByteArray? =
        runCatching { Base64.decode(value, Base64.NO_WRAP) }.getOrNull()

    @Synchronized
    private fun ensureLoaded() {
        if (status != VaultStatus.RETRY_LATER) return
        val stored = prefs.getString(KEY_VAULT, null) ?: return
        if (!isKeyguardLocked()) load()
    }

    private fun isKeyguardLocked(): Boolean =
        appContext.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    @Synchronized
    private fun load() {
        val stored = prefs.getString(KEY_VAULT, null)
        if (stored == null) {
            migrateFromV1()
            return
        }
        if (VaultCipher.isLegacyPlain(stored)) {
            migratePlain(stored)
            return
        }
        val json = VaultCipher.decrypt(stored)
        if (json == null) {
            handleDecryptFailure()
            return
        }
        if (!parseVault(json)) {
            handleDecryptFailure()
            return
        }
        status = VaultStatus.OK
    }

    /** Retries loading after a failure. Never overwrites an unreadable vault. */
    @Synchronized
    fun reload(): VaultStatus {
        if (status != VaultStatus.OK) load()
        return status
    }

    private fun handleDecryptFailure() {
        locks = emptyList()
        assignments = emptyMap()
        recoveryToken = null
        if (isKeyguardLocked()) {
            // The Keystore key may be unavailable while the phone is locked. Retry later.
            status = VaultStatus.RETRY_LATER
        } else {
            status = VaultStatus.UNREADABLE
            Notifications.vaultUnreadable(appContext)
        }
    }

    /** One-time migration of a legacy "plain:" vault into the encrypted format. */
    private fun migratePlain(stored: String) {
        val json = VaultCipher.decryptLegacyPlain(stored)
        if (json == null || !parseVault(json)) {
            handleDecryptFailure()
            return
        }
        status = VaultStatus.OK
        if (!persist()) {
            // Keep the old value in place and try again later. Never overwrite it.
            status = VaultStatus.RETRY_LATER
        }
    }

    private fun migrateFromV1() {
        val charset = prefs.getString(LEGACY_CHARSET, null)
        val salt = prefs.getString(LEGACY_SALT, null)
        val hash = prefs.getString(LEGACY_HASH, null)
        val length = prefs.getInt(LEGACY_LENGTH, 0)
        val iterations = prefs.getInt(LEGACY_ITERATIONS, CodeHasher.ITERATIONS_LEGACY)
        if (charset != null &&
            salt != null &&
            hash != null &&
            SymbolSets.isAllowedCharset(charset) &&
            length in SymbolSets.MIN_CODE_LENGTH..SymbolSets.MAX_CODE_LENGTH &&
            iterations > 0
        ) {
            val preset = CharsetPreset.entries.firstOrNull { it.name == prefs.getString(LEGACY_PRESET, null) }
                ?: CharsetPreset.CUSTOM
            // The old "once per unlock" mode now behaves like the default automatic shuffle.
            val mode = KeypadMode.AUTO_EVERY_ATTEMPT
            val id = UUID.randomUUID().toString()
            locks = listOf(
                LockProfile(
                    id = id,
                    name = "My lock",
                    charset = charset,
                    length = length,
                    preset = preset,
                    keypadMode = mode,
                    layout = charset,
                    salt = salt,
                    hash = hash,
                    iterations = iterations,
                    kdfVersion = CodeHasher.KDF_VERSION_LEGACY,
                ),
            )
            assignments = prefs.getStringSet(LEGACY_LOCKED_APPS, emptySet()).orEmpty().associateWith { id }
        } else {
            locks = emptyList()
            assignments = emptyMap()
        }
        status = VaultStatus.OK
        val saved = persist()
        if (saved) {
            prefs.edit()
                .remove(LEGACY_SALT)
                .remove(LEGACY_HASH)
                .remove(LEGACY_ITERATIONS)
                .remove(LEGACY_CHARSET)
                .remove(LEGACY_LENGTH)
                .remove(LEGACY_PRESET)
                .remove(LEGACY_LOCKED_APPS)
                .remove(LEGACY_SHUFFLE_MODE)
                .commit()
        }
    }

    /**
     * Parses the decrypted vault. Any damaged lock or assignment entry makes the whole vault
     * unreadable (fail closed) instead of silently dropping it. Dropping the admin lock used to
     * turn off the owner gate and the tamper guard.
     */
    private fun parseVault(json: String): Boolean {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return false
        val array = root.optJSONArray("locks") ?: return false
        val parsedLocks = mutableListOf<LockProfile>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: return false
            val lock = parseLock(obj) ?: return false
            parsedLocks += lock
        }
        if (parsedLocks.map { it.id }.toSet().size != parsedLocks.size) return false
        if (parsedLocks.count { it.admin } > 1) return false
        val ids = parsedLocks.filterNot { it.admin }.map { it.id }.toSet()
        val parsedAssignments = mutableMapOf<String, String>()
        val assignObj = root.optJSONObject("assignments") ?: return false
        for (pkg in assignObj.keys()) {
            val lockId = assignObj.optString(pkg, "")
            if (pkg.isBlank() || lockId !in ids) return false
            parsedAssignments[pkg] = lockId
        }
        val parsedFailed = mutableListOf<FailedAttempt>()
        val failedArray = root.optJSONArray("failedAttempts")
        if (failedArray != null) {
            for (i in 0 until failedArray.length()) {
                val obj = failedArray.optJSONObject(i) ?: continue
                val lockId = obj.optString("lockId", "")
                val lockName = obj.optString("lockName", "")
                val timestamp = obj.optLong("timestamp", 0L)
                if (lockId.isNotBlank() && timestamp > 0L) {
                    parsedFailed += FailedAttempt(lockId, lockName, timestamp)
                }
            }
        }
        locks = parsedLocks
        assignments = parsedAssignments
        failedAttempts.clear()
        parsedFailed.takeLast(MAX_FAILED_ATTEMPTS).forEach { failedAttempts.addLast(it) }
        recoverySalt = root.optString("recoverySalt", "").takeIf { it.isNotBlank() }
        recoveryHash = root.optString("recoveryHash", "").takeIf { it.isNotBlank() }
        recoveryIterations = root.optInt("recoveryIterations", CodeHasher.DEFAULT_ITERATIONS).takeIf { it > 0 }
            ?: CodeHasher.DEFAULT_ITERATIONS
        recoveryToken = null
        if (locks.none { it.admin }) {
            recoverySalt = null
            recoveryHash = null
        }
        return true
    }

    private fun parseLock(obj: JSONObject): LockProfile? {
        val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: return null
        val name = obj.optString("name", "").trim().ifEmpty { "Lock" }
        val charset = obj.optString("charset", "")
        if (!SymbolSets.isAllowedCharset(charset)) return null
        val length = obj.optInt("length", 0)
        if (length !in SymbolSets.MIN_CODE_LENGTH..SymbolSets.MAX_CODE_LENGTH) return null
        val preset = CharsetPreset.entries.firstOrNull { it.name == obj.optString("preset", "") }
            ?: CharsetPreset.CUSTOM
        val keypadMode = KeypadMode.entries.firstOrNull { it.name == obj.optString("keypadMode", "") }
            ?: KeypadMode.AUTO_EVERY_ATTEMPT
        val rawLayout = obj.optString("layout", charset)
        val layout = if (KeypadLayouts.isValidLayout(rawLayout, charset)) rawLayout else charset
        val salt = obj.optString("salt", "").takeIf { it.isNotBlank() } ?: return null
        val hash = obj.optString("hash", "").takeIf { it.isNotBlank() } ?: return null
        if (decode(salt) == null || decode(hash) == null) return null
        val iterations = obj.optInt("iterations", CodeHasher.ITERATIONS_LEGACY)
        if (iterations <= 0) return null
        val kdfVersion = obj.optInt("kdfVersion", CodeHasher.KDF_VERSION_LEGACY)
        val admin = obj.optBoolean("admin", false)
        return LockProfile(
            id = id,
            name = name,
            charset = charset,
            length = length,
            preset = preset,
            keypadMode = keypadMode,
            layout = layout,
            salt = salt,
            hash = hash,
            iterations = iterations,
            kdfVersion = kdfVersion,
            admin = admin,
        )
    }

    /** Encrypts and commits. Refuses to write while the vault is not readable. */
    private fun persist(): Boolean {
        if (status != VaultStatus.OK) return false
        val root = JSONObject()
        root.put("version", 3)
        val array = JSONArray()
        locks.forEach { lock ->
            array.put(
                JSONObject().apply {
                    put("id", lock.id)
                    put("name", lock.name)
                    put("charset", lock.charset)
                    put("length", lock.length)
                    put("preset", lock.preset.name)
                    put("keypadMode", lock.keypadMode.name)
                    put("layout", lock.layout)
                    put("salt", lock.salt)
                    put("hash", lock.hash)
                    put("iterations", lock.iterations)
                    put("kdfVersion", lock.kdfVersion)
                    put("admin", lock.admin)
                },
            )
        }
        root.put("locks", array)
        val assign = JSONObject()
        assignments.forEach { (pkg, lockId) -> assign.put(pkg, lockId) }
        root.put("assignments", assign)
        val saltValue = recoverySalt
        val hashValue = recoveryHash
        if (saltValue != null && hashValue != null) {
            root.put("recoverySalt", saltValue)
            root.put("recoveryHash", hashValue)
            root.put("recoveryIterations", recoveryIterations)
        }
        val failed = JSONArray()
        failedAttempts.forEach { attempt ->
            failed.put(
                JSONObject().apply {
                    put("lockId", attempt.lockId)
                    put("lockName", attempt.lockName)
                    put("timestamp", attempt.timestamp)
                },
            )
        }
        root.put("failedAttempts", failed)
        val encrypted = runCatching { VaultCipher.encrypt(root.toString()) }.getOrNull() ?: return false
        return prefs.edit()
            .putString(KEY_VAULT, encrypted)
            .putStringSet(KEY_PROTECTED_PACKAGES, assignments.keys.toSet())
            .commit()
    }

    companion object {
        private const val KEY_VAULT = "vault_v2"
        private const val KEY_PROTECTED_PACKAGES = "vault_protected_packages"
        private const val LEGACY_SALT = "code_salt"
        private const val LEGACY_HASH = "code_hash"
        private const val LEGACY_ITERATIONS = "code_iterations"
        private const val LEGACY_CHARSET = "code_charset"
        private const val LEGACY_LENGTH = "code_length"
        private const val LEGACY_PRESET = "code_preset"
        private const val LEGACY_LOCKED_APPS = "locked_apps"
        private const val LEGACY_SHUFFLE_MODE = "shuffle_mode"
        private const val MAX_FAILED_ATTEMPTS = 50

        @Volatile
        private var instance: LockStore? = null

        fun get(context: Context): LockStore =
            instance ?: synchronized(this) {
                instance ?: LockStore(context.applicationContext).also { instance = it }
            }
    }
}
