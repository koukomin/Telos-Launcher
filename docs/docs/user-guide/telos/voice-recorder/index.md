# Telos Voice Recorder

![Telos Voice Recorder](https://raw.githubusercontent.com/koukomin/Telos-Launcher/main/docs/public/img/telos-development-27-voice-recorder.webp)


A voice recorder with a list of recordings, search, pause and a service that keeps recording with the screen off.
The layout is modeled on the Sound Recorder of OxygenOS, the colors, shapes and fonts follow the Telos theme.

::: tip At a glance
One big red button to record, pause and resume, AAC or Opus files, a standard and a voice mode, three qualities,
playback through the speaker or the earpiece, and the call recordings of Telos Phone in the same list.
:::

## What it is

Telos Voice Recorder is a [virtual app](../#how-the-built-in-apps-work), part of the launcher. It records the
microphone to files in the private storage of Telos on your phone. It has no cloud, no account and no network
features. Switching it off in [Telos Store](../store/) hides its icon.

## Recording

1. Open **Telos Voice Recorder** and tap the red button. The first time, Android asks for the **microphone**
   permission (and on Android 13 and newer for notifications, so that the recording notification is shown).
2. The screen shows the time and a waveform. The buttons are **discard** (left), **stop and save** (middle) and
   **pause or resume** (right).
3. Leave the app, lock the screen: the recording goes on. A notification shows that it is running and has **Pause**
   and **Stop** buttons.

## The list

| Part | What it does |
| --- | --- |
| Search (top right) | Filters the list by name |
| Menu (three dots) | **Earpiece mode** or **Speaker mode** for playback, and **Settings** |
| Chips | **All recordings**, **Voice memos**, or **Call recordings** (the recordings of [Telos Phone](../phone/recents-recording), which stay encrypted) |
| A recording | Tap to play, tap again to pause. The row opens a seek bar. Long-press to select recordings, tap others to add them, then use **Share** to send the selected files together. The three dots still offer **Rename**, **Share** and **Delete** for one recording |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:295e0729d8e696e9bc7cc1d61e81602d664eb7134b04d9973a7cbddec64db835 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:869f62b05c138029502ababf3b041167118bac8e6da9312c7f43665e929a5f56 -->

Recordings are named `Recording_<date>_<time>` and listed newest first with their length and date. If two recordings start in the same second, the later one gets a numbered suffix. If a recording cannot be finalized, Telos shows a save error when the recorder is open and discards the incomplete file. Before requesting microphone access, the recorder explains why it is needed and offers Android app settings. Returning from settings does not start recording automatically.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

## Settings

| Setting | Default | What it does |
| --- | --- | --- |
| Recording file format | AAC (.m4a) | AAC, or Opus (.ogg, Android 10 and newer) |
| Recording mode | Standard | **Standard** uses the normal microphone input, **Voice** uses the input that is tuned for speech |
| Quality | Balanced | Compact (24 kbit/s, 16 kHz), Balanced (48 kbit/s, 16 kHz), High (96 kbit/s, 44.1 kHz). Opus always uses 48 kHz |
| Play through the speaker | On | Off plays through the earpiece, like on a phone call |
| Lock call recordings | On | Same switch as in Phone settings. Opening **Call recordings** (or those items in **All recordings**) asks for the system lock or the launcher PIN |
| Hide voice recordings from Media | Off | Writes a `.nomedia` file in `files/VoiceRecordings` so galleries and Telos Media skip the folder |
| Hide call recordings from Media | Off | Same switch as in Phone settings. Writes a `.nomedia` file in `files/CallRecordings` |

## Privacy

Recordings stay in the app's own storage (`files/VoiceRecordings`), nothing is uploaded. Other apps cannot read them
unless you share a recording. Recordings of Telos Voice Recorder are not encrypted at rest, the call recordings of
Telos Phone are (AES-256-GCM, Android Keystore). Sharing stages readable copies in the app cache and grants
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ea0091d044e6929d8fec59750349edc1468ac3dd42a642ab86ffffb64348d8e3 -->

receiving apps temporary read access; call recordings are decrypted only for this sharing operation.

Long-press a recording, then tap or drag across more recordings to select them. The selection bar offers share and delete. Voice memos can also be cut or copied for pasting in Telos Files. Call recordings stay out of the file clipboard.

<!-- /coderabbit-ai-generated:v1 -->

## Limitations

- No AI assistant, no transcription, no summary and no noise removal.
- No markers, no trimming and no cloud sync.
- Only AAC and Opus, no WAV.
- A recording that was started from the [floating launcher](../launcher/desktop-and-overlays#floating-launcher)
  needs the microphone permission to be given in the app first.
