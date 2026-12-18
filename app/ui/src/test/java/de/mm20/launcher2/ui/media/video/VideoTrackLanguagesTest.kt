package de.mm20.launcher2.ui.media.video

import androidx.media3.common.C
import androidx.media3.common.TrackSelectionParameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VideoTrackLanguagesTest {
    @Test fun mediaDefaultClearsAudioPreferenceAndOffDisablesText() {
        val previous = TrackSelectionParameters.Builder().setPreferredAudioLanguage("el").build()
        val result = videoTrackLanguages(previous, emptyArray(), emptyArray(), subtitlesDisabled = true)
        assertTrue(result.preferredAudioLanguages.isEmpty())
        assertTrue(C.TRACK_TYPE_TEXT in result.disabledTrackTypes)
    }

    @Test fun explicitLanguagesKeepTheirPriorityAndEnableText() {
        val previous = TrackSelectionParameters.Builder().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        val result = videoTrackLanguages(previous, arrayOf("el", "en"), arrayOf("fr", "en"), subtitlesDisabled = false)
        assertEquals(listOf("el", "en"), result.preferredAudioLanguages)
        assertEquals(listOf("fr", "en"), result.preferredTextLanguages)
        assertFalse(C.TRACK_TYPE_TEXT in result.disabledTrackTypes)
    }
}
