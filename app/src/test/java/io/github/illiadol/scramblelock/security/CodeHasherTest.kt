package io.github.illiadol.scramblelock.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeHasherTest {
    @Test
    fun correctCodeVerifies() {
        val salt = CodeHasher.newSalt()
        val hash = CodeHasher.hash("482913", salt, iterations = 10_000)
        assertTrue(CodeHasher.verify("482913", salt, hash, iterations = 10_000))
    }

    @Test
    fun wrongCodeFails() {
        val salt = CodeHasher.newSalt()
        val hash = CodeHasher.hash("482913", salt, iterations = 10_000)
        assertFalse(CodeHasher.verify("482914", salt, hash, iterations = 10_000))
        assertFalse(CodeHasher.verify("48291", salt, hash, iterations = 10_000))
    }

    @Test
    fun sameCodeWithNewSaltGivesDifferentHash() {
        val firstSalt = CodeHasher.newSalt()
        val secondSalt = CodeHasher.newSalt()
        val firstHash = CodeHasher.hash("correct horse", firstSalt, iterations = 10_000)
        val secondHash = CodeHasher.hash("correct horse", secondSalt, iterations = 10_000)
        assertFalse(firstSalt.contentEquals(secondSalt))
        assertFalse(firstHash.contentEquals(secondHash))
        assertTrue(CodeHasher.verify("correct horse", secondSalt, secondHash, iterations = 10_000))
    }

    @Test
    fun defaultIterationsRoundTrip() {
        val salt = CodeHasher.newSalt()
        val hash = CodeHasher.hash("A7!x", salt)
        assertEquals(32, hash.size)
        assertTrue(CodeHasher.verify("A7!x", salt, hash))
    }
}
