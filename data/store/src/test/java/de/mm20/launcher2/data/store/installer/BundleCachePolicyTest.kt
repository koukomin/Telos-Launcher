package de.mm20.launcher2.data.store.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BundleCachePolicyTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun onlyExpiredInactiveOwnedDirectoriesAreEligible() {
        val root = folder.newFolder("apk-bundles")
        val stale = root.resolve("bundle_old").apply { mkdir(); assertTrue(setLastModified(1_000L)) }
        val fresh = root.resolve("bundle_new").apply { mkdir(); assertTrue(setLastModified(95_000L)) }
        val active = root.resolve("bundle_active").apply { mkdir(); assertTrue(setLastModified(1_000L)) }
        val unrelated = root.resolve("other").apply { mkdir(); assertTrue(setLastModified(1_000L)) }
        val file = root.resolve("bundle_file").apply { writeText("not a directory"); assertTrue(setLastModified(1_000L)) }
        val actual = staleBundleDirectories(root, nowMs = 100_000L, maxAgeMs = 10_000L, activePaths = setOf(active.absolutePath))
        assertEquals(listOf(stale), actual)
        assertTrue(listOf(stale, fresh, active, unrelated, file).all { it.exists() })
    }

    @Test
    fun missingCacheParentIsNotAnError() {
        assertTrue(staleBundleDirectories(folder.root.resolve("missing"), 100L, 10L, emptySet()).isEmpty())
    }
}
