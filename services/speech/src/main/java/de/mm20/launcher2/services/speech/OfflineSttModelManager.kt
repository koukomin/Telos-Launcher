package de.mm20.launcher2.services.speech

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

data class SttLanguageModel(
    val code: String,
    val name: String,
    val downloadUrl: String,
    val expectedSha256: String? = null,
    val estimatedSizeBytes: Long = 40_000_000L
)

enum class SttModelStatus { NotInstalled, Downloading, Verifying, Cancelling, Installing, Ready, Error }

data class SttModelState(
    val status: SttModelStatus = SttModelStatus.NotInstalled,
    val progress: Float = 0f,
    val currentLanguage: String = "en",
    val error: String? = null
)

class OfflineSttModelManager(private val context: Context) {

    private val activeDownloads = ConcurrentHashMap.newKeySet<String>()
    private val downloadControls = ConcurrentHashMap<String, ModelDownloadControl>()
    private val _modelStates = MutableStateFlow<Map<String, SttModelState>>(emptyMap())
    val modelStates: StateFlow<Map<String, SttModelState>> = _modelStates.asStateFlow()

    companion object {
        private const val TAG = "OfflineSttModelManager"

        val SUPPORTED_LANGUAGES = listOf(
            "en", "el", "de", "es", "fr", "it", "pt", "ru", "tr", "nl",
            "pl", "cs", "uk", "zh", "ja", "ko", "hi", "ar", "fa", "vi"
        )

        fun getModelInfo(langCode: String): SttLanguageModel? {
            val baseLang = langCode.substringBefore("-").lowercase(Locale.ROOT)
            val displayName = Locale.forLanguageTag(langCode).getDisplayName(Locale.getDefault()).ifBlank { langCode }

            // Map to lightweight Vosk small model URLs
            val modelName = when (baseLang) {
                "en" -> "vosk-model-small-en-us-0.15"
                "el" -> "vosk-model-el-gr-0.5"
                "de" -> "vosk-model-small-de-0.15"
                "es" -> "vosk-model-small-es-0.42"
                "fr" -> "vosk-model-small-fr-0.22"
                "it" -> "vosk-model-small-it-0.22"
                "pt" -> "vosk-model-small-pt-0.3"
                "ru" -> "vosk-model-small-ru-0.22"
                "tr" -> "vosk-model-small-tr-0.3"
                "nl" -> "vosk-model-small-nl-0.22"
                "pl" -> "vosk-model-small-pl-0.22"
                "cs" -> "vosk-model-small-cs-0.4-rhasspy"
                "uk" -> "vosk-model-small-uk-0.22"
                "zh" -> "vosk-model-small-cn-0.22"
                "ja" -> "vosk-model-small-ja-0.22"
                "ko" -> "vosk-model-small-ko-0.22"
                "hi" -> "vosk-model-small-hi-0.22"
                "ar" -> "vosk-model-ar-mgb2-0.4"
                "fa" -> "vosk-model-small-fa-0.5"
                "vi" -> "vosk-model-small-vn-0.4"
                else -> return null
            }
            
            // Expected SHA-256 for a few popular ones (can be expanded later)
            val expectedSha256 = when (baseLang) {
                "en" -> "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"
                else -> null
            }
            
            return SttLanguageModel(
                code = langCode,
                name = displayName,
                downloadUrl = "https://alphacephei.com/vosk/models/$modelName.zip",
                expectedSha256 = expectedSha256
            )
        }
    }

    fun getModelDir(langCode: String): File {
        // The language becomes a path segment and deleteModel() deletes it
        // recursively: ".." would point at filesDir itself. Only known
        // languages may ever name a directory.
        val baseLang = langCode.substringBefore("-").lowercase(Locale.ROOT)
        require(baseLang in SUPPORTED_LANGUAGES) { "Unsupported language model: $langCode" }
        return File(context.filesDir, "stt_models/$baseLang")
    }

    fun isModelInstalled(langCode: String): Boolean {
        if (langCode.substringBefore("-").lowercase(Locale.ROOT) !in SUPPORTED_LANGUAGES) return false
        val dir = getModelDir(langCode)
        if (!dir.exists() || !dir.isDirectory) return false
        val children = dir.listFiles()
        return children != null && children.isNotEmpty()
    }

