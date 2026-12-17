package io.github.illiadol.scramblelock.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class DecryptFailureKind { PERMANENT, RETRYABLE }

sealed interface VaultDecryptResult {
    data class Success(val plaintext: String) : VaultDecryptResult
    data class Failure(val kind: DecryptFailureKind) : VaultDecryptResult
}

/**
 * Encrypts the lock vault with an AES-256-GCM key held by Android Keystore.
 *
 * The vault is fail-closed: [encrypt] throws when Keystore is not available (it never falls
 * back to plaintext), [decrypt] accepts only values written by [encrypt], and [decrypt] only
 * reads an existing key. It never creates a new key, so a lost key is reported as an unreadable
 * vault instead of being silently replaced. Older values marked "plain:" can be read once
 * through [decryptLegacyPlain] for migration only.
 *
 * [decrypt] also classifies failures. A missing key, a bad GCM tag or padding, an unrecoverable
 * key and a malformed value cannot be fixed by a retry ([DecryptFailureKind.PERMANENT]).
 * Keystore or provider availability errors may clear on their own ([DecryptFailureKind.RETRYABLE]).
 */
object VaultCipher {
    private const val KEY_ALIAS = "scramblelock_vault_v1"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEYSTORE_PREFIX = "ks1:"
    private const val LEGACY_PLAIN_PREFIX = "plain:"
    private const val MAX_CAUSE_DEPTH = 8

    /** Encrypts [plaintext] or throws. Never returns plaintext. Creates the key if it is missing. */
    fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val body = Base64.encodeToString(
            cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8)),
            Base64.NO_WRAP,
        )
        return KEYSTORE_PREFIX + iv + ":" + body
    }

    /**
     * Decrypts a Keystore-encrypted vault and reports why a failure happened. Never creates a
     * key and never returns plaintext on failure.
     */
    fun decrypt(stored: String): VaultDecryptResult {
        if (!stored.startsWith(KEYSTORE_PREFIX)) {
            return VaultDecryptResult.Failure(DecryptFailureKind.PERMANENT)
        }
        val parts = stored.removePrefix(KEYSTORE_PREFIX).split(":", limit = 2)
        if (parts.size != 2) {
            return VaultDecryptResult.Failure(DecryptFailureKind.PERMANENT)
        }
        val iv: ByteArray
        val body: ByteArray
        try {
            iv = Base64.decode(parts[0], Base64.NO_WRAP)
            body = Base64.decode(parts[1], Base64.NO_WRAP)
        } catch (_: IllegalArgumentException) {
            return VaultDecryptResult.Failure(DecryptFailureKind.PERMANENT)
        }
        val key = try {
            getKeyOrNull()
        } catch (error: Exception) {
            return VaultDecryptResult.Failure(classifyDecryptFailure(error))
        }
        if (key == null) {
            // A missing key is permanent: decrypt never creates a replacement key.
            return VaultDecryptResult.Failure(DecryptFailureKind.PERMANENT)
        }
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            val plaintext = String(cipher.doFinal(body), Charsets.UTF_8)
            VaultDecryptResult.Success(plaintext)
        } catch (error: Exception) {
            VaultDecryptResult.Failure(classifyDecryptFailure(error))
        }
    }

    /**
     * Permanent failures cannot be fixed by retrying. Any other exception (for example a
     * temporarily unavailable Keystore provider) is treated as retryable.
     */
    internal fun classifyDecryptFailure(error: Throwable): DecryptFailureKind {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < MAX_CAUSE_DEPTH) {
            when (current) {
                is AEADBadTagException,
                is BadPaddingException,
                is UnrecoverableKeyException,
                -> return DecryptFailureKind.PERMANENT
            }
            current = current.cause
            depth += 1
        }
        return DecryptFailureKind.RETRYABLE
    }

    fun isLegacyPlain(stored: String): Boolean = stored.startsWith(LEGACY_PLAIN_PREFIX)

    /** One-time migration helper for old "plain:" vaults. Returns null on failure. */
    fun decryptLegacyPlain(stored: String): String? = runCatching {
        require(stored.startsWith(LEGACY_PLAIN_PREFIX)) { "Not a legacy plain vault" }
        val body = stored.removePrefix(LEGACY_PLAIN_PREFIX)
        String(Base64.decode(body, Base64.NO_WRAP), Charsets.UTF_8)
    }.getOrNull()

    /** Deletes the vault key. Used only by the explicit "erase Permuta data" action. */
    fun deleteKey() {
        runCatching {
            val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
        }
    }

    private fun getKeyOrNull(): SecretKey? {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun getOrCreateKey(): SecretKey {
        getKeyOrNull()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}
