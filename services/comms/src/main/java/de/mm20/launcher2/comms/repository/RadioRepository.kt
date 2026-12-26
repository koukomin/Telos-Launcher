package de.mm20.launcher2.comms.repository

import de.mm20.launcher2.comms.model.RadioHistoryEntry
import de.mm20.launcher2.comms.model.RadioStation
import kotlinx.coroutines.flow.Flow

interface RadioRepository {
    /** All saved stations (the user's collection), sorted by name */
    fun observeFavorites(): Flow<List<RadioStation>>
    suspend fun toggleFavorite(station: RadioStation)
    suspend fun searchStations(query: String): List<RadioStation>

    /** Merge imported stations, or atomically replace the collection after explicit UI confirmation. */
    suspend fun importStations(stations: List<RadioStation>, replace: Boolean = false): Int
    suspend fun saveStation(station: RadioStation)
    suspend fun renameStation(id: String, name: String)
    suspend fun deleteStation(id: String)

    /** Remembers that a saved station was played now (no-op for stations that are not saved) */
    suspend fun markPlayed(id: String)

    /** Imports stations from M3U / PLS text. Returns how many new stations were added. */
    suspend fun importPlaylist(text: String): Int
    suspend fun exportM3u(): String

    /** Full backup of the collection as JSON, and restore from it. Returns restored count. */
    suspend fun exportBackup(): String
    suspend fun restoreBackup(json: String): Int

    fun observeHistory(): Flow<List<RadioHistoryEntry>>
    suspend fun addHistory(stationId: String, stationName: String, title: String)
    suspend fun clearHistory()

    /** Lets radio-browser.info know a station was played (their community click counter) */
    suspend fun countClick(stationId: String)

    /** Looks up current stream metadata by radio-browser.info station UUIDs. */
    suspend fun getStationsByUuid(uuids: List<String>): List<RadioStation> = emptyList()

    /** One-shot snapshot of all saved stations without keeping a Flow active. */
    suspend fun getFavoritesSnapshot(): List<RadioStation> = emptyList()

    /** True when a station with [id] is saved in the user's collection. */
    suspend fun isFavorite(id: String): Boolean = false
}
