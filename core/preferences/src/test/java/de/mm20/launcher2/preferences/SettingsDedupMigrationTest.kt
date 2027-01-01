package de.mm20.launcher2.preferences

import de.mm20.launcher2.preferences.migrations.Migration15
import de.mm20.launcher2.preferences.migrations.migrateRestoredSettingsDedup
import de.mm20.launcher2.preferences.migrations.migrateSettingsDedup
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

@Suppress("DEPRECATION")
class SettingsDedupMigrationTest {
    private val json = LauncherSettingsJson

    // Real flat schema14 JSON fixtures use the same production serializer as DataStore.
    private fun read(fixture: String): LauncherSettingsData = json.decodeFromString(fixture)
    private fun migrate(fixture: String): LauncherSettingsData = migrateSettingsDedup(read(fixture))

    @Test fun legacyThemedIconsFoldIntoCanonical() {
        val migrated = migrate("""{"schemaVersion":14,"iconsPackThemed":true,"iconsThemed":false}""")
        assertEquals(15, migrated.schemaVersion)
        assertTrue(migrated.icons.iconsThemed)
        assertFalse(migrated.icons.iconsPackThemed)
    }

    @Test fun canonicalThemedIconsAreKept() {
        assertTrue(migrate("""{"schemaVersion":14,"iconsThemed":true}""").icons.iconsThemed)
    }

    @Test fun oldSearchOffFillsAbsentProviderSetsWithoutAddingData() {
        val migrated = migrate("""{"schemaVersion":14,"contactSearchEnabled":false,"calendarSearchEnabled":false}""")
        assertTrue(migrated.contactSearch.contactSearchProviders.isEmpty())
        assertTrue(migrated.calendarSearch.calendarSearchProviders.isEmpty())
        assertTrue(migrated.contactSearch.contactSearchEnabled)
        assertTrue(migrated.calendarSearch.calendarSearchEnabled)
    }

    @Test fun staleAliasesCannotUndoAnExplicitlyReenabledLocalProvider() {
        // Migration4 already used old=false. A user subsequently re-enabled local
        // through the canonical settings screen; both values persist in schema14.
        val fixture = """{"schemaVersion":14,"contactSearchEnabled":false,"contactSearchProviders":["local","nextcloud"],"calendarSearchEnabled":false,"calendarSearchProviders":["local","nextcloud"]}"""
        val migrated = migrate(fixture)
        assertEquals(setOf("local", "nextcloud"), migrated.contactSearch.contactSearchProviders)
        assertEquals(setOf("local", "nextcloud"), migrated.calendarSearch.calendarSearchProviders)
    }

    @Test fun explicitlyDisabledLocalAndOtherProvidersArePreserved() {
        val migrated = migrate("""{"schemaVersion":14,"contactSearchEnabled":true,"contactSearchProviders":["nextcloud"],"calendarSearchEnabled":true,"calendarSearchProviders":[]}""")
        assertEquals(setOf("nextcloud"), migrated.contactSearch.contactSearchProviders)
        assertTrue(migrated.calendarSearch.calendarSearchProviders.isEmpty())
    }

    @Test fun omittedProviderKeysDefaultOnWhenLegacySwitchIsOn() {
        val migrated = migrate("""{"schemaVersion":14}""")
        assertEquals(setOf("local"), migrated.contactSearch.contactSearchProviders)
        assertEquals(setOf("local"), migrated.calendarSearch.calendarSearchProviders)
    }

    @Test fun legacyFloatingPositionFillsOnlyMissingCanonicalPair() {
        // Enum serial names match the production flattened serializer.
        val legacy = json.encodeToString(LauncherSettingsData(schemaVersion = 14,
            floatingLauncher = FloatingLauncherGroup(floatingLauncherEdge = FloatingLauncherEdge.Left, floatingLauncherPosition = 0.2f)))
        val fields = json.parseToJsonElement(legacy).jsonObject.toMutableMap().apply {
            remove("floatingLauncherSide")
            remove("floatingLauncherHandleY")
            remove("floatingLauncherColor")
            remove("badgesNotificationColor")
        }
        val migrated = migrate(JsonObject(fields).toString())
        assertEquals(FloatingLauncherEdge.Left, migrated.floatingLauncher.floatingLauncherSide)
        assertEquals(0.2f, migrated.floatingLauncher.floatingLauncherHandleY)
    }

