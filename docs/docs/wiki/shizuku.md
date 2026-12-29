# Built-in Shizuku

Telos ships the Shizuku **server** (starter + `libshizuku.so` from [Shizuku-Next](https://github.com/rushiranpise/Shizuku-Next), Apache-2.0) inside the launcher. Freeze, Store privileged installs, Network Wi-Fi DNS, Phone `CAPTURE_AUDIO_OUTPUT`, and Files privileged paths use this binder. You do not install `moe.shizuku.privileged.api`.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:eb7b49bf72fca428c926bf326a147de83b2174cbcb1c5b1cfc00d18a93e1be18 -->

Open **Telos System → Shizuku**. Copy the live `adb` line from that screen; the `/data/app/~~…/com.dimitris.telos.release-…/ (stable variant)` path changes every install.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:21e342d9ce23483a505ee25a99f7597b67088564a54217b16bd4f32ea1d72797 -->

For a work profile or another Android user, start the built-in or standalone Shizuku server in the primary user, install Telos in the target profile, and unlock or enable that profile. If Telos receives the service but lacks access, use the grant button in **Telos System → Shizuku** and approve the request. Standalone work-profile prompts can appear in the primary user; separate users may need the standalone manager installed locally. Device and profile policies can block delivery. An older built-in server may need a restart after updating Telos.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

## Why builtin

The standalone Shizuku app is a separate manager. Telos already needs a privileged shell for freeze, installs and network. Telos manages the embedded server. A wireless/ADB start runs it as Android shell (UID 2000); a root start uses UID 0. External-client authorization has remaining gaps documented in the [feature audit](/docs/developer-guide/shizuku-pairing).

Authorize those apps on **Telos System → Shizuku → Shizuku apps** (the switch writes Shizuku’s binder flags). When an app calls `Shizuku.requestPermission()`, Telos shows the grant dialog. Settings → Advanced autostart uses the same built-in server; it does not require `moe.shizuku.privileged.api`.

## Start methods

| Method | What you do |
| --- | --- |
| **Root** | **Start with root**. Turn on Autostart. |
| **Wireless (phone)** | Tap **Start**. Telos opens Wireless debugging when it is off. Pairing accessibility can enable the switch and open Pair device with pairing code, then read the 6 digits. Otherwise use the notification reply. A notification is posted when the server starts. Pairing is once per ADB key. |
| **Computer ADB** | USB debugging on, then the command on the Shizuku tab. |

## Computer ADB

```bash
adb shell /data/app/~~HASH~~/com.dimitris.telos.release-XXXX/lib/arm64/libshizuku.so --apk=/data/app/~~HASH~~/com.dimitris.telos.release-XXXX/base.apk
```

Debug and nightly package IDs differ, and on 32-bit or x86_64 devices the extracted native-library directory differs. This command is illustrative only. Copy the exact command from the app; do not guess the ABI directory.

Pairing from a computer (once):

```bash
adb pair IP:PAIRING_PORT
# type the 6-digit code from the wireless debugging pairing dialog
adb connect IP:CONNECT_PORT  # use the connect port shown in Wireless debugging
adb shell …/libshizuku.so --apk=…/base.apk
```

`IP:PAIRING_PORT` is on the pairing dialog. The connect port on the wireless debugging page is a different number.

Full page: [Telos System](/docs/user-guide/telos/system/).

## Pairing input

On Android 17, allow local-network access if requested. Pairing also needs notification permission:
Telos posts a high-priority system notification while it searches for the pairing service.
Open **Pair device with pairing code** in Wireless debugging, expand the notification and tap
**Enter code**. Type the six digits in Android's notification reply and send. SystemUI owns the
keyboard; Telos creates no floating input window and cannot cover the navigation bar.

**Wait for pairing code** enables optional automatic code reading when the Settings-only Telos
pairing accessibility service is enabled. **Enter code** starts a manual notification session
even with accessibility enabled. Stop waiting cancels the session. No overlay permission is
required. Notification appearance follows Android/ColorOS settings and Do Not Disturb.

The [implementation audit](/docs/developer-guide/shizuku-pairing) records the transport and
feature scope. Version 1.44.15 replaces the old focus-stealing overlay entirely.


## Startup scripts and automatic reconnection

From version 1.44.16, **Telos System → Shizuku → Startup scripts** lets you create, test and
explicitly enable shell scripts for the next launcher process start. Choose Telos, Shizuku or root
for each script. Editing disarms automatic execution. Returning Home does not repeat the list.

Enable **Autostart** for paired-key reconnection and optional watchdog retries. Without root,
Wireless debugging and Wi-Fi authorization must be available after reboot; initial pairing is
required. The optional wireless-off switch acts only after a verified server start. Telos does
not need Termux or a port scan. See the [System guide](/docs/user-guide/telos/system/#startup-scripts)
and [startup design and limitations](/docs/developer-guide/startup-scripts), informed by
[Shizuku discussion #462](https://github.com/RikkaApps/Shizuku/discussions/462).


### When Shizuku stops

Open **Telos System → Shizuku → Shizuku Diagnostics & Setup Instructions** after the
interruption. The selectable local history shows binder loss and reattachment, attempts to
start the watchdog, and any recognized shutdown reason recorded by the built-in server.
Android's numeric app-exit reason, when available, refers to **Telos itself**, not the
privileged Shizuku process. A binder loss alone does not establish why Shizuku stopped.
The report excludes pairing codes, network addresses and shell output; it is not uploaded.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:87e69349e4fa2f91fa3287327eb9163384bd34326082dee184c020dba2999485 -->

The server requires three consecutive observations of the same missing Android service
before it exits for that reason. A single failed lookup does not stop it. Automatic starts
keep an existing Shizuku server when switching users. If Android stops the privileged process,
restart it with root or an authorized ADB connection. Restart from the Shizuku tab resumes the
watchdog when autostart is enabled. Diagnostics do not enable wireless debugging or restart a
running server.

<!-- /coderabbit-ai-generated:v1 -->
