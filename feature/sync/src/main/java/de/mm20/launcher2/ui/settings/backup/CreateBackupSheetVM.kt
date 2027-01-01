package de.mm20.launcher2.ui.settings.backup

import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mm20.launcher2.backup.BackupGroup
import de.mm20.launcher2.backup.BackupManager
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class CreateBackupSheetVM : ViewModel(), KoinComponent {

    private val backupManager: BackupManager by inject()

    val state = mutableStateOf(CreateBackupState.Ready)

    /** The parts that go into the backup, all of them to start with */
    val selected = mutableStateOf(BackupGroup.entries.toSet())

    fun toggle(group: BackupGroup) {
        selected.value = if (group in selected.value) selected.value - group else selected.value + group
    }

    fun selectAll() {
        selected.value = BackupGroup.entries.toSet()
    }

    /** Back to the choice of parts after a failed backup */
    fun retry() {
        state.value = CreateBackupState.Ready
    }

    // INVARIANT: File selection may outlive the screen. Only the original in-memory draft can write.
    private data class BackupDraft(val groups: Set<BackupGroup>, val password: String?)
    private var pendingDraft: BackupDraft? = null

    fun reset() {
        if (state.value == CreateBackupState.BackingUp) return
        pendingDraft = null
        state.value = CreateBackupState.Ready
        selectAll()
    }

    fun beginFileSelection(password: String): Boolean {
        if (state.value != CreateBackupState.Ready || selected.value.isEmpty()) return false
        pendingDraft = BackupDraft(selected.value, password.takeIf { it.isNotBlank() })
        state.value = CreateBackupState.ChoosingFile
        return true
    }

    fun cancelFileSelection() {
        pendingDraft = null
        if (state.value == CreateBackupState.ChoosingFile) state.value = CreateBackupState.Ready
    }

    fun failFileSelection() {
        pendingDraft = null
        state.value = CreateBackupState.Failed
    }

    fun createBackup(uri: Uri) {
        if (state.value == CreateBackupState.BackingUp) return
        val draft = pendingDraft
        if (draft == null) {
            failFileSelection()
            return
        }
        pendingDraft = null
        state.value = CreateBackupState.BackingUp
        viewModelScope.launch {
            try {
                backupManager.backup(uri, draft.groups, draft.password)
                state.value = CreateBackupState.BackedUp
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.e("MM20", "Backup failed", e)
                state.value = CreateBackupState.Failed
            }
        }
    }
}

enum class CreateBackupState {
    Ready,
    ChoosingFile,
    BackingUp,
    BackedUp,
    Failed,
}