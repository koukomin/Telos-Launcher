package de.mm20.launcher2.ui.media.photos

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerChromePolicyTest {
    @Test fun localPhotoBlurRequiresAndroid12() {
        assertFalse(canBlurViewerPhoto(30, "content"))
        assertTrue(canBlurViewerPhoto(31, "content"))
        assertTrue(canBlurViewerPhoto(35, "file"))
    }

    @Test fun remoteAndMissingUrisAreNotLoadedForTheBackdrop() {
        assertFalse(canBlurViewerPhoto(35, "https"))
        assertFalse(canBlurViewerPhoto(35, null))
    }
}
