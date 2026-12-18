package io.github.illiadol.scramblelock.keypad

import java.security.SecureRandom
import java.util.Random

object KeypadLayouts {
    fun defaultLayout(charset: String): String = charset

    fun isValidLayout(layout: String, charset: String): Boolean =
        layout.length == charset.length &&
            layout.groupingBy { it }.eachCount() == charset.groupingBy { it }.eachCount()

    fun swap(layout: String, first: Char, second: Char): String {
        val a = layout.indexOf(first)
        val b = layout.indexOf(second)
        if (a < 0 || b < 0 || a == b) return layout
        val chars = layout.toCharArray()
        chars[a] = second
        chars[b] = first
        return String(chars)
    }

    fun shuffledOnce(charset: String, random: Random = SecureRandom()): String =
        Scramble.shuffled(charset, random).joinToString("")
}