    @Test fun explicitCanonicalDefaultsAreNotOverwritten() {
        val original = LauncherSettingsData(schemaVersion = 14,
            floatingLauncher = FloatingLauncherGroup(
                floatingLauncherEdge = FloatingLauncherEdge.Left,
                floatingLauncherPosition = 0.2f,
                floatingLauncherSide = FloatingLauncherEdge.Right,
                floatingLauncherHandleY = 0.5f,
            ))
        val migrated = migrate(jvmFixture(original))
        assertEquals(FloatingLauncherEdge.Right, migrated.floatingLauncher.floatingLauncherSide)
        assertEquals(0.5f, migrated.floatingLauncher.floatingLauncherHandleY)
    }

    @Test fun currentCustomFloatingSetupIsPreserved() {
        val original = LauncherSettingsData(schemaVersion = 14, floatingLauncher = FloatingLauncherGroup(
            floatingLauncherEdge = FloatingLauncherEdge.Left, floatingLauncherPosition = 0.2f,
            floatingLauncherSide = FloatingLauncherEdge.Left, floatingLauncherHandleY = 0.8f,
        ))
        val migrated = migrate(jvmFixture(original))
        assertEquals(0.8f, migrated.floatingLauncher.floatingLauncherHandleY)
    }

    @Test fun schema14RestorationUpdatesImmediatelyWithoutDroppingUnrelatedSettings() {
        val old = read("""{"schemaVersion":14,"contactSearchEnabled":false,"contactSearchProviders":["local","nextcloud"],"iconsPackThemed":true,"uiColorSchemeNightStart":21,"wallpaperDim":true}""")
        val restored = migrateRestoredSettingsDedup(old)
        assertEquals(15, restored.schemaVersion)
        assertEquals(setOf("local", "nextcloud"), restored.contactSearch.contactSearchProviders)
        assertTrue(restored.icons.iconsThemed)
        assertEquals(21, restored.ui.uiColorSchemeNightStart)
        assertTrue(restored.wallpaper.wallpaperDim)
        assertEquals(restored, migrateSettingsDedup(restored))
        assertEquals(restored, read(jvmFixture(restored)))
        assertEquals(restored, migrateRestoredSettingsDedup(restored))
        // Earlier backups must retain their schema/legacy data for earlier DataStore migrations.
        val older = read("""{"schemaVersion":10,"contactSearchEnabled":false,"iconsPackThemed":true}""")
        assertEquals(older, migrateRestoredSettingsDedup(older))
    }

    @Test fun migrationRunsOnlyBefore15AndIsIdempotent() = runBlocking {
        val m = Migration15()
        val before = read("""{"schemaVersion":14,"calendarSearchEnabled":false}""")
        assertTrue(m.shouldMigrate(before))
        val after = m.migrate(before)
        assertFalse(m.shouldMigrate(after))
        assertEquals(after, m.migrate(after))
        val future = read("""{"schemaVersion":16,"contactSearchProviders":["local"]}""")
        assertFalse(m.shouldMigrate(future))
        assertEquals(future, m.migrate(future))
    }

    private fun jvmFixture(value: LauncherSettingsData): String =
        JsonObject(json.parseToJsonElement(json.encodeToString(value)).jsonObject.toMutableMap().apply {
            // Android Color.parseColor is not available in a plain JVM unit test; both
            // these unrelated fields have constructor defaults matching the fixture.
            remove("floatingLauncherColor")
            remove("badgesNotificationColor")
        }).toString()
}
