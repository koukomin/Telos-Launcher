package de.mm20.launcher2.ui.comms

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Draft metadata and attachment copies are encrypted and excluded from Android backup. */
internal class MessageDraftArchive(context: Context, directory: File? = null) {
    private val app = context.applicationContext
    private val dir = (directory ?: File(app.noBackupFilesDir, "message_drafts")).apply { mkdirs() }
    private val blobs = File(dir, "attachments").apply { mkdirs() }
    private val meta = AtomicFile(File(dir, "drafts.enc"))
    private val cache = File(app.cacheDir, "message_draft_restore").apply { mkdirs() }
    private val known = mutableMapOf<String, String>()
    private val unavailable = mutableSetOf<String>()
    data class Loaded(val drafts: Map<String, MessageDraft>, val complete: Boolean)
    private val maxAttachmentBytes = 25L * 1024 * 1024

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("telos_message_drafts_v1", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("telos_message_drafts_v1", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }

    private fun cipher(mode: Int, iv: ByteArray? = null): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
        if (iv == null) init(mode, key()) else init(mode, key(), GCMParameterSpec(128, iv))
    }

    private fun encrypt(target: AtomicFile, input: InputStream, limit: Long) {
        val crypt = cipher(Cipher.ENCRYPT_MODE)
        val out = target.startWrite()
        try {
            out.write(crypt.iv)
            val buf = ByteArray(32 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n == 0) {
                    val byte = input.read()
                    if (byte < 0) break
                    total++
                    require(total <= limit) { "Draft attachment too large" }
                    crypt.update(byteArrayOf(byte.toByte()))?.let(out::write)
                    continue
                }
                total += n
                require(total <= limit) { "Draft attachment too large" }
                crypt.update(buf, 0, n)?.let(out::write)
            }
            out.write(crypt.doFinal())
            target.finishWrite(out)
        } catch (e: Exception) {
            target.failWrite(out)
            throw e
        }
    }

    private fun decrypt(source: AtomicFile, output: java.io.OutputStream, limit: Long) {
        source.openRead().use { input ->
            val iv = ByteArray(12)
            var pos = 0
            while (pos < iv.size) {
                val read = input.read(iv, pos, iv.size - pos)
                require(read > 0) { "Invalid draft" }
                pos += read
            }
            val crypt = cipher(Cipher.DECRYPT_MODE, iv)
            val buf = ByteArray(32 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n == 0) continue
                total += n
                require(total <= limit + 16) { "Invalid draft size" }
                crypt.update(buf, 0, n)?.let(output::write)
            }
            output.write(crypt.doFinal())
        }
    }

    private fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    fun load(): Loaded {
        if (!meta.baseFile.exists() && !File(meta.baseFile.path + ".bak").exists()) return Loaded(emptyMap(), true)
        val bytes = java.io.ByteArrayOutputStream()
        decrypt(meta, bytes, 4L * 1024 * 1024)
        val root = JSONObject(bytes.toString("UTF-8"))
        require(root.optInt("version") == 1)
        val items = root.getJSONArray("drafts")
        var complete = true
        val result = buildMap {
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                val attachments = item.getJSONArray("attachments")
                val uris = buildList {
                    for (j in 0 until attachments.length()) {
                        val part = attachments.getJSONObject(j)
                        val original = Uri.parse(part.getString("source"))
                        val id = part.optString("blob")
                        if (!id.matches(Regex("[0-9a-f]{64}"))) { complete = false; add(original); continue }
                        val mime = part.optString("mime", "application/octet-stream")
                        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                            ?.takeIf { it.matches(Regex("[a-zA-Z0-9]{1,10}")) }.orEmpty()
                        val file = File(cache, if (ext.isEmpty()) id else "$id.$ext")
                        val tmp = File(cache, "$id.tmp")
                        try {
                            tmp.outputStream().use { decrypt(AtomicFile(File(blobs, id)), it, maxAttachmentBytes) }
                            check(tmp.renameTo(file))
                            val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
                            known[uri.toString()] = id
                            add(uri)
                        } catch (_: Exception) {
                            complete = false
                            known[original.toString()] = id
                            unavailable += original.toString()
                            tmp.delete()
                            add(original) // Retain the reference so the user can retry or remove it.
                        }
                    }
                }
                put(item.getString("key"), MessageDraft(item.getString("body"), uris))
            }
        }
        return Loaded(result, complete)
    }

    /** Returns false if a selected attachment could not be copied for restoration. */
    fun save(drafts: Map<String, MessageDraft>, refreshUris: Set<String>): Boolean {
        val nextKnown = mutableMapOf<String, String>()
        val recovered = mutableSetOf<String>()
        val keep = mutableSetOf<String>()
        var complete = true
        val items = JSONArray()
        for ((key, draft) in drafts) {
            val parts = JSONArray()
            for (uri in draft.attachments) {
                val source = uri.toString()
                val refresh = source in refreshUris
                val id = if (!refresh) known[source] ?: hash(java.util.UUID.randomUUID().toString())
                    else hash(java.util.UUID.randomUUID().toString())
                val target = AtomicFile(File(blobs, id))
                val mime = runCatching { app.contentResolver.getType(uri) }.getOrNull() ?: "application/octet-stream"
                val exists = if (target.baseFile.exists()) true else try {
                    val input = app.contentResolver.openInputStream(uri) ?: error("Attachment unavailable")
                    input.use { encrypt(target, it, maxAttachmentBytes) }
                    true
                } catch (_: Exception) { false }
                if (exists) {
                    keep += id
                    nextKnown[source] = id
                    if (refresh) recovered += source
                    if (!refresh && source in unavailable) complete = false
                } else complete = false
                parts.put(JSONObject().put("source", source).put("mime", mime).put("blob", if (exists) id else ""))
            }
            items.put(JSONObject().put("key", key).put("body", draft.body).put("attachments", parts))
        }
        val data = JSONObject().put("version", 1).put("drafts", items).toString().toByteArray(Charsets.UTF_8)
        data.inputStream().use { encrypt(meta, it, 4L * 1024 * 1024) }
        known.clear()
        known.putAll(nextKnown)
        unavailable.removeAll(recovered)
        blobs.listFiles()?.filter { it.name.matches(Regex("[0-9a-f]{64}")) && it.name !in keep }?.forEach(File::delete)
        return complete
    }
}
