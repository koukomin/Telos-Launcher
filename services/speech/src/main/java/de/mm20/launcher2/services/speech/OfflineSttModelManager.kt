package de.mm20.launcher2.services.speech

import android.content.Context
import android.util.Log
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

enum class SttModelStatus { NotInstalled, Downloading, Verifying, Ready, Error }

data class SttModelState(
    val status: SttModelStatus = SttModelStatus.NotInstalled,
    val progress: Float = 0f,
    val currentLanguage: String = "en",
    val error: String? = null
)

class OfflineSttModelManager(private val context: Context) {

    private val activeDownloads = ConcurrentHashMap.newKeySet<String>()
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
        val baseLang = langCode.substringBefore("-").lowercase(Locale.ROOT)
        return File(context.filesDir, "stt_models/$baseLang")
    }

    fun isModelInstalled(langCode: String): Boolean {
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
        try {
            updateState(langCode, SttModelStatus.Downloading, 0f)
            targetDir.parentFile?.mkdirs()

            val url = URL(info.downloadUrl)
            val connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.connect()

            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                val err = "HTTP Error ${connection.responseCode}"
                updateState(langCode, SttModelStatus.Error, 0f, err)
                return@withContext Result.failure(Exception(err))
            }

            val totalSize = connection.contentLengthLong.takeIf { it > 0 } ?: info.estimatedSizeBytes
            var downloaded = 0L
            val md = MessageDigest.getInstance("SHA-256")

            connection.inputStream.use { input ->
                FileOutputStream(tmpZip).use { output ->
                    val buffer = ByteArray(8192)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        md.update(buffer, 0, read)
                        downloaded += read
                        val progress = (downloaded.toFloat() / totalSize.toFloat()).coerceIn(0f, 1f)
                        updateState(langCode, SttModelStatus.Downloading, progress)
                        onProgress?.invoke(progress)
                    }
                }
            }

            updateState(langCode, SttModelStatus.Verifying, 1f)

            if (info.expectedSha256 != null) {
                val actualSha256 = md.digest().joinToString("") { java.lang.String.format(Locale.US, "%02x", it) }
                if (actualSha256 != info.expectedSha256) {
                    tmpZip.delete()
                    val err = "Checksum mismatch! Expected ${info.expectedSha256}, got $actualSha256"
                    updateState(langCode, SttModelStatus.Error, 0f, err)
                    return@withContext Result.failure(Exception(err))
                }
            }

            // Extract zip to tmpDir then atomic swap
            val tmpExtractDir = File(context.filesDir, "stt_models/extract_${baseLang}")
            tmpExtractDir.deleteRecursively()
            tmpExtractDir.mkdirs()

            val destPath = tmpExtractDir.toPath().toAbsolutePath().normalize()

            ZipInputStream(tmpZip.inputStream()).use { zipInput ->
                var entry = zipInput.nextEntry
                while (entry != null) {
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
                            zipInput.copyTo(out)
                        }
                    }
                    zipInput.closeEntry()
                    entry = zipInput.nextEntry
                }
            }

            tmpZip.delete()

            // Find extracted root directory inside tmpExtractDir
            val extractedRoot = tmpExtractDir.listFiles()?.firstOrNull { it.isDirectory } ?: tmpExtractDir

            // Atomic swap
            targetDir.deleteRecursively()
            if (!extractedRoot.renameTo(targetDir)) {
                // Fallback copy if renameTo across filesystems fails
                extractedRoot.copyRecursively(targetDir, overwrite = true)
                tmpExtractDir.deleteRecursively()
            }

            updateState(langCode, SttModelStatus.Ready, 1f)
            Log.i(TAG, "STT Model for $langCode installed successfully to ${targetDir.absolutePath}")
            Result.success(targetDir)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to download STT model for $langCode", e)
            tmpZip.delete()
            updateState(langCode, SttModelStatus.Error, 0f, e.localizedMessage)
            Result.failure(e)
        } finally {
            activeDownloads.remove(baseLang)
        }
    }

    fun deleteModel(langCode: String): Boolean {
        val baseLang = langCode.substringBefore("-").lowercase(Locale.ROOT)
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
