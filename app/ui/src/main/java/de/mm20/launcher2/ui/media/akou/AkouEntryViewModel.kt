package de.mm20.launcher2.ui.media.akou

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mm20.launcher2.comms.akou.RecognizedSong
import de.mm20.launcher2.comms.youtube.YouTubeEntry
import de.mm20.launcher2.i18n.R as I18nR
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Retain across rotation, but do not restore an old attempt after process death. */
internal class AkouEntryViewModel : ViewModel() {
    var autoAttempted by mutableStateOf(false)
    val search = AkouSongSearch(viewModelScope)
}

/** Search survives configuration changes, but is cancelled when Akou is left. */
internal class AkouSongSearch(private val scope: CoroutineScope) {
    var selectedSong by mutableStateOf<RecognizedSong?>(null)
        private set
    var selectedUrl by mutableStateOf<String?>(null)
        private set
    var searching by mutableStateOf(false)
        private set
    var error by mutableStateOf<Int?>(null)
        private set
    private var job: Job? = null
    private var generation = 0

    fun play(
        song: RecognizedSong,
        search: suspend (String) -> List<YouTubeEntry>,
        startPlayback: (YouTubeEntry, List<YouTubeEntry>) -> Unit,
    ) {
        val current = ++generation
        job?.cancel()
        selectedSong = song
        selectedUrl = null
        error = null
        searching = true
        job = scope.launch {
            try {
                val hits = search("${song.artist} ${song.title}".trim())
                if (current != generation) return@launch
                val match = hits.firstOrNull()
                if (match == null) error = I18nR.string.od_no_results
                else {
                    startPlayback(match, hits)
                    selectedUrl = match.url
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current == generation) error = I18nR.string.telos_youtube_search_failed
            } finally {
                if (current == generation) searching = false
            }
        }
    }

    fun cancel() {
        generation++
        job?.cancel()
        job = null
        searching = false
    }
}
