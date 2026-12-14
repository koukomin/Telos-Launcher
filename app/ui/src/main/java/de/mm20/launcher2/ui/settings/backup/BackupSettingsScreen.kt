package de.mm20.launcher2.ui.settings.backup
import de.mm20.launcher2.i18n.R as I18nR

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.common.RestoreBackupSheet
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import kotlinx.serialization.Serializable

@Serializable
data object BackupSettingsRoute : NavKey

@Composable
fun BackupSettingsScreen(header: @Composable () -> Unit = {}) {

    var restoreUri by remember { mutableStateOf<Uri?>(null) }

    var showBackupSheet by rememberSaveable { mutableStateOf(false) }
    val createBackupViewModel: CreateBackupSheetVM = viewModel()
    var snapshotMode by rememberSaveable { mutableStateOf<SnapshotMode?>(null) }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = {
            restoreUri = it
        }
    )

    PreferenceScreen(stringResource(I18nR.string.preference_screen_backup)) {
        item { header() }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.snapshot_title)) {
                Preference(
                    title = stringResource(I18nR.string.backup_create),
                    summary = stringResource(I18nR.string.snapshot_summary),
                    onClick = { snapshotMode = SnapshotMode.Export },
                )
                Preference(
                    title = stringResource(I18nR.string.preference_restore),
                    onClick = { snapshotMode = SnapshotMode.Import },
                )
                Preference(
                    title = stringResource(I18nR.string.snapshot_schedule),
                    summary = stringResource(I18nR.string.snapshot_schedule_summary),
                    onClick = { snapshotMode = SnapshotMode.Schedule },
                )
            }
        }
        item {
            PreferenceCategory {
                Preference(
                    title = stringResource(id = I18nR.string.preference_backup),
                    summary = stringResource(id = I18nR.string.preference_backup_summary),
                    onClick = {
                        createBackupViewModel.reset()
                        showBackupSheet = true
                    })
                Preference(
                    title = stringResource(id = I18nR.string.preference_restore),
                    summary = stringResource(id = I18nR.string.preference_restore_summary),
                    onClick = {
                        restoreLauncher.launch(arrayOf("*/*"))
                    })
            }
        }
    }

    snapshotMode?.let { mode -> FullSnapshotDialog(mode) { snapshotMode = null } }

    val uri = restoreUri

    RestoreBackupSheet(uri = uri, onDismissRequest = { restoreUri = null })

    CreateBackupSheet(
        expanded = showBackupSheet,
        viewModel = createBackupViewModel,
        onDismissRequest = {
            createBackupViewModel.cancelFileSelection()
            showBackupSheet = false
        })
}