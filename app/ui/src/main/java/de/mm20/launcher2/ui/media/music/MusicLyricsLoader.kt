package de.mm20.launcher2.ui.media.music

import de.mm20.launcher2.comms.media.Lyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal data class MusicLyricsRequest(val artist: String, val title: String, val album: String, val durationSeconds: Long)

/** The selected recording owns its lookup, including when a previous request finishes late. */
internal class MusicLyricsLoader(
    private val scope: CoroutineScope,
    private val fetch: suspend (MusicLyricsRequest) -> Lyrics?,
) {
    private val mutableLyrics = MutableStateFlow<Lyrics?>(null)
    val lyrics = mutableLyrics.asStateFlow()
    private var selected: MusicLyricsRequest? = null
    private var job: Job? = null

    fun select(request: MusicLyricsRequest?) {
        if (request == selected) return
        selected = request
        job?.cancel()
        job = null
        mutableLyrics.value = null
        if (request == null) return
        job = scope.launch {
            val result = try {
                fetch(request)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (isActive && selected == request) mutableLyrics.value = result
        }
    }
}
