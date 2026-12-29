# Built-in Shizuku pairing audit

## Current notification-based flow (1.44.15)

The floating overlay and prompt Activity have been removed. Both manual entry points use Android
notification `RemoteInput`; only SystemUI owns the reply field and IME. Notification permission
is requested before starting, and repeated mDNS results are deduplicated. Automatic pairing is
optional and reads only Settings during an explicit session. Reads are coalesced instead of
walking the window tree on every accessibility event; navigation attempts are throttled.

On the installed 1.44.14 OnePlus build, ADB confirmed a `telos-adb-pairing` window holding focus
above the browser and covering the system navigation bar. Disabling only pairing accessibility
removed that window. CPU was not saturated at the time; GPU/input timing from mixed app windows
is not a controlled performance comparison. The previous isolated overlay tests below did not
certify the installed production version or every IME/navigation interaction. The notification
implementation supersedes that approach.

The native targets also use explicit 16 KB LOAD/RELRO linker alignment with the pinned NDK 27.
`tools/release-shizuku-native-check.py` validates the actual packaged ARM binaries, and the release
publisher runs that check before signing. The same check verifies both ARM payloads in the
pairing workflow. With `--allow-x86-64` it applies the same 16 KB LOAD/RELRO checks to the x86_64
Desktop VM payloads and rejects ARM64-only assets such as the AppOps daemon. The reported phone
currently has 4 KB kernel pages; ELF alignment validation
must not be described as physical testing on a 16 KB kernel.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:8b18f974fdbf8a46f982f412ef7df548ce997d9dfda0b39d2534048defa7bd65 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:d953b386aefe533a09f4a5cca01051b31fbee1fc8acc08bdae27b671bafd8419 -->

## Upstream compatibility updates

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:8ab96736f5a8b5692be658f8d85d077c54e481f99ee8f3679aec988a88074d37 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a4e211c2de666fd3fcc962d906dee91d98a532938c3ae25af8e188ff5013cb44 -->

The Local ADB Proxy is removed from builds and has no UI or startup entry point. Android wireless debugging continues to connect to Android’s authorized ADB service during Shizuku setup. Automatic launches reconnect first and pass `--keep-existing` to the native starter, which avoids killing or replacing a server found in another user. Explicit starts retain the existing replacement behavior. Android can still stop the privileged process; user-switch survival requires device verification.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3a8991c64e7d2580b8691cb4facad70594b73b2590664652f1fd10e3cfdabb06 -->

For the built-in server, user enumeration invokes the public `IUserManager` interface on its Binder proxy. The server can redeliver to the matching manager app ID when another user starts, and retries delivery after a profile that was locked at the initial package scan unlocks. Manager authorization remains tied to the installed package and app ID. Telos requests the standard Shizuku API permission but no longer defines that permission or requests the signature-only manager permission; this allows the standalone manager to own its permissions and recognize Telos as a client. Existing grants saved in the built-in server configuration remain available; clients without a saved grant may need to request access. Cross-user behavior and standalone coexistence still require verification on a device with the relevant profiles and policies.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

