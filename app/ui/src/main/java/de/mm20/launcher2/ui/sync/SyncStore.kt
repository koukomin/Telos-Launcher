package de.mm20.launcher2.ui.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object SyncStore {
    // Serialize config rewrites, work files and the history journal, including worker/service races.
    val lock = Mutex()
    val state = MutableStateFlow<Setup?>(null)
    val mode = MutableStateFlow("…")
    val progress = MutableStateFlow<Pair<String, Progress>?>(null)
    val preview = MutableStateFlow<PreviewReport?>(null)
    val running = MutableStateFlow<String?>(null)
    private const val alias = "telos.sync.v1"
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = store.getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
        val info = SecretKeyFactory.getInstance("AES", "AndroidKeyStore").getKeySpec(key, KeyInfo::class.java) as KeyInfo
        @Suppress("DEPRECATION")
        check(info.isInsideSecureHardware)
        return key
    }
    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "telos-sync.bin"))
    fun exists(context: Context) = state.value != null || file(context).baseFile.exists() || File(context.noBackupFilesDir, "telos-sync.bin.bak").exists()
    fun load(context: Context): Setup {
        state.value?.let { return it }
        val data = try { file(context).readFully() } catch (_: java.io.FileNotFoundException) { return Setup().also { save(context, it) } }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data.copyOf(12)))
        return Json.decodeFromString<Setup>(cipher.doFinal(data, 12, data.size - 12).decodeToString()).also { state.value = it }
    }
    fun save(context: Context, setup: Setup) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val bytes = cipher.iv + cipher.doFinal(Json.encodeToString(setup).toByteArray())
        val target = file(context)
        val stream = target.startWrite()
        try {
            stream.write(bytes)
            target.finishWrite(stream)
            state.value = setup
        } catch (e: Exception) {
            target.failWrite(stream)
            throw e
        }
    }
    fun export(setup: Setup, password: String) = SetupBundle.export(
        Json.encodeToString(setup.copy(items = emptyList(), pending = emptyList(), moving = null)).toByteArray(), password)
    fun restore(current: Setup, data: ByteArray, password: String): Setup {
        val imported = Json.decodeFromString<Setup>(SetupBundle.restore(data, password).decodeToString())
        imported.jobs.forEach { it.validate() }
        require(imported.jobs.map { it.id }.distinct().size == imported.jobs.size)
        if (current.pending.isNotEmpty() || current.items.isNotEmpty() || current.moving != null) throw SyncProblem(SyncFailure.HISTORY)
        validateConfig(imported.plain()) // Authenticate and validate before replacing the active setup.
        return imported.copy(items = emptyList(), pending = emptyList(), moving = null,
            jobs = imported.jobs.map { it.copy(initialized = false) })
    }
}
