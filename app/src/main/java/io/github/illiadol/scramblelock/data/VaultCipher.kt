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

object VaultCipher {
    private const val KEY_ALIAS = "scramblelock_vault_v1"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEYSTORE_PREFIX = "ks1:"
    private const val LEGACY_PLAIN_PREFIX = "plain:"
    private const val MAX_CAUSE_DEPTH = 8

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

    fun decryptLegacyPlain(stored: String): String? = runCatching {
        require(stored.startsWith(LEGACY_PLAIN_PREFIX)) { "Not a legacy plain vault" }
        val body = stored.removePrefix(LEGACY_PLAIN_PREFIX)
        String(Base64.decode(body, Base64.NO_WRAP), Charsets.UTF_8)
    }.getOrNull()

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
