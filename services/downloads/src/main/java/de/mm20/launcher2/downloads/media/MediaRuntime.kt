package de.mm20.launcher2.downloads.media

import android.content.Context
import de.mm20.launcher2.downloads.DownloadException
import de.mm20.launcher2.downloads.ErrorKind
import de.mm20.launcher2.downloads.logic.CookieFileStore
import de.mm20.launcher2.downloads.logic.MediaFormats
import de.mm20.launcher2.downloads.logic.MediaInfo
import de.mm20.launcher2.downloads.logic.MediaInfoParser
import de.mm20.launcher2.downloads.logic.YtDlpErrors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Everything around yt-dlp that is not a download: whether the runtime is part of this build, the analysis of a
 * link, the cookies.txt, and the update of yt-dlp. The runtime is unpacked on first use (a few seconds).
 */
class MediaRuntime(private val context: Context) {
    private val prefs = context.getSharedPreferences("telos_downloads_media", Context.MODE_PRIVATE)

    /** null in builds without the runtime */
    val backend: YtDlpBackend? by lazy { YtDlpBackendFactory.create(context) }

    val isAvailable: Boolean get() = backend != null

    private val cookiesFile: File get() = File(File(context.filesDir, "downloads/media").also { it.mkdirs() }, "cookies.txt")

    private val cookieStore by lazy { CookieFileStore(cookiesFile) }
    private val cookieSessionDirectory by lazy {
        File(context.cacheDir, "telos-media-cookie-sessions").also { dir ->
            // Once per MediaRuntime process: a previous process may have died before
            // deleting its disposable jars. Never reuse them as authorization.
            dir.listFiles()?.filter { it.isFile && it.name.startsWith(CookieFileStore.SNAPSHOT_PREFIX) &&
                it.name.endsWith(".txt") }?.forEach { it.delete() }
        }
    }
    val hasCookies: Boolean get() = cookieStore.hasCookies

    /** Reserve a mutation before an asynchronous document read or browser import. */
    fun beginCookieImport(): Long = cookieStore.beginMutation()
    fun cancelCookieImport(request: Long) = cookieStore.cancelMutation(request)

    /** Null means another user action superseded the asynchronous import. */
    fun importCookies(text: String, request: Long): Int? = cookieStore.importText(text, request)
    fun importCookies(text: String): Int = importCookies(text, beginCookieImport()) ?: 0

    /** Adds host-specific cookies from the selected WebView; explicitly imported rows remain. */
    fun addCookieHeader(url: String, header: String, request: Long): Int? = cookieStore.addHeader(url, header, request)
    fun addCookieHeader(url: String, header: String): Int = addCookieHeader(url, header, beginCookieImport()) ?: 0

    fun clearCookies() {
        cookieStore.clear()
        // Also remove abandoned session jars from an earlier process on first access.
        // Active runs have their own private copies and delete them on completion.
        cookieSessionDirectory
    }

    /** Keep a disposable jar for exactly the lifetime of the structured backend block. */
    internal suspend fun <T> withCookieSnapshot(useCookies: Boolean, block: suspend (File?) -> T): T =
        cookieStore.withSnapshot({ cookieSessionDirectory }, useCookies, block)

    /** Fetches title, thumbnail, duration, uploader, formats or the playlist entries. Blocking work runs on the IO dispatcher. */
    suspend fun analyze(url: String, useCookies: Boolean, proxy: String?): MediaInfo = withContext(Dispatchers.IO) {
        val b = backend ?: throw DownloadException(ErrorKind.Validation, "The video downloader is not part of this build", false)
        val pid = "analyze-${System.nanoTime()}"
        // The backend may write changes to its --cookies file. Keep those changes session
        // local so a late analysis can never rebuild the authoritative file after clear.
        val r = withCookieSnapshot(useCookies) { cookies ->
            coroutineScope {
                val run = async(Dispatchers.IO) { b.run(MediaFormats.analyzeArgs(url, cookies?.absolutePath, proxy), pid) {} }
                try {
                    run.await()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    b.cancel(pid)
                    throw e
                }
            }
        }
        val info = MediaInfoParser.parse(r.out)
        if (info == null) {
            val text = r.err + "\n" + r.out
            val err = YtDlpErrors.classify(text)
            throw DownloadException(if (err.retryable) ErrorKind.Network else ErrorKind.Validation, YtDlpErrors.detail(text), err.retryable)
        }
        info
    }

    val version: String? get() = prefs.getString("version", null) ?: backend?.version()?.also { prefs.edit().putString("version", it).apply() }

    /** Keep yt-dlp up to date in the background (Wi-Fi, once a day). Off until the user switches it on. */
    var autoUpdate: Boolean
        get() = prefs.getBoolean("autoUpdate", false)
        set(v) {
            prefs.edit().putBoolean("autoUpdate", v).apply()
            if (isAvailable) MediaUpdateWorker.schedule(context, v)
        }

    /** Re-registers the background update after a restart */
    fun scheduleAutoUpdate() {
        if (isAvailable) MediaUpdateWorker.schedule(context, autoUpdate)
    }

    /** Epoch milliseconds of the last successful update, 0 when never */
    val lastUpdate: Long get() = prefs.getLong("lastUpdate", 0)

    /** Updates yt-dlp from GitHub. @return the status text, throws when it failed */
    suspend fun update(): String = withContext(Dispatchers.IO) {
        val b = backend ?: throw DownloadException(ErrorKind.Validation, "The video downloader is not part of this build", false)
        val status = b.update()
        val v = b.version()
        prefs.edit().putLong("lastUpdate", System.currentTimeMillis()).apply { if (v != null) putString("version", v) }.apply()
        status
    }
}
