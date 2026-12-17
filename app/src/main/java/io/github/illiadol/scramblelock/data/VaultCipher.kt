package io.github.illiadol.scramblelock.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts the lock vault with an AES-256-GCM key held by Android Keystore.
 *
 * The vault is fail-closed: [encrypt] throws when Keystore is not available (it never falls
 * back to plaintext), [decrypt] accepts only values written by [encrypt], and [decrypt] only
 * reads an existing key. It never creates a new key, so a lost key is reported as an unreadable
 * vault instead of being silently replaced. Older values marked "plain:" can be read once
 * through [decryptLegacyPlain] for migration only.
 */
object VaultCipher {
    private const val KEY_ALIAS = "scramblelock_vault_v1"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEYSTORE_PREFIX = "ks1:"
    private const val LEGACY_PLAIN_PREFIX = "plain:"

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

    /** Decrypts a Keystore-encrypted vault. Returns null on any failure. Never creates a key. */
    fun decrypt(stored: String): String? = runCatching {
        require(stored.startsWith(KEYSTORE_PREFIX)) { "Unsupported vault format" }
        val parts = stored.removePrefix(KEYSTORE_PREFIX).split(":", limit = 2)
        require(parts.size == 2) { "Broken vault value" }
        val key = getKeyOrNull() ?: error("Vault key is missing")
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val body = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        String(cipher.doFinal(body), Charsets.UTF_8)
    }.getOrNull()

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
