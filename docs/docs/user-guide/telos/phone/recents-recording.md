# Recents and call recording

The call log screen, its filters and gestures, the history export, and the call recorder with its backends,
quality presets, storage and encryption. Related: [Calls](./calls), [Contacts](./contacts).

## Recents

Recents shows the **system call log**, so calls made with other apps appear too, and Telos writes SIP calls into
the same log. It needs the call log permission; without it a "Call Log Permission Required" card with a **Grant
Permission** button is shown.

::: warning Only the newest 100 entries
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:56b0010dc600ec30324682d015baad26fd0e4c33cdfa6765722dec2880ae2c96 -->

Recents initially loads the 100 newest calls. Use **Load more** to include older calls in the list, filters and export.

<!-- /coderabbit-ai-generated:v1 -->
:::

### The list

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6abe8c2ec39346717038b8065f2eb8030d0fcab8533ec14027d20712d0db784d -->

| Element | What it does |
| --- | --- |
| Date headings | Separate calls by local calendar day |
| Call row | Shows the name or number, call type, duration, number label and, when applicable, SIM. Missed and rejected calls use the error color |
| Count | Consecutive calls to the same number on the same day are grouped |
| Row or photo | The row calls or opens details according to your settings; the photo opens details |
| Swipe right | Opens a message to the number |
| Swipe left | Asks before deleting the displayed call group |
| Long press | Opens call, message, details, share and delete actions; deletion requires confirmation |
| Search | Filters names and numbers, highlighting matching text |

<!-- /coderabbit-ai-generated:v1 -->

The grouping only merges calls that follow each other in the list. A different call in between starts a new
group.

### Filters

Tap the **filter button** in the search field to show the chips. They stay visible while a filter is selected.

| Chip | Shows |
| --- | --- |
| All | Every entry |
| Today | Calls since midnight |
| Missed, Incoming, Outgoing, Rejected | One call type |
| Talk | Entries that have a duration above zero. The label is the total talk time of all listed calls, for example `Talk 1h 12m` |

The **share** icon next to the chips exports the call history as plain text, see below.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:0f123f10cb1e95e201dc3b83b97628f22725c57730d65837183dd889f1daaea9 -->

### Clear call history

Open the Phone menu and choose **Clear call history**. Select the past hour, 24 hours, 7 days, 30 days or all time, then confirm. This removes matching calls from the Android call log, including hidden callers, and needs call-log write access. An error leaves the dialog open.

### Export the call history

<!-- /coderabbit-ai-generated:v1 -->

1. Tap the filter button, then the share icon.
2. Choose an app in Android's share sheet.

The text has one line per call: `date time`, a tab, the call type, a tab, the name (or number), a tab, the number.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:79155822aef2e5efda4809dfcda81431d045850e82616a337aebd5a20d6b33ba -->

The subject is "Call history". The export contains the calls currently included by the selected filter and search, up to the number of entries loaded.

<!-- /coderabbit-ai-generated:v1 -->

### Recents settings

| Setting | Where | Default | Effect |
| --- | --- | --- | --- |
| Show numbers in recents | Calling | on | Shows the number below a known name |
| Tap to call | Calling | on | Row tap calls or opens details |
| Confirm before calling | Calling | off | Asks before a call from this list |
| SIM 1 color, SIM 2 color | Incoming call | green, blue | Accent colour of the SIM badge |
| Hide from recents | Privacy | on | Calls with hidden numbers are not listed until unlocked |

### Names that are not in your contacts

