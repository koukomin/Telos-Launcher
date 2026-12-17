package de.mm20.launcher2.preferences

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAppStylePreferenceTest {
    @Test fun existingSettingsKeepStyleOffAndEnabledSettingRoundTrips() {
        val old = Json { ignoreUnknownKeys = true }.decodeFromString<LauncherSettingsData>("{}")
        assertFalse(old.webAppBrowsing.webAppTelosStyleEnabled)
        val enabled = old.copy(webAppBrowsing = old.webAppBrowsing.copy(webAppTelosStyleEnabled = true))
        val restored = Json { ignoreUnknownKeys = true }.decodeFromString<LauncherSettingsData>(Json.encodeToString(enabled))
        assertTrue(restored.webAppBrowsing.webAppTelosStyleEnabled)
    }
}
