package de.mm20.launcher2.freeze

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPowerToolsTest {

    @Test
    fun parseStandbyBucketHandlesNumericAndTextTokens() {
        assertEquals(AppStandbyBucket.Active, AppPowerTools.parseStandbyBucket("10"))
        assertEquals(AppStandbyBucket.WorkingSet, AppPowerTools.parseStandbyBucket("20"))
        assertEquals(AppStandbyBucket.Frequent, AppPowerTools.parseStandbyBucket("30"))
        assertEquals(AppStandbyBucket.Rare, AppPowerTools.parseStandbyBucket("40"))
        assertEquals(AppStandbyBucket.Restricted, AppPowerTools.parseStandbyBucket("45"))
        assertEquals(AppStandbyBucket.WorkingSet, AppPowerTools.parseStandbyBucket("working_set\n"))
        assertEquals(AppStandbyBucket.Restricted, AppPowerTools.parseStandbyBucket("RESTRICTED"))
        assertNull(AppPowerTools.parseStandbyBucket(""))
        assertNull(AppPowerTools.parseStandbyBucket("unknown"))
    }

    @Test
    fun isTrackerComponentMatchesKnownSdksAndDetectedTrackers() {
        assertTrue(AppPowerTools.isTrackerComponent("com.google.firebase.analytics.FirebaseAnalyticsReceiver"))
        assertTrue(AppPowerTools.isTrackerComponent("com.facebook.appevents.AppEventsLogger"))
        assertTrue(AppPowerTools.isTrackerComponent("com.appsflyer.MultipleInstallBroadcastReceiver"))
        assertTrue(AppPowerTools.isTrackerComponent("com.example.foo.TelemetryService", listOf("telemetry")))
        assertFalse(AppPowerTools.isTrackerComponent("com.example.app.MainActivity"))
    }

    @Test
    fun classifyInstallerIdentifiesStoresAndSideloads() {
        assertEquals(
            InstallerProvenance.PlayStore,
            AppPowerTools.classifyInstaller("com.android.vending", isSystem = false, selfPackage = "com.dimitris.telos"),
        )
        assertEquals(
            InstallerProvenance.FDroid,
            AppPowerTools.classifyInstaller("org.fdroid.fdroid", isSystem = false, selfPackage = "com.dimitris.telos"),
        )
        assertEquals(
            InstallerProvenance.TelosStore,
            AppPowerTools.classifyInstaller("com.dimitris.telos", isSystem = false, selfPackage = "com.dimitris.telos"),
        )
        assertEquals(
            InstallerProvenance.Obtainium,
            AppPowerTools.classifyInstaller("dev.imranr.obtainium", isSystem = false, selfPackage = "com.dimitris.telos"),
        )
        assertEquals(
            InstallerProvenance.System,
            AppPowerTools.classifyInstaller(null, isSystem = true, selfPackage = "com.dimitris.telos"),
        )
        assertEquals(
            InstallerProvenance.Sideloaded,
            AppPowerTools.classifyInstaller("com.google.android.packageinstaller", isSystem = false, selfPackage = "com.dimitris.telos"),
        )
    }

    @Test
    fun suggestedApkFileNameSanitizesAndChoosesExtension() {
        assertEquals("signal_messenger.apks", AppPowerTools.suggestedApkFileName("Signal Messenger!", "org.thoughtcrime.securesms", hasSplits = true))
        assertEquals("f_droid.apk", AppPowerTools.suggestedApkFileName("F-Droid", "org.fdroid.fdroid", hasSplits = false))
    }

    @Test
    fun parseQueryOpPackagesFiltersInvalidLines() {
        val sample = """
            com.example.one
            com.example.two
            not a package!
            
            org.foo.bar_baz
        """.trimIndent()
        assertEquals(
            setOf("com.example.one", "com.example.two", "org.foo.bar_baz"),
            AppPowerTools.parseQueryOpPackages(sample),
        )
    }

    @Test
    fun dormantHeuristicIgnoresRecentlyInstalledApps() {
        val now = 100L * 24 * 60 * 60 * 1000L
        val fiveDaysAgo = now - 5L * 24 * 60 * 60 * 1000L
        val fortyDaysAgo = now - 40L * 24 * 60 * 60 * 1000L

        assertFalse(AppUsageStatsProvider.isDormant(lastTimeUsedMs = 0L, firstInstallTimeMs = fiveDaysAgo, nowMs = now))
        assertTrue(AppUsageStatsProvider.isDormant(lastTimeUsedMs = 0L, firstInstallTimeMs = fortyDaysAgo, nowMs = now))
        assertTrue(AppUsageStatsProvider.isDormant(lastTimeUsedMs = fortyDaysAgo, firstInstallTimeMs = fortyDaysAgo, nowMs = now))
        assertFalse(AppUsageStatsProvider.isDormant(lastTimeUsedMs = fiveDaysAgo, firstInstallTimeMs = fortyDaysAgo, nowMs = now))
    }

    @Test
    fun policySnapshotJsonRoundTripPreservesAllFields() {
        val preset = CustomHardeningPreset(
            id = "banking-1",
            name = "Banking",
            freeze = false,
            standbyBucket = "rare",
            blockBackground = true,
            deniedAppOps = listOf("READ_CLIPBOARD", "COARSE_LOCATION"),
        )
        val snap = AppPolicySnapshot(
            version = 1,
            exportedAtMs = 123456L,
            frozenPackages = listOf("com.foo.bar"),
            autoFreezeCandidates = listOf("com.foo.bar"),
            autoFreezeExcluded = listOf("com.bank.app"),
            customPresets = listOf(preset),
        )
        val encoded = CustomHardeningPresetsStore.encodeSnapshot(snap)
        val decoded = CustomHardeningPresetsStore.decodeSnapshot(encoded)
        assertNotNull(decoded)
        assertEquals(snap.frozenPackages, decoded!!.frozenPackages)
        assertEquals(snap.autoFreezeCandidates, decoded.autoFreezeCandidates)
        assertEquals(snap.autoFreezeExcluded, decoded.autoFreezeExcluded)
        assertEquals(1, decoded.customPresets.size)
        assertEquals("Banking", decoded.customPresets.first().name)
        assertEquals("rare", decoded.customPresets.first().standbyBucket)
        assertNull(CustomHardeningPresetsStore.decodeSnapshot("{invalid json"))
    }

    @Test
    fun historyActionsForStandbyBucketAndComponentExposeCanUndo() {
        val bucketAction = AppControlAction(
            packageName = "com.example.app",
            appLabel = "App",
            kind = AppControlActionKind.StandbyBucket,
            previousBucket = "active",
        )
        val compAction = AppControlAction(
            packageName = "com.example.app",
            appLabel = "App",
            kind = AppControlActionKind.ComponentToggle,
            componentFlatName = "com.example.app/.BootReceiver",
            previousComponentEnabled = true,
        )
        assertTrue(bucketAction.canUndo)
        assertTrue(compAction.canUndo)
    }
}
