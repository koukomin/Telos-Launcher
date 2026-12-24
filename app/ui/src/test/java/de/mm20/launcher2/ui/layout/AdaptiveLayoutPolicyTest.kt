package de.mm20.launcher2.ui.layout

import org.junit.Assert.*
import org.junit.Test

class AdaptiveLayoutPolicyTest {
    private val scales = listOf(0.85f, 1f, 1.3f, 2f)

    @Test fun drawerColumnsRespectCustomChoicesAndAvailableSpace() {
        assertEquals(4, AdaptiveLayoutPolicy.drawerColumns(960f, 48f, 1f, 4, false))
        assertEquals(10, AdaptiveLayoutPolicy.drawerColumns(960f, 48f, 1f, 4, true))
        assertEquals(5, AdaptiveLayoutPolicy.drawerColumns(960f, 48f, 2f, 12, false))
        assertEquals(3, AdaptiveLayoutPolicy.drawerColumns(320f, 48f, 1f, 5, false))
        assertEquals(1, AdaptiveLayoutPolicy.drawerColumns(0f, 48f, 1f, 5, true))
    }

    @Test fun gridFitsAvailableWidthAcrossWindowFontAndDisplayScales() {
        for (physicalWidth in listOf(480f, 960f, 1440f, 2400f)) {
            for (density in listOf(1f, 1.5f, 2f)) for (scale in scales) {
                val width = physicalWidth / density
                val minimum = maxOf(64f, 72f * scale)
                for (preferred in 1..12) {
                    val count = AdaptiveLayoutPolicy.columns(width, minimum, preferred)
                    assertTrue(count in 1..preferred)
                    assertTrue("$width dp / $scale: cells must fit", count * minimum <= width || count == 1)
                    if (count < preferred) assertTrue((count + 1) * minimum > width)
                }
            }
        }
    }

    @Test fun gridHonorsUserMaximumAndHandlesTransientZeroSize() {
        assertEquals(3, AdaptiveLayoutPolicy.columns(1600f, 72f, 3))
        assertEquals(1, AdaptiveLayoutPolicy.columns(0f, 72f, 0))
        assertEquals(4, AdaptiveLayoutPolicy.columns(288f, 72f, 5))
        assertEquals(3, AdaptiveLayoutPolicy.columns(287f, 72f, 5))
    }

    @Test fun displayScalingChangesLayoutWithoutOrientationChange() {
        assertTrue(AdaptiveLayoutPolicy.sideBySide(1200f, 800f, 1f))
        assertFalse(AdaptiveLayoutPolicy.sideBySide(1200f / 2, 800f / 2, 1f))
    }

    @Test fun panesRequireBothWidthAndHeightAndRespectLargeText() {
        assertFalse(AdaptiveLayoutPolicy.sideBySide(640f, 1000f, 1f))
        assertFalse(AdaptiveLayoutPolicy.sideBySide(1200f, 240f, 1f))
        assertTrue(AdaptiveLayoutPolicy.sideBySide(840f, 480f, 1f))
        assertFalse(AdaptiveLayoutPolicy.sideBySide(840f, 480f, 1.3f))
        assertFalse(AdaptiveLayoutPolicy.sideBySide(1200f, 800f, 2f))
        assertTrue(AdaptiveLayoutPolicy.sideBySide(1440f, 900f, 2f))
    }

    @Test fun settingsMoveControlsBeforeTextIsStarved() {
        assertTrue(AdaptiveLayoutPolicy.stackPreference(320f, 1f))
        assertFalse(AdaptiveLayoutPolicy.stackPreference(600f, 1f))
        assertTrue(AdaptiveLayoutPolicy.stackPreference(600f, 2f))
        assertFalse(AdaptiveLayoutPolicy.stackPreference(840f, 2f))
    }

    @Test fun readingColumnHasBoundedWidthAndNonnegativeGutters() {
        for (width in listOf(240f, 320f, 600f, 840f, 1200f, 2000f)) {
            val gutter = AdaptiveLayoutPolicy.contentGutter(width)
            assertTrue(gutter >= 12f)
            assertTrue(width - gutter * 2 <= 840f)
        }
    }

