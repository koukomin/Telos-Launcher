# Telos Launcher Subsystem & OEM Invariants

This document records detailed OEM and subsystem troubleshooting invariants, edge cases, and hardware-specific behaviors.

## 1. Built-in Shizuku Pairing & Wireless ADB (ColorOS / OnePlus / Xiaomi)
- Pairing accessibility must include OEM Settings packages (`com.android.settings`, `com.oplus.wirelesssettings`, `com.android.tv.settings`, `com.coloros.settings`) via `packageNames` and `PairingCodeParser.hostsPairingDialog`. Matching only `com.android.settings` misses ColorOS wireless-debugging windows.
- Automatic code reading runs only during an explicit pairing session. Greek/OEM pairing copy must match `PairingCodeParser.looksLikePairingDialog`.
- A timed-out Shizuku UserService bind must clear the cached `Binding`. Reusing a latch whose `count` is still 1 after timeout loops Recents freeze with `UserService connection timed out` every few seconds.
- Wireless start may reuse the last connect port. Prepare the starter synchronously and check that the copy and chmod succeeded. Detach the actual starter with stdin, stdout, and stderr redirected. The native starter handles stale servers. Retry only before dispatching its shell command, because the new server may already be starting. A TCP-open last port is not enough: handshake it, then fall back to `_adb-tls-connect._tcp` and classic `service.adb.tcp.port` / 5555 AUTH. Do not require the first ADB packet to be STLS (classic adbd sends AUTH). NsdManager resolves one service at a time (queue the rest). Prefer IPv4. TLS handshake failure is not a reason to wipe the saved identity; ask for pairing only when the device no longer trusts the key. Wait up to ~20s for the binder after the starter returns.
- Wireless debugging is required to *start* Shizuku without root (and again after reboot). It is not required to *keep* the running `shizuku_server` as long as USB debugging (`adb_enabled=1`) keeps `adbd` alive. On Android 11–17 cgroupv2 devices, a shell-UID (`2000`) `shizuku_server` stays inside `adbd`'s cgroup (`/system/uid_0/pid_<adbd>`); disabling both `adb_enabled` and `adb_wifi_enabled` (or resetting `sys.usb.config=none` with `persist.adb.tls_server.enable=0`) stops `adbd` and kills `shizuku_server`. Only auto-disable `adb_wifi_enabled` after start when root (`uid == 0`) or USB debugging (`adb_enabled == 1`) is active, and trigger Shizuku recovery after `TelosDevOptsCloak.restoreIfNeeded`. Never call `sendBinder(uid, -1)` inside `BinderSender.UidObserver`'s already-started `UID_LIST.contains(uid)` branch (causes an infinite `UID_OBSERVER_CACHED` IPC/CPU storm and multi-GB `starter.log` growth), and keep `ServerLog` size-capped with rotation. The Wi-Fi “allow wireless debugging on this network” dialog is Android SystemUI (`WifiDebuggingActivity`); Telos cannot dismiss it. Do not promise a silent always-allow of wireless ADB.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:c1ea355e64d0e784012a866db3f21b6e3a79fec31a2f5d9fa6eeaf9cb4c8b023 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:4acf458cc7d1ecf9ae1ecb1a1ef8961a73f6db706d54cd7ae618d2874fba3c1b -->

For APK replacement, keep the built-in server on equal or unknown Shizuku source fingerprints. Only the existing server may reload a verified replacement from the same manager package, UID and signing identity. Nudge Binder delivery on package replacement regardless of autostart. Binder API-version integers do not identify the installed server code.

On Android 9+, disable the ART JDWP provider explicitly for the built-in starter and debug UserServices; retain compiler debug metadata. Keep one active mDNS resolve per discovery and wait for cancellation to be acknowledged before starting another. Do not add a Local ADB Proxy to the built-in server.

<!-- /coderabbit-ai-generated:v1 -->

## 2. Applications Subsystem & App Management (`telos_apps_app`)

<!-- /coderabbit-ai-generated:v1 -->
- Applications (`telos_apps_app`) owns freeze, AppOps, per-app firewall and ART/dex. Register VirtualAppsApp, Store catalog, `ROUTE_APPS`, Recents alias, `TelosPages`. Cyber-Tech HUD for profile filters. Work/Private/Clone tabs lock by default (`apps:work` / `apps:private` / `apps:clone`). Copy Personal freeze/AppOps/ART onto other profiles via `ProfilePolicyCopy`. Firewall rules stay in Network (`appId`); `AppDirectory.userIds` lists Work/clone users. `freezeTelosOwned` + `freezeRestoreTelosOwned` (default true) re-freeze packages thawed outside Telos Freeze; only `unfreeze(..., fromUser = true)` drops ownership. `freezeOnRecentsRemoval` is default true: last Recents swipe of a candidate or Telos-owned app freezes it (Shizuku/root).
- App search matches the launcher-locale label, Greeklish, and the English/non-localized package label regardless of UI language. Rank as-typed exact/prefix/substring hits above Greeklish-only folds (`ResultScore.preferAsTyped`). Cache English aliases on `LauncherApp` at scan time, not per keystroke.
- Home dock empty slots stay blank (long-press still assigns). Do not draw a faint add/plus glyph on the home dock. Keep the extra gap from dock to a bottom search bar at three-quarters of the previous 16.dp + 8.dp extras, and do not apply the search-bar inset twice on the fill-height clock.
- Swipe-up shutter launch must not wait on `AppRepository.findMany()` (full frozen-app scan). Resolve the assigned key from the searchable DB or `findOne(package)`. Thaw under the freeze mutex, then launch with the known component immediately; do not hold the mutex across `launchWhenReady`. Frozen Gecko browsers (IronFox) stay slow after thaw because of process cold start.

