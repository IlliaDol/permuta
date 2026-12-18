package io.github.illiadol.scramblelock.security

object CodePolicy {
    const val MIN_NEW_CODE_LENGTH = 6

    fun isTooShortForNewCode(length: Int): Boolean = length < MIN_NEW_CODE_LENGTH

    fun isTrivial(code: CharArray, charset: String): Boolean {
        if (code.size < 2) return true
        if (code.all { it == code[0] }) return true
        if (code.size >= MIN_NEW_CODE_LENGTH && code.toSet().size <= 2) return true

        val indexes = code.map { charset.indexOf(it) }
        if (indexes.all { it >= 0 }) {
            val diffs = indexes.zipWithNext { a, b -> b - a }.toSet()
            if (diffs.size == 1) {
                val step = diffs.first()
                if (step == 1 || step == -1 || step == 2 || step == -2) return true
            }
            if (charset.length > 2) {
                val modDiffs = indexes.zipWithNext { a, b -> (b - a + charset.length) % charset.length }.toSet()
                if (modDiffs.size == 1) {
                    val step = modDiffs.first()
                    if (step == 1 || step == charset.length - 1 || step == 2 || step == charset.length - 2) return true
                }
            }
        }

        if (code.size >= 4 && code.size % 2 == 0) {
            var allPairs = true
            for (i in 0 until code.size step 2) {
                if (code[i] != code[i + 1]) {
                    allPairs = false
                    break
                }
            }
            if (allPairs) return true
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
