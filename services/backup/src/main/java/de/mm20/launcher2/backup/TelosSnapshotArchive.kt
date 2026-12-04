package de.mm20.launcher2.backup

import de.mm20.launcher2.security.SecretString
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/**
 * Snapshot v1: magic, length-prefixed UTF-8 envelope, then a ZIP payload. In encrypted
 * mode, the payload is carried in fixed-size GCM records with an authenticated terminator.
 * The ZIP contains a private manifest of entry names, byte counts and SHA-256 checksums.
 * Use app-private staging directories and call on an I/O dispatcher.
 */
internal object TelosSnapshotArchive {
    private val magic = "TELOSBAK".toByteArray(Charsets.US_ASCII)
    val magicSize: Int get() = magic.size
    private const val VERSION = 1
    private const val ITERATIONS = 600_000
    private const val CHUNK = 65_536
    private const val TAG = 16
    private const val MAX_HEADER = 4096
    private const val AES_MODE = "aes-256-gcm-chunked"
    private const val PLAIN_MODE = "none"

    fun isSnapshotHeader(prefix: ByteArray): Boolean =
        prefix.size >= magicSize && magic.indices.all { prefix[it] == magic[it] }

    fun write(
        sourceDirectory: File,
        outputFile: File,
        passphrase: SecretString?,
        checkpoint: () -> Unit = {},
    ) {
        require(Files.isDirectory(sourceDirectory.toPath(), NOFOLLOW_LINKS))
        require(!outputFile.canonicalFile.toPath().startsWith(sourceDirectory.canonicalFile.toPath()))
        val parent = requireNotNull(outputFile.absoluteFile.parentFile)
        val stage = Files.createTempDirectory(parent.toPath(), ".telos-snapshot-").toFile()
        try {
            val zip = File(stage, "snapshot.zip")
            TelosBackupVerifier.writeSnapshotZip(sourceDirectory, zip, checkpoint)
            val header = Header.create(zip.length(), encrypted = passphrase != null)
            val headerBytes = header.encode()
            val unpublished = File(stage, "snapshot.telosbak.tmp")
            FileOutputStream(unpublished).use { raw ->
                DataOutputStream(raw.buffered(CHUNK)).use { output ->
                    output.write(magic)
                    output.writeInt(headerBytes.size)
                    output.write(headerBytes)
                    zip.inputStream().buffered(CHUNK).use { stream ->
                        transfer(DataInputStream(stream), output, header, headerBytes, passphrase, true, checkpoint)
                    }
                    output.flush()
                    raw.fd.sync()
                }
            }
            checkpoint()
            Files.move(unpublished.toPath(), outputFile.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            stage.deleteRecursively()
        }
    }

    /**
     * Publishes the extracted directory only after all authentication and checksums pass.
     * The destination must be absent or a private, empty directory.
     */
    fun read(
        input: InputStream,
        targetDirectory: File,
        passphrase: SecretString?,
        checkpoint: () -> Unit = {},
    ) {
        checkEmptyTarget(targetDirectory)
        val parent = requireNotNull(targetDirectory.absoluteFile.parentFile)
        val stage = Files.createTempDirectory(parent.toPath(), ".telos-restore-").toFile()
        try {
            val zip = File(stage, "snapshot.zip")
            val reader = DataInputStream(input.buffered(CHUNK))
            val marker = ByteArray(magicSize).also(reader::readFully)
            if (!isSnapshotHeader(marker)) throw IOException("Unrecognized Telos snapshot")
            val headerSize = reader.readInt()
            if (headerSize !in 1..MAX_HEADER) throw IOException("Invalid snapshot header length")
            val headerBytes = ByteArray(headerSize).also(reader::readFully)
            val header = Header.decode(headerBytes)
            zip.outputStream().buffered(CHUNK).use { stream ->
                DataOutputStream(stream).use { output ->
                    transfer(reader, output, header, headerBytes, passphrase, false, checkpoint)
                }
            }
            val extracted = File(stage, "verified")
            check(extracted.mkdir())
            TelosBackupVerifier.extractSnapshotZip(zip, extracted, checkpoint)
            checkpoint()
            checkEmptyTarget(targetDirectory)
            Files.move(extracted.toPath(), targetDirectory.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            stage.deleteRecursively()
        }
    }

    private fun checkEmptyTarget(target: File) {
        if (Files.exists(target.toPath(), NOFOLLOW_LINKS)) {
            require(Files.isDirectory(target.toPath(), NOFOLLOW_LINKS) && target.list()?.isEmpty() == true) {
                "Snapshot staging target must be an empty directory"
            }
        }
    }

    private fun transfer(
        input: DataInputStream,
        output: DataOutputStream,
        header: Header,
        headerBytes: ByteArray,
        passphrase: SecretString?,
        writing: Boolean,
        checkpoint: () -> Unit,
    ) {
        val encryption = header.encryption
        val buffer = ByteArray(CHUNK)
        try {
            if (encryption == null) {
                var remaining = header.payloadSize
                while (remaining > 0) {
                    checkpoint()
                    val size = minOf(CHUNK.toLong(), remaining).toInt()
                    input.readFully(buffer, 0, size)
                    output.write(buffer, 0, size)
                    remaining -= size
                }
            } else {
                if (passphrase == null) throw IOException("Snapshot passphrase required")
                deriveKey(passphrase, encryption.salt).use { key ->
                    val cipher = RecordCipher(key, encryption.iv, headerBytes)
                    var remaining = header.payloadSize
                    var index = 0
                    while (remaining > 0) {
                        checkpoint()
                        val size = minOf(CHUNK.toLong(), remaining).toInt()
                        transferRecord(input, output, buffer, cipher, index++, size, writing)
                        remaining -= size
                    }
                    checkpoint()
                    transferRecord(input, output, buffer, cipher, index, 0, writing)
                }
            }
            if (input.read() != -1) throw IOException("Unexpected bytes after the snapshot payload")
        } finally {
            buffer.fill(0)
        }
    }

    private fun transferRecord(
        input: DataInputStream,
        output: DataOutputStream,
        buffer: ByteArray,
        cipher: RecordCipher,
        index: Int,
        size: Int,
        writing: Boolean,
    ) {
        if (writing) {
            input.readFully(buffer, 0, size)
            output.write(cipher.transform(Cipher.ENCRYPT_MODE, index, size, buffer, size))
        } else {
            val encrypted = ByteArray(size + TAG)
            input.readFully(encrypted)
            val plain = cipher.transform(Cipher.DECRYPT_MODE, index, size, encrypted, encrypted.size)
            try {
                output.write(plain)
            } finally {
                plain.fill(0)
            }
        }
    }

    private class RecordCipher(
        private val key: SecretKey,
        private val iv: ByteArray,
        private val header: ByteArray,
    ) {
        fun transform(mode: Int, index: Int, size: Int, data: ByteArray, count: Int): ByteArray {
            // XOR a distinct record counter into the random base IV. The key is per snapshot.
            val nonce = iv.clone()
            val tail = ByteBuffer.wrap(nonce)
            tail.putInt(8, tail.getInt(8) xor index)
            return Cipher.getInstance("AES/GCM/NoPadding").run {
                init(mode, key, GCMParameterSpec(128, nonce))
                updateAAD(magic)
                updateAAD(header)
                updateAAD(ByteBuffer.allocate(8).putInt(index).putInt(size).array())
                doFinal(data, 0, count)
            }
        }
    }

    private class OwnedAesKey(private val encoded: ByteArray) : SecretKey, AutoCloseable {
        private var cleared = false
        override fun getAlgorithm() = "AES"
        override fun getFormat() = "RAW"
        override fun getEncoded(): ByteArray {
            check(!cleared)
            return encoded.clone()
        }

        override fun close() {
            encoded.fill(0)
            cleared = true
        }
    }

    private fun deriveKey(passphrase: SecretString, salt: ByteArray): OwnedAesKey =
        passphrase.useSecret { secret ->
            require(secret.isNotEmpty() && secret.size <= 1024) { "Invalid snapshot passphrase length" }
            val spec = PBEKeySpec(secret, salt, ITERATIONS, 256)
            try {
                val derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
                try {
                    OwnedAesKey(derived.encoded)
                } finally {
                    runCatching { derived.destroy() }
                }
            } finally {
                spec.clearPassword()
            }
        }

    private class Encryption(val salt: ByteArray, val iv: ByteArray)

    private class Header(val payloadSize: Long, val encryption: Encryption?) {
        fun encode(): ByteArray = buildJsonObject {
            put("version", VERSION)
            put("payloadSize", payloadSize)
            if (encryption == null) {
                put("encryption", PLAIN_MODE)
            } else {
                put("encryption", AES_MODE)
                put("iterations", ITERATIONS)
                val encoder = Base64.getEncoder()
                put("salt", encoder.encodeToString(encryption.salt))
                put("iv", encoder.encodeToString(encryption.iv))
                put("chunkSize", CHUNK)
            }
        }.toString().toByteArray(Charsets.UTF_8)

        companion object {
            fun create(size: Long, encrypted: Boolean): Header {
                require(size in 1..TelosBackupVerifier.maxSnapshotBytes)
                if (!encrypted) return Header(size, null)
                val random = SecureRandom()
                val salt = ByteArray(16).also(random::nextBytes)
                val iv = ByteArray(12).also(random::nextBytes)
                return Header(size, Encryption(salt, iv))
            }

            fun decode(bytes: ByteArray): Header {
                try {
                    val json = Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).jsonObject
                    require(json.getValue("version").jsonPrimitive.int == VERSION)
                    val size = json.getValue("payloadSize").jsonPrimitive.long
                    require(size in 1..TelosBackupVerifier.maxSnapshotBytes)
                    return when (json.getValue("encryption").jsonPrimitive.content) {
                        PLAIN_MODE -> {
                            require(json.keys == setOf("version", "payloadSize", "encryption"))
                            Header(size, null)
                        }
                        AES_MODE -> {
                            require(json.keys == setOf("version", "payloadSize", "encryption", "iterations", "salt", "iv", "chunkSize"))
                            require(json.getValue("iterations").jsonPrimitive.int == ITERATIONS)
                            require(json.getValue("chunkSize").jsonPrimitive.int == CHUNK)
                            val decoder = Base64.getDecoder()
                            val salt = decoder.decode(json.getValue("salt").jsonPrimitive.content)
                            val iv = decoder.decode(json.getValue("iv").jsonPrimitive.content)
                            require(salt.size == 16 && iv.size == 12)
                            Header(size, Encryption(salt, iv))
                        }
                        else -> throw IOException("Unsupported snapshot encryption")
                    }
                } catch (error: RuntimeException) {
                    throw IOException("Invalid or unsupported snapshot header", error)
                }
            }
        }
    }
}
