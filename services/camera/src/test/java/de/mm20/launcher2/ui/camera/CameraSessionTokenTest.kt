package de.mm20.launcher2.ui.camera

import de.mm20.launcher2.services.camera.CameraSessionToken
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraSessionTokenTest {
    @Test fun lateCallbacksCannotUpdateANewBinding() {
        val session = CameraSessionToken()
        val photo = session.snapshot()
        assertTrue(session.accepts(photo))
        session.invalidate()
        val video = session.snapshot()
        assertFalse(session.accepts(photo))
        assertTrue(session.accepts(video))
        session.invalidate()
        assertFalse(session.accepts(video))
    }

    @Test fun callbacksDoNotTransferBetweenSeparateCameraScreens() {
        val first = CameraSessionToken()
        val second = CameraSessionToken()
        assertFalse(second.accepts(first.snapshot()))
        assertTrue(second.accepts(second.snapshot()))
    }
}
