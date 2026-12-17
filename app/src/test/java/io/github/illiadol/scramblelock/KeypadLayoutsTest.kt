package io.github.illiadol.scramblelock

import io.github.illiadol.scramblelock.data.CharsetPreset
import io.github.illiadol.scramblelock.data.KeypadMode
import io.github.illiadol.scramblelock.data.LockProfile
import io.github.illiadol.scramblelock.keypad.KeypadLayouts
import io.github.illiadol.scramblelock.keypad.SymbolSets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class KeypadLayoutsTest {
    @Test
    fun defaultLayoutIsCharsetOrder() {
        assertEquals(SymbolSets.DIGITS, KeypadLayouts.defaultLayout(SymbolSets.DIGITS))
        assertEquals(SymbolSets.LETTERS_DIGITS, KeypadLayouts.defaultLayout(SymbolSets.LETTERS_DIGITS))
    }

    @Test
    fun swapExchangesTwoKeys() {
        assertEquals("4123056789", KeypadLayouts.swap(SymbolSets.DIGITS, '0', '4'))
        assertEquals("0123456789", KeypadLayouts.swap("4123056789", '4', '0'))
    }

    @Test
    fun swapIgnoresSameOrMissingSymbol() {
        assertEquals(SymbolSets.DIGITS, KeypadLayouts.swap(SymbolSets.DIGITS, '0', '0'))
        assertEquals(SymbolSets.DIGITS, KeypadLayouts.swap(SymbolSets.DIGITS, '0', 'X'))
    }

    @Test
    fun validLayoutMustBeAPermutationOfCharset() {
        assertTrue(KeypadLayouts.isValidLayout("4123056789", SymbolSets.DIGITS))
        assertFalse(KeypadLayouts.isValidLayout("412305678", SymbolSets.DIGITS))
        assertFalse(KeypadLayouts.isValidLayout("4123056788", SymbolSets.DIGITS))
        assertFalse(KeypadLayouts.isValidLayout("412305678X", SymbolSets.DIGITS))
    }

    @Test
    fun shuffledOnceKeepsEverySymbol() {
        val random = Random(7)
        val digits = KeypadLayouts.shuffledOnce(SymbolSets.DIGITS, random)
        assertTrue(KeypadLayouts.isValidLayout(digits, SymbolSets.DIGITS))

        val custom = SymbolSets.DIGITS + "ABC!@#"
        val shuffled = KeypadLayouts.shuffledOnce(custom, random)
        assertTrue(KeypadLayouts.isValidLayout(shuffled, custom))
    }

    @Test
    fun manualProfileUsesFixedLayoutAndFallsBackWhenInvalid() {
        val manual = profile(KeypadMode.MANUAL, "4123056789")
        assertEquals("4123056789", manual.effectiveLayout)

        val broken = profile(KeypadMode.MANUAL, "not-a-layout")
        assertEquals(SymbolSets.DIGITS, broken.effectiveLayout)

        val automatic = profile(KeypadMode.AUTO_EVERY_ATTEMPT, "4123056789")
        assertEquals(SymbolSets.DIGITS, automatic.effectiveLayout)
    }

    private fun profile(mode: KeypadMode, layout: String): LockProfile = LockProfile(
        id = "test",
        name = "Test",
        charset = SymbolSets.DIGITS,
        length = 6,
        preset = CharsetPreset.DIGITS,
        keypadMode = mode,
        layout = layout,
        salt = "salt",
        hash = "hash",
        iterations = 210_000,
    )
}
