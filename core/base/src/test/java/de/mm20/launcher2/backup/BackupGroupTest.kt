package de.mm20.launcher2.backup

import org.junit.Assert.assertEquals
import org.junit.Test

class BackupGroupTest {
    @Test fun legacyBackupsDefaultToLauncher() {
        assertEquals(setOf(BackupGroup.Launcher), BackupGroup.fromStoredKeys(null))
        assertEquals(setOf(BackupGroup.Launcher), BackupGroup.fromStoredKeys(emptyList()))
    }

    @Test fun removedGroupsNeverRestoreLauncherByAccident() {
        assertEquals(emptySet<BackupGroup>(), BackupGroup.fromStoredKeys(listOf("aether")))
        assertEquals(setOf(BackupGroup.Notes), BackupGroup.fromStoredKeys(listOf("aether", "notes")))
    }
}
