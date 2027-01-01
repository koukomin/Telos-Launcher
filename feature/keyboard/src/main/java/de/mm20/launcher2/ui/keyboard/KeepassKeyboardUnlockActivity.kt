package de.mm20.launcher2.ui.keyboard

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.keepasstl.KeepassKeyboardBridge
import de.mm20.launcher2.preferences.applock.AppLockSettings
import de.mm20.launcher2.security.SecretString
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.settings.protection.authenticateSettings
import de.mm20.launcher2.ui.theme.TelosAppSurface
import de.mm20.launcher2.ui.theme.TelosAppTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class KeepassKeyboardUnlockActivity : FragmentActivity() {
    private val bridge: KeepassKeyboardBridge by inject()
    private val lockSettings: AppLockSettings by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (!bridge.enabled || !bridge.hasConfiguredVault()) {
            finish()
            return
        }
        setContent {
            TelosAppTheme(surface = TelosAppSurface.Transparent) {
                val scope = rememberCoroutineScope()
                var authenticatedRevision by remember { mutableStateOf<Int?>(null) }
                var busy by remember { mutableStateOf(false) }
                var password by remember { mutableStateOf("") }
                var failed by remember { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    authenticateSettings(
                        this@KeepassKeyboardUnlockActivity,
                        lockSettings.lockMethod.first(),
                        getString(I18nR.string.keyboard_vault_unlock),
                    ) { success ->
                        if (!isFinishing && !isDestroyed) {
                            if (success) authenticatedRevision = bridge.revision.value else finish()
                        }
                    }
                }

                val submit: () -> Unit = submit@{
                    if (busy || password.isEmpty()) return@submit
                    if (authenticatedRevision != bridge.revision.value) {
                        finish()
                        return@submit
                    }
                    busy = true
                    failed = false
                    scope.launch {
                        val chars = password.toCharArray()
                        password = ""
                        val unlocked = SecretString(chars).use {
                            chars.fill('\u0000')
                            bridge.unlock(it)
                        }
                        busy = false
                        if (unlocked) finish() else failed = true
                    }
                }

                if (authenticatedRevision != null) AlertDialog(
                    // While unlocking, dismissing would cancel the attempt mid-flight.
                    onDismissRequest = { if (!busy) finish() },
                    containerColor = virtualAppPopup(),
                    title = { Text(stringResource(I18nR.string.keyboard_vault_unlock)) },
                    text = {
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; failed = false },
                            enabled = !busy,
                            isError = failed,
                            supportingText = if (failed) ({ Text(stringResource(I18nR.string.keepass_wrong_password)) }) else null,
                            label = { Text(stringResource(I18nR.string.keepass_db_password)) },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                                imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                            ),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                onDone = { submit() },
                            ),
                            singleLine = true,
                        )
                    },
                    confirmButton = {
                        TextButton(enabled = !busy && password.isNotEmpty(), onClick = submit) {
                            if (busy) {
                                CircularProgressIndicator(modifier = androidx.compose.ui.Modifier.size(16.dp))
                                Text(" " + stringResource(I18nR.string.kbui_vault_unlocking))
                            } else {
                                Text(stringResource(I18nR.string.keyboard_vault_unlock))
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(enabled = !busy, onClick = ::finish) {
                            Text(stringResource(android.R.string.cancel))
                        }
                    },
                )
            }
        }
    }
}
