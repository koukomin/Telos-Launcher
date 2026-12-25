package de.mm20.launcher2.freeze

import de.mm20.launcher2.network.api.AppRule
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppHardeningPresetsTest {

    @Test
    fun firewallRulesMatchPresetSemantics() {
        val base = AppRule(appId = 10123)

        val deepSleep = AppHardeningPresets.firewallRuleFor(base, AppHardeningPreset.DeepSleep)
        assertTrue(deepSleep.blockBackground)
        assertTrue(deepSleep.blockScreenOff)
        assertFalse(deepSleep.blockWifi)
        assertFalse(deepSleep.blockMobile)

        val offline = AppHardeningPresets.firewallRuleFor(base, AppHardeningPreset.OfflineOnly)
        assertTrue(offline.blockWifi)
        assertTrue(offline.blockMobile)
        assertTrue(offline.blockRoaming)
        assertTrue(offline.blockBackground)

        val privacy = AppHardeningPresets.firewallRuleFor(offline, AppHardeningPreset.PrivacyShield)
        assertEquals(offline, privacy)

        val reset = AppHardeningPresets.firewallRuleFor(offline, AppHardeningPreset.ResetDefault)
        assertTrue(reset.isEmpty)
        assertEquals(10123, reset.appId)
    }

    @Test
    fun appOpsForPresetsContainExpectedRestrictionsAndResetAll() {
        val deepOps = AppHardeningPresets.appOpsFor(AppHardeningPreset.DeepSleep)
        assertEquals("ignore", deepOps["RUN_IN_BACKGROUND"])
        assertEquals("ignore", deepOps["WAKE_LOCK"])

        val privacyOps = AppHardeningPresets.appOpsFor(AppHardeningPreset.PrivacyShield)
        assertEquals("ignore", privacyOps["READ_CLIPBOARD"])
        assertEquals("ignore", privacyOps["COARSE_LOCATION"])
        assertEquals("ignore", privacyOps["CAMERA"])

        val resetOps = AppHardeningPresets.appOpsFor(AppHardeningPreset.ResetDefault)
        assertEquals(AppHardeningPresets.KEY_APP_OPS.toSet(), resetOps.keys)
        assertTrue(resetOps.values.all { it == "default" })
    }

    @Test
    fun parsesAppOpsDumpIgnoringUidHeaderAndMetadata() {
        val dump = """
            Uid mode: COARSE_LOCATION: foreground
            RUN_IN_BACKGROUND: ignore; time=+2m10s ago
            WAKE_LOCK: allow; rejectTime=+1h ago
            READ_CLIPBOARD: deny
        """.trimIndent()
        val parsed = AppHardeningPresets.parseAppOpsDump(dump)
        assertEquals("ignore", parsed["RUN_IN_BACKGROUND"])
        assertEquals("allow", parsed["WAKE_LOCK"])
        assertEquals("deny", parsed["READ_CLIPBOARD"])
        assertFalse(parsed.containsKey("UID"))
    }

    @Test
    fun safetyTierClassifiesUadRecommendationsCaseInsensitively() {
        assertEquals(UadSafetyTier.Recommended, AppHardeningPresets.safetyTier("Recommended"))
        assertEquals(UadSafetyTier.Advanced, AppHardeningPresets.safetyTier("advanced"))
        assertEquals(UadSafetyTier.Expert, AppHardeningPresets.safetyTier("EXPERT"))
        assertEquals(UadSafetyTier.Unsafe, AppHardeningPresets.safetyTier("Unsafe"))
        assertEquals(UadSafetyTier.Unknown, AppHardeningPresets.safetyTier(null))
        assertEquals(UadSafetyTier.Unknown, AppHardeningPresets.safetyTier(""))
    }

    @Test
    fun historyCapsAtMaxEntriesAndDecodesRuleRoundTrip() {
        val many = (1..80).map { i ->
            AppControlAction(
                packageName = "com.example.app$i",
                appLabel = "App $i",
                kind = AppControlActionKind.Freeze,
                previousFrozen = false,
            )
        }
        val capped = AppControlHistory.capEntries(many)
        assertEquals(AppControlHistory.MAX_ENTRIES, capped.size)
        assertEquals("com.example.app1", capped.first().packageName)

        val rule = AppRule(appId = 10420, blockWifi = true, blockBackground = true, note = "test")
        val decoded = AppControlHistory.decodeRule(Json.encodeToString(rule))
        assertNotNull(decoded)
        assertEquals(rule, decoded)
    }

    @Test
    fun canUndoReflectsActionReversibility() {
        assertTrue(
            AppControlAction(
                packageName = "com.example",
                appLabel = "Example",
                kind = AppControlActionKind.Freeze,
                previousFrozen = false,
            ).canUndo
        )
        assertFalse(
            AppControlAction(
                packageName = "com.example",
                appLabel = "Example",
                kind = AppControlActionKind.ArtOptimize,
            ).canUndo
        )
    }
}
