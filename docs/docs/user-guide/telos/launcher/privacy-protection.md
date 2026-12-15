# Privacy and protection

This page covers what Telos does to keep your data private (locks, hidden items, no network by default),
and how it keeps its own built-in apps from taking the launcher down (crash guard, containment, idle
behavior). The last section describes backup and restore. The developer view of the protection layers is
in [Protection and optimization](../../../developer-guide/project-structure/protection-and-performance).

::: warning Locks are convenience, not a vault
App Lock and the launcher lock stop casual access: a friend picking up your unlocked phone. They are not a
replacement for device encryption and a screen lock. Anyone with ADB access, or who boots the phone
another way, is not stopped by them.
:::

## Overview

| Layer | What it protects | Where |
| --- | --- | --- |
| [Settings lock](#settings-lock) | The hidden items and excluded folders settings pages | Settings > Search > Protection |
| [Launcher lock](#launcher-lock) | The home screen | Settings > Search > Protection |
| [App Lock](#app-lock) | Chosen apps and web apps | Settings > Advanced > App Lock |
| [Hidden items](#hidden-items) | Items you never want in grid or search | Long-press > Customize |
| [Online results off](#network-privacy) | Your queries | The Online results filter |
| [Crash guard](#crash-guard) | The launcher, from bugs in Telos apps | Automatic |
| [Backup](#backup-and-restore) | Your setup | Settings > Advanced > Backup and restore |
| [Shizuku and Privacy Shield](#shizuku-and-privacy-shield) | Clipboard, Shizuku clients, banking cloak | Telos System (search-bar shield icon) |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:01b7ef4f3103d310071fbae354ca3efd1d6f8f30387270fbf80e2a09836c6e9f -->

## Settings lock

Enabling a separate PIN requires the current device authentication method. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:74b27b5b91e69ed9f69d984efdfa63cfa35cd65fb6253f21b3daf204acb7c003 -->

Changing an existing PIN requires the current PIN. If the saved PIN is missing, device authentication is used to recover it.

<!-- /coderabbit-ai-generated:v1 --> The new PIN and custom-lock setting are saved together only if the authenticated settings are still current.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:c17296f595e9707bf733c8ef048110c4bd987b139a8796acf8ad8d8bb4ee6b9c -->

**Lock sensitive settings** asks for authentication before **Excluded search results**, **Excluded folders** and the default search filter editor open. Without it, anyone who opens the settings can see what you hid.

<!-- /coderabbit-ai-generated:v1 -->

| Setting | Default | What it does |
| --- | --- | --- |
| Lock sensitive settings | Off | Require authentication to open those two pages |
| Authentication method | Device lock | **Device lock** (biometrics, PIN or pattern) or **Biometrics only** |
| Use separate lock | Off | Use a custom PIN instead of the device credential |
| Set custom PIN | n/a | At least 4 digits, entered twice. Stored as a salted SHA-256 hash, which is light protection |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:baa8914c64c6af05fb06d0e4d88fc885d78d9be1b82dd53a7c04cb5f44d50080 -->

A wrong custom PIN shows "Wrong PIN" after a delay of 1 second. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:d754c3df67aec4344453301faa96dd671f680b287aadec0e0789527646f69ef2 -->

If the PIN cannot be checked, protected screens stay locked and show a retry message. A PIN match is rejected if protection settings change during verification.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:83ec3faf6fb12c81449335851504ccb1527ed8cf3fb5febfabe6d9cc8af6a3e1 -->

Turning the lock off again needs the same authentication, so a stranger cannot simply disable it. Disabling the settings lock or separate PIN, or changing the system method, is saved only if the authenticated protection settings are still current.

<!-- /coderabbit-ai-generated:v1 --> If no
screen lock or biometric is set up on the device, the protected pages say so and stay locked until you
set one up in Android.

## Launcher lock

**Lock launcher** requires authentication to view the home screen after you leave it. It uses the device
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:fe7a28062f9a6572b0aeec12b9f6a051df14972c1fd94a1be8ea085afe29fd53 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ee286bdc7f60a50774278561bd73314e085d6ed65fa2aac08c437cb9911368fd -->

credential only, not the separate PIN. Turning Launcher Lock off also requires the configured system authentication method. Launcher and sensitive-settings unlocks are discarded when the screen observes a change to their authentication settings.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

::: warning If you get locked out
The launcher lock cannot be turned off from the locked home screen. Open Android Settings > Apps > Telos
and use the gear icon to open the launcher's own settings, then switch the lock off.
:::

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:08748fe84cadb870f1bd392634a15d7452a1da33568a78415ccb9908e9e86025 -->

## App Lock

The affected virtual app screens wait until their saved lock settings load before displaying content. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:87644cf02b9ff486b4e442e324a3d85951c2058e3d2fbc69540a5ed1909b9f04 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f24e5e43ffe8b943e88943fe0cf4f04b2b1f0c24dc49b69b307b0d8b21b078dd -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:da01ea32be64e90bac49180d48971a4848ea924eff4f0eb8a5cff10cf430c802 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a4cc77a0820af8ac13f7d0d97d8a9170b84e8a5757886f33748385d3495671a5 -->

If those settings cannot be read, the screens remain closed. Turning off a virtual app or tab lock requires authentication. Viewer applies its app, Photos and Documents locks, and Media applies its app and selected source locks when opening their interfaces. Open Apps, Calendar, Calculator, Contacts, Games and Weather screens discard their previous authorization when they observe their protection setting change.

<!-- /coderabbit-ai-generated:v1 --> <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:85e79a2d6dd3bcf8d21b78885afea7caa4f67d950f55cd22405ef1e937aad514 -->

Phone and Messages also check their app lock before restoring a child screen. These locks do not encrypt files or prevent other apps from opening them; Android playback notifications may remain visible.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<Badge type="warning" text="experimental" />

App Lock puts a gate in front of chosen apps. Every time a locked app comes to the foreground, Telos asks
you to authenticate first.

### Set up

1. Settings > Advanced > **App Lock**, switch on **Enable App Lock**.
2. Grant what the page asks for. **Display over other apps** is needed to cover the app, and **Usage
   access** to notice when a locked app opens.
3. Choose the **Unlock method** (device lock or biometrics only).
4. Under **Locked apps**, tick the apps. Web apps have their own **Web apps** list.
5. Optionally set **Auto-lock timing** and the detection method below.

| Setting | Default | What it does |
| --- | --- | --- |
| Detection method | Both | Usage access only, accessibility service only, or both (hybrid, recommended). A change applies immediately |
| Accessibility service | Off | Optional. Catches locked apps the instant they open instead of a moment later |
| Auto-lock timing | Immediately | How long after leaving a locked app you can return without authenticating: immediately, 30 seconds, 1 minute, 5 minutes or 30 minutes. Each app can override it |
| Stay unlocked until screen off | Off | Apps stay unlocked as long as the screen is on |
| Lock work profile toggle | Off | Authentication before pausing or resuming the work profile from the drawer |

When the screen turns off, all unlocked apps are locked again.

::: tip How detection works
Without the accessibility service Telos polls the foreground app about every 400 ms, so a locked app can be
visible for a split second before the gate covers it. With the service, the window change is reported
immediately. "Both" uses the service when it is on and falls back to polling otherwise.
:::

A foreground notification "App Lock is active" ("Watching for locked apps") shows while it runs. It
starts again whenever the launcher process restarts, if the overlay permission is still granted.

### Intruder photo

<Badge type="warning" text="opt-in" />

| Setting | Default | What it does |
| --- | --- | --- |
| Capture intruder photo | Off | A silent front-camera photo on a failed attempt. Needs the camera permission |
| Auto-delete after | 90 days | 7 days, 30 days, 90 days, 1 year or 2 years (the maximum, 730 days) |
| Storage location | App-private | A folder you choose instead of the default |
| Show in gallery | Off | Only meaningful for a folder outside app storage. Internal storage is never visible to the gallery |
| Notify on failed unlock | Off | A notification on every failed attempt, even without a photo, that opens the photo list |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:de05f864f319e06062c66e8f376c4b1bcd5a60b641c88d44d3accc79d5f5086e -->

Photos stay on the device and are never uploaded. **Captured photos** shows them. A cleanup job removes
old ones.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f2a8e636c3bbdcde21ed081f866bdd0784facbb9450da0c3ba475135e9008b07 -->

If the chosen folder cannot grant persistent access, Telos keeps the current folder and shows an error. The previous folder permission is released only after the new selection is saved.

<!-- /coderabbit-ai-generated:v1 --> <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:976343a5b82e35874ac8accbab4e6d79a97add10d1484b71823c9a330e55356e -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6989dd8da7e723e9611f5ccda5c325a12c29f51300b66dcf8d51ef3892692049 -->

Failed photo writes are not treated as saved and Telos attempts to remove incomplete files. If capture times out, its camera resources are closed, including resources delivered after the timeout.

<!-- /coderabbit-ai-generated:v1 --> <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6dc76295652202660a005d737d5983404a43ff84ddd03441283e81099edfb2e0 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f79e22804797b2e7145d345adb488aa1526fe7f00f5ec437770739b36dcffe2f -->

New captures in a chosen folder go into a dedicated Telos subfolder. Telos records their identity and content privately and only automatically removes matching recorded captures after the chosen retention period. Older unverified files remain where they are and are not automatically deleted: review older private photos in Captured photos, or older files in the selected folder with your file manager. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:055f9ab64e28e28a5368f3e3360c26f19a4240997785167dd99223f5c2b18010 -->

If ownership records are lost, affected files remain for manual review. The folder provider must support listing and creating documents with their requested names and types; if it cannot be verified, Telos leaves the previous location unchanged or skips the capture.

<!-- /coderabbit-ai-generated:v1 --> A .nomedia file already in the parent folder may still hide the subfolder from the system gallery. Before deleting all photos, Telos checks that the displayed list is still current; if it has changed, refresh and confirm again.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

## Hidden items

Any app or result can be taken out of the grid or search without uninstalling it. Long-press, tap
**Customize**, and pick **Show in**:

| Choice | Effect |
| --- | --- |
| App grid and search results | Normal |
| Search results | Not in the grid, found by searching |
| Never | Not shown anywhere unless you reveal hidden results |

Settings > Search > **Excluded search results** lists them. **Show reveal button** adds a button to the
search view to reveal excluded results. Lock the page with [Settings lock](#settings-lock).

Other privacy switches: **Private keyboard** (Settings > Search) asks the keyboard not to learn from what
you type in search and web app fields, and the [web apps](./desktop-and-overlays#web-apps) browser strips
tracking parameters.

## Network privacy

- Online sources (Wikipedia, websites, places, cloud files, many plugins) run only when the **Online
  results** filter is on. It is off by default, see [Search](./search#online-results).
- [Telos Downloads](../downloads/) contacts the servers of the links you download from; for video sites also `github.com` when you update yt-dlp (never automatically). Trackers and peers for torrents, see [Torrents](../downloads/torrents.md).
- Calendar, contacts, apps, local files, the calculator and unit converter never use the network.
  Currency rates download a small public file from the European Central Bank in the background.
- Weather needs a network and, for automatic location, the location permission.
- Usage data (launch counts, weights) stays in the launcher's database. The build has no analytics or
  telemetry library.
- The crash reporter lists crashes locally, see [Crash reporter](../../troubleshooting/crashreporter).

## Crash guard

Telos Radio, Music, Video and Photos are *virtual apps*. They run inside the launcher process, so a bug in
one could take the launcher down. The crash guard handles that.

| Behavior | Detail |
| --- | --- |
| What is watched | Radio, Music, Video and Photos. Phone and Messages are not guarded because they are default-role apps that must stay reachable |
| How a crash is counted | A marker is written when the app opens and removed when you leave. An uncaught exception while the marker is set counts against that app |
| Native crashes and hangs | Found on the next start through Android's exit reasons (Android 11 and newer) |
| Limit | Two crashes within 24 hours switch the app off, with a notification pointing to the [Store](../store/) |
| Reset | Two minutes of use without a crash, or installing the app again from the Store |

### Exception containment

An uncaught exception in a background coroutine normally ends the whole process. Telos runs the background
work of its apps (SIP, radio service, network automation, store updates, call recording, call screening,
auto redial, SMS receiver, install receiver, network tile) in a contained scope that logs the failure and
keeps going.

### Separate video process

<Badge type="warning" text="experimental" />

Settings > Video services > **Play in a separate process** runs the video player in its own process. A crash
in a decoder or the torrent engine then ends that process, not the launcher. Videos opened from other apps
always use the normal player. It is off by default. SIP and the photo editor still run in the launcher
process.

## Idle behavior

Apps that are on cost nothing while idle:

- Player services (Radio, Music) start only when something plays and stop when playback ends.
- Heavy parts (video decoders, the torrent engine, the SIP stack) are created on first use, not at launcher
  start. A torrent is stopped and its cache deleted when the player closes.
- The Store checks updates through one periodic WorkManager job.
- Switched-off apps have their manifest components disabled, so they use no memory or CPU and do not
  appear in "Open with".
- [Smart Freeze](../freeze/) idle timeouts (5, 15 or 30 minutes depending on profile) are separate from
  this and apply to other apps you opt in.

More in [Performance](./performance).

## Backup and restore

Settings > Advanced > **Backup and restore**: **Backup** writes a file you choose, **Restore** reads one.

Both ask **what** to include first: **Launcher** (settings, favorites, themes, widgets and the rest of the table below),
**Notes** ([Telos Notes](../notes/)), **Calendar** (the local calendars of [Telos Calendar](../calendar/)) and **Downloads** (the list and settings of [Telos Downloads](../downloads/)). Tick what you
want, or tap **All**. On restore only the parts that the file contains are offered, and parts you leave unticked are not touched.

| Part | Included |
| --- | --- |
| Launcher settings | Yes, including App Lock lists, but not the custom lock PIN hash |
| Favorites, usage weights, visibility, hidden items | Yes |
| Custom names, custom icons, tags | Yes |
| Themes (colors, shapes, typography, transparency) | Yes |
| Widgets | Yes |
| Notes | Yes, if the Notes part is ticked |
| Local calendars and their events | Yes, if the Calendar part is ticked. Calendars of accounts are not included |
| Download list and settings of Telos Downloads | Yes, if the Downloads part is ticked. Not the downloaded files, not cookies or `Authorization` headers, not the default folder |
| Quick actions | Yes |
| Cloud logins (Nextcloud, ownCloud) | No |
| Intruder photos | No |
| Passwords and API keys of the Telos apps | Removed from the file |
| Hidden numbers and protected call numbers of Telos Phone | Removed from the file |
| Custom lock PIN (hash) | No. A restore keeps the PIN lock of this device |

The backup is a plain ZIP, **not encrypted**. Keep it somewhere private. The file records the app version,
the device model and the time, and the restore screen shows them. Compatibility is checked by format
version (currently 1.11): a different major version cannot be restored, a different minor version restores
with a warning that some data may be lost. A failed backup shows an error with **Try again**. If some parts of a restore fail, the other parts are still restored and a warning tells you which failed.

On restore, secrets that live on the device (passwords, keys, hidden numbers) are kept from the device,
not taken from the file, and an account without its password is switched off.

## Shizuku and Privacy Shield

The **Shizuku & Privacy Shield** screens live in **Telos System** (Privacy Shield and Shizuku tabs). The shield icon on the home search bar keeps the shield glyph and opens Telos System. Settings → Advanced uses the same System app.

| Control | What it does |
| --- | --- |
| Built-in Shizuku server | Telos System → Shizuku. Accessibility reads the Settings pairing dialog (6-digit code). Computer: `adb shell …/libshizuku.so --apk=…/base.apk` from that screen. Autostart and watchdog after the first pair |
| Shizuku engine status | Shows binder alive state, UID, version and SELinux context, plus Telos's in-package shell session |
| Freeze external Shizuku | `pm disable-user` / hide `moe.shizuku.privileged.api` while Telos keeps privileged commands |
| Shizuku apps | Installed packages that request `API_V23` or declare `moe.shizuku.client.V3_SUPPORT`; grant or revoke API access, launch, force-stop, and grant or revoke `WRITE_SECURE_SETTINGS` / `DUMP` / `PACKAGE_USAGE_STATS` |
| Banking cloak | Same Developer Options / ADB hide list as Stealth cloak, including Greek banks, Revolut and wallets. Telos snapshots Developer Options values before hiding and restores them on return / when Developer Options is turned back on |
| Clipboard shield | Strict or smart scrub (IBAN, cards, wallets, OTP, password-like text) into an in-memory vault, optional 60s auto-clear, `READ_CLIPBOARD` app-op ignore for blocked apps |
| Dynamic hardware | On-the-fly camera, microphone and GPS grants for configured apps (WhatsApp/Zoom video, Maps GPS, phone/VoIP mic), revoked when the app leaves or the call ends |

Long-press an app icon to toggle **Stealth cloak** and **Block clipboard access** for that package. Returning to the home screen can restore the vaulted clip.

Privileged `pm` / `cmd appops` calls need a live Shizuku or root session.

## Limitations

- App Lock reacts after an app is already open, with a short delay when only polling is used.
- Locks are not a security boundary against someone who controls the device.
- Backups are not encrypted and do not carry cloud logins.
- The video process split is experimental, and SIP does not have one yet.

## Telos Link Router

Open Telos System → Privacy Shield → Clipboard to enable **Telos Link Router**
and choose a preferred browser or **Ask every time**. When Android asks how to
open a web link, choose Telos Link Router. It removes known trackers locally,
preserves the rest of the address, and forwards the clean URL. A frozen browser
is temporarily thawed using your configured freeze backend. The chooser also
offers Telos Media for supported YouTube links and Telos Store for recognized
app release sources.
