package de.mm20.launcher2.ui.sync

import com.iwebpp.crypto.TweetNaclFast
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal fun randomBytes(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }
internal fun ByteArray.base64(): String = Base64.getEncoder().encodeToString(this)
internal fun String.decoded(): ByteArray = Base64.getDecoder().decode(this)
internal fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

// The envelope and password derivation must match rclone fs/config/crypt.go.
internal object NativeConfig {
    private const val marker = "RCLONE_ENCRYPT_V0:"
    private fun box(password: String): TweetNaclFast.SecretBox {
        val normalized = Normalizer.normalize(password, Normalizer.Form.NFKC)
        val key = MessageDigest.getInstance("SHA-256").digest("[$normalized][rclone-config]".toByteArray())
        return TweetNaclFast.SecretBox(key)
    }
    fun encrypt(text: String, password: String): String {
        val nonce = randomBytes(24)
        return "# Encrypted rclone configuration File\n\n$marker\n" +
            (nonce + box(password).box(text.ifBlank { "# Telos Sync\n" }.toByteArray(), nonce)).base64()
    }
    fun decrypt(text: String, password: String): String {
        require(marker in text)
        val data = text.substringAfter(marker).trim().decoded()
        require(data.size >= 40)
        return requireNotNull(box(password).open(data.copyOfRange(24, data.size), data.copyOf(24))).decodeToString()
    }
}

internal object SetupBundle {
    private fun cipher(mode: Int, password: String, salt: ByteArray, iv: ByteArray): Cipher {
        require(password.length >= 10)
        val spec = PBEKeySpec(password.toCharArray(), salt, 600000, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            updateAAD("TelosSync/1".toByteArray())
        }
    }
    fun export(data: ByteArray, password: String): ByteArray {
        val salt = randomBytes(16)
        val iv = randomBytes(12)
        return salt + iv + cipher(Cipher.ENCRYPT_MODE, password, salt, iv).doFinal(data)
    }
    fun restore(data: ByteArray, password: String): ByteArray {
        require(data.size >= 44)
        return cipher(Cipher.DECRYPT_MODE, password, data.copyOf(16), data.copyOfRange(16, 28))
            .doFinal(data, 28, data.size - 28)
    }
}
