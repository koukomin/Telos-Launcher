package de.mm20.launcher2.ui.backup

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.ui.settings.backup.BackupSettingsScreen
import kotlinx.serialization.Serializable

@Serializable
data object BackupRoute : NavKey

@Composable
fun TelosBackupScreen() {
    BackupSettingsScreen()
}
