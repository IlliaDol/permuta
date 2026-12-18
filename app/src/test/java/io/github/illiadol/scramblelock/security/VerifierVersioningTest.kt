package io.github.illiadol.scramblelock.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerifierVersioningTest {
    @Test
    fun currentKdfUses600kAndVersion2() {
        assertEquals(600_000, CodeHasher.DEFAULT_ITERATIONS)
        assertEquals(600_000, CodeHasher.ITERATIONS_CURRENT)
        assertEquals(2, CodeHasher.KDF_VERSION_CURRENT)
        assertEquals(1, CodeHasher.KDF_VERSION_LEGACY)
    }

    @Test
    fun legacyVerifierStillVerifiesAndIsFlaggedForUpgrade() {
        val salt = CodeHasher.newSalt()
        val legacyCode = "482913".toCharArray()
        val legacyHash = CodeHasher.hash(legacyCode, salt, CodeHasher.ITERATIONS_LEGACY)
        assertTrue(CodeHasher.verify(legacyCode, salt, legacyHash, CodeHasher.ITERATIONS_LEGACY))
        assertFalse(CodeHasher.verify("482914".toCharArray(), salt, legacyHash, CodeHasher.ITERATIONS_LEGACY))
        assertTrue(CodeHasher.needsUpgrade(CodeHasher.ITERATIONS_LEGACY, CodeHasher.KDF_VERSION_LEGACY))
        assertFalse(CodeHasher.needsUpgrade(CodeHasher.ITERATIONS_CURRENT, CodeHasher.KDF_VERSION_CURRENT))
        assertTrue(CodeHasher.needsUpgrade(CodeHasher.ITERATIONS_LEGACY, CodeHasher.KDF_VERSION_CURRENT))
        assertTrue(CodeHasher.needsUpgrade(CodeHasher.ITERATIONS_CURRENT, CodeHasher.KDF_VERSION_LEGACY))
    }

    @Test
    fun rehashAfterUpgradeVerifiesOnlyWithNewSaltAndParams() {
        val code = "A7!x92".toCharArray()
        val oldSalt = CodeHasher.newSalt()
        val oldHash = CodeHasher.hash(code, oldSalt, CodeHasher.ITERATIONS_LEGACY)

        val newSalt = CodeHasher.newSalt()
        val newHash = CodeHasher.hash(code, newSalt, CodeHasher.ITERATIONS_CURRENT)
        assertFalse(oldSalt.contentEquals(newSalt))
        assertFalse(oldHash.contentEquals(newHash))

        assertTrue(CodeHasher.verify(code, newSalt, newHash, CodeHasher.ITERATIONS_CURRENT))
        assertFalse(CodeHasher.verify(code, newSalt, newHash, CodeHasher.ITERATIONS_LEGACY))
        assertFalse(CodeHasher.verify(code, oldSalt, newHash, CodeHasher.ITERATIONS_CURRENT))
        assertTrue(CodeHasher.verify(code, oldSalt, oldHash, CodeHasher.ITERATIONS_LEGACY))
    }

    @Test
    fun recoveryCodeIs16Base32CharsAnd80Bits() {
        val code = RecoveryCode.generate()
        assertEquals(16, code.length)
        assertTrue(RecoveryCode.isValidFormat(code))
        assertTrue(code.all { it in "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567" })
        assertFalse(RecoveryCode.isValidFormat("0000000000000000"))
        assertEquals("ABCD-EFGH", RecoveryCode.format("ABCDEFGH"))
        assertEquals("ABCD1234", RecoveryCode.normalize("abcd-1234"))
    }

    @Test
    fun trivialCodesAreBlocked() {
        val digits = "0123456789"
        assertTrue(CodePolicy.isTrivial("000000", digits))
        assertTrue(CodePolicy.isTrivial("123456", digits))
        assertTrue(CodePolicy.isTrivial("654321", digits))
        assertTrue(CodePolicy.isTrivial("121212", digits))
        assertTrue(CodePolicy.isTrivial("024680", digits))
        assertTrue(CodePolicy.isTrivial("135791", digits))
        assertTrue(CodePolicy.isTrivial("112233", digits))
        assertTrue(CodePolicy.isTrivial("111211", digits))
        assertTrue(CodePolicy.isTrivial("890123", digits))
        assertFalse(CodePolicy.isTrivial("482913", digits))
        assertTrue(CodePolicy.isTooShortForNewCode(5))
        assertFalse(CodePolicy.isTooShortForNewCode(6))
    }
}