    suspend fun downloadModel(langCode: String, onProgress: ((Float) -> Unit)? = null): Result<File> = withContext(Dispatchers.IO) {
        val baseLang = langCode.substringBefore("-").lowercase(Locale.ROOT)
        val info = getModelInfo(langCode)
        if (info == null) {
            val err = "Unsupported language model: $langCode"
            updateState(langCode, SttModelStatus.Error, 0f, err)
            return@withContext Result.failure(Exception(err))
        }
        val targetDir = getModelDir(langCode)
        val tmpZip = File(context.filesDir, "stt_models/tmp_${baseLang}.zip")

        // The IME and settings can request the same model simultaneously.
        // Never allow two operations sharing its temporary files.
        if (!activeDownloads.add(baseLang)) {
            return@withContext Result.failure(IllegalStateException("Model operation already running"))
        }
        val control = ModelDownloadControl()
        val downloadContext = currentCoroutineContext()
        val tmpExtractDir = File(context.filesDir, "stt_models/extract_${baseLang}")
        var connection: HttpURLConnection? = null
        downloadControls[baseLang] = control

        fun checkpoint() {
            downloadContext.ensureActive()
            control.check()
        }

        fun report(status: SttModelStatus, progress: Float) = control.report {
            updateState(langCode, status, progress)
        }

        var result: Result<File> = Result.failure(IllegalStateException("Model installation did not complete"))
        try {
            checkpoint()
            report(SttModelStatus.Downloading, 0f)
            targetDir.parentFile?.mkdirs()

            val url = URL(info.downloadUrl)
            val http = (url.openConnection() as HttpURLConnection).also { connection = it }
            http.connectTimeout = 15_000
            http.readTimeout = 30_000
            http.connect()
            checkpoint()

            if (http.responseCode != HttpURLConnection.HTTP_OK) {
                throw java.io.IOException("HTTP Error ${http.responseCode}")
            }

            val totalSize = http.contentLengthLong.takeIf { it > 0 } ?: info.estimatedSizeBytes
            var downloaded = 0L
            val md = MessageDigest.getInstance("SHA-256")

            http.inputStream.use { input ->
                FileOutputStream(tmpZip).use { output ->
                    val buffer = ByteArray(8192)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        checkpoint()
                        output.write(buffer, 0, read)
                        md.update(buffer, 0, read)
                        downloaded += read
                        val progress = (downloaded.toFloat() / totalSize.toFloat()).coerceIn(0f, 1f)
                        report(SttModelStatus.Downloading, progress)
                        onProgress?.invoke(progress)
                    }
                }
            }

            checkpoint()
            report(SttModelStatus.Verifying, 1f)

            if (info.expectedSha256 != null) {
                val actualSha256 = md.digest().joinToString("") { java.lang.String.format(Locale.US, "%02x", it) }
                if (actualSha256 != info.expectedSha256) {
                    throw SecurityException("Model checksum mismatch")
                }
            }

            // Extract zip to tmpDir then atomic swap
            tmpExtractDir.deleteRecursively()
            tmpExtractDir.mkdirs()

            val destPath = tmpExtractDir.toPath().toAbsolutePath().normalize()

            ZipInputStream(tmpZip.inputStream()).use { zipInput ->
                var entry = zipInput.nextEntry
                while (entry != null) {
                    checkpoint()
                    val outPath = destPath.resolve(entry.name).normalize()
                    if (!outPath.startsWith(destPath)) {
                        throw SecurityException("Zip entry traverses outside target directory: ${entry.name}")
                    }
                    val outFile = outPath.toFile()
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { out ->
                            val buffer = ByteArray(8192)
                            var read: Int
                            while (zipInput.read(buffer).also { read = it } != -1) {
                                checkpoint()
                                out.write(buffer, 0, read)
                            }
                        }
                    }
                    zipInput.closeEntry()
                    entry = zipInput.nextEntry
                }
            }

            tmpZip.delete()

