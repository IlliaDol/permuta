package io.github.illiadol.scramblelock.keypad

import java.security.SecureRandom
import java.util.Random
import kotlin.math.ln

object Scramble {
    /**
     * Unbiased Fisher-Yates shuffle with SecureRandom by default.
     * Returns a new list with every symbol of [charset] in random order.
     */
    fun shuffled(charset: String, random: Random = SecureRandom()): List<Char> {
        val symbols = charset.toMutableList()
        for (i in symbols.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = symbols[i]
            symbols[i] = symbols[j]
            symbols[j] = tmp
        }
        return symbols
    }

    /**
     * Shuffles like [shuffled] but never returns the same order as [previous] while another
     * order exists. This avoids showing the same keypad twice in a row after a wrong code.
     */
    fun shuffledDifferent(
        charset: String,
        previous: String?,
        random: Random = SecureRandom(),
    ): List<Char> {
        if (charset.length < 2) return shuffled(charset, random)
        var result = shuffled(charset, random)
        var tries = 0
        while (previous != null && result.joinToString("") == previous && tries < 8) {
            result = shuffled(charset, random)
            tries += 1
        }
        if (previous != null && result.joinToString("") == previous && charset.length >= 2) {
            // Guaranteed different: swap the first two symbols of the rejected order.
            val fallback = result.toMutableList()
            val tmp = fallback[0]
            fallback[0] = fallback[1]
            fallback[1] = tmp
            result = fallback
        }
        return result
    }

    fun columnsFor(symbolCount: Int): Int = when {
        symbolCount <= 4 -> 2
        symbolCount <= 10 -> 3
        symbolCount <= 16 -> 4
        symbolCount <= 30 -> 5
        else -> 6
    }

    /** Rough hint only: assumes each symbol is chosen independently and uniformly. */
    fun entropyBits(charsetSize: Int, length: Int): Double {
        if (charsetSize < 2 || length <= 0) return 0.0
        return length * (ln(charsetSize.toDouble()) / ln(2.0))
    }

    fun strengthLabel(bits: Double): String = when {
        bits < 26.0 -> "Weak"
        bits < 42.0 -> "Fair"
        bits < 62.0 -> "Strong"
        else -> "Very strong"
    }
}
