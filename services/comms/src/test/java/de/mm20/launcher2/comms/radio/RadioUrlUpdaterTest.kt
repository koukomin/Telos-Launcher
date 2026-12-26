package de.mm20.launcher2.comms.radio

import de.mm20.launcher2.comms.media.StreamUrlCheckWorker
import de.mm20.launcher2.comms.model.RadioHistoryEntry
import de.mm20.launcher2.comms.model.RadioStation
import de.mm20.launcher2.comms.repository.RadioRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioUrlUpdaterTest {

    @Test
    fun matcherMatchesOffRadioVariantsWithoutMatchingSubstringNoise() {
        assertTrue(RadioStreamMatcher.namesMatch("Off Radio", "Off Radio"))
        assertTrue(RadioStreamMatcher.namesMatch("Off Radio", "Off Radio - Athens"))
        assertTrue(RadioStreamMatcher.namesMatch("Off Radio - Athens", "Off Radio"))
        assertTrue(RadioStreamMatcher.namesMatch("Off Radio", "OFFRADIO"))
        assertTrue(RadioStreamMatcher.namesMatch("Δίεση 101.3", "Διεση"))
        assertFalse(RadioStreamMatcher.namesMatch("Off Radio", "Kamonoff Radio"))
        assertFalse(RadioStreamMatcher.namesMatch("Best 92.6", "West Radio"))
    }

    @Test
    fun baseSearchNameStripsLocationAndFrequencySuffix() {
        assertEquals("Off Radio", RadioStreamMatcher.baseSearchName("Off Radio - Athens"))
        assertEquals("Best", RadioStreamMatcher.baseSearchName("Best 92.6 FM"))
    }

    @Test
    fun healStationReplacesBrokenOffRadioUrlAndPersistsFavorite() = runBlocking {
        val oldOffRadio = RadioStation(
            id = "old-offradio-uuid",
            name = "Off Radio - Athens",
            streamUrl = "https://old.offradio.example/dead.mp3",
            faviconUrl = "https://offradio.gr/logo.png",
            nameManuallySet = true,
        )
        val repo = FakeRadioRepository(
            favorites = mutableListOf(oldOffRadio),
            searchResults = mapOf(
                "Off Radio" to listOf(
                    RadioStation(
                        id = "kamonoff-uuid",
                        name = "Kamonoff Radio",
                        streamUrl = "https://kamonoff.example/stream.mp3",
                        faviconUrl = "",
                    ),
                    RadioStation(
                        id = "b59c4318-9e4e-41ff-a2d7-7cd6cd126a88",
                        name = "Off Radio",
                        streamUrl = "https://ec5.yesstreaming.net:2025/stream",
                        faviconUrl = "",
                    ),
                    RadioStation(
                        id = "d286d583-aab7-11e8-a907-52543be04c81",
                        name = "Off Radio - Athens",
                        streamUrl = "https://s3.yesstreaming.net:7062/stream",
                        faviconUrl = "",
                    ),
                )
            ),
        )
        val updater = RadioUrlUpdater(repo) { url ->
            when {
                url.contains("ec5.yesstreaming.net") -> StreamResolver.ProbeOutcome.Alive(url, "audio/mpeg")
                url.contains("kamonoff") -> StreamResolver.ProbeOutcome.Alive(url, "audio/mpeg")
                else -> StreamResolver.ProbeOutcome.Dead("HTTP 404")
            }
        }

        val healed = updater.healStation(oldOffRadio, failedUrls = setOf(oldOffRadio.streamUrl))
        assertNotNull(healed)
        assertEquals("https://ec5.yesstreaming.net:2025/stream", healed!!.streamUrl)
        assertEquals("Off Radio - Athens", healed.name)
        assertEquals("https://offradio.gr/logo.png", healed.faviconUrl)
        assertTrue(healed.nameManuallySet)
        assertEquals("https://ec5.yesstreaming.net:2025/stream", repo.saved.last().streamUrl)
    }

    @Test
    fun checkAllFavoritesUpdatesDeadStationsAndPromotesNewUpstreamUuidUrl() = runBlocking {
        val deadStation = RadioStation(
            id = "dead-uuid",
            name = "Off Radio",
            streamUrl = "https://dead.example/stream",
            faviconUrl = "",
        )
        val migratedStation = RadioStation(
            id = "migrated-uuid",
            name = "En Lefko",
            streamUrl = "https://old-enlefko.example/stream",
            faviconUrl = "",
        )
        val repo = FakeRadioRepository(
            favorites = mutableListOf(deadStation, migratedStation),
            byUuid = mapOf(
                "migrated-uuid" to migratedStation.copy(streamUrl = "https://new-enlefko.example/stream"),
            ),
            searchResults = mapOf(
                "Off Radio" to listOf(
                    RadioStation("new-off", "Off Radio", "https://ec5.yesstreaming.net:2025/stream", ""),
                )
            ),
        )
        val updater = RadioUrlUpdater(repo) { url ->
            if (url.contains("dead.example")) StreamResolver.ProbeOutcome.Dead("HTTP 404")
            else StreamResolver.ProbeOutcome.Alive(url, "audio/mpeg")
        }

        val summary = updater.checkAllFavorites()
        assertEquals(2, summary.checked)
        assertEquals(2, summary.updated)
        assertEquals(0, summary.failed)

        val byId = repo.favorites.associateBy { it.id }
        assertEquals("https://ec5.yesstreaming.net:2025/stream", byId["dead-uuid"]?.streamUrl)
        assertEquals("https://new-enlefko.example/stream", byId["migrated-uuid"]?.streamUrl)
        assertTrue(byId["migrated-uuid"]?.alternateStreams?.contains("https://old-enlefko.example/stream") == true)
    }

    @Test
    fun workerIntervalUsesShortestEnabledScheduleOrNullWhenBothDisabled() {
        assertNull(StreamUrlCheckWorker.computeIntervalHours(false, 6, false, 6))
        assertEquals(6, StreamUrlCheckWorker.computeIntervalHours(true, 6, false, 12))
        assertEquals(3, StreamUrlCheckWorker.computeIntervalHours(true, 12, true, 3))
        assertEquals(3, StreamUrlCheckWorker.computeIntervalHours(true, 1, false, 24))
    }

    private class FakeRadioRepository(
        val favorites: MutableList<RadioStation>,
        private val byUuid: Map<String, RadioStation> = emptyMap(),
        private val searchResults: Map<String, List<RadioStation>> = emptyMap(),
    ) : RadioRepository {
        val saved = mutableListOf<RadioStation>()
        override fun observeFavorites(): Flow<List<RadioStation>> = flowOf(favorites.toList())
        override suspend fun getFavoritesSnapshot(): List<RadioStation> = favorites.toList()
        override suspend fun isFavorite(id: String): Boolean = favorites.any { it.id == id }
        override suspend fun toggleFavorite(station: RadioStation) = Unit
        override suspend fun searchStations(query: String): List<RadioStation> = searchResults[query].orEmpty()
        override suspend fun getStationsByUuid(uuids: List<String>): List<RadioStation> =
            uuids.mapNotNull { byUuid[it] }
        override suspend fun importStations(stations: List<RadioStation>, replace: Boolean): Int = 0
        override suspend fun saveStation(station: RadioStation) {
            saved += station
            val idx = favorites.indexOfFirst { it.id == station.id }
            if (idx >= 0) favorites[idx] = station else favorites += station
        }
        override suspend fun renameStation(id: String, name: String) = Unit
        override suspend fun deleteStation(id: String) = Unit
        override suspend fun markPlayed(id: String) = Unit
        override suspend fun importPlaylist(text: String): Int = 0
        override suspend fun exportM3u(): String = ""
        override suspend fun exportBackup(): String = ""
        override suspend fun restoreBackup(json: String): Int = 0
        override fun observeHistory(): Flow<List<RadioHistoryEntry>> = flowOf(emptyList())
        override suspend fun addHistory(stationId: String, stationName: String, title: String) = Unit
        override suspend fun clearHistory() = Unit
        override suspend fun countClick(stationId: String) = Unit
    }
}
