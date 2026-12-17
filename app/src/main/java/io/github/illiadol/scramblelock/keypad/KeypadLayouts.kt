package io.github.illiadol.scramblelock.keypad

import java.security.SecureRandom
import java.util.Random

/**
 * Helpers for fixed keypad layouts. A layout is a permutation of the lock's charset.
 */
object KeypadLayouts {
    fun defaultLayout(charset: String): String = charset

    fun isValidLayout(layout: String, charset: String): Boolean =
        layout.length == charset.length &&
            layout.groupingBy { it }.eachCount() == charset.groupingBy { it }.eachCount()

    /** Swaps the positions of [first] and [second]. Returns [layout] unchanged if either is missing. */
    fun swap(layout: String, first: Char, second: Char): String {
        val a = layout.indexOf(first)
        val b = layout.indexOf(second)
        if (a < 0 || b < 0 || a == b) return layout
        val chars = layout.toCharArray()
        chars[a] = second
        chars[b] = first
        return String(chars)
    }

    /** One random order of [charset], used by the "Shuffle once" button. */
    fun shuffledOnce(charset: String, random: Random = SecureRandom()): String =
        Scramble.shuffled(charset, random).joinToString("")
}
