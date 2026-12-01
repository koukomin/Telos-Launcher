package de.mm20.launcher2.preferences.migrations

import androidx.datastore.core.DataMigration
import de.mm20.launcher2.preferences.LauncherSettingsData

/** Wireless debugging is only needed to start Shizuku; turn it off after a verified start by default. */
internal class Migration13 : DataMigration<LauncherSettingsData> {
    override suspend fun cleanUp() {}

    override suspend fun shouldMigrate(currentData: LauncherSettingsData): Boolean {
        return currentData.schemaVersion < 13
    }

    override suspend fun migrate(currentData: LauncherSettingsData): LauncherSettingsData {
        return currentData.copy(
            schemaVersion = 13,
            misc = currentData.misc.copy(shizukuDisableWirelessAfterStart = true),
        )
    }
}
