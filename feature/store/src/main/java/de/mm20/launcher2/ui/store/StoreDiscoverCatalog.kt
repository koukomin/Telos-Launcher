package de.mm20.launcher2.ui.store

import de.mm20.launcher2.comms.search.TelosSearch
import de.mm20.launcher2.store.catalog.RecommendedApp
import de.mm20.launcher2.store.catalog.RecommendedApps
import de.mm20.launcher2.store.catalog.RecommendedCategory
import de.mm20.launcher2.store.model.AppSource
import de.mm20.launcher2.store.model.StoreItem

/** Only the fields shown from the Store's existing persisted release cache. */
internal data class DiscoverRelease(
    val version: String?,
    val publishedAt: Long?,
    val checkedAt: Long,
)

internal data class DiscoverEntry(
    val app: RecommendedApp,
    val cachedRelease: DiscoverRelease?,
)

/**
 * The bundled catalogue is available offline. Release facts come exclusively from the tracked
 * StoreItem cache, never from popularity guesses, global check-attempt time, or extra network
 * requests. At most one small metadata record per bundled source is retained by this projection.
 */
internal object StoreDiscoverCatalog {
    private const val RECENT_WINDOW = 30L * 24 * 60 * 60 * 1000

    fun entries(
        items: List<StoreItem>,
        now: Long,
        recommendations: List<RecommendedApp> = RecommendedApps.all,
    ): List<DiscoverEntry> {
        val curated = recommendations.distinctBy { it.source }
        val bySource = curated.associateBy { it.source }
        val cache = mutableMapOf<AppSource, Pair<String, DiscoverRelease>>()
        for (item in items) {
            // Exact source includes asset regex/prerelease policy/repository; a different variant
            // of the same upstream project may have a different release.
            val app = bySource[item.source] ?: continue
            if (app.packageName.isNotBlank() && item.packageName.isNotBlank() && item.packageName != app.packageName) continue
            val checked = item.lastCheckedAt?.takeIf { it > 0L && it <= now } ?: continue
            val release = item.latestRelease ?: continue
            val published = release.publishedAt?.takeIf { it > 0L && it <= checked }
            val version = release.version.takeUnless { it.isBlank() || it.equals("unknown", ignoreCase = true) }
            val previous = cache[item.source]
            // Deterministic tie break if duplicate tracked records share a successful check time.
            if (previous == null || checked > previous.second.checkedAt ||
                (checked == previous.second.checkedAt && item.id > previous.first)
            ) {
                cache[item.source] = item.id to DiscoverRelease(version, published, checked)
            }
        }
        return curated.map { DiscoverEntry(it, cache[it.source]?.second) }
    }

    /** Recency means a reported publication date, not the date we happened to check a source. */
    fun recentlyPublished(entry: DiscoverEntry, now: Long): Boolean {
        val cached = entry.cachedRelease ?: return false
        val published = cached.publishedAt ?: return false
        return published > 0L && published <= cached.checkedAt && cached.checkedAt <= now &&
            now - published <= RECENT_WINDOW
    }

    fun filter(
        entries: List<DiscoverEntry>,
        query: String,
        category: RecommendedCategory?,
        recentOnly: Boolean,
        now: Long,
    ): List<DiscoverEntry> {
        val matcher = TelosSearch.compile(query)
        val matching = entries.filter { entry ->
            (category == null || entry.app.category == category) &&
                (!recentOnly || recentlyPublished(entry, now)) &&
                matcher.matches(entry.app.name, entry.app.packageName)
        }
        // Curated order stays unchanged for the existing category view. Recent releases are
        // chronological and are never ranked using estimated downloads, ratings or installs.
        return if (recentOnly) matching.sortedByDescending { it.cachedRelease?.publishedAt } else matching
    }
}