## 3. YouTube & YT Music UI, Thumbnails & Repeat Controls
- In `YouTubeScreen.kt` and `YouTubeMusicPlayerSheet.kt`, always expose Repeat controls (Off, All, One) mapped to `controller.repeatMode`.
- Keep playlist cards compact (`125.dp` width, `90.dp` image height) and always format playlist/track thumbnail URLs (prepend `https:` for relative URLs, fallback for Liked Music/Videos).
- Give the Mini Player an explicit Cyber-Tech neon line border (`BorderStroke(1.5.dp, TelosCyber.NeonGreen)`) so it stands out over dark backgrounds.
- Maintain `bottom = 110.dp` content padding in `LazyVerticalGrid` so list items and titles are never covered by the floating mini player.

## 4. Nova Video Player UI Parity Rule
- Re-implement Nova-inspired behaviour with Media3 / existing Telos Files and Trakt code; never copy Nova sources or binaries. However, the buttons and bottom/top bars in the UI of Telos Video, YouTube, and Stremio MUST be exactly like Nova Video Player.
- When a Nova-inspired item lands, update `readme.md`, `docs/docs/user-guide/telos/video/`, `THIRD_PARTY_NOTICES.md`, and `.artifacts/SESSION_TRACKER.md`.

## 5. Store Download Sweeping & Unfreezing
- Store deletes downloaded APKs after install success, failure, or session commit (`StoreApkCleanup`). Leftover `store_downloads`, `store-handoff`, `apk-backups`, and `store-install-*.apk` older than 24 hours are swept on download start and install result. Do not keep APKs on disk after PackageInstaller has copied them into a session.
- When triggering updates or launching external 3rd-party store apps (Google Play, F-Droid, Aurora, Obtainium, Droidify), always check if the store package is frozen (`freezeManager.isFrozen(pkg)`). If frozen, call `freezeManager.unfreeze(listOf(pkg), fromUser = true)` before starting the activity intent.

## 6. Keyboard & Incognito Mode Security
- In `TelosKeyboardService.kt`, auto-detect private mode for password fields, `IME_FLAG_NO_PERSONALIZED_LEARNING`, and sensitive apps (Bitwarden, KeePass, Tutanota, Revolut, N26, ProtonMail, MetaMask, Exodus). Instantly suspend dictionary word learning and clear/disable clipboard snippet auto-preview when in private mode.

## 7. OpenFoodFacts Localized Fallback
- In `OpenFoodFactsApi.kt`, search queries pass localized parameters (`el.openfoodfacts.org` with `cc=gr`). A dictionary fallback translates Greek food terms to English if localized queries return empty results.

## 8. PR Validation, Selective CI Reruns & Agent Workflow
- **Selective CI Reruns:** When fixing or re-triggering flaky PR status checks (such as Android emulator boot timeouts or transient runner failures), NEVER commit dummy whitespace changes or force-push unneeded commits if passing checks exist. Doing so cancels all passing checks (`✓`) and restarts the entire 28-job matrix from scratch.
- **Rerun Failed Jobs:** Use `gh run rerun <run_id> --failed` to rerun ONLY the failed jobs in a workflow run without re-running passed jobs and without clearing green checkmarks.
- **Path-Filtered Workflows:** If a path-filtered workflow (e.g. `validate-contact-db.yml`) was canceled by concurrency control on an earlier commit, trigger it individually using `gh workflow run <workflow_file> --ref <branch>` or dispatch its rerun directly rather than creating dummy commits.

## Search grids (Kvaesitso #1902)
Lazy search/app grids must not use a Searchable `key` alone when work-profile and personal copies can collide. Row keys include index plus each cell's `key` (`GridResults`).

## Shizuku user services (RikkaApps/Shizuku#2561, #2800)
`UserService.create` must tolerate Android 16+ `LoadedApk.makeApplicationInner` and a null LoadedApk; fall back to package Context.

## Release Tag & APK Version Parity (`build-release.yml`, `release-version.py`, `auto-release-bump.yml`)
- Never mutate `version.properties` ephemerally inside the `version` job of `build-release.yml`: the downstream `build` job checks out the original git commit, so any unpushed bump produces an APK whose `versionName` lags behind the published GitHub tag and traps Telos Store in an infinite self-update loop (as happened on `v1.46.91` and `v1.46.93`).
- `auto-release-bump.yml` must skip whenever `version.properties` is already ahead of the highest `vX.Y.Z` tag (`python3 tools/release-version.py --is-ahead-of-tags`), not only when `HEAD~1..HEAD` touches `version.properties`.
- Both the `build` and `release` jobs in `build-release.yml` must assert `v$VERSION_NAME == $TAG` before signing/publishing.

