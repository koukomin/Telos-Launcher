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
        Thread {
            var copiedBytes = 0L
            for (uri in cappedUris) {
                if (uri.scheme == "http" || uri.scheme == "https") {
                    if (uri.toString() !in links) links.add(uri.toString())
                } else if (copiedBytes < MAX_TOTAL_TORRENT_BYTES) {
                    val copied = copyTorrentFile(uri)
                    if (copied != null) {
                        copiedBytes += MAX_TORRENT_BYTES
                        if (copied !in links) links.add(0, copied)
                    } else if (uri.toString() !in links) {
                        links.add(uri.toString())
                    }
                } else if (uri.toString() !in links) {
                    links.add(uri.toString())
                }
            }
            runOnUiThread { if (!isFinishing && !isDestroyed) deliver(links) }
        }.apply { isDaemon = true; start() }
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

    /** Copies a shared .torrent file into the cache and returns its file: address, null if it is not one */
    private fun copyTorrentFile(uri: Uri): String? {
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
                    val n = i.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_TORRENT_BYTES) throw java.io.IOException("too large")
                    o.write(buf, 0, n)
                }
            } } ?: throw java.io.IOException("not readable")
            // a torrent file is a bencoded dictionary
            if (target.length() < 10 || target.inputStream().use { it.read() } != 'd'.code) { target.delete(); null }
            else Uri.fromFile(target).toString()
        } catch (e: Exception) {
            // an unreadable, oversized or half written copy must not stay in the cache
            target.delete()
            null
        }
    }
}
