package de.mm20.launcher2.ui.component.scaffold

import de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelosChromeLocalsTest {

    @Test
    fun canShowTelosBackButton_hidesRootArrowOnEmbeddedLauncherPage() {
        assertFalse(
            canShowTelosBackButton(
                backStackSize = 1,
                isEmbeddedLauncherPage = true,
                hasTabBackHistory = false,
            ),
        )
        assertFalse(
            canShowTelosBackButton(
                backStackSize = 0,
                isEmbeddedLauncherPage = true,
                hasTabBackHistory = false,
            ),
        )
    }

    @Test
    fun canShowTelosBackButton_showsArrowOnEmbeddedPageWithNestedRouteOrTabHistory() {
        assertTrue(
            canShowTelosBackButton(
                backStackSize = 2,
                isEmbeddedLauncherPage = true,
                hasTabBackHistory = false,
            ),
        )
        assertTrue(
            canShowTelosBackButton(
                backStackSize = 1,
                isEmbeddedLauncherPage = true,
                hasTabBackHistory = true,
            ),
        )
    }

    @Test
    fun canShowTelosBackButton_hidesRootArrowInStandaloneHost() {
        assertFalse(
            canShowTelosBackButton(
                backStackSize = 1,
                isEmbeddedLauncherPage = false,
                hasTabBackHistory = false,
            ),
        )
        assertTrue(
            canShowTelosBackButton(
                backStackSize = 2,
                isEmbeddedLauncherPage = false,
                hasTabBackHistory = false,
            ),
        )
    }

    @Test
    fun adaptiveLayoutPolicy_compactHeightAndBoundedDrawerWidth() {
        assertTrue(AdaptiveLayoutPolicy.isCompactHeight(360f))
        assertTrue(AdaptiveLayoutPolicy.isCompactHeight(479f))
        assertFalse(AdaptiveLayoutPolicy.isCompactHeight(480f))
        assertFalse(AdaptiveLayoutPolicy.isCompactHeight(800f))

        // Narrow phone (320dp): 82% = 262.4dp (within [200, 320])
        assertEquals(262.4f, AdaptiveLayoutPolicy.boundedDrawerWidth(320f), 0.1f)
        // Very narrow split-screen (220dp): coerced to at least 200dp
        assertEquals(200f, AdaptiveLayoutPolicy.boundedDrawerWidth(220f), 0.1f)
        // Wide tablet (840dp): capped at 320dp
        assertEquals(320f, AdaptiveLayoutPolicy.boundedDrawerWidth(840f), 0.1f)
    }
}
