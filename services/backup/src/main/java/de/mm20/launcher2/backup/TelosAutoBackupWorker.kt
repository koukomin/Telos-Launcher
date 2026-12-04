package de.mm20.launcher2.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.mm20.launcher2.security.SecretString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.koin.core.context.GlobalContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class SnapshotScheduleConfig(
    val treeUri: String,
    val groups: Set<FullSnapshotGroup>,
    val intervalHours: Long,
    val retention: Int,
)

class SnapshotSchedule(
    private val context: Context,
    private val remoteFolders: SnapshotRemoteFolders?,
) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "snapshot-schedule.json"))
    private val lock = Mutex()

    fun current(): SnapshotScheduleConfig? = read()?.config

    suspend fun configure(config: SnapshotScheduleConfig, passphrase: SecretString?) = withContext(Dispatchers.IO) {
        lock.withLock {
            require(config.groups.isNotEmpty() && config.intervalHours in 1..720 && config.retention in 1..100)
            val tree = Uri.parse(config.treeUri)
            val remote = tree.scheme == SNAPSHOT_REMOTE_SCHEME
            if (remote) {
                checkNotNull(remoteFolders).validate(tree)
            } else {
                require(DocumentsContract.isTreeUri(tree))
                check(context.contentResolver.persistedUriPermissions.any {
                    it.uri == tree && it.isReadPermission && it.isWritePermission
                }) { "The backup folder requires persistent read and write access" }
            }
            val sealed = passphrase?.useSecret { chars ->
                val bytes = ByteArray(chars.size * 2)
                try {
                    val buffer = ByteBuffer.wrap(bytes)
                    chars.forEach { buffer.putChar(it) }
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.ENCRYPT_MODE, keystoreKey(create = true))
                    JSONObject()
                        .put("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                        .put("value", Base64.encodeToString(cipher.doFinal(bytes), Base64.NO_WRAP))
                } finally {
                    bytes.fill(0)
                }
            }
            val scheduleId = read()?.takeIf { it.config.treeUri == config.treeUri }?.id ?: identifier()
            val state = JSONObject()
                .put("id", scheduleId)
                .put("tree", config.treeUri)
                .put("groups", JSONArray(config.groups.map { it.key }))
                .put("interval", config.intervalHours)
                .put("retention", config.retention)
                .put("secret", sealed)
            val stream = file.startWrite()
            try {
                stream.write(state.toString().toByteArray())
                file.finishWrite(stream)
            } catch (failure: Exception) {
                file.failWrite(stream)
                throw failure
            }
            val request = PeriodicWorkRequestBuilder<TelosAutoBackupWorker>(config.intervalHours, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .setRequiredNetworkType(if (remote) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED)
                    .build())
                .setInitialDelay(config.intervalHours, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
                .result.get()
            Unit
        }
    }

    suspend fun cancel() = withContext(Dispatchers.IO) {
        lock.withLock {
            file.delete()
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME).result.get()
            Unit
        }
    }

    internal suspend fun run(manager: BackupManager) {
        val (config, sealed, scheduleId) = lock.withLock { read() } ?: return
        val passphrase = sealed?.let { json ->
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, keystoreKey(create = false),
                GCMParameterSpec(128, Base64.decode(json.getString("iv"), Base64.NO_WRAP)))
            val bytes = cipher.doFinal(Base64.decode(json.getString("value"), Base64.NO_WRAP))
            val chars = CharArray(bytes.size / 2)
            try {
                val buffer = ByteBuffer.wrap(bytes)
                for (i in chars.indices) chars[i] = buffer.char
                SecretString(chars)
            } finally {
                bytes.fill(0)
                chars.fill('\u0000')
            }
        }
        try {
            val location = Uri.parse(config.treeUri)
            val prefix = "telos-auto-$scheduleId-"
            val name = "$prefix${System.currentTimeMillis()}-${identifier()}.telosbak"
            manager.createSnapshot(config.groups, passphrase) { snapshot ->
                if (location.scheme == SNAPSHOT_REMOTE_SCHEME) {
                    val remote = checkNotNull(remoteFolders)
                    remote.publish(location, snapshot, name)
                    remote.prune(location, prefix, config.retention)
                } else {
                    val folder = SnapshotDocumentFolder(context, location)
                    folder.publish(snapshot, name)
                    folder.pruneAutomatic(scheduleId, config.retention)
                }
            }
        } finally {
            passphrase?.close()
        }
    }

    private fun read(): State? {
        if (!file.baseFile.exists()) return null
        val json = JSONObject(file.readFully().toString(Charsets.UTF_8))
        val groups = json.getJSONArray("groups")
        return State(
            SnapshotScheduleConfig(
                json.getString("tree"),
                FullSnapshotGroup.entries.filterTo(mutableSetOf()) { group ->
                    (0 until groups.length()).any { groups.getString(it) == group.key }
                },
                json.getLong("interval"),
                json.getInt("retention"),
            ),
            json.optJSONObject("secret"),
            json.getString("id"),
        )
    }

    private fun keystoreKey(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        check(create) { "The snapshot schedule key is unavailable" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build())
            generateKey()
        }
    }

    private fun identifier(): String = UUID.randomUUID().toString().replace("-", "").take(12)

    private data class State(val config: SnapshotScheduleConfig, val secret: JSONObject?, val id: String)

    private companion object {
        const val WORK_NAME = "telos-full-snapshot"
        const val KEY_ALIAS = "telos-full-snapshot-schedule"
    }
}

class TelosAutoBackupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val koin = GlobalContext.get()
            koin.get<SnapshotSchedule>().run(koin.get<BackupManager>())
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        } catch (_: Exception) {
            Result.failure()
        }
    }
}
