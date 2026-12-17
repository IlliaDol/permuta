package io.github.illiadol.scramblelock.data

import io.github.illiadol.scramblelock.keypad.KeypadLayouts
import io.github.illiadol.scramblelock.keypad.SymbolSets
import io.github.illiadol.scramblelock.security.CodeHasher
import org.json.JSONObject
import java.util.Base64

internal data class ParsedVault(
    val locks: List<LockProfile>,
    val assignments: Map<String, String>,
    val failedAttempts: List<FailedAttempt>,
    val recoverySalt: String?,
    val recoveryHash: String?,
    val recoveryIterations: Int,
)

/**
 * Strict parser for the decrypted vault JSON. Any damaged lock or assignment entry makes the
 * whole vault unreadable (fail closed) instead of silently dropping it. Dropping the admin lock
 * used to turn off the owner gate and the tamper guard.
 *
 * The parser is pure Kotlin (plus org.json) so it can be unit tested on the JVM. It accepts the
 * 1.5.3 format (no failedAttempts field, keypad mode AUTO_ON_OPEN) and the 1.5.4+ format.
 */
internal object VaultParser {
    fun parse(json: String): ParsedVault? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val array = root.optJSONArray("locks") ?: return null
        val parsedLocks = mutableListOf<LockProfile>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: return null
            val lock = parseLock(obj) ?: return null
            parsedLocks += lock
        }
        if (parsedLocks.map { it.id }.toSet().size != parsedLocks.size) return null
        if (parsedLocks.count { it.admin } > 1) return null
        val ids = parsedLocks.filterNot { it.admin }.map { it.id }.toSet()
        val parsedAssignments = mutableMapOf<String, String>()
        val assignObj = root.optJSONObject("assignments") ?: return null
        for (pkg in assignObj.keys()) {
            val lockId = assignObj.optString(pkg, "")
            if (pkg.isBlank() || lockId !in ids) return null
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
        val hasAdmin = parsedLocks.any { it.admin }
        val recoverySalt = root.optString("recoverySalt", "").takeIf { it.isNotBlank() }
        val recoveryHash = root.optString("recoveryHash", "").takeIf { it.isNotBlank() }
        val recoveryIterations = root.optInt("recoveryIterations", CodeHasher.DEFAULT_ITERATIONS)
            .takeIf { it > 0 } ?: CodeHasher.DEFAULT_ITERATIONS
        return ParsedVault(
            locks = parsedLocks,
            assignments = parsedAssignments,
            failedAttempts = parsedFailed,
            recoverySalt = if (hasAdmin) recoverySalt else null,
            recoveryHash = if (hasAdmin) recoveryHash else null,
            recoveryIterations = recoveryIterations,
        )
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
        if (!isValidBase64(salt) || !isValidBase64(hash)) return null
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

    private fun isValidBase64(value: String): Boolean =
        runCatching { Base64.getDecoder().decode(value) }.isSuccess
}
