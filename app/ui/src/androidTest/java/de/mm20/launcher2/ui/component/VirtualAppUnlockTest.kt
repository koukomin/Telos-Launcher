package de.mm20.launcher2.ui.component

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.MutableState
import androidx.compose.ui.test.junit4.createComposeRule
import de.mm20.launcher2.preferences.SettingsLockMethod
import de.mm20.launcher2.preferences.protection.CustomPinState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class VirtualAppUnlockTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun changingProtectionDiscardsPreviousAuthorization() {
        val protected = mutableStateOf(true)
        var authorize: () -> Unit = {}
        var unlocked = false
        compose.setContent {
            val session = rememberVirtualAppUnlocked(protected.value)
            unlocked = session.value
            authorize = { session.value = true }
        }
        compose.runOnIdle { assertFalse(unlocked); authorize() }
        compose.runOnIdle { assertTrue(unlocked); protected.value = false }
        compose.runOnIdle { assertFalse(unlocked); protected.value = true }
        compose.runOnIdle { assertFalse(unlocked); authorize() }
        compose.runOnIdle { assertTrue(unlocked) }
    }

    @Test
    fun staleAuthenticationCannotUnlockChangedMethod() {
        val method = mutableStateOf("device")
        lateinit var oldSession: MutableState<Boolean>
        lateinit var currentSession: MutableState<Boolean>
        compose.setContent { currentSession = rememberProtectionUnlocked(true, method.value) }
        compose.runOnIdle { oldSession = currentSession; method.value = "biometrics" }
        compose.runOnIdle { oldSession.value = true }
        compose.runOnIdle { assertFalse(currentSession.value) }
    }

    @Test
    fun changingSeparatePinDiscardsSettingsAuthorization() {
        val settings = mutableStateOf(CustomPinState(true, SettingsLockMethod.DeviceCredential, true, "old"))
        lateinit var session: MutableState<Boolean>
        compose.setContent { session = rememberProtectionUnlocked(settings.value) }
        compose.runOnIdle { session.value = true }
        compose.runOnIdle { assertTrue(session.value); settings.value = settings.value.copy(pinHash = "new") }
        compose.runOnIdle { assertFalse(session.value) }
    }
}
