package de.mm20.launcher2.services.camera

import android.hardware.camera2.CaptureResult
import org.junit.Assert.*
import org.junit.Test

class CameraCaptureLocksTest {
    @Test fun missingMetadataIsNotALock() {
        val missing = NativeCamera.CaptureLocks.from(null, null)
        assertNull(missing.aeLocked)
        assertEquals(NativeCamera.FocusLock.Unreported, missing.af)
    }

    @Test fun onlyConfirmedMetadataLabelsExposureAndFocusLocked() {
        val locked = NativeCamera.CaptureLocks.from(
            CaptureResult.CONTROL_AE_STATE_LOCKED, CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED)
        assertEquals(true, locked.aeLocked)
        assertEquals(NativeCamera.FocusLock.Focused, locked.af)
        val pending = NativeCamera.CaptureLocks.from(
            CaptureResult.CONTROL_AE_STATE_SEARCHING, CaptureResult.CONTROL_AF_STATE_ACTIVE_SCAN)
        assertEquals(false, pending.aeLocked)
        assertEquals(NativeCamera.FocusLock.Unlocked, pending.af)
        assertEquals(NativeCamera.FocusLock.NotFocused, NativeCamera.CaptureLocks.from(
            null, CaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED).af)
    }
}
