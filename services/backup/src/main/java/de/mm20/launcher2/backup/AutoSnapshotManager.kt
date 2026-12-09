package de.mm20.launcher2.backup

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import de.mm20.launcher2.coroutines.TelosDispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private object AutoSnapshotKeystore {
    private const val KEY_ALIAS = "telos_auto_snapshot_pass_key"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE)
        ks.load(null)
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return Base64.getEncoder().encodeToString(combined)
    }

    fun decrypt(encodedText: String): String? {
        if (encodedText.isEmpty()) return ""
        val bytes = kotlin.runCatching { Base64.getDecoder().decode(encodedText) }.getOrNull() ?: return null
        if (bytes.size < 12) return null
        return kotlin.runCatching {
            val iv = bytes.sliceArray(0..11)
            val encrypted = bytes.sliceArray(12..bytes.lastIndex)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val spec = GCMParameterSpec(128, iv)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), spec)
            java.lang.String(cipher.doFinal(encrypted), Charsets.UTF_8).toString()
        }.getOrNull()
    }
}

class AutoSnapshotManager(
    private val context: Context,
    private val backupManager: BackupManager,
) {
    companion object {
        private const val TAG = "AutoSnapshotManager"
        private const val PREFS_NAME = "auto_snapshot_prefs"
        private const val PRIMARY_SNAPSHOT = "telos_auto_snapshot.tlbk"
        private const val PREV_SNAPSHOT = "telos_auto_snapshot_prev.tlbk"
        private const val TMP_SNAPSHOT = "telos_auto_snapshot.tmp"

        private const val KEY_ENABLED = "auto_backup_enabled"
        private const val KEY_TREE_URI = "auto_backup_tree_uri"
        private const val KEY_DISABLED = "auto_backup_explicitly_disabled"
        private const val KEY_SETUP_DONE = "auto_backup_setup_completed"
        private const val KEY_RESTORE_EVALUATED = "auto_restore_evaluated"
        private const val KEY_LAST_TIME = "auto_backup_last_time"
        private const val KEY_ENCRYPTED = "auto_backup_has_password"
        private const val KEY_ENCRYPTED_STORED_PASS = "auto_backup_enc_pass"
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() as kotlin.coroutines.CoroutineContext)
    private var isObserving = false

    val autoBackupEnabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)

    val setupCompleted: Boolean
        get() = prefs.getBoolean(KEY_SETUP_DONE, false)

    val explicitlyDisabled: Boolean
        get() = prefs.getBoolean(KEY_DISABLED, false)

    val restoreEvaluated: Boolean
        get() = prefs.getBoolean(KEY_RESTORE_EVALUATED, false)

    val lastBackupTime: Long
        get() = prefs.getLong(KEY_LAST_TIME, 0L)

    val treeUri: Uri?
        get() {
            val str = prefs.getString(KEY_TREE_URI, null)
            return if (!str.isNullOrBlank()) Uri.parse(str) else null
        }

    fun getStoredPassword(): String? {
        val enc = prefs.getString(KEY_ENCRYPTED_STORED_PASS, null) ?: return null
        return AutoSnapshotKeystore.decrypt(enc)
    }

    fun setExplicitlyDisabled(disabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_DISABLED, disabled)
            .putBoolean(KEY_SETUP_DONE, true)
            .apply()
    }

    fun configureAutoBackup(treeUri: Uri?, password: String? = null) {
        if (treeUri != null) {
            kotlin.runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
        }
        val isPass = !password.isNullOrBlank()
        val encPass = if (isPass) AutoSnapshotKeystore.encrypt(password!!) else null

        prefs.edit()
            .putString(KEY_TREE_URI, treeUri?.toString())
            .putBoolean(KEY_ENABLED, treeUri != null)
            .putBoolean(KEY_SETUP_DONE, true)
            .putBoolean(KEY_DISABLED, treeUri == null)
            .putBoolean(KEY_ENCRYPTED, isPass)
            .putString(KEY_ENCRYPTED_STORED_PASS, encPass)
            .apply()

        if (treeUri != null) {
            triggerImmediateBackup()
        }
    }

    fun triggerImmediateBackup() {
        scope.launch {
            performAutoBackup()
        }
    }

    @OptIn(FlowPreview::class)
    fun startObservingChanges(flows: List<Flow<Any?>>) {
        if (isObserving || flows.isEmpty()) return
        isObserving = true

        combine(flows) { it }
            .debounce(4000L)
            .onEach {
                if (autoBackupEnabled && restoreEvaluated) {
                    performAutoBackup()
                }
            }
            .launchIn(scope)
    }

    suspend fun performAutoBackup(): Boolean = mutex.withLock {
        if (!restoreEvaluated) {
            Log.w(TAG, "Guard active: Skipping auto-backup write before restore evaluation finishes.")
            return false
        }
        if (!autoBackupEnabled) return false

        return withContext(TelosDispatchers.Disk) {
            try {
                val password = getStoredPassword()
                val cacheDir = context.cacheDir
                val tmpFile = File(cacheDir, TMP_SNAPSHOT)
                if (tmpFile.exists()) tmpFile.delete()

                val tmpUri = Uri.fromFile(tmpFile)
                backupManager.backup(tmpUri, password = password)

                if (!tmpFile.exists() || tmpFile.length() <= 0L) {
                    Log.e(TAG, "Tmp snapshot generation failed or empty")
                    return@withContext false
                }

                // 1. Local mirror update in noBackupFilesDir
                val mirrorDir = File(context.noBackupFilesDir, "auto_snapshots")
                if (!mirrorDir.exists()) mirrorDir.mkdirs()

                val primaryLocal = File(mirrorDir, PRIMARY_SNAPSHOT)
                val prevLocal = File(mirrorDir, PREV_SNAPSHOT)

                if (primaryLocal.exists()) {
                    primaryLocal.copyTo(prevLocal, overwrite = true)
                }
                tmpFile.copyTo(primaryLocal, overwrite = true)

                // 2. Public SAF Storage folder update
                val safTree = treeUri
                if (safTree != null) {
                    kotlin.runCatching {
                        val folder = SnapshotDocumentFolder(context, safTree)
                        folder.publish(primaryLocal, PRIMARY_SNAPSHOT)
                    }.onFailure { e ->
                        Log.e(TAG, "Failed to publish snapshot to SAF folder", e)
                    }
                }

                tmpFile.delete()
                prefs.edit().putLong(KEY_LAST_TIME, System.currentTimeMillis()).apply()
                Log.i(TAG, "Auto-snapshot successfully created and synced.")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to perform auto-backup", e)
                false
            }
        }
    }

    suspend fun restoreLatestAutoSnapshot(
        onPasswordRequired: suspend () -> String?
    ): Boolean = mutex.withLock {
        return withContext(TelosDispatchers.Disk) {
            val targetFile = findLatestSnapshotFile()
            if (targetFile == null || !targetFile.exists()) {
                Log.w(TAG, "No snapshot file available for restore")
                return@withContext false
            }

            val isEncrypted = isSnapshotEncrypted(targetFile)
            var password = getStoredPassword()
            if (isEncrypted && password.isNullOrBlank()) {
                password = onPasswordRequired()
                if (password.isNullOrBlank()) return@withContext false
            }

            try {
                val failures = backupManager.restore(Uri.fromFile(targetFile), password = password)
                failures == 0
            } catch (e: Exception) {
                Log.e(TAG, "Failed to restore latest auto-snapshot", e)
                false
            }
        }
    }

    suspend fun hasSnapshotInTree(treeUri: Uri): Boolean = withContext(TelosDispatchers.Disk) {
        kotlin.runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val cursor = context.contentResolver.query(
                children,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null
            )
            var found = false
            if (cursor != null) {
                try {
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(0) ?: continue
                        if (name == PRIMARY_SNAPSHOT || name == PREV_SNAPSHOT) {
                            found = true
                            break
                        }
                    }
                } finally {
                    cursor.close()
                }
            }
            found
        }.getOrDefault(false)
    }

    suspend fun restoreFromSafTree(
        treeUri: Uri,
        onPasswordRequired: suspend () -> String?
    ): Boolean = mutex.withLock {
        return withContext(TelosDispatchers.Disk) {
            try {
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                val resolver = context.contentResolver

                val cursor = resolver.query(
                    children,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME
                    ),
                    null, null, null
                )

                var targetDocUri: Uri? = null
                if (cursor != null) {
                    try {
                        var primaryDocId: String? = null
                        var prevDocId: String? = null
                        while (cursor.moveToNext()) {
                            val name = cursor.getString(1) ?: continue
                            val id = cursor.getString(0) ?: continue
                            if (name == PRIMARY_SNAPSHOT) primaryDocId = id
                            if (name == PREV_SNAPSHOT) prevDocId = id
                        }
                        val chosenId = primaryDocId ?: prevDocId
                        if (chosenId != null) {
                            targetDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, chosenId)
                        }
                    } finally {
                        cursor.close()
                    }
                }

                if (targetDocUri == null) {
                    Log.i(TAG, "No snapshot file found in selected SAF tree")
                    return@withContext false
                }

                val tmpFile = File(context.cacheDir, "saf_restore_tmp.telosbak")
                if (tmpFile.exists()) tmpFile.delete()

                val input = resolver.openInputStream(targetDocUri!!)
                if (input != null) {
                    try {
                        val output = FileOutputStream(tmpFile)
                        try {
                            val buffer = ByteArray(8192)
                            var bytesRead = input.read(buffer)
                            while (bytesRead != -1) {
                                output.write(buffer, 0, bytesRead)
                                bytesRead = input.read(buffer)
                            }
                        } finally {
                            output.close()
                        }
                    } finally {
                        input.close()
                    }
                } else return@withContext false

                if (!tmpFile.exists() || tmpFile.length() <= 0L) return@withContext false

                val isEncrypted = isSnapshotEncrypted(tmpFile)
                var password = getStoredPassword()
                if (isEncrypted && password.isNullOrBlank()) {
                    password = onPasswordRequired()
                    if (password.isNullOrBlank()) return@withContext false
                }

                val failures = backupManager.restore(Uri.fromFile(tmpFile), password = password)
                tmpFile.delete()
                if (failures == 0) {
                    prefs.edit().putBoolean(KEY_RESTORE_EVALUATED, true).apply()
                    return@withContext true
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to restore snapshot from SAF tree", e)
            }
            false
        }
    }

    /**
     * Smart One-Time Auto-Restore on fresh install / unconfigured state.
     */
    suspend fun evaluateAndAutoRestore(
        isFreshInstall: Boolean,
        onPasswordRequired: suspend () -> String?
    ): Boolean = mutex.withLock {
        if (restoreEvaluated) return false

        return withContext(TelosDispatchers.Disk) {
            if (!isFreshInstall) {
                // Not a fresh install - user already has configured state
                prefs.edit().putBoolean(KEY_RESTORE_EVALUATED, true).apply()
                return@withContext false
            }

            val targetFile = findLatestSnapshotFile()

            if (targetFile == null || !targetFile.exists()) {
                Log.i(TAG, "No auto-snapshot found for auto-restore.")
                prefs.edit().putBoolean(KEY_RESTORE_EVALUATED, true).apply()
                return@withContext false
            }

            // Check if encrypted
            val isEncrypted = isSnapshotEncrypted(targetFile)
            var password: String? = getStoredPassword()
            if (isEncrypted && password.isNullOrBlank()) {
                password = onPasswordRequired()
                if (password.isNullOrBlank()) {
                    Log.w(TAG, "Auto-restore cancelled by user during password entry.")
                    prefs.edit().putBoolean(KEY_RESTORE_EVALUATED, true).apply()
                    return@withContext false
                }
            }

            try {
                val restoredFailures = backupManager.restore(Uri.fromFile(targetFile), password = password)
                if (restoredFailures == 0) {
                    Log.i(TAG, "Auto-snapshot successfully restored!")
                    prefs.edit().putBoolean(KEY_RESTORE_EVALUATED, true).apply()
                    return@withContext true
                }
            } catch (e: Exception) {
                Log.e(TAG, "Auto-restore failed", e)
            }

            prefs.edit().putBoolean(KEY_RESTORE_EVALUATED, true).apply()
            false
        }
    }

    private fun findLatestSnapshotFile(): File? {
        val mirrorDir = File(context.noBackupFilesDir, "auto_snapshots")
        val pLocal = File(mirrorDir, PRIMARY_SNAPSHOT)
        val prevLocalFile = File(mirrorDir, PREV_SNAPSHOT)

        var targetFile: File? = if (pLocal.exists() && pLocal.length() > 0) pLocal else null
        if (targetFile == null) {
            targetFile = if (prevLocalFile.exists() && prevLocalFile.length() > 0) prevLocalFile else null
        }

        // Also check default public folder if accessible
        if (targetFile == null) {
            val publicDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "TelosLauncher")
            val pubPrimary = File(publicDir, PRIMARY_SNAPSHOT)
            val pubPrev = File(publicDir, PREV_SNAPSHOT)
            targetFile = if (pubPrimary.exists() && pubPrimary.length() > 0) pubPrimary else if (pubPrev.exists() && pubPrev.length() > 0) pubPrev else null
        }

        return targetFile
    }

    private fun isSnapshotEncrypted(file: File): Boolean {
        return kotlin.runCatching {
            val stream = FileInputStream(file)
            try {
                val magic = ByteArray(4)
                if (stream.read(magic) == 4) {
                    java.lang.String(magic, Charsets.UTF_8).toString() == "TLBQ"
                } else false
            } finally {
                stream.close()
            }
        }.getOrDefault(false)
    }
}
