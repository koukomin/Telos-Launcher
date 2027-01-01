package de.mm20.launcher2.services.speech

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechSessionGateTest {

    @Test
    fun cachedModelIsOnlyReusedForItsOwnLanguage() {
        assertTrue(SpeechSessionGate.needsReload(null, "el"))
        assertFalse(SpeechSessionGate.needsReload("el", "el"))
        // The original bug: start(el) then start(en) kept recognizing with the Greek model.
        assertTrue(SpeechSessionGate.needsReload("el", "en"))
    }

    @Test
    fun stopInvalidatesTheRunningSession() {
        val gate = SpeechSessionGate()
        val generation = gate.begin()
        assertTrue(gate.isCurrent(generation))
        gate.invalidate()
        assertFalse(gate.isCurrent(generation))
    }

    @Test
    fun restartSupersedesThePreviousSession() {
        val gate = SpeechSessionGate()
        val first = gate.begin()
        gate.invalidate()
        val second = gate.begin()
        assertFalse(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
    }
}
