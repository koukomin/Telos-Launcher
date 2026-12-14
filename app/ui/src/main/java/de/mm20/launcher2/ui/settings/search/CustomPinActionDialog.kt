package de.mm20.launcher2.ui.settings.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.settings.protection.CustomLockDialog
import de.mm20.launcher2.ui.settings.protection.SettingsLockVM
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Authenticate the currently requested action; a replaced action cannot inherit the result. */
@Composable
internal fun CustomPinActionDialog(action: () -> Unit, isCurrent: () -> Boolean, onDismiss: () -> Unit) {
    val vm: SettingsLockVM = viewModel()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    CustomLockDialog(
        title = stringResource(I18nR.string.custom_lock_dialog_title),
        onConfirm = { pin ->
            if (!busy) {
                val requested = action
                busy = true
                scope.launch {
                    try {
                        val ok = vm.verifyCustomLock(pin)
                        if (isCurrent()) {
                            if (ok) {
                                onDismiss()
                                requested()
                            } else {
                                delay(800)
                                if (isCurrent()) error = I18nR.string.au3_secplug_wrong_pin
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        if (isCurrent()) error = I18nR.string.hc_failed_try_again
                    } finally {
                        busy = false
                    }
                }
            }
        },
        onDismiss = onDismiss,
        errorMessage = error?.let { stringResource(it) },
        onPinChanged = { error = null },
        busy = busy,
    )
}
