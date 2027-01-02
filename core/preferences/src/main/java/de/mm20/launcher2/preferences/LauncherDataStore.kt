package de.mm20.launcher2.preferences

import android.content.Context
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import de.mm20.launcher2.preferences.migrations.Migration2
import de.mm20.launcher2.preferences.migrations.Migration3
import de.mm20.launcher2.preferences.migrations.Migration4
import de.mm20.launcher2.preferences.migrations.Migration5
import de.mm20.launcher2.preferences.migrations.Migration6
import de.mm20.launcher2.preferences.migrations.Migration7
import de.mm20.launcher2.preferences.migrations.Migration8
import de.mm20.launcher2.preferences.migrations.Migration9
import de.mm20.launcher2.preferences.migrations.Migration10
import de.mm20.launcher2.preferences.migrations.Migration11
import de.mm20.launcher2.preferences.migrations.Migration12
import de.mm20.launcher2.preferences.migrations.Migration13
import de.mm20.launcher2.preferences.migrations.Migration14
import de.mm20.launcher2.preferences.migrations.Migration15
import de.mm20.launcher2.preferences.migrations.migrateRestoredSettingsDedup
import de.mm20.launcher2.backup.FullSnapshotComponent
import de.mm20.launcher2.backup.FullSnapshotGroup
import de.mm20.launcher2.settings.BaseSettings
import kotlinx.coroutines.flow.first
import java.io.File

internal class LauncherDataStore(
    private val context: Context,
): BaseSettings<LauncherSettingsData>(
    context,
    fileName = "settings.json",
    serializer = LauncherSettingsDataSerializer(context),
    migrations = listOf(
        Migration2(),
        Migration3(),
        Migration4(),
        Migration5(),
        Migration6(),
        Migration7(),
        Migration8(),
        Migration9(),
        Migration10(),
        Migration11(),
        Migration12(),
        Migration13(),
        Migration14(),
        Migration15(),
    ),
    // Last line of defense: if the file genuinely can't be read despite the serializer's
    // unknown-value tolerance, snapshot it before DataStore overwrites it with the replacement.
    // Losing every setting is bad enough; losing them UNRECOVERABLY (as the previous plain
    // ReplaceFileCorruptionHandler did) must never happen - the snapshot keeps the data around
    // for a fixed build (or a manual restore) to recover.
    corruptionHandler = ReplaceFileCorruptionHandler { exception ->
        Log.e("MM20", "settings.json is unreadable, resetting to defaults", exception)
        try {
            val file = File(context.filesDir, "datastore/settings.json")
            if (file.exists()) {
                file.copyTo(File(context.filesDir, "datastore/settings.json.corrupt"), overwrite = true)
            }
        } catch (e: Exception) {
            Log.e("MM20", "Could not back up corrupt settings.json", e)
        }
        LauncherSettingsData()
    }
) {

    // Backups are plain files that can end up anywhere. Passwords and keys are encrypted with a key
    // that exists only on this device (useless elsewhere), and the hidden contacts are private.
    public override fun forBackup(data: LauncherSettingsData): LauncherSettingsData = data.copy(
        home = data.home.copy(onboardingPreviousLook = ""),
        freeze = data.freeze.copy(freezeMaintenance = emptyMap(), freezeScreenOffPending = emptyMap(),
            freezeScreenOffBoot = -1, freezeRecentsThawed = emptySet(), freezeCompanionHolds = emptyMap(), freezeSystemRiskApproved = emptySet()),
        comms = data.comms.copy(
            tmdbApiKeyEnc = "",
            subtitleApiKeyEnc = "",
            subtitlePasswordEnc = "",
            sipPasswordEnc = "",
            remotePhonebookPasswordEnc = "",
            hiddenNumbers = emptyMap(),
            protectedCallNumbers = emptyMap(),
            lastDialpadDigits = "",
        ),
        // the PIN hash of the custom lock stays on this device: a plain backup file must not carry
        // something that can be brute-forced offline
        protection = data.protection.copy(
            protectionCustomLockHashed = null,
            protectionUseCustomLock = false,
        ),
    )

    public override fun forRestore(restored: LauncherSettingsData, current: LauncherSettingsData): LauncherSettingsData {
        // Both normal and full snapshot restoration enter here, already decoded via the
        // flat serializer. DataStore migrations run on initialization, not on updateData,
        // so apply the last schema14->15 step before writing a live restored backup.
        val migrated = migrateRestoredSettingsDedup(restored)
        // keep what this device already has: its passwords and its hidden contacts
        val c = current.comms
        val comms = migrated.comms.copy(
            tmdbApiKeyEnc = c.tmdbApiKeyEnc,
            subtitleApiKeyEnc = c.subtitleApiKeyEnc,
            subtitlePasswordEnc = c.subtitlePasswordEnc,
            sipPasswordEnc = c.sipPasswordEnc,
            remotePhonebookPasswordEnc = c.remotePhonebookPasswordEnc,
            hiddenNumbers = c.hiddenNumbers,
            protectedCallNumbers = c.protectedCallNumbers,
            lastDialpadDigits = "",
        )
        // no account without its password: it would only fail to register
        return migrated.copy(
            home = migrated.home.copy(onboardingPreviousLook = ""),
            // keep this device's own PIN lock (a backup never carries it)
            protection = migrated.protection.copy(
                protectionCustomLockHashed = current.protection.protectionCustomLockHashed,
                protectionUseCustomLock = current.protection.protectionUseCustomLock,
            ),
            freeze = migrated.freeze.copy(freezeMaintenance = current.freeze.freezeMaintenance,
                freezeScreenOffPending = current.freeze.freezeScreenOffPending,
                freezeScreenOffBoot = current.freeze.freezeScreenOffBoot,
                freezeRecentsThawed = current.freeze.freezeRecentsThawed,
                freezeCompanionHolds = current.freeze.freezeCompanionHolds,
                freezeSystemRiskApproved = current.freeze.freezeSystemRiskApproved),
            comms = comms.copy(
                sipEnabled = comms.sipEnabled && comms.sipPasswordEnc.isNotBlank(),
                remotePhonebookEnabled = comms.remotePhonebookEnabled && comms.remotePhonebookPasswordEnc.isNotBlank(),
            )
        )
    }

    val launcherSnapshot: FullSnapshotComponent = object : FullSnapshotComponent {
        override val id = "launcher-settings"
        override val group = FullSnapshotGroup.Launcher

        private val serializer = LauncherSettingsDataSerializer(context)

        override suspend fun backup(toDir: File) {
            val current = data.first()
            val portable = forBackup(current).copy(freeze = FreezeGroup())
            File(toDir, "settings.json").outputStream().use { serializer.writeTo(portable, it) }
        }

        override suspend fun validate(fromDir: File) {
            read(fromDir)
        }

        override suspend fun restore(fromDir: File) {
            val restored = read(fromDir)
            // DataStore commits the validated data through its own atomic file replacement.
            updateAndWait { current -> forRestore(restored, current).copy(freeze = current.freeze) }
        }

        private suspend fun read(fromDir: File): LauncherSettingsData =
            File(fromDir, "settings.json").inputStream().use { serializer.readFrom(it) }
    }

    val data
        get() = context.dataStore.data

    suspend fun updateAndWait(block: (LauncherSettingsData) -> LauncherSettingsData) {
        updateDataAndWait(block)
    }

    fun update(block: (LauncherSettingsData) -> LauncherSettingsData) {
        updateData(block)
    }
}
