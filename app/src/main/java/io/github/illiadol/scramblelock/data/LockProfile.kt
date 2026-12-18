package io.github.illiadol.scramblelock.data

import io.github.illiadol.scramblelock.keypad.KeypadLayouts
import io.github.illiadol.scramblelock.security.CodeHasher

enum class CharsetPreset(val title: String, val description: String) {
    DIGITS("Digits", "The ten digits 0–9."),
    LETTERS_DIGITS("Letters + digits", "Uppercase letters A–Z and digits 0–9."),
    CUSTOM("Custom", "Pick up to 48 digits, letters and symbols yourself."),
}

enum class KeypadMode(val title: String, val description: String) {
    AUTO_EVERY_KEY(
        "Shuffle every key",
        "New random key order after every tap. Strongest defense against video and thumb-tracking attacks.",
    ),
    AUTO_EVERY_ATTEMPT(
        "Shuffle per attempt",
        "New key order when the lock opens and after every wrong code. Keys stay in place while you type.",
    ),
    MANUAL(
        "Manual fixed layout",
        "Same layout on every unlock. Vulnerable to video attacks even when the screen is hidden.",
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
    val effectiveLayout: String
        get() = if (keypadMode == KeypadMode.MANUAL && KeypadLayouts.isValidLayout(layout, charset)) {
            layout
        } else {
            charset
        }
}
