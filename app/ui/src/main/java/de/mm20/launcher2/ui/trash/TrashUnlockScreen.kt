package de.mm20.launcher2.ui.trash
import de.mm20.launcher2.i18n.R as I18nR

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.unit.dp
import androidx.compose.material3.CircularProgressIndicator
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.navigation3.runtime.NavKey

import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.locals.LocalBackStack
import kotlinx.serialization.Serializable

class TrashUnlockState : ViewModel() {
    var unlocked by mutableStateOf(false)
    var started = false
    var error by mutableStateOf<String?>(null)
}

@Serializable
data object TrashUnlockRoute : NavKey

@Composable
fun TrashUnlockScreen() {
    val activity = LocalActivity.current as? FragmentActivity
    val backStack = LocalBackStack.current
    val title = stringResource(I18nR.string.telos_trash_unlock)
    val state: TrashUnlockState = viewModel()
    val unlocked = state.unlocked
    // Recreating BiometricPrompt reconnects its callback to AndroidX's retained prompt.
    // Only the first composition starts authentication; rotation must not open a second prompt.
    val prompt = remember(activity, state) {
        activity?.let { host ->
            runCatching { androidx.biometric.BiometricPrompt(host, androidx.core.content.ContextCompat.getMainExecutor(host),
                object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                        state.unlocked = de.mm20.launcher2.comms.BiometricCryptoAuth.confirmed(result)
                        if (!state.unlocked) {
                            state.started = false
                            state.error = host.getString(I18nR.string.trash_unlock_unavailable)
                        }
                    }
                    override fun onAuthenticationError(code: Int, message: CharSequence) {
                        if (!host.isChangingConfigurations) {
                            state.started = false
                            if (code == androidx.biometric.BiometricPrompt.ERROR_USER_CANCELED ||
                                code == androidx.biometric.BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                                code == androidx.biometric.BiometricPrompt.ERROR_CANCELED) backStack.removeLastOrNull()
                            else state.error = message.toString()
                        }
                    }
                }) }.getOrNull()
        }
    }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(prompt, activity, attempt) {
        if (state.unlocked || state.started) return@LaunchedEffect
        val host = activity
        if (prompt == null || host == null) { state.error = host?.getString(I18nR.string.trash_unlock_unavailable) ?: title; return@LaunchedEffect }
        state.error = null
        val info = runCatching { androidx.biometric.BiometricPrompt.PromptInfo.Builder().setTitle(title).apply {
            if (android.os.Build.VERSION.SDK_INT >= 30) setAllowedAuthenticators(
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            else {
                setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG)
                setNegativeButtonText(host.getString(android.R.string.cancel))
            }
        }.build() }.getOrElse {
            state.error = host.getString(I18nR.string.trash_unlock_unavailable)
            return@LaunchedEffect
        }
        val cipher = de.mm20.launcher2.comms.BiometricCryptoAuth.encryptCipher()
        if (cipher == null) {
            state.started = false
            state.error = host.getString(I18nR.string.trash_unlock_unavailable)
            return@LaunchedEffect
        }
        state.started = true
        runCatching { prompt.authenticate(info, androidx.biometric.BiometricPrompt.CryptoObject(cipher)) }
            .onFailure { state.started = false; state.error = host.getString(I18nR.string.trash_unlock_unavailable) }
    }
    if (!unlocked) {
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.Center,
        ) {
            val error = state.error
            if (error == null) CircularProgressIndicator() else androidx.compose.foundation.layout.Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                androidx.compose.material3.Text(error, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                androidx.compose.material3.Button(onClick = { attempt++ }) {
                    androidx.compose.material3.Text(stringResource(I18nR.string.hc_retry))
                }
                androidx.compose.material3.TextButton(onClick = {
                    runCatching { activity?.startActivity(android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)) }
                }) { androidx.compose.material3.Text(stringResource(I18nR.string.hc_settings)) }
            }
        }
    } else {
        TrashScreen()
    }
}
