package de.mm20.launcher2.ui.store

import de.mm20.launcher2.store.catalog.RecommendedApp
import de.mm20.launcher2.store.catalog.RecommendedApps
import de.mm20.launcher2.store.catalog.RecommendedCategory
import de.mm20.launcher2.store.model.AppSource
import de.mm20.launcher2.store.model.ReleaseArtifact
import de.mm20.launcher2.store.model.StoreItem
import org.junit.Assert.*
import org.junit.Test

class StoreDiscoverCatalogTest {
    private val now = 1_800_000_000_000L
    private val day = 86_400_000L
    private val radio = RecommendedApp("Example Radio", RecommendedCategory.Media, AppSource.GitHub("owner", "radio"), "app.radio")
    private val browser = RecommendedApp("Example Browser", RecommendedCategory.Browsers, AppSource.GitHub("owner", "browser"), "app.browser")
    private val curated = listOf(radio, browser)

    private fun item(
        app: RecommendedApp = radio,
        id: String = app.name,
        source: AppSource = app.source,
        packageName: String = app.packageName,
        publishedAt: Long? = now - day,
        checkedAt: Long? = now,
        version: String = "2.0",
    ) = StoreItem(
        id = id,
        packageName = packageName,
        displayName = app.name,
        source = source,
        latestRelease = ReleaseArtifact(
            version = version,
            versionCode = null,
            downloadUrl = "https://example.invalid/release.apk",
            publishedAt = publishedAt,
        ),
        lastCheckedAt = checkedAt,
    )

    @Test fun bundledCatalogueRemainsAvailableWithoutNetworkOrCache() {
        val entries = StoreDiscoverCatalog.entries(emptyList(), now)
        assertEquals(RecommendedApps.all.map { it.source }.distinct().size, entries.size)
        assertEquals(RecommendedCategory.entries.toSet(), entries.map { it.app.category }.toSet())
        assertTrue(entries.all { it.cachedRelease == null })
        assertTrue(StoreDiscoverCatalog.filter(entries, "", null, recentOnly = true, now = now).isEmpty())
    }

    @Test fun cacheProjectionIsBoundedToCuratedSourcesAndNewestSuccessfulCheck() {
        val unrelated = List(1000) { i -> item(id = "other$i", source = AppSource.GitHub("other", "repo$i")) }
        val entries = StoreDiscoverCatalog.entries(
            unrelated + item(id = "old", checkedAt = now - day, publishedAt = now - 2 * day, version = "1.0") +
                item(id = "new", version = "2.0"),
            now,
            curated,
        )
        assertEquals(curated.size, entries.size)
        assertEquals("2.0", entries.first().cachedRelease?.version)
        assertEquals(now, entries.first().cachedRelease?.checkedAt)
        assertNull(entries.last().cachedRelease)
    }

    @Test fun conflictingVariantOrPackageNeverSuppliesMetadata() {
        val entries = StoreDiscoverCatalog.entries(
            listOf(
                item(source = AppSource.GitHub("owner", "radio", assetNameRegex = "other.apk")),
                item(source = AppSource.GitHub("owner", "radio", includePrereleases = true)),
                item(packageName = "different.package"),
            ), now, curated,
        )
        assertTrue(entries.all { it.cachedRelease == null })
    }

    @Test fun missingOrFutureSuccessfulCheckIsNotCache() {
        val entries = StoreDiscoverCatalog.entries(
            listOf(item(checkedAt = null), item(checkedAt = 0), item(checkedAt = now + 1)), now, curated,
        )
        assertNull(entries.first().cachedRelease)
        assertTrue(StoreDiscoverCatalog.filter(entries, "", null, true, now).isEmpty())
    }

    @Test fun missingReleaseDespiteTimestampIsNotCache() {
        val entries = StoreDiscoverCatalog.entries(listOf(item().copy(latestRelease = null)), now, curated)
        assertNull(entries.first().cachedRelease)
    }

    @Test fun unknownPublicationNeverUsesCheckTimeAsPublication() {
        val entry = StoreDiscoverCatalog.entries(listOf(item(publishedAt = null)), now, curated).first()
        assertEquals(now, entry.cachedRelease?.checkedAt)
        assertNull(entry.cachedRelease?.publishedAt)
        assertFalse(StoreDiscoverCatalog.recentlyPublished(entry, now))
    }

    @Test fun futureOrAfterCheckPublicationDateIsIgnored() {
        val entry = StoreDiscoverCatalog.entries(listOf(item(publishedAt = now, checkedAt = now - 1)), now, curated).first()
        assertNull(entry.cachedRelease?.publishedAt)
        assertFalse(StoreDiscoverCatalog.recentlyPublished(entry, now))
    }

    @Test fun twoCachedRowsUseOnlyRealPublicationDatesForRecencyAndOrder() {
        val entries = StoreDiscoverCatalog.entries(
            listOf(item(radio, publishedAt = now - 2 * day), item(browser, publishedAt = now - day)), now, curated,
        )
        assertEquals(listOf(browser, radio), StoreDiscoverCatalog.filter(entries, "", null, true, now).map { it.app })
        assertEquals(curated, StoreDiscoverCatalog.filter(entries, "", null, false, now).map { it.app })
        assertTrue(StoreDiscoverCatalog.filter(entries, "", null, true, now + 31 * day).isEmpty())
    }

    @Test fun oldReleaseCheckedTodayIsNotRecentlyPublished() {
        val entry = StoreDiscoverCatalog.entries(listOf(item(publishedAt = now - 31 * day)), now, curated).first()
        assertFalse(StoreDiscoverCatalog.recentlyPublished(entry, now))
        assertEquals(now, entry.cachedRelease?.checkedAt)
        assertEquals(now - 31 * day, entry.cachedRelease?.publishedAt)
    }

    @Test fun existingSearchAndCategoryFiltersCombine() {
        val entries = StoreDiscoverCatalog.entries(emptyList(), now, curated)
        assertEquals(listOf(radio), StoreDiscoverCatalog.filter(entries, "example radio", RecommendedCategory.Media, false, now).map { it.app })
        assertEquals(listOf(browser), StoreDiscoverCatalog.filter(entries, "app.browser", null, false, now).map { it.app })
        assertTrue(StoreDiscoverCatalog.filter(entries, "radio", RecommendedCategory.Browsers, false, now).isEmpty())
    }

    @Test fun missingVersionIsHonestButSourceDatesCanStillBeShown() {
        val entry = StoreDiscoverCatalog.entries(listOf(item(version = "unknown")), now, curated).first()
        assertNull(entry.cachedRelease?.version)
        assertEquals(now, entry.cachedRelease?.checkedAt)
        assertTrue(StoreDiscoverCatalog.recentlyPublished(entry, now))
    }
}
