package de.mm20.launcher2.services.speech

import org.junit.Assert.*
import org.junit.Test

class ModelDownloadControlTest {
    @Test
    fun cancellationStopsProgressAndPublication() {
        val control = ModelDownloadControl()
        var updates = 0
        control.report { updates++ }
        assertTrue(control.requestCancel { updates++ })
        assertFalse(control.requestCancel { fail("Already cancelling") })
        assertThrows(ModelDownloadCancelled::class.java) {
            control.report { fail("Cancelled progress must not overwrite cancellation") }
        }
        assertThrows(ModelDownloadCancelled::class.java) {
            control.beginInstall { fail("Cancellation must prevent publishing the model") }
        }
        control.finish { updates++ }
        assertEquals(3, updates)
        assertFalse(control.requestCancel { fail("Finished operation must not accept cancellation") })
    }

    @Test
    fun publicationCannotBeInterruptedByCancelButton() {
        val control = ModelDownloadControl()
        control.beginInstall {}
        assertFalse(control.requestCancel { fail("Publication is no longer cancellable") })
        assertFalse(control.cancelled)
        control.finish {}
    }
}