    @Test fun scientificKeysScrollRatherThanShrinkAtLargeFont() {
        for (width in listOf(240f, 320f, 600f, 840f)) for (scale in scales) for (columns in 4..5) {
            val content = AdaptiveLayoutPolicy.keypadWidth(width, columns, scale)
            assertTrue(content >= width)
            val usableKeyWidth = (content - 24f) / columns - 8f
            assertTrue(usableKeyWidth + 0.01f >= 72f * scale)
            assertTrue(usableKeyWidth >= 48f)
        }
    }

    @Test fun scaleAboveTwoIsNotSilentlyCapped() {
        assertTrue(AdaptiveLayoutPolicy.keypadWidth(320f, 5, 3f) > AdaptiveLayoutPolicy.keypadWidth(320f, 5, 2f))
        assertTrue(AdaptiveLayoutPolicy.columns(840f, 72f * 3f) < AdaptiveLayoutPolicy.columns(840f, 72f * 2f))
    }

    @Test
    fun mediaPosterMinGrowsOnWideWindows() {
        assertEquals(112f, AdaptiveLayoutPolicy.mediaPosterMinDp(400f))
        assertEquals(132f, AdaptiveLayoutPolicy.mediaPosterMinDp(700f))
        assertEquals(148f, AdaptiveLayoutPolicy.mediaPosterMinDp(900f))
        assertTrue(AdaptiveLayoutPolicy.mediaLandscapePosterMinDp(900f) > AdaptiveLayoutPolicy.mediaPosterMinDp(900f))
    }

    @Test
    fun thumbnailGridIgnoresFontScaleAndFitsPhoneWidth() {
        assertEquals(96f, AdaptiveLayoutPolicy.thumbnailMinDp(360f))
        assertEquals(3, AdaptiveLayoutPolicy.thumbnailGridColumns(360f))
        assertEquals(3, AdaptiveLayoutPolicy.thumbnailGridColumns(360f, preferred = 5))
        assertEquals(2, AdaptiveLayoutPolicy.thumbnailGridColumns(200f, preferred = 4))
        assertTrue(AdaptiveLayoutPolicy.compactLibraryChrome(400f, 1f))
        assertTrue(AdaptiveLayoutPolicy.compactLibraryChrome(800f, 1.3f))
        assertFalse(AdaptiveLayoutPolicy.compactLibraryChrome(800f, 1f))
    }

    @Test
    fun hingeOnStartEdgePadsStart() {
        val pad = AdaptiveLayoutPolicy.hingeHorizontalPadding(840f, 0f, 40f)
        assertEquals(40f + AdaptiveLayoutPolicy.MinimumTouchTarget, pad.first)
        assertEquals(0f, pad.second)
    }

    @Test
    fun hingeOnEndEdgePadsEnd() {
        val pad = AdaptiveLayoutPolicy.hingeHorizontalPadding(840f, 800f, 840f)
        assertEquals(0f, pad.first)
        assertEquals(40f + AdaptiveLayoutPolicy.MinimumTouchTarget, pad.second)
    }

    @Test
    fun missingHingeAddsNoPadding() {
        assertEquals(0f to 0f, AdaptiveLayoutPolicy.hingeHorizontalPadding(840f, 0f, 0f))
    }

    @Test
    fun interiorHingeDoesNotShiftTheWholeWindow() {
        assertEquals(0f to 0f, AdaptiveLayoutPolicy.hingeHorizontalPadding(840f, 400f, 440f))
    }

    @Test
    fun fiveNetworkTabsScrollOnNarrowWindowsOrWhenLargeTextNeedsMoreRoom() {
        assertTrue(AdaptiveLayoutPolicy.navigationTabsNeedScrolling(320f, 5, 1f, 8f))
        assertFalse(AdaptiveLayoutPolicy.navigationTabsNeedScrolling(600f, 5, 1f, 8f))
        assertTrue(AdaptiveLayoutPolicy.navigationTabsNeedScrolling(600f, 5, 2f, 8f))
        assertFalse(AdaptiveLayoutPolicy.navigationTabsNeedScrolling(840f, 5, 2f, 8f))
    }

}
