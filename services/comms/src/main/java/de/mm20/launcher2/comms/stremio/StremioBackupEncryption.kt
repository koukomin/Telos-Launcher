package de.mm20.launcher2.comms.stremio

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Versioned envelope: magic, 16-byte salt, 12-byte nonce, ciphertext and 16-byte tag. */
internal object StremioBackupEncryption {
    private val magic = "TELOS-STREMIO-ENC1\n".toByteArray(Charsets.US_ASCII)
    private const val SALT = 16
    private const val NONCE = 12
    private const val TAG = 16
    val maxBytes get() = StremioBackup.MAX_BYTES + magic.size + SALT + NONCE + TAG

    fun encrypted(bytes: ByteArray) = bytes.size >= magic.size &&
        magic.indices.all { magic[it] == bytes[it] }

    fun seal(bytes: ByteArray, password: CharArray): ByteArray {
        require(bytes.size <= StremioBackup.MAX_BYTES && password.isNotEmpty())
        val random = SecureRandom()
        val salt = ByteArray(SALT).also(random::nextBytes)
        val nonce = ByteArray(NONCE).also(random::nextBytes)
        return magic + salt + nonce + cipher(Cipher.ENCRYPT_MODE, password, salt, nonce).doFinal(bytes)
    }

    fun open(bytes: ByteArray, password: CharArray): ByteArray {
        val header = magic.size + SALT + NONCE
        require(encrypted(bytes) && bytes.size in (header + TAG)..maxBytes)
        val salt = bytes.copyOfRange(magic.size, magic.size + SALT)
        val nonce = bytes.copyOfRange(magic.size + SALT, header)
        return cipher(Cipher.DECRYPT_MODE, password, salt, nonce).doFinal(bytes, header, bytes.size - header)
    }

    private fun cipher(mode: Int, password: CharArray, salt: ByteArray, nonce: ByteArray): Cipher {
        val spec = PBEKeySpec(password, salt, 600_000, 256)
        val key = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
                updateAAD(magic)
            }
        } finally { key.fill(0) }
    }
}
