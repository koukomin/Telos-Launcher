package de.mm20.launcher2.ui.contacts

import android.content.ContentProviderOperation
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.RawContacts
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import de.mm20.launcher2.comms.model.DialerContact
import de.mm20.launcher2.comms.repository.ContactDirectoryRepository
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class DeletedCard(
    val originalContact: Long,
    val lookup: String,
    val deletedAt: Long,
    val name: String,
    val phones: List<String>,
    val vcard: String,
)

internal data class TrashContact(val token: String, val displayName: String, val phones: List<String>, val expiresAt: Long)

internal object ContactTrash {
    private const val RETENTION = 30L * 24 * 60 * 60 * 1000
    private const val MAX_ENTRIES = 64
    private const val MAX_CARD_BYTES = 512 * 1024
    private const val MAX_ENTRY_BYTES = 3 * MAX_CARD_BYTES
    private const val KEY = "telos-contacts-trash-v1"
    private val tokenPattern = Regex("[0-9a-f-]{36}")
    private val lock = Mutex()

    suspend fun move(
        context: Context,
        contact: DialerContact,
        importer: ContactDirectoryRepository,
    ): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val resolver = context.contentResolver
            val reference = lookupContact(resolver, contact.id) ?: return@withLock false
            val allRaw = "${RawContacts.CONTACT_ID}=? AND ${RawContacts.DELETED}=0"
            val local = "$allRaw AND ${RawContacts.ACCOUNT_NAME} IS NULL AND ${RawContacts.ACCOUNT_TYPE} IS NULL " +
                "AND ${RawContacts.DATA_SET} IS NULL AND ${RawContacts.RAW_CONTACT_IS_READ_ONLY}=0"
            val args = arrayOf(reference.id.toString())
            val expected = resolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts._ID), allRaw, args, null)
                ?.use { it.count } ?: return@withLock false
            val localRows = resolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts._ID), local, args, null)
                ?.use { it.count } ?: return@withLock false
            if (expected !in 1..32 || localRows != expected) return@withLock false

            val dest = directory(context)
            require(entries(dest).size < MAX_ENTRIES)
            val id = UUID.randomUUID().toString()
            val output = ByteArrayOutputStream()
            openContactCard(resolver, reference).use { require(it.copyBoundedTo(output, MAX_CARD_BYTES) > 0) }
            val card = DeletedCard(
                reference.id, reference.lookup, System.currentTimeMillis(),
                contact.displayName, contact.phoneNumbers, output.toString(Charsets.UTF_8.name()),
            )
            if (!importer.canRestoreVcf(card.vcard)) return@withLock false
            val file = File(dest, "$id.pending")
            write(file, id, card)
            val ops = arrayListOf(
                ContentProviderOperation.newAssertQuery(Contacts.CONTENT_URI)
                    .withSelection("${Contacts._ID}=? AND ${Contacts.LOOKUP_KEY}=?",
                        arrayOf(reference.id.toString(), reference.lookup)).withExpectedCount(1).build(),
                ContentProviderOperation.newAssertQuery(RawContacts.CONTENT_URI)
                    .withSelection(allRaw, args).withExpectedCount(expected).build(),
                ContentProviderOperation.newDelete(RawContacts.CONTENT_URI)
                    .withSelection(local, args).withExpectedCount(expected).build(),
            )
            // Leave the staged copy on an uncertain failure. It becomes recoverable only
            // after the original lookup no longer resolves; never delete before the copy is durable.
            resolver.applyBatch(ContactsContract.AUTHORITY, ops)
            file.renameTo(File(dest, "$id.card"))
            true
        }
    }

    suspend fun list(context: Context): List<TrashContact> = withContext(Dispatchers.IO) {
        lock.withLock {
            entries(directory(context)).mapNotNull { file ->
                val id = file.nameWithoutExtension
                val card = runCatching { readAvailable(context, file, id) }.getOrNull() ?: return@mapNotNull null
                Triple(card.deletedAt, id, TrashContact(id, card.name, card.phones, card.deletedAt + RETENTION))
            }.sortedByDescending { it.first }.map { it.third }
        }
    }

    suspend fun restore(
        context: Context,
        token: String,
        importer: ContactDirectoryRepository,
    ): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val file = item(context, token) ?: return@withLock false
            val card = readAvailable(context, file, token) ?: return@withLock false
            if (importer.importVcf(card.vcard) != 1) return@withLock false
            file.delete()
        }
    }

    suspend fun discard(context: Context, token: String): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val file = item(context, token) ?: return@withLock false
            file.delete()
        }
    }

    private fun readAvailable(context: Context, file: File, id: String): DeletedCard? {
        val resolver = context.contentResolver
        val card = read(file, id)
        if (card.deletedAt + RETENTION < System.currentTimeMillis()) return null
        if (file.extension == "pending" &&
            Contacts.lookupContact(resolver, Contacts.getLookupUri(card.originalContact, card.lookup)) != null) return null
        return card
    }

    private fun directory(context: Context) = File(context.noBackupFilesDir, "contacts-trash").apply {
        check(isDirectory || mkdirs())
    }

    private fun entries(dir: File): List<File> {
        val cutoff = System.currentTimeMillis() - RETENTION
        return dir.listFiles().orEmpty().filter {
            it.extension in setOf("card", "pending") && tokenPattern.matches(it.nameWithoutExtension)
        }.filter {
            if (it.lastModified() < cutoff) { AtomicFile(it).delete(); false } else true
        }
    }

    private fun item(context: Context, token: String): File? =
        if (!tokenPattern.matches(token)) null else entries(directory(context)).firstOrNull { it.nameWithoutExtension == token }

    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY, null) as? SecretKey)?.let { return it }
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    private fun write(file: File, token: String, data: DeletedCard) {
        val plain = Json.encodeToString(DeletedCard.serializer(), data).toByteArray()
        require(plain.size + 28 <= MAX_ENTRY_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key(create = true))
            updateAAD(token.toByteArray())
        }
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(cipher.iv)
            stream.write(cipher.doFinal(plain))
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
    }

    private fun read(file: File, token: String): DeletedCard {
        val buffer = ByteArrayOutputStream()
        AtomicFile(file).openRead().use { input -> input.copyBoundedTo(buffer, MAX_ENTRY_BYTES) }
        val bytes = buffer.toByteArray()
        require(bytes.size >= 28)
        val plain = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            updateAAD(token.toByteArray())
            doFinal(bytes, 12, bytes.size - 12)
        }
        return Json.decodeFromString(DeletedCard.serializer(), plain.toString(Charsets.UTF_8))
    }
}
