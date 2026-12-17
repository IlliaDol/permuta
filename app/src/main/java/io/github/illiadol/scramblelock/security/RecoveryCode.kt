package io.github.illiadol.scramblelock.security

import java.security.SecureRandom

/**
 * Random owner recovery code: 16 Base32 characters from 10 random bytes (80 bits).
 * Only the hash is stored. The plain code is shown once at setup.
 */
object RecoveryCode {
    const val LENGTH = 16
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val BYTES = 10

    fun generate(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(BYTES).also(random::nextBytes)
        val out = StringBuilder(LENGTH)
        var buffer = 0
        var bits = 0
        for (byte in bytes) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                out.append(ALPHABET[(buffer shr bits) and 31])
            }
        }
        return out.toString()
    }

    fun normalize(value: String): String =
        value.filter { it.isLetterOrDigit() }.uppercase()

    fun isValidFormat(value: String): Boolean =
        value.length == LENGTH && value.all { it in ALPHABET }

    fun format(value: String): String =
        value.chunked(4).joinToString("-")
}
