package io.github.illiadol.scramblelock.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Slow, salted code hashing (PBKDF2-HMAC-SHA256). Only the hash and salt are saved, never the
 * code. New locks use 600,000 iterations; older locks keep their stored parameters until the
 * next successful unlock, when [needsUpgrade] asks for a re-hash.
 */
object CodeHasher {
    const val ITERATIONS_LEGACY = 210_000
    const val ITERATIONS_CURRENT = 600_000
    const val DEFAULT_ITERATIONS = ITERATIONS_CURRENT

    const val KDF_VERSION_LEGACY = 1
    const val KDF_VERSION_CURRENT = 2

    const val SALT_BYTES = 16

    private const val KEY_LENGTH_BITS = 256
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"

    fun newSalt(random: SecureRandom = SecureRandom()): ByteArray =
        ByteArray(SALT_BYTES).also(random::nextBytes)

    fun needsUpgrade(iterations: Int, kdfVersion: Int): Boolean =
        kdfVersion < KDF_VERSION_CURRENT || iterations < ITERATIONS_CURRENT

    fun hash(code: CharArray, salt: ByteArray, iterations: Int = DEFAULT_ITERATIONS): ByteArray {
        require(iterations > 0) { "iterations must be positive" }
        val spec = PBEKeySpec(code, salt, iterations, KEY_LENGTH_BITS)
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun hash(code: String, salt: ByteArray, iterations: Int = DEFAULT_ITERATIONS): ByteArray =
        hash(code.toCharArray(), salt, iterations)

    fun verify(
        code: CharArray,
        salt: ByteArray,
        expectedHash: ByteArray,
        iterations: Int = DEFAULT_ITERATIONS,
    ): Boolean {
        if (iterations <= 0 || salt.isEmpty() || expectedHash.isEmpty()) return false
        return MessageDigest.isEqual(expectedHash, hash(code, salt, iterations))
    }

    fun verify(
        code: String,
        salt: ByteArray,
        expectedHash: ByteArray,
        iterations: Int = DEFAULT_ITERATIONS,
    ): Boolean = verify(code.toCharArray(), salt, expectedHash, iterations)
}
