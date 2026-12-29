# Telos System

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3236540bb2f20de86e982df1da680adc6104f778ac26ffe93a7b18ce05871c65 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:26b2cedabfc417d611dc6366c69b59b787df5fc143c9c7ac8b6b4d51442f4afc -->

Telos System is a virtual app: CPU, RAM, processes, tweaks, Privacy Shield, **Battery**, and the **built-in Shizuku server**. Its **Your Android** home has a device card, RAM/storage and feature cards that open Tweaks, Security, Shizuku, Battery, Applications, Network, Flashlight, Keyboard and Dynamic Island. Open the three-dot menu for search or text size; use Back to return from a feature page. The dashboard shows a dash when the device does not expose CPU or memory readings. Installed-package freeze, AppOps and per-app firewall live in **Applications**. Saved Wi-Fi passwords live under **Telos Network → Settings**. Open System from the app grid or search for System.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

After a Telos update, Android often unbinds a **video or GIF live wallpaper** even though the file is still in Telos storage. Telos tries to bind it again (Shizuku/root) and otherwise shows a notification to confirm the live wallpaper. Static image wallpapers set through Telos stay as the system wallpaper.

## Applications

Package freeze, AppOps, per-app firewall and ART/dex moved to the **Applications** virtual app. A System deep link with tab `apps` opens Applications. See [Applications](../apps/).

## Battery

**Telos System → Battery** is off until you enable it. With Shizuku or root, about 20 seconds after the screen turns off Telos can park location, mobile data, microphone, camera, account sync, and optionally prefer a slower radio. It restores the previous values when you wake the phone. Navigation apps (Maps, Waze, Organic Maps, … if installed) keep GPS while they are in the foreground. Incoming or active phone and messaging calls (WhatsApp, Telegram, Signal, Viber, Meet, Zoom, Discord, … if installed) keep the microphone. Optional hourly windows turn location/data back on briefly for weather, or data/sync for contacts and mail.

This does not change the Dialer blocklist. Radio mode (4G/3G/2G) is OEM-specific and can fail silently; 2G can affect emergency calling on some networks.

## Built-in Shizuku

Telos ships the Shizuku-Next server classes and native starter (`libshizuku.so`) inside the launcher APK (`:libs:shizuku-next`, Apache-2.0). The starter is built as a CMake executable named `libshizuku.so` and extracted on install so Telos System → Shizuku can exec it. You do not need the `moe.shizuku.privileged.api` app. Freeze, Store privileged install, Network Wi-Fi DNS, call recording `CAPTURE_AUDIO_OUTPUT`, and Files privileged paths use this binder.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:846da8437fa3083e9c1b92c067115e6674e2492e9b1683abbc17612616ceb45f -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a6c916b87f0398b97dcc4682fb27badb81d43c374dc54f1480a85a3b1e160d17 -->

Settings live on **Telos System → Shizuku**.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2d18d96bf7547380a74fd2906991136414691dea62a8c22d417e6293c9b97655 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a720d67ee44389067f7a300c3aeee52f9c18bfdbe0556a1dff82e556c3214f54 -->

To use either the built-in server or the standalone Shizuku app in another profile, start the chosen server in the primary user, install Telos in the target profile, and unlock or turn on that profile. Open **Telos System → Shizuku** there. If the service is running but Telos lacks access, use **Grant Shizuku permission to Telos** and approve the request. A work-profile request can appear in the primary user; a separate Android user may need the standalone manager installed in that user for approval. Android or device-management policies can block delivery. After updating the built-in server, restart it if the older server has not reloaded. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b7b043c0ecfd0ac3b8c99e9a04afe97d018993d84b7b06acf0a9cc07b137b5da -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e2cb7200da595bc37aa237e05e28e653d105b6d4ed1958f3ab3cc79cb2946756 -->

Telos keeps its current live connection, so stop that server before switching to the other one. When returning to the launcher, Telos asks a running server to reconnect even if autostart is off. Automatic starts preserve an existing server during user switches; if Android or the device stops it, reconnect or start it again with the required privileges.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

### Launcher updates

An update that leaves the built-in Shizuku code unchanged keeps the server running and reconnects Telos, including when Shizuku autostart is off. If the built-in Shizuku code changes, the running server reloads from the updated APK under the same Android identity. If you had already started Shizuku before installing the first release with this fix, restart it once to load the new update handling.

<!-- /coderabbit-ai-generated:v1 -->

### Start methods

| Method | When to use |
| --- | --- |
| **Start server** | Auto: root if available, otherwise wireless debugging |
| **Start with root** | Magisk / KernelSU. Autostart retries after unlock when Android permits |
| **Start with wireless debugging** | Android 11+, no root. Pair once; enable wireless debugging after reboot |
| **Computer ADB** | USB debugging. Exact command is shown on the Shizuku tab (paths change per install) |

### Pairing (wireless, first time)

There is no AI. Telos copies Shizuku-Next: stay on the system pairing dialog (leaving it cancels the code). Accessibility reads the 6 digits and pairs. The system notification reply lets you type the code without leaving Settings; Telos creates no floating input window.

