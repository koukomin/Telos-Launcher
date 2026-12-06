package de.mm20.launcher2.ui.media.akou

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import de.mm20.launcher2.comms.akou.RecognizedSong
import de.mm20.launcher2.comms.youtube.YouTubeRepository
import de.mm20.launcher2.ui.media.youtube.telosYouTubeIntent
import java.net.HttpURLConnection
import java.net.URL

internal fun akouYoutubeSearchUrl(song: RecognizedSong): String =
    "https://music.youtube.com/search?q=" + Uri.encode("${song.artist} ${song.title}".trim())

/** Search, warm the first audio stream, then open YouTube Music with the query already filled. */
internal suspend fun openYouTubeMusicReady(
    context: Context,
    song: RecognizedSong,
    repository: YouTubeRepository,
    officialInstalled: Boolean,
) {
    val query = "${song.artist} ${song.title}".trim()
    val url = akouYoutubeSearchUrl(song)
    runCatching {
        val hits = repository.search(query, true)
        val playback = hits.firstOrNull()?.let { repository.resolve(it, audioOnly = true) }
        val stream = playback?.streamUrl
        if (!stream.isNullOrBlank()) {
            val c = URL(stream).openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 12000
            c.setRequestProperty("Range", "bytes=0-65535")
            c.connect()
            c.inputStream.use { it.read(ByteArray(8192)) }
            c.disconnect()
        }
    }
    val app = context.applicationContext
    if (officialInstalled) {
        try {
            app.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .setPackage("com.google.android.apps.youtube.music")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        } catch (_: ActivityNotFoundException) {
        }
    }
    app.startActivity(telosYouTubeIntent(app, url, true))
}