- Shizuku Next: the server and debuggable UserServices no longer request an ART debugger provider on Android 9 or newer. Android 17 can abort before Shizuku starts if ART loads the debugger client. Android 8 does not receive the newer flag. Telos preserves Android’s library paths and clears inherited preloads before running the server. [Starter changes](https://github.com/rushiranpise/Shizuku-Next/commit/36fb26be2a4fc3e5574491e2cecf86dd2e20b686) and [Android version guard](https://github.com/rushiranpise/Shizuku-Next/commit/fa0449f0a223cc48084dbc03d0b49695ce846bf4).
- Shizuku+: pairing checks the app notification permission and the specific notification channel before starting. Stalled mDNS resolutions are canceled on Android 14 or newer. Telos waits for Android to acknowledge cancellation before using the next result; callbacks from a stopped discovery or an older request cannot replace a new pairing endpoint. Older Android keeps serialized resolution without requesting unsupported cancellation. [Pairing checks](https://github.com/thejaustin/ShizukuPlus/commit/3ead06c31c) and [mDNS recovery](https://github.com/thejaustin/ShizukuPlus/commit/b869c3f88ce53f80748834d21f0bb858935af20b).
- Telos: command dispatch uses the generated AIDL method’s actual Binder transaction offset. Startup scripts continue to avoid retrying ambiguous privileged calls. The APK fingerprint and manager identity checks for Shizuku update continuity are unchanged.

<!-- /coderabbit-ai-generated:v1 -->

## Notification device validation (2026-11-06)

<!-- /coderabbit-ai-generated:v1 -->

The isolated production-service harness on the reported OnePlus completed manual notification
reply pairing and a fresh server bootstrap (`Done`, `running=true`, UID 2000). Before typing,
SystemUI owned focus and the IME was visible. After Send, the IME was hidden; Back returned focus
to Settings and navigation responded. No Telos pairing window existed. JNI/identity instrumentation
passed both tests. The test server and APK were removed afterward. This certifies the harness
flow, not installation of the signed production APK: the user disconnected USB before release.

The following sections retain the original transport audit and historical validation record.

This audit compares the actual Telos manager and server, not just the vendored source tree,
with Shizuku-Next `8508e1d50a293cec82eb60465bcc17022d7a5926` and Shizuku+
`80330704be4ebc46e282334b9c542d4a7d071b1b`. Both references were cloned with their API
submodules. The managers are Apache-2.0; API/Rish is MIT; Telos changes remain GPL-3.0-or-later.

## Faults found

- The CMake build selected only the starter executable. The pairing implementation called
  `System.loadLibrary("adb")` but did not build that library. The server also unconditionally initializes Rish, but
  `librish.so` was not built, causing a fatal `UnsatisfiedLinkError` during server construction.
- JNI registered the upstream `moe.shizuku.manager.adb.PairingContext`, while the compiled Telos
  class has a different package. A successful Kotlin compile cannot detect this mismatch.
- Wireless start called the privileged shell engine, which requires Shizuku or root to be running
  already. It did not establish an authenticated ADB connection to bootstrap the server.
- On the tested OnePlus, TLS signing with the original non-exportable hardware RSA key failed.
  Next/Plus instead use a software RSA identity encrypted at rest by an Android Keystore AES key.
- Pairing and connect ports were conflated. They are separate `_adb-tls-pairing._tcp` and
  `_adb-tls-connect._tcp` services and have different lifetimes.
- Both the foreground service and accessibility service could create an editable overlay.
  The field immediately took window focus; submit did not hide the IME or handle hardware Enter.
- Accessibility was not restricted to Settings or to an explicit pairing session. The fallback
  concatenated digits across labels, so an IP/port could become an apparent six-digit code.
- Starting Settings from a background service is unreliable. ColorOS also rejects the usual
  direct wireless intent and the quick-settings tile preferences route.
- Android 17 requires the local-network runtime permission for unrestricted NSD. Without it,
  a system picker can cover the pairing dialog. Request the permission before starting discovery.

## Transport and lifecycle

1. The visible Activity requests the Android 17 local-network permission when necessary, starts
   the bounded foreground pairing service, and opens Settings.
2. A direct wireless-settings activity is tried first; Developer options highlights
   `toggle_adb_wireless` as a fallback. During the explicitly requested navigation window,
   accessibility uses Settings' own localized `enable_adb_wireless` label to open the row.
3. **Wait for pairing code** selects automatic reading when accessibility is enabled;
   **Enter code** starts a manual session even if accessibility is enabled.
   A persistent notification waits for the code. Manual entry uses its reply action; no overlay
   or draw-over-other-apps permission is used.
4. The optional reader examines Settings-hosted windows (`com.android.settings` and OEM hosts
   whose package name contains `settings`, including `com.oplus.wirelesssettings`) during the
   session. It accepts a standalone six-digit code (including a space between two groups of three),
   never digits combined from unrelated labels. Android 17 dialogs without a printed IP use mDNS
   to find the pairing service. Wireless start reuses the last connect port if it accepts a TLS or AUTH handshake, and
   replaces a leftover `shizuku_server` instead of asking for a new pairing code. If classic AUTH is needed (no STLS), it uses `service.adb.tcp.port` or 5555. It queues mDNS resolutions correctly and waits ~20s for the binder.
5. Pairing uses SPAKE2/TLS and the persisted software RSA identity, encrypted at rest with Android Keystore AES-GCM. The native binding has an
   explicit keep rule. Sockets have connect/read timeouts, and discovery stops on completion or
   cancellation. Discovered endpoints are restricted to addresses belonging to this device.
6. A separate connection-service discovery authenticates an ADB TLS stream with the same identity,
   runs the starter using `shell:`, then waits for a responding Shizuku binder. Command completion
   alone is not server-start success. After that verified start, the default setting turns wireless
   debugging off through Shizuku or a second ADB shell command.
7. Manual submit and IME Done/Enter use the same serialized transaction. Submission hides the IME,
   clears focus and collapses the pill before network work. Stop removes the overlay; the pairing
   service expires after three minutes. Failed/replayed intents do not silently restart pairing.

The one-time code is not written to the host diagnostic log and is cleared after an attempt.
Launcher data and old keys are not deleted. The corrected TLS identity uses a versioned encrypted file in no-backup app storage; the old
hardware-RSA alias is not reused because the OnePlus TLS provider rejected its signing operation.
An older installation must pair once with the corrected identity. Decryption errors are reported
rather than silently replacing a trusted key.

## Feature visibility and parity

Vendoring the Shizuku server does **not** embed the standalone manager UI or all of Next/Plus.
The Telos Shizuku tab has start/stop/restart, root, wireless pairing, computer-ADB instructions,
autostart/watchdog, and the existing Security Hub client list. AppOps is separately exposed in
System Apps; per-package firewall is in Network. These are not missing merely because they are
not repeated in Shizuku settings.

Next's separate TCP/USB transport selector, detailed retry/boot-port policy, service diagnostics,
per-feature lab toggles, modules/catalog, and Plus' Dhizuku/SU bridge and exclusive API suite are
not provided by copying server sources. Telos's `Usb`/`Tcp` enum entries were not implemented
as distinct transports. Do not advertise full Next/Plus parity or add switches that call the
same wireless implementation. These need separate implementation and acceptance tests if adopted.
The legacy external `starter.sh` helper is unused by the built-in UI.

A further **client-authorisation gap** is visible in the current manager code: the server launches
`<manager package>.intent.action.REQUEST_PERMISSION`, but Telos does not declare a matching
permission-confirmation Activity. Security Hub's existing `setClientAccess` implementation uses
`pm grant`/permission-name app-ops commands rather than Next's manager-side
`Shizuku.getFlagsForUid`/`updateFlagsForUid` flow. On this ColorOS build, shell runtime-permission
grants are also restricted. These are functional manager gaps, not settings hidden elsewhere.
The pairing fix does not certify external-client authorisation; a separate implementation needs
a validated allow/deny prompt and server-flag controls before full manager parity can be claimed.


## Validation

Automated regression: `:services:app-management:testDebugUnitTest` includes rejection of IP/port
and mixed-label false positives, spaced codes, and leading zeros. ARM64 and armeabi-v7a CMake
builds include `libadb.so`, `librish.so`, and `libshizuku.so`.

Device check: the isolated `:services:app-management:assembleDebugAndroidTest` APK can run
`PairingDeviceTest#nativePairingBindingsLoad`. The opt-in interactive test requires
`-e interactivePairing true`; it must reach a live binder with UID 2000, not merely a pairing
success message. The test Activity is also launchable directly for OEMs that prevent binding an
accessibility service in a process controlled by instrumentation. Its result file belongs only
to the test package. Never replace/uninstall the user's release launcher to run this test.

Physical-device and visual results are recorded after execution; compilation is not evidence of
pairing, keyboard behavior, or OEM compatibility.

The JNI libraries privately link the NDK C++ runtime statically (no C++ objects cross JNI
boundaries). This avoids resolving a different runtime when loaded in `app_process`. The physical
device exposed the original dynamic-runtime failure as a missing `__libcpp_verbose_abort` symbol.

## Executed physical-device results (2026-11-05)

OnePlus 15 (CPH2747), ColorOS Android 17, portrait, dark mode, system font scale 1.15:

| Check | Observed result |
| --- | --- |
| Explicit start → wireless Settings | Correct wireless-debugging fragment, using the localized row |
| Automatic reader | Full pairing + TLS shell bootstrap; `Done`, `running=true`, UID 2000 |
| Manual pill + hardware Enter | Full pairing + fresh server bootstrap; UID 2000; IME hidden |
| Manual pill + software Done | User entered the code and pressed Done; `Done`, fresh server UID 2000, IME hidden |
| Device regression tests | JNI registration and encrypted identity reopening: 2 tests passed |
| Server verification | Starter reports a live process after 3 seconds; manager receives the binder |
| Existing launcher | Release package retained; no app-data clear or replacement |

These are tests of the isolated harness using the production service/overlay/transport classes,
not a claim that a new production APK was installed. Landscape, the full font/display-size matrix,
light mode, other OEMs, notification-only input, root and distinct TCP/USB transports are not
certified by these results. No device screenshots, addresses, pairing codes or identifiers are
committed.

Pairing transactions have their own bounded coroutine lifetime. Rebinding/closing an overlay
does not cancel the network transaction or strand the UI in Working; explicit Stop cancels it.
The pairing operation has a one-minute deadline, and idle discovery expires after three minutes.

## Startup and scripting

See [Launcher startup scripts and Shizuku reconnection](./startup-scripts) for the opt-in foreground launcher runner, paired-key autostart, optional wireless shutdown and discussion #462 comparison.