1. Open Telos System → Shizuku and tap **Start** (on non-root Android 11+ devices). If Developer options are off, follow the on-screen OEM 7-tap guide to enable them, then return to Telos and tap **Start** again (optionally enable pairing accessibility in the Setup card so Telos reads the code automatically).
2. If Wireless debugging is off, Telos opens that Settings page. Turn the switch on. When pairing accessibility is enabled, Telos can turn the switch on and open **Pair device with pairing code**. Keep that dialog on screen.
3. If the server does not start from an existing pairing, Telos reads the 6-digit code automatically when pairing accessibility is enabled; otherwise tap **Enter code** in the Telos notification to submit it manually. A notification is posted when the server starts, including while Settings is in the foreground.
4. Grant the Shizuku permission when asked.
5. Turn on **Autostart** to retry startup after unlock/opening Telos. After reboot, enable Wireless debugging and approve the Wi-Fi network if Android asks. Pairing is not needed again unless its saved key is revoked. After a successful wireless start, wireless debugging is turned off by default so the Wi-Fi allow prompt stays away.

Manual fallback: type the 6-digit code on a computer with `adb pair IP:PORT`.

### Computer ADB command

USB debugging on, device authorized, then the command printed on the Shizuku tab:

```bash
adb shell /data/app/~~HASH~~/com.dimitris.telos.release-XXXX/lib/arm64/libshizuku.so --apk=/data/app/~~HASH~~/com.dimitris.telos.release-XXXX/base.apk
```

Copy it from the app. Do not reuse a path from another phone or build: `libshizuku.so` and `base.apk` live under this install's `/data/app/…/com.dimitris.telos.release-…/ (stable variant)` directory. After a successful start, grant permission in Telos.

Pairing from a computer (once per ADB key):

```bash
adb pair IP:PAIRING_PORT
# enter the 6-digit code
adb shell …libshizuku.so --apk=…/base.apk
```

`IP:PAIRING_PORT` is on the wireless debugging pairing dialog. The connect port on the wireless debugging page is a different number.

### Autostart and watchdog

Autostart is opt-in. Telos attempts reconnection when the launcher opens and after
`BOOT_COMPLETED` or a Telos update, subject to Android foreground-service restrictions. It does
not run at locked boot. The watchdog stops when Autostart is off and backs off failed attempts.
Root starts do not need wireless debugging. Without root, enable Wireless debugging and approve
the current Wi-Fi after reboot; Telos reconnects using the saved pairing identity. Telos does not
silently enable this Android setting. See [startup requirements](/docs/developer-guide/startup-scripts).

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:88fdb08bf7ac17168ca313bd697b67adc02f709114b1eb39e12cc3f6058e5e65 -->

Automation apps may send `de.mm20.launcher2.action.SHIZUKU_START` and `de.mm20.launcher2.action.SHIZUKU_STOP`. The former `de.mm20.launcher2.action.SHIZUKU_EXEC_SHELL` broadcast no longer runs commands, including when sent explicitly.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5e593c7c3de95c28bbe88bc6622a0ff9fa356109bff2ebc9901414dbb0fd887a -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e6f5eca5ac5f7efa905e073790d9ed27e21dbc76bfb8c752052239d11ac10938 -->

### Wireless pairing troubleshooting

If pairing notifications or the pairing channel are disabled, Telos opens Android’s notification settings. Allow the pairing notification, then retry from System. On Android 14 and newer, Telos asks Android to cancel a stalled discovery lookup so another device announcement can be resolved.

The Local ADB Proxy has been removed. Shizuku autostart, Android wireless or USB debugging, and Android app authorization still work through their separate paths.

<!-- /coderabbit-ai-generated:v1 -->

### Labs

<!-- /coderabbit-ai-generated:v1 -->

Reboot, reboot to recovery, turn the screen off, reset display density, and a shell field. These run through the privileged session.

Privacy Shield (clients, freeze external Shizuku, banking cloak, clipboard) stays on the same System screen.

## Other System tabs

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:750d840606bc24585e525502495545e0e04469273f6ffd1b8c43a5c5192559c8 -->

| Tab | What it does |
| --- | --- |
| Dashboard | Your Android hub (search and feature cards), CPU, RAM, uptime, battery, Graphics API and Telos System text size. |
| Tweaks | System settings available on this device. Shizuku or root is required to change them. |
| Privacy Shield | Shizuku clients, privacy controls and clipboard. |
| Shizuku | Built-in server, autostart, pairing and labs. |
| Battery | Opt-in screen-off power rules. |
| Watchdog | Camera, microphone and location event history. |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5e7241fa58be9e9bc0110a6d06ad1083b95692510de8e1a83acfe3ef67ceeb06 -->

**Battery → Screen-off power guard** starts a fresh delay on each screen-off cycle. Turning the screen on ends the wake windows and restores settings changed in that cycle. You can turn the guard off after losing Shizuku or root access.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:abf91fcaa9691e9e586f176673bf6e28eb6d88bc3e7947e72ea590837398e7b2 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2f077878137020e0ed0c301770b68d426870e7623d09a7ccccaca276035f771f -->

