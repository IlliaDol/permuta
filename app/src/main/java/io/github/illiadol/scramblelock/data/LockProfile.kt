package io.github.illiadol.scramblelock.data

import io.github.illiadol.scramblelock.keypad.KeypadLayouts
import io.github.illiadol.scramblelock.security.CodeHasher

enum class CharsetPreset(val title: String, val description: String) {
    DIGITS("Digits", "The ten digits 0–9."),
    LETTERS_DIGITS("Letters + digits", "Uppercase letters A–Z and digits 0–9."),
    CUSTOM("Custom", "Pick up to 48 digits, letters and symbols yourself."),
}

enum class KeypadMode(val title: String, val description: String) {
    /** New key order when the lock opens and after every wrong code. */
    AUTO_EVERY_ATTEMPT(
        "Automatic shuffle",
        "New key order when the lock opens and after every wrong code.",
    ),

    /** New key order when the lock opens and after every wrong code. */
    AUTO_ON_OPEN(
        "Automatic shuffle",
        "New key order when the lock opens and after every wrong code.",
    ),

    /** Fixed order chosen by the user. The same layout is used on every unlock. */
    MANUAL(
        "Manual fixed layout",
        "Arrange the keys once. The same layout is used on every unlock.",
    ),
}

data class LockProfile(
    val id: String,
    val name: String,
    val charset: String,
    val length: Int,
    val preset: CharsetPreset,
    val keypadMode: KeypadMode,
    val layout: String,
    val salt: String,
    val hash: String,
    val iterations: Int,
    val kdfVersion: Int = CodeHasher.KDF_VERSION_LEGACY,
    val admin: Boolean = false,
) {
    /** The order shown on the keypad. A bad manual layout falls back to the default order. */
    val effectiveLayout: String
        get() = if (keypadMode == KeypadMode.MANUAL && KeypadLayouts.isValidLayout(layout, charset)) {
            layout
        } else {
            charset
        }
}
