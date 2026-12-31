package de.mm20.launcher2.comms.media

import android.media.AudioManager
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeadsetVolumeTest {
    @Test fun headsetVolumeKeysMapToStreamAdjustments() {
        assertEquals(AudioManager.ADJUST_RAISE, HeadsetPlayback.volumeAdjustDirection(KeyEvent.KEYCODE_VOLUME_UP))
        assertEquals(AudioManager.ADJUST_LOWER, HeadsetPlayback.volumeAdjustDirection(KeyEvent.KEYCODE_VOLUME_DOWN))
        assertEquals(AudioManager.ADJUST_TOGGLE_MUTE, HeadsetPlayback.volumeAdjustDirection(KeyEvent.KEYCODE_VOLUME_MUTE))
    }

    @Test fun otherKeysAreNotVolumeKeys() {
        assertNull(HeadsetPlayback.volumeAdjustDirection(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertNull(HeadsetPlayback.volumeAdjustDirection(KeyEvent.KEYCODE_HEADSETHOOK))
        assertNull(HeadsetPlayback.volumeAdjustDirection(KeyEvent.KEYCODE_MEDIA_NEXT))
    }
}
