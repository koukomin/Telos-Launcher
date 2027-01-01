package de.mm20.launcher2.ui.comms
import de.mm20.launcher2.i18n.R as I18nR

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.comms.sms.ReplySendResult
import de.mm20.launcher2.comms.sms.sendReplySms
import de.mm20.launcher2.preferences.comms.CommsSettings
import de.mm20.launcher2.ui.base.BaseActivity
import de.mm20.launcher2.ui.base.ProvideCompositionLocals
import de.mm20.launcher2.ui.theme.TelosAppSurface
import de.mm20.launcher2.ui.theme.TelosAppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

class SmsPopupActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(
            android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
        )
        val address = intent.getStringExtra("address").orEmpty()
        val title = intent.getStringExtra("title").orEmpty()
        val text = intent.getStringExtra("text").orEmpty()
        setContent {
            ProvideCompositionLocals {
                TelosAppTheme(surface = TelosAppSurface.Transparent) {
                    var reply by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
                    var sending by remember { mutableStateOf(false) }
                    var failed by remember { mutableStateOf(false) }
                    val scope = rememberCoroutineScope()
                    val settings: CommsSettings = koinInject()
                    Surface(tonalElevation = 6.dp) {
                        Column(Modifier.padding(20.dp).fillMaxWidth()) {
                            Text(
                                title.ifBlank { androidx.compose.ui.res.stringResource(I18nR.string.hc_new_message) },
                                style = MaterialTheme.typography.titleLarge,
                            )
                            if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                            OutlinedTextField(
                                reply, { reply = it }, enabled = !sending,
                                label = { Text(androidx.compose.ui.res.stringResource(I18nR.string.hc_message)) },
                                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            )
                            if (failed) Text(androidx.compose.ui.res.stringResource(I18nR.string.hc_the_message_could_not_be_sent), color = MaterialTheme.colorScheme.error)
                            androidx.compose.foundation.layout.Row {
                            TextButton(enabled = !sending, onClick = { finish() }) {
                                Text(androidx.compose.ui.res.stringResource(I18nR.string.hc_cancel))
                            }
                            if (sending) androidx.compose.material3.CircularProgressIndicator(
                                Modifier.padding(12.dp), strokeWidth = 2.dp,
                            )
                            TextButton(
                                enabled = reply.isNotBlank() && address.isNotBlank() && !sending,
                                onClick = {
                                    val body = reply
                                    sending = true
                                    failed = false
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) { sendReplySms(this@SmsPopupActivity, settings, address, body) }
                                        if (result == ReplySendResult.SENT) finish() else {
                                            failed = true
                                            sending = false
                                        }
                                    }
                                },
                            ) { Text(androidx.compose.ui.res.stringResource(I18nR.string.hc_send)) }
                            }
                        }
                    }
                }
            }
        }
    }
}
