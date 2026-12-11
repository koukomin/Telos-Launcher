package de.mm20.launcher2.ui.settings.advanced

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.mm20.launcher2.freeze.ShizukuBootManager
import de.mm20.launcher2.freeze.ShizukuSystemStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AdvancedSettingsScreenVM(application: Application) : AndroidViewModel(application) {

    private val _systemStatus = MutableStateFlow<ShizukuSystemStatus?>(null)
    val systemStatus: StateFlow<ShizukuSystemStatus?> = _systemStatus.asStateFlow()

    fun refreshStatus(context: Context) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                _systemStatus.value = ShizukuBootManager.checkSystemStatus(context)
            }
        }
    }

    fun trySelfGrant(context: Context, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                ShizukuBootManager.trySelfGrantWriteSecureSettings(context)
            }
            refreshStatus(context)
            onDone(ok)
        }
    }

}
