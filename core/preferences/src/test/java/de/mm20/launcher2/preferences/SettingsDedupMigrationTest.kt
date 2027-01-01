package de.mm20.launcher2.preferences

import de.mm20.launcher2.preferences.migrations.migrateSettingsDedup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@Suppress("DEPRECATION")
class SettingsDedupMigrationTest {
    @Test fun legacyThemedIconsFoldIntoCanonical() {
        val migrated = migrateSettingsDedup(
            LauncherSettingsData(schemaVersion = 14, icons = IconsGroup(iconsPackThemed = true)),
        )
        assertEquals(15, migrated.schemaVersion)
        assertTrue(migrated.icons.iconsThemed)
        assertFalse(migrated.icons.iconsPackThemed)
    }

    @Test fun canonicalThemedIconsAreKept() {
        val migrated = migrateSettingsDedup(
            LauncherSettingsData(icons = IconsGroup(iconsThemed = true)),
        )
        assertTrue(migrated.icons.iconsThemed)
    }

    @Test fun oldSearchOffRemovesLocalProviderOnly() {
        val migrated = migrateSettingsDedup(
            LauncherSettingsData(
                contactSearch = ContactSearchGroup(
                    contactSearchEnabled = false,
                    contactSearchProviders = setOf("local", "nextcloud"),
                ),
                calendarSearch = CalendarSearchGroup(calendarSearchEnabled = false),
            ),
        )
        assertEquals(setOf("nextcloud"), migrated.contactSearch.contactSearchProviders)
        assertTrue(migrated.calendarSearch.calendarSearchProviders.isEmpty())
    }

    @Test fun searchOnKeepsProviders() {
        val migrated = migrateSettingsDedup(LauncherSettingsData())
        assertEquals(setOf("local"), migrated.contactSearch.contactSearchProviders)
        assertEquals(setOf("local"), migrated.calendarSearch.calendarSearchProviders)
    }

    @Test fun legacyFloatingPositionFillsUntouchedCanonical() {
        val migrated = migrateSettingsDedup(
            LauncherSettingsData(
                floatingLauncher = FloatingLauncherGroup(
                    floatingLauncherEdge = FloatingLauncherEdge.Left,
                    floatingLauncherPosition = 0.2f,
                ),
            ),
        )
        assertEquals(FloatingLauncherEdge.Left, migrated.floatingLauncher.floatingLauncherSide)
        assertEquals(0.2f, migrated.floatingLauncher.floatingLauncherHandleY)
    }

    @Test fun newerFloatingSetupIsNeverOverwritten() {
        val migrated = migrateSettingsDedup(
            LauncherSettingsData(
                floatingLauncher = FloatingLauncherGroup(
                    floatingLauncherEdge = FloatingLauncherEdge.Left,
                    floatingLauncherPosition = 0.2f,
                    floatingLauncherSide = FloatingLauncherEdge.Left,
                    floatingLauncherHandleY = 0.8f,
                ),
            ),
        )
        assertEquals(0.8f, migrated.floatingLauncher.floatingLauncherHandleY)
    }
}
