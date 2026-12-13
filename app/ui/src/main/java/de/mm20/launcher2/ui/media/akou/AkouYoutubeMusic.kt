package de.mm20.launcher2.ui.media.akou

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import de.mm20.launcher2.comms.akou.RecognizedSong

internal fun akouYoutubeSearchUrl(song: RecognizedSong): String =
    "https://music.youtube.com/search?q=" + Uri.encode("${song.artist} ${song.title}".trim())

internal fun akouYoutubeMusicUrl(song: RecognizedSong, resolvedUrl: String?): String {
    val link = resolvedUrl?.let { de.mm20.launcher2.comms.youtube.flow.parseYouTubeLink(it) }
    return if (link is de.mm20.launcher2.comms.youtube.flow.YouTubeLink.Video)
        "https://music.youtube.com/watch?v=${link.id}" else akouYoutubeSearchUrl(song)
}

internal fun openOfficialYouTubeMusic(context: Context, song: RecognizedSong, installed: Boolean, resolvedUrl: String? = null) {
    val url = Uri.parse(akouYoutubeMusicUrl(song, resolvedUrl))
    val intent = Intent(Intent.ACTION_VIEW, url)
    if (installed) intent.setPackage("com.google.android.apps.youtube.music")
    try { context.startActivity(intent) }
    catch (_: ActivityNotFoundException) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, url)) } catch (_: ActivityNotFoundException) { }
    }
}

internal fun shareAkouSong(context: Context, song: RecognizedSong, resolvedUrl: String?) {
    val url = akouYoutubeMusicUrl(song, resolvedUrl)
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "${song.artist} - ${song.title}\n$url")
    }, song.title))
}
