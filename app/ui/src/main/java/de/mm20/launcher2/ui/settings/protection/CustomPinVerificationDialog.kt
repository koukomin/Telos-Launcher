package de.mm20.launcher2.ui.settings.protection

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class PinVerificationResult { Verified, WrongPin, Failed }

internal suspend fun verifyPinSafely(
    verify: suspend () -> Boolean,
    waitAfterWrongPin: suspend () -> Unit,
): PinVerificationResult = try {
    if (verify()) PinVerificationResult.Verified else {
        waitAfterWrongPin()
        PinVerificationResult.WrongPin
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    PinVerificationResult.Failed
}

/** Keeps the gate closed if the stored PIN cannot be read or verified. */
@Composable
internal fun CustomPinVerificationDialog(
    verify: suspend (String) -> Boolean,
    wrongPinDelayMillis: Long,
    onVerified: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    CustomLockDialog(
        title = stringResource(I18nR.string.custom_lock_dialog_title),
        onConfirm = { pin ->
            if (!busy) {
                busy = true
                scope.launch {
                    try {
                        when (verifyPinSafely({ verify(pin) }, { delay(wrongPinDelayMillis) })) {
                            PinVerificationResult.Verified -> onVerified()
                            PinVerificationResult.WrongPin -> error = I18nR.string.au3_secplug_wrong_pin
                            PinVerificationResult.Failed -> error = I18nR.string.hc_failed_try_again
                        }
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
