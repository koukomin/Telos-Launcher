package de.mm20.launcher2.ui.comms
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.comms.recording.RecordingQuality
import de.mm20.launcher2.comms.recording.SipCallRecorder
import de.mm20.launcher2.comms.sip.SipAudio
import de.mm20.launcher2.comms.sip.SipCallState
import de.mm20.launcher2.comms.sip.SipEngine
import de.mm20.launcher2.comms.sip.SipUri
import de.mm20.launcher2.preferences.comms.CommsSettings
import de.mm20.launcher2.ui.base.BaseActivity
import de.mm20.launcher2.ui.base.ProvideCompositionLocals
import de.mm20.launcher2.ui.theme.TelosAppSurface
import de.mm20.launcher2.ui.theme.TelosAppTheme
import de.mm20.launcher2.ui.theme.enableTelosWindow
import kotlinx.coroutines.delay
import org.koin.compose.koinInject

/** Call screen for SIP calls: answer or decline, mute, speaker, keypad and hang up. */
class SipCallActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        enableTelosWindow(TelosAppSurface.Opaque)
        setContent {
            ProvideCompositionLocals {
                TelosAppTheme(surface = TelosAppSurface.Opaque) {
                    val call by SipEngine.call.collectAsStateWithLifecycle()
                    // the call is over: leave the screen
                    LaunchedEffect(call.state) {
                        if (call.state == SipCallState.None) {
                            delay(600)
                            if (SipEngine.call.value.state == SipCallState.None) finish()
                        }
                    }
                    SipCallScreen(call)
                }
            }
        }
    }
}

@Composable
private fun SipCallScreen(call: de.mm20.launcher2.comms.sip.SipCall) {
    val context = LocalContext.current
    val commsSettings: CommsSettings = koinInject()
    val recording by SipCallRecorder.isRecording.collectAsStateWithLifecycle()
    val qualityKey by commsSettings.recordingQuality.collectAsStateWithLifecycle("BALANCED")
    val audio = remember { SipAudio(context) }
    // survive a rotation of the screen
    var muted by rememberSaveable { mutableStateOf(false) }
    var speaker by rememberSaveable { mutableStateOf(false) }
    var keypad by rememberSaveable { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }

    val number = SipUri.user(call.peer)
    val name = remember(number) { SipUri.displayName(context, number) }

    // counted from the moment the call was answered, so it does not restart when the screen is recreated
    LaunchedEffect(call.state, call.establishedAt) {
        while (call.state == SipCallState.Established) {
            seconds = if (call.establishedAt > 0) {
                ((System.currentTimeMillis() - call.establishedAt) / 1000).toInt().coerceAtLeast(0)
            } else 0
            delay(500)
        }
    }

    val status = when (call.state) {
        SipCallState.Incoming -> stringResource(I18nR.string.au_phoneb_sip_incoming)
        SipCallState.Outgoing -> stringResource(I18nR.string.comms_calling)
        SipCallState.Ringing -> stringResource(I18nR.string.au_phoneb_ringing)
        SipCallState.Established -> "%d:%02d".format(seconds / 60, seconds % 60)
        SipCallState.None -> stringResource(I18nR.string.au_phoneb_call_ended)
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(48.dp))
            Text("SIP", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(
                name,
                fontSize = 32.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (name != number) {
                Text(number, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(status, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))

            Spacer(Modifier.weight(1f))

            if (call.state == SipCallState.Established && keypad) {
                val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
                for (row in keys.chunked(3)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                        for (key in row) {
                            FilledTonalButton(
                                onClick = { SipEngine.sendDigit(key[0]) },
                                modifier = Modifier.size(64.dp),
                                shape = CircleShape,
                                contentPadding = PaddingValues(0.dp),
                            ) { Text(key, fontSize = 22.sp) }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            if (call.state == SipCallState.Established) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ToggleButton(BaseR.drawable.mic_off_24px, stringResource(I18nR.string.comms_mute), muted) {
                        muted = !muted
                        SipEngine.setMuted(muted)
                    }
                    ToggleButton(BaseR.drawable.volume_up_24px, stringResource(I18nR.string.comms_speaker), speaker) {
                        speaker = !speaker
                        audio.setSpeaker(speaker)
                    }
                    ToggleButton(
                        if (recording) BaseR.drawable.mic_24px else BaseR.drawable.mic_off_24px,
                        stringResource(if (recording) I18nR.string.au_phoneb_recording_short else I18nR.string.au_phoneb_record),
                        recording,
                    ) {
                        if (recording) {
                            SipCallRecorder.stop()
                        } else {
                            SipCallRecorder.start(context, number, RecordingQuality.fromKey(qualityKey))
                        }
                    }
                    ToggleButton(BaseR.drawable.dialpad_24px, stringResource(I18nR.string.comms_keypad), keypad) { keypad = !keypad }
                }
                Spacer(Modifier.height(32.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(64.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundCallButton(
                    RdRedCall,
                    BaseR.drawable.rd_ic_phone_down_red_vector,
                    stringResource(if (call.state == SipCallState.Incoming) I18nR.string.comms_reject else I18nR.string.comms_hangup),
                ) {
                    SipEngine.hangUp()
                }
                if (call.state == SipCallState.Incoming) {
                    RoundCallButton(RdCallGreen, BaseR.drawable.rd_ic_phone_green_vector, stringResource(I18nR.string.comms_answer)) {
                        SipEngine.answer()
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ToggleButton(icon: Int, label: String, active: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconToggleButton(
            checked = active,
            onCheckedChange = { onClick() },
            modifier = Modifier.size(60.dp),
        ) {
            Icon(painterResource(icon), contentDescription = label)
        }
        Text(label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun RoundCallButton(color: Color, icon: Int, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(72.dp).background(color, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        IconButton(onClick = onClick, modifier = Modifier.fillMaxSize()) {
            Icon(painterResource(icon), contentDescription = label, tint = Color.White, modifier = Modifier.size(32.dp))
        }
    }
}
