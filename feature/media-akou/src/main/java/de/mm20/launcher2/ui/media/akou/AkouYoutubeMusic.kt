package de.mm20.launcher2.ui.media.akou

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import de.mm20.launcher2.comms.akou.RecognizedSong
import de.mm20.launcher2.comms.akou.canonicalAkouTrackUrl

fun akouYoutubeSearchUrl(song: RecognizedSong): String =
    "https://music.youtube.com/search?q=" + Uri.encode("${song.artist} ${song.title}".trim())

fun akouYoutubeMusicUrl(song: RecognizedSong, resolvedUrl: String?): String =
    canonicalAkouTrackUrl(resolvedUrl) ?: song.resolvedUrl?.let(::canonicalAkouTrackUrl) ?: akouYoutubeSearchUrl(song)

fun openOfficialYouTubeMusic(context: Context, song: RecognizedSong, installed: Boolean, resolvedUrl: String? = null) {
    val url = Uri.parse(akouYoutubeMusicUrl(song, resolvedUrl))
    val intent = Intent(Intent.ACTION_VIEW, url)
    if (installed) intent.setPackage("com.google.android.apps.youtube.music")
    try { context.startActivity(intent) }
    catch (_: ActivityNotFoundException) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, url)) } catch (_: ActivityNotFoundException) { }
    }
}

fun shareAkouSong(context: Context, song: RecognizedSong, resolvedUrl: String?) {
    val url = akouYoutubeMusicUrl(song, resolvedUrl)
    try {
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "${song.artist} - ${song.title}\n$url")
        }, song.title))
    } catch (_: ActivityNotFoundException) {
        android.widget.Toast.makeText(context, de.mm20.launcher2.i18n.R.string.akou_share_unavailable, android.widget.Toast.LENGTH_LONG).show()
    }
}
