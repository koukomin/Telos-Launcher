package de.mm20.launcher2.ui.downloads
import de.mm20.launcher2.i18n.R as I18nR

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import de.mm20.launcher2.downloads.logic.LinkParser
import de.mm20.launcher2.downloads.logic.TorrentSources
import java.io.File

/**
 * "Telos Downloads" in the share menu (text) and for opening download links (http or https links
 * of files), magnet links and .torrent files from other apps. It only collects the links and opens
 * the add sheet; nothing is downloaded before the user confirms. Telos Video is offered for the
 * same magnet links and .torrent files (it streams them while they download), the user chooses.
 */
class DownloadShareActivity : Activity() {
    private var copyWorker: Thread? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            finish()
            return
        }
        val text = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
            Intent.ACTION_VIEW -> intent.dataString.orEmpty()
            else -> ""
        }
        val links = ArrayList<String>()
        links.addAll(TorrentSources.extract(text))
        links.addAll(LinkParser.extractHttp(text).filter { it !in links })
        val streamUris = mutableListOf<Uri>()
        if (intent?.action == Intent.ACTION_SEND) {
            @Suppress("DEPRECATION")
            (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)?.let { streamUris.add(it) }
        } else if (intent?.action == Intent.ACTION_SEND_MULTIPLE) {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.filterNotNull()?.let { streamUris.addAll(it) }
        } else if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.takeIf { it.scheme == "content" || it.scheme == "file" || it.scheme == "http" || it.scheme == "https" }?.let { streamUris.add(it) }
        }

        // Copying shared .torrent files is disk/content-provider IO: it ran
        // synchronously in onCreate (main thread), unbounded in count, so a
        // SEND_MULTIPLE from a slow provider ANR'd. Cap the count and copy
        // off the main thread; only the result handling returns to it.
        val cappedUris = streamUris.take(MAX_SHARED_URIS)
        if (cappedUris.none { it.scheme != "http" && it.scheme != "https" }) {
            cappedUris.forEach { uri ->
                if (uri.toString() !in links) links.add(uri.toString())
            }
            deliver(links)
            return
        }
        copyWorker = Thread {
            val budget = TorrentShareBudget(MAX_TOTAL_TORRENT_BYTES)
            val files = mutableListOf<File>()
            for (uri in cappedUris) {
                if (Thread.currentThread().isInterrupted) break
                if (uri.scheme == "http" || uri.scheme == "https") {
                    if (uri.toString() !in links) links.add(uri.toString())
                } else if (budget.remaining > 0) {
                    // Only hand off a successfully bounded, validated cache copy;
                    // never fall back to a rejected or oversized original URI.
                    copyTorrentFile(uri, budget)?.let { file ->
                        files += file
                        val copied = Uri.fromFile(file).toString()
                        if (copied !in links) links.add(0, copied)
                    }
                }
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) deliver(links)
                else files.forEach { it.delete() }
            }
        }.apply { isDaemon = true; start() }
    }

    override fun onDestroy() {
        copyWorker?.interrupt()
        copyWorker = null
        super.onDestroy()
    }

    private fun deliver(links: ArrayList<String>) {
        if (links.isEmpty()) {
            Toast.makeText(this, I18nR.string.dl_invalid_links, Toast.LENGTH_SHORT).show()
        } else {
            openInTelosDownloads(this, links)
        }
        finish()
    }

    private companion object {
        const val MAX_SHARED_URIS = 20
        const val MAX_TORRENT_BYTES = 8L * 1024 * 1024
        const val MAX_TOTAL_TORRENT_BYTES = 32L * 1024 * 1024
    }

    /** Copies a shared .torrent file into the cache and returns its cache file, null if it is not one */
    private fun copyTorrentFile(uri: Uri, budget: TorrentShareBudget): File? {
        val dir = File(cacheDir, "torrent-inbox").apply { mkdirs() }
        // old copies are not needed any more
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 3600 * 1000L }?.forEach { it.delete() }
        val target = File(dir, "${System.nanoTime()}.torrent")
        return try {
            val input = if (uri.scheme == "file") File(uri.path ?: throw java.io.IOException("no path")).inputStream() else contentResolver.openInputStream(uri)
            var total = 0L
            input?.use { i -> target.outputStream().use { o ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
                    // Read at most one byte past the remaining allowance to
                    // distinguish an exact-size file from an oversized one.
                    val remainingFile = MAX_TORRENT_BYTES - total
                    val count = minOf(buf.size.toLong(), minOf(remainingFile, budget.remaining) + 1L).toInt()
                    val n = i.read(buf, 0, count)
                    if (n < 0) break
                    budget.consume(n)
                    total += n
                    if (total > MAX_TORRENT_BYTES) throw java.io.IOException("too large")
                    o.write(buf, 0, n)
                }
            } } ?: throw java.io.IOException("not readable")
            // a torrent file is a bencoded dictionary
            if (target.length() < 10 || target.inputStream().use { it.read() } != 'd'.code) { target.delete(); null }
            else target
        } catch (e: Exception) {
            // an unreadable, oversized or half written copy must not stay in the cache
            target.delete()
            null
        }
    }
}

/** Count every byte consumed from shared providers, including files rejected
 * after reading. Once exhausted, no further local URI is opened. */
internal class TorrentShareBudget(maxBytes: Long) {
    var remaining = maxBytes
        private set

    fun consume(bytes: Int) {
        require(bytes >= 0)
        if (bytes > remaining) {
            remaining = 0
            throw java.io.IOException("share too large")
        }
        remaining -= bytes
    }
}
