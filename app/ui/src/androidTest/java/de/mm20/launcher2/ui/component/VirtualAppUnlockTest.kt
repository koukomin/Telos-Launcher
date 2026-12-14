package de.mm20.launcher2.ui.component

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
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
}