            // Find extracted root directory inside tmpExtractDir
            val extractedRoot = tmpExtractDir.listFiles()?.firstOrNull { it.isDirectory } ?: tmpExtractDir

            // Do not accept cancellation once publication starts. The installed model
            // remains untouched until the archive has been fully downloaded and extracted.
            checkpoint()
            control.beginInstall {
                updateState(langCode, SttModelStatus.Installing, 1f)
            }
            // Atomic swap
            targetDir.deleteRecursively()
            if (!extractedRoot.renameTo(targetDir)) {
                // Fallback copy if renameTo across filesystems fails
                extractedRoot.copyRecursively(targetDir, overwrite = true)
                tmpExtractDir.deleteRecursively()
            }

            Log.i(TAG, "STT Model for $langCode installed successfully to ${targetDir.absolutePath}")
            result = Result.success(targetDir)
        } catch (e: Exception) {
            if (e !is CancellationException && !control.cancelled) {
                Log.e(TAG, "Failed to download STT model for $langCode", e)
            }
            result = Result.failure(e)
        } finally {
            runCatching { connection?.disconnect() }
            runCatching { tmpZip.delete() }
            runCatching { tmpExtractDir.deleteRecursively() }
            // Cleanup precedes terminal status, so Retry cannot race old temporary files.
            control.finish {
                val error = result.exceptionOrNull()
                when {
                    error == null -> updateState(langCode, SttModelStatus.Ready, 1f)
                    control.cancelled || error is CancellationException -> {
                        val installed = isModelInstalled(langCode)
                        updateState(langCode, if (installed) SttModelStatus.Ready else SttModelStatus.NotInstalled, if (installed) 1f else 0f)
                    }
                    else -> updateState(langCode, SttModelStatus.Error, 0f, error.localizedMessage)
                }
                downloadControls.remove(baseLang, control)
                activeDownloads.remove(baseLang)
            }
        }
        // Cancellation of the caller must remain structured; an explicit model
        // cancellation, by contrast, should not cancel the caller's whole scope.
        downloadContext.ensureActive()
        if (control.cancelled) Result.failure(ModelDownloadCancelled()) else result
    }

    fun cancelDownload(langCode: String): Boolean {
        val baseLang = langCode.substringBefore("-").lowercase(Locale.ROOT)
        return downloadControls[baseLang]?.requestCancel {
            updateState(langCode, SttModelStatus.Cancelling, 0f)
        } ?: false
    }

    fun deleteModel(langCode: String): Boolean {
        val baseLang = langCode.substringBefore("-").lowercase(Locale.ROOT)
        if (baseLang !in SUPPORTED_LANGUAGES) return false
        if (!activeDownloads.add(baseLang)) return false
        return try {
            val deleted = getModelDir(langCode).deleteRecursively()
            if (deleted) updateState(langCode, SttModelStatus.NotInstalled, 0f)
            deleted
        } finally {
            activeDownloads.remove(baseLang)
        }
    }

    private fun updateState(langCode: String, status: SttModelStatus, progress: Float, error: String? = null) {
        val baseLang = langCode.substringBefore("-").lowercase(Locale.ROOT)
        _modelStates.update { current ->
            current + (baseLang to SttModelState(status, progress, baseLang, error))
        }
    }
}

internal class ModelDownloadCancelled : CancellationException("Model download cancelled")

/** Serializes cancellation, progress and the irreversible publication boundary. */
internal class ModelDownloadControl {
    @Volatile
    var cancelled = false
        private set
    private var cancellable = true

    @Synchronized
    fun requestCancel(onAccepted: () -> Unit): Boolean {
        if (!cancellable || cancelled) return false
        cancelled = true
        onAccepted()
        return true
    }

    fun check() {
        if (cancelled) throw ModelDownloadCancelled()
    }

    @Synchronized
    fun report(update: () -> Unit) {
        check()
        update()
    }

    @Synchronized
    fun beginInstall(update: () -> Unit) {
        check()
        cancellable = false
        update()
    }

    @Synchronized
    fun finish(update: () -> Unit) {
        cancellable = false
        update()
    }
}
