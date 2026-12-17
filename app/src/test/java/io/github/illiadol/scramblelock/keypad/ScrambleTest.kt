package io.github.illiadol.scramblelock.keypad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class ScrambleTest {
    @Test
    fun shuffleKeepsEverySymbolExactlyOnce() {
        val charset = SymbolSets.LETTERS_DIGITS
        val shuffled = Scramble.shuffled(charset, Random(42))
        assertEquals(charset.length, shuffled.size)
        assertEquals(charset.groupingBy { it }.eachCount(), shuffled.groupingBy { it }.eachCount())
    }

    @Test
    fun shuffleChangesOrder() {
        val charset = SymbolSets.DIGITS
        val orders = (1..8).map { seed -> Scramble.shuffled(charset, Random(seed.toLong())).joinToString("") }.toSet()
        assertTrue("Expected different orders for different seeds", orders.size > 1)
    }

    @Test
    fun customSymbolSetsAreValidated() {
        assertEquals(26, SymbolSets.SYMBOLS.length)
        assertTrue(SymbolSets.hasUniqueSymbols(SymbolSets.SYMBOLS))
        assertTrue(SymbolSets.isAllowedCharset(SymbolSets.DIGITS + "@#"))
        assertFalse(SymbolSets.isAllowedCharset("00"))
        assertFalse(SymbolSets.isAllowedCharset("a"))
        assertFalse(SymbolSets.isAllowedCharset("abc "))

        val tooMany = (SymbolSets.ALL_ORDERED + "abc").take(SymbolSets.MAX_CHARSET + 1)
        assertFalse(SymbolSets.isAllowedCharset(tooMany))
    }

    @Test
    fun strengthGrowsWithLengthAndSymbols() {
        assertTrue(Scramble.entropyBits(10, 8) > Scramble.entropyBits(10, 4))
        assertTrue(Scramble.entropyBits(36, 6) > Scramble.entropyBits(10, 6))
        assertEquals("Weak", Scramble.strengthLabel(Scramble.entropyBits(10, 4)))
        assertEquals("Very strong", Scramble.strengthLabel(Scramble.entropyBits(48, 12)))
    }

    @Test
    fun keypadColumnCountsFitTheSymbolSet() {
        assertEquals(2, Scramble.columnsFor(2))
        assertEquals(3, Scramble.columnsFor(10))
        assertEquals(4, Scramble.columnsFor(12))
        assertEquals(5, Scramble.columnsFor(26))
        assertEquals(6, Scramble.columnsFor(36))
        assertEquals(6, Scramble.columnsFor(48))
    }
}
