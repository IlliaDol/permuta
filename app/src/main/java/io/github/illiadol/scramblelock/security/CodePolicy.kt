package io.github.illiadol.scramblelock.security

/**
 * Rules for choosing a new code. Stored locks with older, shorter codes still verify, but
 * new codes must be at least 6 symbols and must not be trivial.
 */
object CodePolicy {
    const val MIN_NEW_CODE_LENGTH = 6

    fun isTooShortForNewCode(length: Int): Boolean = length < MIN_NEW_CODE_LENGTH

    /**
     * True for codes that are easy to guess: one symbol repeated, a straight run in keypad
     * order (1234, 4321, ABCD), or a short block repeated (1212, 123123).
     */
    fun isTrivial(code: CharArray, charset: String): Boolean {
        if (code.size < 2) return true
        if (code.all { it == code[0] }) return true

        val indexes = code.map { charset.indexOf(it) }
        if (indexes.all { it >= 0 }) {
            val diffs = indexes.zipWithNext { a, b -> b - a }.toSet()
            if (diffs == setOf(1) || diffs == setOf(-1)) return true
        }

        for (period in 1..code.size / 2) {
            if (code.size % period != 0) continue
            var repeated = true
            for (i in period until code.size) {
                if (code[i] != code[i % period]) {
                    repeated = false
                    break
                }
            }
            if (repeated) return true
        }
        return false
    }

    fun isTrivial(code: String, charset: String): Boolean = isTrivial(code.toCharArray(), charset)
}
