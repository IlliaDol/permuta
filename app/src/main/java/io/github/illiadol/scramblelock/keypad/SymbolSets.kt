package io.github.illiadol.scramblelock.keypad

/**
 * Symbol groups offered in the code editor.
 *
 * [ALL_ORDERED] is the canonical order used to build and save a custom set.
 */
object SymbolSets {
    const val DIGITS = "0123456789"
    const val UPPERCASE = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    const val LOWERCASE = "abcdefghijklmnopqrstuvwxyz"
    const val SYMBOLS = "!@#$%^&*()-_=+[]{};:,.?/<>"

    const val LETTERS_DIGITS = UPPERCASE + DIGITS
    const val ALL_ORDERED = DIGITS + UPPERCASE + LOWERCASE + SYMBOLS

    const val MIN_CHARSET = 2
    const val MAX_CHARSET = 48
    const val MIN_CODE_LENGTH = 4
    const val MAX_CODE_LENGTH = 12

    fun hasUniqueSymbols(charset: String): Boolean =
        charset.isNotEmpty() && charset.toSet().size == charset.length

    fun isAllowedCharset(charset: String): Boolean =
        charset.length in MIN_CHARSET..MAX_CHARSET &&
            hasUniqueSymbols(charset) &&
            charset.all { it in ALL_ORDERED }
}
