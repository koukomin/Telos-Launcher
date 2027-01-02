package de.mm20.launcher2.ui.comms
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.comms.intent.MessengerIntentUtils
import de.mm20.launcher2.comms.model.DialerContact
import de.mm20.launcher2.ktx.tryStartActivity
import de.mm20.launcher2.ui.component.readableTechTextColor
import de.mm20.launcher2.ui.locals.LocalBackStack

private data class DialpadKeySpec(val digit: String, val latin: String, val greek: String, val cyrillic: String)

private val DIALPAD_KEYS = listOf(
    DialpadKeySpec("1", "", "", ""),
    DialpadKeySpec("2", "ABC", "ΑΒΓ", "АБВГ"),
    DialpadKeySpec("3", "DEF", "ΔΕΖ", "ДЕЖЗ"),
    DialpadKeySpec("4", "GHI", "ΗΘΙ", "ИЙКЛ"),
    DialpadKeySpec("5", "JKL", "ΚΛΜ", "МНОП"),
    DialpadKeySpec("6", "MNO", "ΝΞΟ", "РСТУ"),
    DialpadKeySpec("7", "PQRS", "ΠΡΣ", "ФХЦЧ"),
    DialpadKeySpec("8", "TUV", "ΤΥΦ", "ШЩЪЫ"),
    DialpadKeySpec("9", "WXYZ", "ΧΨΩ", "ЬЭЮЯ"),
    DialpadKeySpec("*", "", "", ""),
    DialpadKeySpec("0", "+", "+", "+"),
    DialpadKeySpec("#", "", "", ""),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialpadScreen(initialNumber: String = "") {
    val viewModel: DialpadViewModel = viewModel()
    val context = LocalContext.current
    LaunchedEffect(initialNumber) { viewModel.seedInput(initialNumber) }
    val haptic = LocalHapticFeedback.current
    val backStack = LocalBackStack.current

    val input by viewModel.input.collectAsStateWithLifecycle()
    val t9Results by viewModel.t9Results.collectAsStateWithLifecycle()
    val recents by viewModel.recents.collectAsStateWithLifecycle()
    val speedDials by viewModel.speedDials.collectAsStateWithLifecycle()
    val alphabet by viewModel.t9Alphabet.collectAsStateWithLifecycle()
    val sounds by viewModel.dialpadSounds.collectAsStateWithLifecycle()
    val vibrate by viewModel.dialpadVibration.collectAsStateWithLifecycle()
    val hideLetters by viewModel.hideDialpadLetters.collectAsStateWithLifecycle()
    val vaultUnlocked by viewModel.isVaultUnlocked.collectAsStateWithLifecycle()
    val vaultAuthRequested by viewModel.vaultAuthRequested.collectAsStateWithLifecycle()
    // Dual-SIM selector state. callCapableSims is empty without READ_PHONE_STATE, so ask for
    // the phone permissions once (not again after a denial: rationale then shows) and refresh
    // on resume, e.g. after granting in Settings or inserting a SIM/eSIM profile.
    var sims by remember {
        mutableStateOf(de.mm20.launcher2.comms.telephony.TelosDialer.callCapableSims(context))
    }
    var showSimPicker by remember { mutableStateOf(false) }
    val lastUsedSim by viewModel.lastUsedSim.collectAsStateWithLifecycle()
    val defaultOutgoingSimId = remember(sims) {
        de.mm20.launcher2.comms.telephony.TelosDialer.defaultOutgoingSimId(context)
    }
    val selectedSimId = preselectSimId(
        sims.map { it.handle.id }, lastUsedSim.ifBlank { null }, defaultOutgoingSimId,
    )
    val selectedSim = sims.firstOrNull { it.handle.id == selectedSimId }
    val phonePermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
    ) { sims = de.mm20.launcher2.comms.telephony.TelosDialer.callCapableSims(context) }
    LaunchedEffect(Unit) {
        val wanted = listOf(
            android.Manifest.permission.READ_PHONE_STATE,
            android.Manifest.permission.CALL_PHONE,
        ).filter {
            androidx.core.content.ContextCompat.checkSelfPermission(context, it) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        val activity = context as? android.app.Activity
        if (wanted.isNotEmpty() && activity != null &&
            wanted.any { !activity.shouldShowRequestPermissionRationale(it) }
        ) {
            phonePermissionLauncher.launch(wanted.toTypedArray())
        }
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        sims = de.mm20.launcher2.comms.telephony.TelosDialer.callCapableSims(context)
    }
    val sipSettings: de.mm20.launcher2.preferences.comms.CommsSettings = org.koin.compose.koinInject()
    val sipEnabled by sipSettings.sipEnabled.collectAsStateWithLifecycle(false)
    val sipMode by sipSettings.sipOutgoing.collectAsStateWithLifecycle("choose")
    val sipRegistration by de.mm20.launcher2.comms.sip.SipEngine.registration.collectAsStateWithLifecycle()
    val sipOffered = sipEnabled && sipMode != "off" &&
        sipRegistration == de.mm20.launcher2.comms.sip.SipRegistration.Registered

    val vaultTitle = stringResource(I18nR.string.hc_hidden_contacts)
    LaunchedEffect(vaultUnlocked) {
        if (vaultUnlocked) {
            // consume the event: coming back to this screen must not open the hidden contacts again
            viewModel.onVaultNavigated()
            backStack.add(HiddenContactsRoute)
        }
    }
    LaunchedEffect(vaultAuthRequested) {
        if (!vaultAuthRequested) return@LaunchedEffect
        val activity = context as? androidx.fragment.app.FragmentActivity
        if (activity == null) {
            viewModel.onVaultAuthHandled()
            return@LaunchedEffect
        }
        val ok = de.mm20.launcher2.comms.AuthManager().authenticateNative(activity, vaultTitle)
        if (ok) viewModel.onVaultAuthSuccess() else viewModel.onVaultAuthHandled()
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val availableHeight = maxHeight
        val useTwoPanes = maxWidth >= 720.dp || (maxWidth >= 520.dp && maxWidth > maxHeight)
        val keypadWidth = if (useTwoPanes) maxWidth / 2 else maxWidth
        val keySize = ((keypadWidth - 24.dp) / 3).coerceIn(48.dp, 78.dp)

        val toneGenerator = remember {
            runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 80) }.getOrNull()
        }
        DisposableEffect(toneGenerator) {
            onDispose { toneGenerator?.release() }
        }

        fun playTone(digit: Char) {
            if (!sounds) return
            val tone = when (digit) {
                '0' -> ToneGenerator.TONE_DTMF_0
                '1' -> ToneGenerator.TONE_DTMF_1
                '2' -> ToneGenerator.TONE_DTMF_2
                '3' -> ToneGenerator.TONE_DTMF_3
                '4' -> ToneGenerator.TONE_DTMF_4
                '5' -> ToneGenerator.TONE_DTMF_5
                '6' -> ToneGenerator.TONE_DTMF_6
                '7' -> ToneGenerator.TONE_DTMF_7
                '8' -> ToneGenerator.TONE_DTMF_8
                '9' -> ToneGenerator.TONE_DTMF_9
                '*' -> ToneGenerator.TONE_DTMF_S
                '#' -> ToneGenerator.TONE_DTMF_P
                else -> return
            }
            toneGenerator?.startTone(tone, 150)
        }

        fun onDigit(digit: String, long: Boolean) {
            if (vibrate) haptic.performHapticFeedback(
                if (long) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
            )
            if (long) {
                if (digit == "0") {
                    playTone('0')
                    viewModel.onKeyPressed('+')
                } else if (digit == "1" && speedDials[1].isNullOrEmpty()) {
                    viewModel.dialVoicemail(context)
                } else if (digit.first().isDigit()) {
                    val number = speedDials[digit.toInt()]
                    if (number != null) viewModel.dial(context, number)
                    else Toast.makeText(context, context.getString(I18nR.string.hc_speed_dial_not_assigned), Toast.LENGTH_SHORT).show()
                } else {
                    playTone(digit.first())
                    viewModel.onKeyPressed(digit.first())
                }
            } else {
                playTone(digit.first())
                viewModel.onKeyPressed(digit.first())
            }
        }

        val resultsPanel: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier) {
                if (input.isBlank()) {
                    if (recents.isEmpty()) {
                        EmptyCommsTab(
                            title = stringResource(I18nR.string.recents_empty_title),
                            message = stringResource(I18nR.string.recents_empty_msg),
                        )
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(recents, key = { it.id }) { call ->
                                RecentCallRow(
                                    call = call,
                                    onCall = { viewModel.dial(context, call.phoneNumber) },
                                    onSms = { context.tryStartActivity(MessengerIntentUtils.sms(call.phoneNumber)) },
                                    onDelete = { viewModel.deleteRecent(call) },
                                    onDetails = {
                                        backStack.add(ContactDetailsRoute(phoneNumber = call.phoneNumber))
                                    },
                                )
                            }
                        }
                    }
                } else {
                    if (t9Results.isEmpty()) {
                        Text(
                            text = stringResource(I18nR.string.hc_no_contacts_found),
                            style = MaterialTheme.typography.bodyLarge,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 24.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(t9Results, key = { it.id }) { contact ->
                            T9ContactRow(
                                contact = contact,
                                onCall = {
                                    contact.phoneNumbers.firstOrNull()?.let { viewModel.dial(context, it) }
                                },
                                onDetails = {
                                    viewModel.onClear()
                                    backStack.add(ContactDetailsRoute(contactId = contact.id))
                                },
                            )
                        }
                    }
                }
            }
        }

        // Key height is derived from the height actually available (not only the width),
        // and the call row is pinned below the keys, so the call button can never be
        // pushed under the navigation bar or off-screen in short landscape. The keys
        // themselves scroll only when large font scale makes them taller than the panel.
        val dialpadPanel: @Composable (Modifier, androidx.compose.ui.unit.Dp) -> Unit = { modifier, availableHeight ->
            val callRowHeight = 84.dp // 68dp call button + vertical padding
            val keyHeight = ((availableHeight - callRowHeight - 20.dp) / 4)
                .coerceIn(48.dp, keySize)
            val fontScale = LocalDensity.current.fontScale
            // Estimated key content height (digit + sublabel) at the current font scale.
            val keysFit = (42.dp * fontScale) <= keyHeight + 4.dp
            Column(modifier = modifier.padding(horizontal = 12.dp)) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (keysFit) Modifier
                            else Modifier.verticalScroll(rememberScrollState())
                        )
                        .padding(top = 8.dp),
                    verticalArrangement = if (keysFit) {
                        Arrangement.SpaceEvenly
                    } else {
                        Arrangement.spacedBy(4.dp)
                    },
                ) {
                for (row in DIALPAD_KEYS.chunked(3)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        for (key in row) {
                            val letters = when (alphabet) {
                                "greek" -> key.greek
                                "cyrillic" -> key.cyrillic
                                else -> key.latin
                            }.ifEmpty { if (key.digit == "0") "+" else "" }
                            DialpadKey(
                                size = keySize,
                                height = keyHeight,
                                digit = key.digit,
                                sublabel = if (hideLetters) "" else letters,
                                longClickLabel = when (key.digit) {
                                    "0" -> "+"
                                    "1" -> stringResource(I18nR.string.dialpad_voicemail)
                                    "*", "#" -> null
                                    else -> stringResource(I18nR.string.hc_speed_dial)
                                },
                                onClick = { onDigit(key.digit, long = false) },
                                onLongClick = { onDigit(key.digit, long = true) },
                            )
                        }
                    }
                }
                }

                // SIM chips (dual SIM/eSIM only; renders nothing for a single line)
                SimSelectorRow(
                    sims = sims,
                    selectedId = selectedSimId,
                    onSelect = { viewModel.selectSim(it.handle) },
                    modifier = Modifier.padding(top = 4.dp),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f))
                    val callForeground = readableTechTextColor(
                        RdCallGreen,
                        MaterialTheme.colorScheme.onPrimary,
                        MaterialTheme.colorScheme.onSurface,
                    )
                    if (sims.size >= 2) {
                        // One call button for the SIM selected on the chips above;
                        // long-press opens the SIM picker. Box+combinedClickable because
                        // FloatingActionButton has no long-press.
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Box(
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .background(RdCallGreen)
                                    .alpha(if (input.isNotBlank()) 1f else 0.38f)
                                    .semantics(mergeDescendants = true) {
                                        if (input.isBlank()) disabled()
                                    }
                                    .combinedClickable(
                                        role = androidx.compose.ui.semantics.Role.Button,
                                        onClick = {
                                            val number = input.filter {
                                                it.isDigit() || it == '+' || it == '*' || it == '#'
                                            }
                                            val sim = selectedSim
                                            if (sim != null) {
                                                viewModel.dialSim(context, number, sim.handle)
                                            } else {
                                                viewModel.dial(context)
                                            }
                                        },
                                        onLongClick = {
                                            if (vibrate) {
                                                haptic.performHapticFeedback(
                                                    HapticFeedbackType.LongPress
                                                )
                                            }
                                            showSimPicker = true
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painterResource(BaseR.drawable.rd_ic_phone_green_vector),
                                    contentDescription = stringResource(
                                        I18nR.string.dual_sim_call_button_description
                                    ),
                                    tint = callForeground,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                    } else {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            FloatingActionButton(
                                onClick = { viewModel.dial(context) },
                                containerColor = RdCallGreen,
                                contentColor = callForeground,
                                modifier = Modifier.size(68.dp)
                                    .alpha(if (input.isNotBlank()) 1f else 0.38f)
                                    .semantics { if (input.isBlank()) disabled() },
                                shape = CircleShape,
                            ) {
                                Icon(
                                    painterResource(BaseR.drawable.rd_ic_phone_green_vector),
                                    contentDescription = stringResource(I18nR.string.search_action_call),
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                    }
                    if (sipOffered) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            FloatingActionButton(
                                onClick = {
                                    viewModel.dialSip(
                                        context,
                                        input.filter { it.isDigit() || it == '+' || it == '*' || it == '#' },
                                    )
                                },
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary,
                                modifier = Modifier.size(56.dp)
                                    .alpha(if (input.isNotBlank()) 1f else 0.38f)
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = context.getString(I18nR.string.dialpad_call_via_sip)
                                        if (input.isBlank()) disabled()
                                    },
                                shape = CircleShape,
                            ) {
                                Text("SIP", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                      if (input.isEmpty()) {
                        Spacer(Modifier.size(56.dp))
                      } else {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .combinedClickable(
                                    role = androidx.compose.ui.semantics.Role.Button,
                                    onClickLabel = stringResource(I18nR.string.au_phonea_backspace),
                                    onLongClickLabel = stringResource(I18nR.string.hc_clear),
                                    onClick = {
                                        if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.onBackspace()
                                    },
                                    onLongClick = {
                                        if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.onClear()
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(BaseR.drawable.rd_ic_backspace),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                      }
                    }
                }
            }
        }

        val headerPanel: @Composable () -> Unit = {
            Column(modifier = Modifier.fillMaxWidth()) {
                val emptyNumberLabel = stringResource(I18nR.string.dialpad_number_empty)
                Text(
                    text = input.ifEmpty { " " },
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = if (useTwoPanes) 28.sp else 36.sp),
                    fontWeight = FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .horizontalScroll(rememberScrollState(), reverseScrolling = true)
                        .heightIn(min = 56.dp)
                        .semantics {
                            contentDescription = input.ifBlank { emptyNumberLabel }
                        },
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    // Both actions are the same TextButton style and always present
                    // (Add is disabled with no number), so sizes match and the row
                    // does not jump when typing starts.
                    TextButton(
                        modifier = Modifier.heightIn(min = 48.dp),
                        onClick = {
                            val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                                ?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                            val digits = clip.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
                            if (digits.isEmpty()) {
                                Toast.makeText(
                                    context,
                                    context.getString(I18nR.string.dialpad_clipboard_empty),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                digits.forEach { viewModel.onKeyPressed(it) }
                            }
                        },
                    ) {
                        Text(
                            stringResource(I18nR.string.hc_paste),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }
                    TextButton(
                        modifier = Modifier.heightIn(min = 48.dp),
                        enabled = input.isNotBlank(),
                        onClick = {
                            val intent = Intent(Intent.ACTION_INSERT).apply {
                                type = ContactsContract.RawContacts.CONTENT_TYPE
                                putExtra(ContactsContract.Intents.Insert.PHONE, input)
                            }
                            context.tryStartActivity(intent)
                        },
                    ) {
                        Text(
                            stringResource(I18nR.string.search_action_contact),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (useTwoPanes) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    headerPanel()
                    resultsPanel(Modifier.weight(1f).fillMaxWidth())
                }
                dialpadPanel(Modifier.weight(1f).fillMaxHeight(), availableHeight)
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                headerPanel()
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    // Fixed dialpad height derived from the space left after the header:
                    // keys shrink to fit (min 48dp) instead of scrolling the call button
                    // under the navigation bar, while results keep at least one row.
                    val dialpadHeight = (maxHeight - 64.dp).coerceIn(0.dp, 440.dp)
                    Column(Modifier.fillMaxSize()) {
                        resultsPanel(Modifier.weight(1f).fillMaxWidth())
                        dialpadPanel(
                            Modifier.fillMaxWidth().height(dialpadHeight),
                            dialpadHeight,
                        )
                    }
                }
            }
        }
    }
    if (showSimPicker) {
        SimPickerDialog(
            sims = sims,
            selectedId = selectedSimId,
            onSelect = {
                viewModel.selectSim(it.handle)
                showSimPicker = false
            },
            onDismiss = { showSimPicker = false },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialpadKey(
    size: androidx.compose.ui.unit.Dp,
    digit: String,
    sublabel: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    height: androidx.compose.ui.unit.Dp = size,
    longClickLabel: String? = null,
) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val keyDescription = if (sublabel.isBlank()) digit else "$digit, $sublabel"
    Box(
        modifier = Modifier
            .width(size)
            .heightIn(min = height.coerceAtLeast(48.dp))
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(28.dp))
            .combinedClickable(
                role = androidx.compose.ui.semantics.Role.Button,
                onClickLabel = keyDescription,
                onLongClickLabel = longClickLabel,
                onClick = {
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    onClick()
                },
                onLongClick = onLongClick,
            )
            .semantics(mergeDescendants = true) { contentDescription = keyDescription }
            .padding(vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = digit,
                fontSize = if (height < 60.dp) 22.sp else 26.sp,
                fontWeight = FontWeight.Normal,
                lineHeight = 1.1.em,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = sublabel.ifEmpty { " " },
                fontSize = 11.sp,
                lineHeight = 1.2.em,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun T9ContactRow(
    contact: DialerContact,
    onCall: () -> Unit,
    onDetails: () -> Unit,
) {
    val detailsLabel = stringResource(I18nR.string.contact_details_title)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                onClickLabel = detailsLabel,
                role = androidx.compose.ui.semantics.Role.Button,
                onClick = onDetails,
            )
            .heightIn(min = 64.dp)
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CommsAvatar(
            name = contact.displayName,
            photoUri = contact.photoUri,
            size = 48.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = contact.displayName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatPhoneNumberDisplay(contact.phoneNumbers.firstOrNull()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onCall) {
            Icon(
                painterResource(BaseR.drawable.rd_ic_phone_green_vector),
                contentDescription = stringResource(
                    I18nR.string.comms_call_contact, contact.displayName
                ),
                tint = RdGreenCall,
            )
        }
    }
}