The Watchdog summary and event list scroll together on small windows. The active filter stays selected after rotation. In the Watchdog, use Help and the stars to pin or unpin filters near the start of the strip. Freeze and ART Optimizer keep their own choices.

<!-- /coderabbit-ai-generated:v1 -->

### Where to change settings

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5e06ec19e920aa0c96260612f51f2ce4905d4653c3fdef0d42db91d0d2e91ac2 -->

**Telos System → Dashboard → Graphics API** is the only place to change the HWUI renderer. The System home widget still shows device and network statistics. **Telos System → Shizuku** is the only place to toggle Shizuku autostart; Launcher Settings retains the link and diagnostics.

Choose **Vulkan**, **OpenGL**, or **System default**. **Apply and check** can retry the selected renderer. The property row shows what Android reports for `debug.hwui.renderer`: `skiavk` for Vulkan, `skiagl` for OpenGL, or System default when the override is empty. An unknown or unchanged value does not confirm the switch. Telos verifies the value before saving it and retries enabled boot restore after Shizuku reconnects.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:99525c2d0d461235bb461a3f543b7c299de6dd65503ab76ae2e7ba01c35e6637 -->

An in-progress Graphics API change finishes verification and saves the confirmed choice even if you leave the screen. Reopen Graphics API to see the result.

On OnePlus/ColorOS, start Shizuku and grant Telos access before applying. Vulkan appears when Android advertises Vulkan hardware support or reports that Vulkan is its default HWUI renderer. After the property changes, restart the affected app; already-running processes keep the renderer they started with. If ColorOS refuses the write, try the **Copy ADB command** fallback or select **System default**. Firmware may still restrict system properties.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

**Telos Applications** owns the Freeze settings (overflow menu) and the ART optimizer (**ART / dex → Advanced**). Use **Launcher Settings → Advanced** for launcher performance, context profiles, plugins, app lock, work profile, backup and debugging.

### How Tweaks checks this device

The 120 Hz option needs a matching display mode, Always-on display needs Android's ambient display capability, and mobile data needs a cellular radio. The status bar clock, call vibration and legacy volume controls require their settings to be detectable; an OEM option without a verifiable signal is left hidden. Android 14 and later do not show the legacy volume control. These checks also run before applying saved tweaks after reboot. They do not reset saved preferences.

<!-- /coderabbit-ai-generated:v1 -->

## Wireless Shizuku setup

Open the Shizuku tab and start waiting for a pairing code. Grant notifications and, on Android 17,
local-network access if requested. Leave the Settings pairing dialog open. With the optional
Settings-only pairing accessibility service enabled, Telos can read the code automatically.
Choose **Enter code** for a manual session: expand the system notification, tap its reply action,
type the code and send it. The system owns the keyboard; there is no Telos overlay over Settings
or the navigation bar. Use Stop waiting in the notification or Telos System to cancel.

See [Shizuku](/docs/wiki/shizuku) and the [implementation audit](/docs/developer-guide/shizuku-pairing).

## Startup scripts

Open **Telos System → Shizuku → Startup scripts**, tap **Add**, enter shell text and choose
**Telos**, **Shizuku** or **Root**. Save, inspect your entry and use **Run** to test it. Enable
**Run when Telos starts** separately if you want it at the next launcher process start. Every
edit turns that switch off again. Do not enable scripts you do not trust.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:48b1a0a5c15bdc6221cb74694f708c9f7620b1e984b68490bd599ec3b042a11b -->

If a script changes while you are viewing it, an older startup switch will not apply. The list refreshes so you can review the current script before enabling it.

Telos runs enabled scripts sequentially in the background once per process when the launcher

<!-- /coderabbit-ai-generated:v1 -->
opens. Returning Home or rotating does not repeat them; restarting the launcher process does.
Shizuku scripts require the running authorized service; root scripts require root-manager approval.
There is no automatic change of identity or retry of a failed script. Inspect the latest exit code
and output under its entry. Scripts stay in private storage and are excluded from Android backup.

Each command has a 30-second shell timeout (35-second independent collection limit), bounded output,
and a maximum of 16,384 characters; ten entries are supported. Use finite foreground commands.
Older Android versions may not terminate every background descendant, so this is not a daemon manager.

**Turn off wireless debugging after Shizuku starts** is on by default. After a verified pairing
or wireless start (live Shizuku binder), Telos writes `adb_wifi_enabled=0` through Shizuku or the
same wireless ADB shell. That stops Android asking to allow wireless debugging on every Wi-Fi join.
Enable wireless debugging again after a reboot if Shizuku later stops. Android permissions, Wi-Fi
trust and OEM boot restrictions cannot be bypassed.
The pairing accessibility reader looks at Settings packages (`com.android.settings` and OEM
hosts such as `com.oplus.wirelesssettings`) during an explicit pairing session.
See the [startup implementation and prerequisites](../../../developer-guide/startup-scripts).

Add **Privacy Shield** from the Android Quick Settings editor. [Tile controls](../launcher/startup-resilience.md)
