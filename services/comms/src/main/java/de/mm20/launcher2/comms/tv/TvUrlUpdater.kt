package de.mm20.launcher2.comms.tv

import de.mm20.launcher2.comms.radio.StreamResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Refreshes TV stream sources (iptv-org streams + extra Greek playlists) and verifies favorite
 * channel stream URLs, switching a channel's preferred stream automatically when its saved URL dies.
 */
class TvUrlUpdater(
    private val catalog: TvCatalog,
    private val extraSources: TvExtraSources,
    private val library: TvLibrary,
    private val repository: TvRepository,
    private val settings: TvSettings,
    private val probe: suspend (TvStream) -> StreamResolver.ProbeOutcome = { stream ->
        StreamResolver.probe(
            url = stream.url,
            userAgent = stream.userAgent.ifBlank { DEFAULT_USER_AGENT },
            referrer = stream.referrer,
        )
    },
) {
    data class Summary(
        val checked: Int,
        val updated: Int,
        val catalogUpdated: Boolean,
    )

    suspend fun checkAll(): Summary {
        // Ensure disk cache is loaded so streams can be merged even in a headless background worker.
        if (catalog.index.value == null) {
            runCatching { catalog.loadCachedOnly() }
        }
        val refreshResult = runCatching {
            if (catalog.index.value == null) catalog.refresh() else catalog.refreshStreams()
        }.getOrDefault(TvRefreshResult.FAILED)
        runCatching { extraSources.load(force = true) }

        val favorites = runCatching { library.observeFavorites().first() }.getOrDefault(emptyList())
        var checked = 0
        var updated = 0

        for (channel in favorites.take(MAX_FAVORITES_TO_PROBE)) {
            if (channel.streams.isEmpty()) continue
            checked++
            try {
                val now = System.currentTimeMillis()
                val preferred = runCatching { repository.preferredStream(channel.id) }.getOrNull()
                val ordered = TvFailover.order(channel.streams, preferred, settings.badStreams(now), now)
                if (ordered.isEmpty()) continue

                val preferredStillPresent = preferred != null && channel.streams.any { it.url == preferred }
                val primary = ordered.first()
                val primaryOutcome = probe(primary)

                if (primaryOutcome is StreamResolver.ProbeOutcome.Alive) {
                    settings.clearBad(primary.url)
                    // If the old preferred stream disappeared from the catalog, promote the working top stream.
                    if (preferred != null && !preferredStillPresent) {
                        repository.setPreferredStream(channel.id, primary.url)
                        updated++
                    }
                    continue
                }

                if (primaryOutcome is StreamResolver.ProbeOutcome.Unknown) {
                    // Momentary network error: keep existing preference intact.
                    continue
                }

                // Primary/preferred stream is confirmed Dead: mark it bad and find the first live fallback.
                settings.markBad(primary.url, now)
                var replacement: TvStream? = null
                for (candidate in ordered.drop(1).take(MAX_PROBES_PER_CHANNEL)) {
                    when (probe(candidate)) {
                        is StreamResolver.ProbeOutcome.Alive -> {
                            settings.clearBad(candidate.url)
                            replacement = candidate
                            break
                        }
                        is StreamResolver.ProbeOutcome.Dead -> settings.markBad(candidate.url, now)
                        is StreamResolver.ProbeOutcome.Unknown -> Unit
                    }
                }
                if (replacement != null && replacement.url != preferred) {
                    repository.setPreferredStream(channel.id, replacement.url)
                    updated++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep checking the remaining favorite channels
            }
        }

        val catalogUpdated = refreshResult == TvRefreshResult.UPDATED
        return Summary(checked = checked, updated = updated, catalogUpdated = catalogUpdated)
    }

    companion object {
        private const val DEFAULT_USER_AGENT = "Telos TV"
        private const val MAX_FAVORITES_TO_PROBE = 30
        private const val MAX_PROBES_PER_CHANNEL = 5
    }
}
