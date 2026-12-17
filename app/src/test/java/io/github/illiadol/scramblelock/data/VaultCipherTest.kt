package io.github.illiadol.scramblelock.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.security.KeyStoreException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException

class VaultCipherTest {
    @Test
    fun permanentDecryptFailuresAreNotRetried() {
        assertEquals(
            DecryptFailureKind.PERMANENT,
            VaultCipher.classifyDecryptFailure(AEADBadTagException("bad tag")),
        )
        assertEquals(
            DecryptFailureKind.PERMANENT,
            VaultCipher.classifyDecryptFailure(BadPaddingException("bad padding")),
        )
        assertEquals(
            DecryptFailureKind.PERMANENT,
            VaultCipher.classifyDecryptFailure(UnrecoverableKeyException("key is gone")),
        )
        assertEquals(
            DecryptFailureKind.PERMANENT,
            VaultCipher.classifyDecryptFailure(
                RuntimeException("provider wrapped", AEADBadTagException("bad tag")),
            ),
        )
    }

    @Test
    fun keystoreAvailabilityFailuresAreRetryable() {
        assertEquals(
            DecryptFailureKind.RETRYABLE,
            VaultCipher.classifyDecryptFailure(IOException("keystore busy")),
        )
        assertEquals(
            DecryptFailureKind.RETRYABLE,
            VaultCipher.classifyDecryptFailure(KeyStoreException("try again")),
        )
        assertEquals(
            DecryptFailureKind.RETRYABLE,
            VaultCipher.classifyDecryptFailure(IllegalStateException("provider not ready")),
        )
    }

    @Test
    fun malformedVaultValuesFailPermanentlyBeforeKeyLookup() {
        assertEquals(
            VaultDecryptResult.Failure(DecryptFailureKind.PERMANENT),
            VaultCipher.decrypt("plain:legacy"),
        )
        assertEquals(
            VaultDecryptResult.Failure(DecryptFailureKind.PERMANENT),
            VaultCipher.decrypt("ks1:missing-separator"),
        )
        assertEquals(
            VaultDecryptResult.Failure(DecryptFailureKind.PERMANENT),
            VaultCipher.decrypt(""),
        )
    }
}
