package de.mm20.launcher2.comms.radio

import de.mm20.launcher2.comms.model.RadioStation
import de.mm20.launcher2.comms.repository.RadioRepository
import kotlinx.coroutines.CancellationException

/**
 * Checks saved Radio stations for changed or dead stream URLs and heals them automatically
 * using radio-browser.info UUID lookups, whole-token name search fallback, and lightweight probing.
 */
class RadioUrlUpdater(
    private val repository: RadioRepository,
    private val probe: suspend (String) -> StreamResolver.ProbeOutcome = { StreamResolver.probe(it) },
) {
    data class Summary(
        val checked: Int,
        val updated: Int,
        val failed: Int,
    )

    /**
     * Live self-healing path invoked when playback fails on all known URLs for [station].
     * Looks up updated URLs by UUID and by normalized station name, probes candidates,
     * persists the repaired URL when [station] is saved in favorites, and returns the updated station.
     */
    suspend fun healStation(
        station: RadioStation,
        failedUrls: Set<String> = emptySet(),
        persistIfFavorite: Boolean = true,
    ): RadioStation? {
        val uuidMatch = if (!station.id.startsWith("local-")) {
            runCatching { repository.getStationsByUuid(listOf(station.id)).firstOrNull() }.getOrNull()
        } else null
        val searchMatches = searchByName(station.name)
        val candidates = RadioStreamMatcher.selectCandidateUrls(
            saved = station,
            uuidMatch = uuidMatch,
            searchMatches = searchMatches,
            excludeUrls = failedUrls,
        )
        if (candidates.isEmpty()) return null

        var pickedUrl: String? = null
        var fallbackCandidate: String? = null
        for (candidate in candidates.take(MAX_PROBES_PER_STATION)) {
            when (val outcome = probe(candidate)) {
                is StreamResolver.ProbeOutcome.Alive -> {
                    pickedUrl = outcome.resolvedUrl.takeIf { RadioArchives.validStream(it) } ?: candidate
                    break
                }
                is StreamResolver.ProbeOutcome.Unknown -> {
                    if (fallbackCandidate == null) fallbackCandidate = candidate
                }
                is StreamResolver.ProbeOutcome.Dead -> Unit
            }
        }
        val chosen = pickedUrl ?: fallbackCandidate ?: return null
        val updated = RadioStreamMatcher.mergeUpdatedUrls(
            saved = station,
            newPrimaryUrl = chosen,
            discoveredUrls = candidates,
            keepPreviousAsAlternate = false,
        )
        if (persistIfFavorite && runCatching { repository.isFavorite(station.id) }.getOrDefault(false)) {
            runCatching { repository.saveStation(updated) }
        }
        return updated
    }

    /**
     * Checks every saved favorite station for broken or updated stream URLs.
     * - Healthy stations with a newer upstream UUID URL (e.g. upgraded to HTTPS or migrated host)
     *   are promoted only after probing confirms the new URL is live, keeping the previous URL as alternate.
     * - Broken stations try existing alternates first, then UUID lookup, then normalized name search.
     */
    suspend fun checkAllFavorites(): Summary {
        val favorites = runCatching { repository.getFavoritesSnapshot() }.getOrDefault(emptyList())
        if (favorites.isEmpty()) return Summary(0, 0, 0)

        val uuidMap = runCatching {
            repository.getStationsByUuid(favorites.map { it.id }).associateBy { it.id }
        }.getOrDefault(emptyMap())

        var checked = 0
        var updatedCount = 0
        var failedCount = 0

        for (station in favorites) {
            checked++
            try {
                val currentOutcome = probe(station.streamUrl)
                val uuidMatch = uuidMap[station.id]

                if (currentOutcome is StreamResolver.ProbeOutcome.Alive) {
                    // Check if Radio Browser has published a newer primary URL for the exact UUID.
                    val upstreamUrl = uuidMatch?.streamUrl?.trim().orEmpty()
                    if (upstreamUrl.isNotEmpty() &&
                        upstreamUrl != station.streamUrl &&
                        RadioArchives.validStream(upstreamUrl)
                    ) {
                        val upstreamProbe = probe(upstreamUrl)
                        if (upstreamProbe is StreamResolver.ProbeOutcome.Alive) {
                            val freshUrl = upstreamProbe.resolvedUrl.takeIf { RadioArchives.validStream(it) } ?: upstreamUrl
                            val updated = RadioStreamMatcher.mergeUpdatedUrls(
                                saved = station,
                                newPrimaryUrl = freshUrl,
                                discoveredUrls = listOf(upstreamUrl) + uuidMatch!!.alternateStreams,
                                keepPreviousAsAlternate = true,
                            )
                            if (updated != station) {
                                repository.saveStation(updated)
                                updatedCount++
                            }
                        }
                    }
                    continue
                }

                if (currentOutcome is StreamResolver.ProbeOutcome.Unknown) {
                    // Transient/inconclusive error (e.g. momentary offline): do not overwrite working config.
                    failedCount++
                    continue
                }

                // Current primary stream is confirmed Dead: try saved alternates, then UUID + name lookup.
                val deadUrls = mutableSetOf(station.streamUrl)
                var liveUrl: String? = null
                for (alt in station.alternateStreams) {
                    if (!RadioArchives.validStream(alt)) continue
                    when (val altOutcome = probe(alt)) {
                        is StreamResolver.ProbeOutcome.Alive -> {
                            liveUrl = altOutcome.resolvedUrl.takeIf { RadioArchives.validStream(it) } ?: alt
                            break
                        }
                        is StreamResolver.ProbeOutcome.Dead -> deadUrls.add(alt)
                        is StreamResolver.ProbeOutcome.Unknown -> Unit
                    }
                }

                val searchMatches = if (liveUrl == null) searchByName(station.name) else emptyList()
                val candidates = RadioStreamMatcher.selectCandidateUrls(
                    saved = station,
                    uuidMatch = uuidMatch,
                    searchMatches = searchMatches,
                    excludeUrls = deadUrls,
                )

                if (liveUrl == null) {
                    for (candidate in candidates.take(MAX_PROBES_PER_STATION)) {
                        when (val outcome = probe(candidate)) {
                            is StreamResolver.ProbeOutcome.Alive -> {
                                liveUrl = outcome.resolvedUrl.takeIf { RadioArchives.validStream(it) } ?: candidate
                                break
                            }
                            is StreamResolver.ProbeOutcome.Dead -> deadUrls.add(candidate)
                            is StreamResolver.ProbeOutcome.Unknown -> Unit
                        }
                    }
                }

                if (liveUrl != null) {
                    val updated = RadioStreamMatcher.mergeUpdatedUrls(
                        saved = station,
                        newPrimaryUrl = liveUrl,
                        discoveredUrls = candidates.filterNot { it in deadUrls },
                        keepPreviousAsAlternate = false,
                    )
                    if (updated != station) {
                        repository.saveStation(updated)
                        updatedCount++
                    }
                } else {
                    failedCount++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failedCount++
            }
        }
        return Summary(checked = checked, updated = updatedCount, failed = failedCount)
    }

    private suspend fun searchByName(name: String): List<RadioStation> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return emptyList()
        val first = runCatching { repository.searchStations(trimmed) }.getOrDefault(emptyList())
        val base = RadioStreamMatcher.baseSearchName(trimmed)
        if (base.equals(trimmed, ignoreCase = true)) return first
        val extra = runCatching { repository.searchStations(base) }.getOrDefault(emptyList())
        return (first + extra).distinctBy { "${it.id}|${it.streamUrl}" }
    }

    companion object {
        private const val MAX_PROBES_PER_STATION = 6
    }
}
