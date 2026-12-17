package de.mm20.launcher2.comms.stremio

import javax.crypto.AEADBadTagException
import org.junit.Assert.*
import org.junit.Test

class StremioBackupEncryptionTest {
    @Test fun authenticatesContentsAndRejectsWrongPassphrasesAndTampering() {
        val plain = "test watch history".toByteArray()
        val password = "correct passphrase".toCharArray()
        val envelope = StremioBackupEncryption.seal(plain, password)
        assertTrue(StremioBackupEncryption.encrypted(envelope))
        assertFalse(StremioBackupEncryption.encrypted(plain))
        assertFalse(envelope.contentEquals(StremioBackupEncryption.seal(plain, password)))
        assertArrayEquals(plain, StremioBackupEncryption.open(envelope, password))
        assertThrows(AEADBadTagException::class.java) {
            StremioBackupEncryption.open(envelope, "wrong passphrase".toCharArray())
        }
        envelope[envelope.lastIndex] = (envelope.last().toInt() xor 1).toByte()
        assertThrows(AEADBadTagException::class.java) { StremioBackupEncryption.open(envelope, password) }
    }
}
