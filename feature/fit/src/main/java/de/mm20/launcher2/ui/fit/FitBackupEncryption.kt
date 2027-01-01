package de.mm20.launcher2.ui.fit

import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal object FitBackupEncryption {
    private const val FORMAT = "telos-fit-encrypted"
    private const val VERSION = 1
    private const val ROUNDS = 600_000
    const val MAX_PLAINTEXT_BYTES = 20 * 1024 * 1024
    const val MAX_DOCUMENT_BYTES = 28 * 1024 * 1024
    private val context = "$FORMAT:$VERSION:pbkdf2-sha256:$ROUNDS:aes-gcm-256".encodeToByteArray()
    private val random = SecureRandom()

    fun isEncrypted(text: String): Boolean =
        runCatching { JSONObject(text).optString("format") == FORMAT }.getOrDefault(false)

    fun encrypt(text: String, password: CharArray): String {
        require(password.size in 8..256)
        val salt = ByteArray(16).also(random::nextBytes)
        val nonce = ByteArray(12).also(random::nextBytes)
        val plaintext = text.encodeToByteArray()
        return try {
            require(plaintext.size <= MAX_PLAINTEXT_BYTES)
            val encrypted = cipher(Cipher.ENCRYPT_MODE, password, salt, nonce).doFinal(plaintext)
            val encoding = Base64.getEncoder()
            JSONObject().put("format", FORMAT).put("version", VERSION)
                .put("salt", encoding.encodeToString(salt))
                .put("nonce", encoding.encodeToString(nonce))
                .put("ciphertext", encoding.encodeToString(encrypted))
                .toString()
        } finally {
            plaintext.fill(0)
        }
    }

    fun decrypt(text: String, password: CharArray): String {
        require(password.isNotEmpty() && password.size <= 256 && text.length <= MAX_DOCUMENT_BYTES)
        val envelope = JSONObject(text)
        require(envelope.getString("format") == FORMAT && envelope.getInt("version") == VERSION)
        val nonceText = envelope.getString("nonce")
        val saltText = envelope.getString("salt")
        val body = envelope.getString("ciphertext")
        require(nonceText.length == 16 && saltText.length == 24 && body.length <= MAX_DOCUMENT_BYTES)
        val encoding = Base64.getDecoder()
        val nonce = encoding.decode(nonceText).also { require(it.size == 12) }
        val salt = encoding.decode(saltText).also { require(it.size == 16) }
        val ciphertext = encoding.decode(body)
        require(ciphertext.size in 16..(MAX_PLAINTEXT_BYTES + 16))
        val plaintext = cipher(Cipher.DECRYPT_MODE, password, salt, nonce).doFinal(ciphertext)
        return try { plaintext.decodeToString(throwOnInvalidSequence = true) }
        finally { plaintext.fill(0) }
    }

    // INVARIANT: Parameters are fixed by the format version; an imported file cannot request
    // weaker derivation or unbounded work. GCM authenticates the payload before preview/restore.
    private fun cipher(mode: Int, password: CharArray, salt: ByteArray, nonce: ByteArray): Cipher {
        val spec = PBEKeySpec(password, salt, ROUNDS, 256)
        val bytes = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(bytes, "AES"), GCMParameterSpec(128, nonce))
                updateAAD(context)
            }
        } finally {
            bytes.fill(0)
        }
    }
}
