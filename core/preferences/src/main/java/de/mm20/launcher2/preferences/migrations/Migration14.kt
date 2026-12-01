package de.mm20.launcher2.preferences.migrations

import androidx.datastore.core.DataMigration
import de.mm20.launcher2.preferences.LauncherSettingsData

/** Applications: restore Telos-owned freezes; lock Work/Private/Clone tabs by default. */
internal class Migration14 : DataMigration<LauncherSettingsData> {
    override suspend fun cleanUp() {}

    override suspend fun shouldMigrate(currentData: LauncherSettingsData): Boolean {
        return currentData.schemaVersion < 14
    }

    override suspend fun migrate(currentData: LauncherSettingsData): LauncherSettingsData {
        return currentData.copy(
            schemaVersion = 14,
            freeze = currentData.freeze.copy(
                freezeRestoreTelosOwned = true,
                freezeOnRecentsRemoval = true,
            ),
            appLock = currentData.appLock.copy(
                appLockLockedVirtualAppTabs = currentData.appLock.appLockLockedVirtualAppTabs +
                    setOf("apps:work", "apps:private", "apps:clone"),
            ),
        )
    }
}
