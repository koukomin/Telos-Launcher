package de.mm20.launcher2.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.FilterInputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class LegacyBackupInputTest {
    @Test
    fun encryptedBackupCanBeReadFromAProviderReturningOneByteAtATime() {
        val password = "fixture password"
        val salt = ByteArray(32) { it.toByte() }
        val iv = ByteArray(12) { (it + 32).toByte() }
        val contents = byteArrayOf(0x50, 0x4b, 3, 4, 1, 2, 3)
        val spec = PBEKeySpec(password.toCharArray(), salt, 250_000, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.encoded, "AES"), GCMParameterSpec(128, iv))
        val backup = "TLBQ".toByteArray() + salt + iv + cipher.doFinal(contents)

        assertArrayEquals(contents, openLegacyBackupZip(oneByteAtATime(backup), password).use { it.readBytes() })
    }

    @Test
    fun unencryptedBackupRetainsTheOriginalHeader() {
        val contents = byteArrayOf(0x50, 0x4b, 3, 4, 1, 2, 3)
        assertArrayEquals(contents, openLegacyBackupZip(oneByteAtATime(contents), null).use { it.readBytes() })
    }

    @Test(expected = EOFException::class)
    fun truncatedEncryptedHeaderIsRejected() {
        oneByteAtATime("TLBQ".toByteArray() + ByteArray(31)).use {
            openLegacyBackupZip(it, "fixture password")
        }
    }

    private fun oneByteAtATime(bytes: ByteArray) = object : FilterInputStream(ByteArrayInputStream(bytes)) {
        override fun read(target: ByteArray, offset: Int, length: Int): Int =
            super.read(target, offset, minOf(1, length))
    }
}