When a call has no cached name, Telos looks the number up in the cached
[FRITZ!Box phonebook](./sip-fritzbox#fritz-box-remote-phonebook) (if enabled) and shows that name.

## Call recording

Telos Phone can record the audio of a call. It is an **in-call feature**: it needs Telos to be the default phone
app and the microphone permission.

::: warning Legal notice
Recording calls may be restricted or need the consent of everyone on the call where you live. You are responsible
for using this feature lawfully. Telos plays no announcement to the other party.
:::

### Start and stop

| Way | How |
| --- | --- |
| Manual | Tap **Record** on the call screen. The button shows **REC** while recording. Tap again to stop |
| Automatic | Turn on **Auto-record calls**. Recording starts when a call becomes active |

Recording stops when the call ends. Turning on **Auto-record calls** asks for the microphone permission first.

### Backends

**Phone settings > Call recording > Recording backend** (default **Auto**).

| Choice | Order tried | What it captures |
| --- | --- | --- |
| Auto (Shizuku, Root, microphone) | Shizuku, then root, then microphone | The best available |
| Shizuku (fallback to microphone) | Shizuku, then microphone | Call audio source through Shizuku |
| Root (fallback to microphone) <Badge type="info" text="untested" /> | Root, then microphone | Call audio source through root |
| Microphone only | Microphone | Only what the microphone hears |

Telos uses a three-tier capture pipeline:

1. **Shizuku UserService (`VOICE_CALL`, no root required):** When Shizuku is active in **Telos System**, Telos binds a privileged `ShizukuAudioCaptureService` running as `com.android.shell` (UID 2000, or UID 0 in root mode) and opens `AudioSource.VOICE_CALL` directly inside that process, streaming PCM back to Telos for AAC encoding and AES-256-GCM encryption. Because `VOICE_CALL` taps the telephony audio HAL before headset encoding, this captures both parties even over **Bluetooth headsets** on devices whose audio HAL allows `VOICE_CALL` capture.
2. **Accessibility + Microphone fallback (no root, no Shizuku):** If Shizuku is not active or the device HAL zeroes `VOICE_CALL`, Telos automatically advances through `VOICE_RECOGNITION`, `UNPROCESSED`, `VOICE_COMMUNICATION`, and `MIC` using an active Telos AccessibilityService context (when enabled) with gentle speech AGC for earpiece/speaker calls, without overwriting `AudioManager.mode`. Over Bluetooth without Shizuku/root, Android only exposes local mic audio; the call screen displays a subtle reminder to enable Shizuku for two-way Bluetooth capture.
3. **SIP software mix (zero privileges, full Bluetooth):** SIP calls tap decoded RX and raw TX PCM directly inside `baresip`'s audio filter (`aufilt`), recording both sides cleanly regardless of earpiece, speaker, or Bluetooth routing.

Recording starts when the call becomes **active**, from the in-call service (or `SipService` for SIP calls), even if the UI is not on screen. If a source outputs digital silence during the first ~2.4 seconds, Telos advances to the next candidate source automatically.

| Backend | Both sides? | Bluetooth? |
| --- | --- | --- |
| Shizuku (`UserService` UID 2000) or Root | Yes, when the device audio HAL allows `VOICE_CALL` | Yes (device HAL dependent) |
| Accessibility + Mic | Earpiece / speaker acoustic capture (AGC-boosted) | Local side only |
| SIP (native `baresip` mix) | Yes (always) | Yes (always) |

### Quality

| Preset | Bit rate | Sample rate |
| --- | --- | --- |
| Compact | 24 kbps | 16 kHz |
| Balanced (default) | 48 kbps | 16 kHz |
| High | 96 kbps | 44.1 kHz |

The format is AAC in an `.m4a` container.

### Storage, encryption and deletion

| Item | Detail |
| --- | --- |
| Folder | `CallRecordings` in Telos' private app storage. Other apps cannot read it. Telos Media does not list these files |
| File name | `REC_<digits of the number>_<date and time>.m4a` |
| Encryption | After recording stops each file is encrypted with AES-256-GCM. The key stays in the Android Keystore. Older plain files are encrypted when the list is opened |
| Lock | **Lock call recordings** is on by default (Phone settings and Voice Recorder settings). Opening the list asks for the system PIN, pattern, password or biometrics, or the launcher PIN if you set one |
| Hide from Media | **Hide call recordings from Media** is off by default. Writes a `.nomedia` file in `CallRecordings` so galleries and Telos Media skip the folder |
| Delete old recordings | **Never** (default), after 7, 30 or 90 days. It runs when the next recording **starts**, not on a schedule |

### The recordings list

The **Recordings** tab on the Phone bottom bar (microphone icon) lists each recording with the number, date and size. The same list is in the Phone drawer and in **Phone settings > Call recording > Recordings**. Telos Voice Recorder also has a **Call recordings** chip.

- **Tap** decrypts a temporary copy into the cache and opens it in an audio player app of your choice. The copy is
  removed again the next time the list is opened and is at least 10 minutes old.
- **Trash** deletes the file at once. There is no confirmation.

There is no share button in the list. To share a recording, open it in a player app and share from there; that
shares the temporary decrypted copy.

::: details Backing up recordings
Recordings are not part of the encrypted settings backup. They live in the app's private storage, so Android's own
backup or a root file manager is the only way to copy them. Because the key is tied to the device Keystore, a copy
on another phone cannot be decrypted.
:::

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7b125473a0f88b3f906ff83091f92ffc665b93ed40e164657e6c5a9bbdd7acf0 -->

## Limitations

- Recents loads 100 calls at first; load additional pages to include earlier calls.
- Call audio capture varies by device and Android version. Many devices restrict it for ordinary apps.
- Root recording remains untested on physical devices.
- Recording requires the default Phone role and does not cover SIP calls.
- Recordings cannot be transferred to another phone.

<!-- /coderabbit-ai-generated:v1 -->
## Troubleshooting

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:bad3df0fb8b5a9b37cf18cb15abd1e7c011c62cfea44b25efc5eb8e34d1ee6f8 -->

| Issue | What to check |
| --- | --- |
| No recent calls | Grant call-log access and set Telos as the default Phone app for new calls |
| A call was deleted | Confirmation removes the selected entries, which cannot be restored |
| Silent or one-sided recording | Try another backend; a microphone often captures only your own voice |
| Playback fails | Check for an audio player supporting `audio/mp4`; a reset can also remove the encryption key |
| Automatic recording does not begin | Allow microphone access and confirm the call was answered |
| Old recordings remain | Retention cleanup runs when a new recording begins |

<!-- /coderabbit-ai-generated:v1 -->


While typing in Recents search, matching recent calls appear first, followed by matching contacts in the same list. Contact details and call confirmation remain available without switching tabs.
