# AGENTS.md

**Single source of truth for every AI coding agent** working in this repository
(Claude, Codex, Copilot, Cursor, Devin, ChatGPT, Gemini, Grok, and any other
assistant).

Read this file only. Do not create or keep parallel instruction files
(`CLAUDE.md`, `.github/copilot-instructions.md`, `GEMINI.md`, `.cursorrules`,
`.cursor/rules/`, `CODEX.md`, `.windsurfrules`, Aider rule files, or extra
`*-instructions.md`). Put every shared rule here so all agents stay in sync.

## Find the instructions for your change

Start with the feature entry point and verification command from
`python3 tools/ai-cli.py locate <feature>`. Specialist rules stay in this file.

- Build or dependency changes: [Gradle and libraries](#gradle--library-versioning-mandatory-for-all-agents) and [Dependabot alerts](#dependabot-alerts-mandatory-high-priority).
- UI or launcher changes: [UI design](#ui-design-rules-for-every-agent), [performance](#performance-memory-and-apk-size-rules), [translations](#translations), and [per-app password protection](#per-app--per-tab-password-protection).
- Navigation or persistence: [restart and update continuity](#restart-and-update-continuity).
- User-facing changes: [documentation](#documentation) and [README and Pages](#keeping-readme-docs-and-pages-up-to-date).
- Open leftover work: [Open agent TODO](#open-agent-todo-mandatory).

## Working in this repository

- Use `.artifacts/CONTEXT_MAP.json` to locate the feature and its entry points. Read the relevant section of `.artifacts/COMPONENT_REGISTRY.md` when looking for existing reusable behavior.
- Keep each change scoped to the affected flow. Record durable decisions or known blockers in the session tracker when they matter to the next contributor.
- Extract shared behavior when there are concrete callers with matching semantics. Migrate the callers and remove the replaced implementation in the same change. Split files along responsibilities.
- Validate affected modules and existing entry points. For persisted data, check compatibility with existing values and schemas. During release, monitor the affected GitHub workflows and confirm signed artifacts.
- Use scheduled upstream and dependency checks to identify maintenance work. Review upgrades separately unless the task depends on them.

## Gradle & library versioning (Mandatory for all agents)

1. **Prefer the newest stable Gradle and libraries.** Try the current stable Gradle wrapper (Gradle 10 when it is published; until then the newest 9.x) and the newest stable catalog pins in `gradle/libs.versions.toml` (and Amethyst’s catalog when that included build is touched). Prefer `tasks.register<Type>("name")` over `by tasks.registering(...)`.
2. **Keep the last version that builds if the newest one fails.** If the latest Gradle, AGP, Compose, KSP, or an included-build library (Amethyst, AppOps, Nextlib) cannot resolve, compile, or pass the existing tests, **do not leave the tree broken**. Revert or pin that one artifact to the last known-good version, write the failure and the pin in `.artifacts/SESSION_TRACKER.md`, and keep using the working pin until a follow-up change lands the upgrade. Do not skip the newest version forever: retry it when the blocker is gone.
3. **Do not mix an unproven Gradle jump with unrelated feature work.** Composite included builds (`libs/amethyst`) must still resolve (`com.telos.amethyst:amethyst`) after a wrapper bump. If they do not, keep the working wrapper.

## Project

Telos — a search-focused, free and open source Android launcher (package `de.mm20.launcher2`). Kotlin/Gradle multi-module Android project. Licensed under GPL-3.0, except `plugins/sdk` and `core/shared` which are Apache-2.0.

## Build & common commands

- Build environment: JDK 21 toolchain (see `gradle/gradle-daemon-jvm.properties`). Gradle version is whatever the wrapper currently ships (see `gradle/wrapper/gradle-wrapper.properties`); prefer the newest stable, keep the last working pin if a bump breaks the Amethyst included build or the Android build.
- Build variants are a combination of a build type (`debug`, `release`, `nightly`) and a product flavor (`default`, `fdroid`), e.g. `assembleDefaultDebug`, `assembleFdroidRelease`.
- Build a debug APK: `./gradlew assembleDefaultDebug`
- Install to a connected device/emulator: `./gradlew installDefaultDebug`
- Run all unit tests: `./gradlew test`
- Run tests for a single module: `./gradlew :core:base:test` (module paths mirror the directory structure, e.g. `:data:locations:test`)
- Run a single test class: `./gradlew :core:base:test --tests "de.mm20.launcher2.OpeningScheduleTest"`
- Lint is non-fatal (`lint.abortOnError = false` in `app/app/build.gradle.kts`).
- Unit tests exist in `core/ktx`, `core/base`, `data/locations`, `services/comms`, `services/store` and `data/store`; most other modules have no test suite.
- CI (`.github/workflows/build-nightly.yml`) builds `assembleDefaultNightly` nightly.
- Automated Daily Dependency Check: Scheduled GitHub Action (`.github/workflows/daily-dependency-check.yml`) executes daily at 06:00 UTC and updates `.github/daily-dependency-check.json`. That stamp is not the vulnerability list.

## Dependabot alerts (mandatory, high priority)

Every coding agent (Grok, Claude, Codex, Copilot, Devin, ChatGPT) must treat open GitHub Dependabot alerts as work to do, not as optional reading.

1. At the start of a session, and whenever you can call the GitHub API, list **open** Dependabot alerts for `koukomin/Telos-Launcher`. GraphQL `vulnerabilityAlerts(states: OPEN)` or REST `/repos/koukomin/Telos-Launcher/dependabot/alerts`. Do not stop at `.github/daily-dependency-check.json`.
2. Fix them **automatically** in this session, ordered **CRITICAL → HIGH → MODERATE → LOW**. CRITICAL and HIGH go before unrelated feature work. MODERATE and LOW go in the same change when you already touch the catalog, Gradle pins, or `docs/package-lock.json`.
3. Direct versions in `gradle/libs.versions.toml` can already be patched while transitives stay old. Check the SBOM / resolved graph. Pin transitives in the root `allprojects { configurations.configureEach { resolutionStrategy.eachDependency { … } } }` block, including root Dokka generator/publication resolvers, and keep Bouncy Castle / Jackson / Guava / jsoup on one version. App modules that still `useVersion` Bouncy Castle must use `libs.versions.bouncycastle`. Run `./gradlew -I tools/validation/security-dependencies.init.gradle verifyDokkaSecurityDependencies --no-configuration-cache` before submitting the dependency graph.
4. Docs site (`docs/package.json`): bump VitePress/Vue and `overrides` for vite, esbuild, postcss, nanoid, rollup, immutable, then regenerate `docs/package-lock.json`. Run `npm audit` in `docs/` until remaining issues are explained.
5. Do not dismiss an alert without writing why it is a false positive. Do not upgrade a GPL-incompatible library. Do not merge or release unless the user asked.
6. Update `readme.md`, `docs/docs/developer-guide/dependabot.md`, and `THIRD_PARTY_NOTICES.md` when a library version or license changes. Push to the working PR branch.

## Architecture

The codebase is split into ~4 dozen Gradle modules under four top-level groups, from highest to lowest level:

- **`:app`** — `:app:app` is almost empty, just the `Application` class (`LauncherApplication`, in `app/app/src/main/java/de/mm20/launcher2/LauncherApplication.kt`). `:app:ui` contains almost the entire UI and is the only module using Jetpack Compose.
- **`:services`** — higher-level business-logic APIs, one module per feature area (`:search`, `:icons`, `:widgets`, `:favorites`, `:tags`, `:badges`, `:music`, `:accounts`, `:backup`, `:plugins`, `:global-actions`, `:feed`).
- **`:data`** — lower-level implementations, usually implementing interfaces defined in `:core:base` so that `:services` don't need to depend on `:data` directly (e.g. `:data:applications`, `:data:files`, `:data:calendar`, `:data:contacts`, `:data:websites`, `:data:wikipedia`, `:data:widgets`, `:data:database` (Room), `:data:plugins`, `:data:locations`).
- **`:core`** — foundational, mostly UI-agnostic building blocks: `:core:base` (core interfaces like `Searchable`/`SavableSearchable`, common data classes, utilities), `:core:preferences` (AndroidX Datastore), `:core:permissions`, `:core:i18n`, `:core:ktx`, `:core:compat`, `:core:profiles`, `:core:devicepose`, `:core:crashreporter`.
- **`:libs`** — standalone modules/forked third-party code with no dependency on `:core:base` (`:material-color-utilities`, `:nextcloud`, `:owncloud`, `:webdav`, `:address-formatter`).
- **`:plugins:sdk`** — public SDK (published to Maven Central as `de.mm20.launcher2:plugin-sdk`) that lets third-party apps implement search/weather/calendar plugins via content providers, without depending on internal launcher modules.

Note module naming is not perfectly consistent between directory layout and Gradle path — check `settings.gradle.kts` for the authoritative module list.

Dependency injection: **Koin**. Nearly every module has a `Module.kt` at its root defining a Koin module exposing that module's APIs to others. All per-module Koin modules are aggregated and started in `LauncherApplication.onCreate()`.

Other key libraries: Jetpack Compose + Accompanist (UI), Coil (images), KotlinX coroutines/serialization, AndroidX Room (database) and Datastore (preferences), Ktor (HTTP).

### Search architecture

Search is the core feature. `core/base` defines the common `Searchable`/`SavableSearchable` abstractions and `SearchableRepository` interface; each `:data:*` module (applications, files, contacts, calendar, calculator, websites, wikipedia, locations, unit converter, search-actions, etc.) implements search for its domain, and `:services:search` composes these into the unified search experience surfaced by `:app:ui`.

### Plugin system

External apps can extend Kvaesitso (weather, file/contact/places search, calendar) by implementing content providers using `plugins/sdk`, without needing the launcher's internal modules. `:data:plugins` holds low-level plugin APIs/access control; `:services:plugins` is the higher-level plugin management service (enable/disable/list). See `docs/docs/developer-guide/plugins/` for the plugin type contracts and `docs/docs/developer-guide/plugins/access-control.md` for the security model.

## Telos Target Platform

Telos is exclusively an Android Launcher (`package de.mm20.launcher2`). Desktop (Windows/Linux/JVM) build workflows and release targets are retired to ensure 100% focus and rapid, reliable Android APK releases.

## Python tooling (do not scatter scripts)

Keep Python under `tools/` (and `docs/scripts/` / `.github/scripts/` for docs/CI only). Supported trees: `tools/i18n/`, `tools/translations/`, `tools/validation/`, `tools/performance/`, plus release helpers `tools/release-*.py`. **Do not** leave one-shot `patch_*.py` / `fix_*.py` in the repository root — edit sources directly or add a maintained tool under `tools/` with a README.

## Agent Engineering Rules & Release Guardrails (Mandatory)

1. **Release Metadata & Fastlane Changelogs:**
   - Whenever updating `versionName` or `versionCode` in `version.properties`, **ALWAYS create matching changelog files** for the version code in:
     - `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`
     - `fastlane/metadata/android/el-GR/changelogs/<versionCode>.txt`
   - Failing to commit matching Fastlane changelogs will cause `Validate release changes` in `.github/workflows/build-release.yml` to fail (`FileNotFoundError`).

2. **Git Tag & Versioning Checks:**
   - Before tagging a release (e.g. `v1.46.14`), verify that `versionName` in `version.properties` is strictly higher than all existing releases on GitHub.
   - Legacy anomalous tags (e.g. `v1.0.1792243292`) are automatically filtered by `tools/release-version.py` (`int(t.split('.')[2]) < 10000`).

3. **3rd-Party Store Unfreezing & Store Origin Display:**
   - When triggering updates or launching external 3rd-party store apps (Google Play, F-Droid, Aurora, Obtainium, Droidify), always check if the store package is frozen (`freezeManager.isFrozen(pkg)`).
   - If frozen, call `freezeManager.unfreeze(listOf(pkg), fromUser = true)` before starting the activity intent.
   - Always display the store origin label and mini store icon on `StoreItemRow` and `AppDetailsScreen`.
   - In `StoreDashboardScreen.kt`, Telos Store apps must be sorted alphabetically via `.sortedBy { it.localizedName(...) }`.

4. **Keyboard Private / Incognito Mode Auto-Detection:**
   - In `TelosKeyboardService.kt`, auto-detect private mode for password fields, `IME_FLAG_NO_PERSONALIZED_LEARNING`, and sensitive apps (Bitwarden, KeePass, Tutanota, Revolut, N26, ProtonMail, MetaMask, Exodus).
   - Instantly suspend dictionary word learning and clear/disable clipboard snippet auto-preview when in private mode.

5. **Multi-Language OpenFoodFacts Food Search:**
   - In `OpenFoodFactsApi.kt`, search queries must pass `lc=<userLang>` and `cc=gr` (e.g., `el.openfoodfacts.org`).
   - Include dictionary fallback mapping for localized food terms (e.g., Greek terms -> English) to ensure rich nutrition results are returned.

6. **Home Screen Clock Weather Default:**
   - Keep `clockWidgetWeatherPart = true` enabled by default in `LauncherSettingsData.kt` so weather appears on the home screen clock widget out of the box.

7. **Mandatory Rule Update on Bug Fixes & Corrections:**
   - Whenever an agent or developer fixes a bug, CI workflow failure, or code mistake, the agent MUST immediately update `AGENTS.md` with the new rule, root cause, and required fix.
   - This ensures that all future AI agents and contributors are automatically notified and will never repeat the same mistake.

8. **Built-in Shizuku pairing and wireless ADB (ColorOS / OnePlus):**
   - Pairing accessibility must include OEM Settings packages (`com.android.settings`, `com.oplus.wirelesssettings`, `com.android.tv.settings`, `com.coloros.settings`) via `packageNames` and `PairingCodeParser.hostsPairingDialog`. Matching only `com.android.settings` misses ColorOS wireless-debugging windows.
   - Automatic code reading runs only during an explicit pairing session. Greek/OEM pairing copy must match `PairingCodeParser.looksLikePairingDialog`.
   - A timed-out Shizuku UserService bind must clear the cached `Binding`. Reusing a latch whose `count` is still 1 after timeout loops Recents freeze with `UserService connection timed out` every few seconds.
   - Wireless start may reuse the last connect port and kill a leftover `shizuku_server` before exec. A TCP-open last port is not enough: handshake it, then fall back to `_adb-tls-connect._tcp` and classic `service.adb.tcp.port` / 5555 AUTH. Do not require the first ADB packet to be STLS (classic adbd sends AUTH). NsdManager resolves one service at a time (queue the rest). Prefer IPv4. TLS handshake failure is not a reason to wipe the saved identity; ask for pairing only when the device no longer trusts the key. Wait up to ~20s for the binder after the starter returns.
   - Store deletes downloaded APKs after install success, failure, or session commit (`StoreApkCleanup`). Leftover `store_downloads`, `store-handoff`, `apk-backups`, and `store-install-*.apk` older than 24 hours are swept on download start and install result. Do not keep APKs on disk after PackageInstaller has copied them into a session.
   - Applications (`telos_apps_app`) owns freeze, AppOps, per-app firewall and ART/dex. Register VirtualAppsApp, Store catalog, `ROUTE_APPS`, Recents alias, `TelosPages`. Rondo Apps icon uses Phone/Files disc + long shadow. Cyber-Tech HUD for profile filters. Work/Private/Clone tabs lock by default (`apps:work` / `apps:private` / `apps:clone`). Copy Personal freeze/AppOps/ART onto other profiles via `ProfilePolicyCopy`. Firewall rules stay in Network (`appId`); `AppDirectory.userIds` lists Work/clone users. `freezeTelosOwned` + `freezeRestoreTelosOwned` (default true) re-freeze packages thawed outside Telos Freeze; only `unfreeze(..., fromUser = true)` drops ownership. `freezeOnRecentsRemoval` is default true: last Recents swipe of a candidate or Telos-owned app freezes it (Shizuku/root).
   - App search matches the launcher-locale label, Greeklish, and the English/non-localized package label regardless of UI language. Rank as-typed exact/prefix/substring hits above Greeklish-only folds (`ResultScore.preferAsTyped`). Cache English aliases on `LauncherApp` at scan time, not per keystroke.
   - Home dock empty slots stay blank (long-press still assigns). Do not draw a faint add/plus glyph on the home dock. Keep the extra gap from dock to a bottom search bar at three-quarters of the previous 16.dp + 8.dp extras, and do not apply the search-bar inset twice on the fill-height clock.
   - Swipe-up shutter launch must not wait on `AppRepository.findMany()` (full frozen-app scan). Resolve the assigned key from the searchable DB or `findOne(package)`. Thaw under the freeze mutex, then launch with the known component immediately; do not hold the mutex across `launchWhenReady`. Frozen Gecko browsers (IronFox) stay slow after thaw because of process cold start.
   - Wireless debugging is required to *start* Shizuku without root (and again after reboot). It is not required to *keep* the running `shizuku_server`. The Wi-Fi “allow wireless debugging on this network” dialog is Android SystemUI (`WifiDebuggingActivity`); Telos cannot dismiss it. Turning wireless debugging off after a verified start (`shizukuDisableWirelessAfterStart`, default true) stops that prompt. Disable via Shizuku shell when authorized, otherwise the still-open wireless ADB connection. Do not require `ShizukuProcesses.available()` alone or disable before the binder is live. Do not promise a silent always-allow of wireless ADB.

9. **YouTube & YT Music UI, Thumbnails & Repeat Controls:**
   - In `YouTubeScreen.kt` and `YouTubeMusicPlayerSheet.kt`, always expose Repeat controls (Off, All, One) mapped to `controller.repeatMode`.
   - Keep playlist cards compact (`125.dp` width, `90.dp` image height) and always format playlist/track thumbnail URLs (prepend `https:` for relative URLs, fallback for Liked Music/Videos).
   - Give the Mini Player an explicit Cyber-Tech neon line border (`BorderStroke(1.5.dp, TelosCyber.NeonGreen)`) so it stands out over dark backgrounds.
   - Maintain `bottom = 110.dp` content padding in `LazyVerticalGrid` so list items and titles are never covered by the floating mini player.

10. **Open agent TODO (mandatory):** treat the lists below as unfinished work. Do not mark them done from docs. Re-implement Nova-inspired behaviour with Media3 / existing Telos Files and Trakt code; never copy Nova sources or binaries. However, the buttons and bottom/top bars in the UI of Telos Video, YouTube, and Stremio MUST be exactly like Nova Video Player.

### Open agent TODO (mandatory)

Recorded 2026-12-02. Remove an item only after it ships in code, tests or docs, and Fastlane when `versionCode` changes.

**Shizuku ADB start leftovers** (`TelosWirelessAdb`, `TelosAdbPairingDiscovery`, `TelosShizukuHost`):

- [x] Docs: `readme.md`, user-guide System/Shizuku, `docs/docs/developer-guide/shizuku-pairing.md` still say last port is reused when TCP is open. Document handshake, AUTH on classic TCP, queued mDNS, ~20s binder wait.
- [x] Commit, push, PR of the uncommitted ADB start fix (no merge/release unless asked).
- [x] Device test of Start on ColorOS/OnePlus with wireless debugging.
- [x] Protocol unit tests (STLS vs AUTH, stale last-port fallback).
- [x] Request `ACCESS_LOCAL_NETWORK` on Start (Android 17), not only on pairing.
- [x] Distinct `StartMethod.Usb` / `Tcp` / `Wireless` instead of one path.
- [x] Prefer `AdbClient`/`AdbStarter` from `:libs:shizuku-next` over a second protocol, or keep Telos identity and match Next: `WirelessPortHunt` until connected, `adb_wifi_enabled` observer, bind-check that the port is ours, own-interface IPs, `connectWithRetry`, API 34 `registerServiceInfoCallback`.
- [x] `WRITE_SECURE_SETTINGS` enable of wireless debugging is best-effort today (`Settings.Global.putInt` usually fails).

**Nova Video Player → Telos Video not ported** (inspiration only; Apache-2.0; Media3, no code copy). However, the buttons and bottom/top bars in the UI of Telos Video, YouTube, and Stremio MUST be exactly like Nova Video Player. Already in Telos: movies/series/folders library, continue watching, Wikipedia/TMDB posters, Telos Files network play (SMB/FTP/SFTP/WebDAV), OpenSubtitles/Podnapisi search, Trakt scrobble, gestures, tracks, PiP, torrents, subtitle delay/size/colour for external files.

Still missing vs Nova / documented Telos Video limitations:

- [ ] Android TV / Leanback UI, D-pad and colour-key player shortcuts, Google TV Watch Next / Continue Watching cards.
- [x] MPlayer-style keys: 0–9 seek, Z/X subtitle delay, A/# audio, S/J subtitles, F format, O overlay.
- [ ] TheTVDB scrape for series (Telos is TMDB/Wikipedia only).
- [x] NFO sidecars and local artwork (`poster.jpg`, `fanart.jpg`, `seasonNN-poster.jpg`).
- [ ] UPnP / DLNA browse, Chromecast, offline downloads.
- [ ] USB library restore on `ACTION_MEDIA_SCANNER_FINISHED`; scheduled network-folder rescan; auto-scrape durations/thumbnails on network videos.
- [ ] Multi-device network resume; [x] private mode that stops writing playback history.
- [x] Audio delay and A/V sync; explicit AC3/DTS HDMI passthrough switch; equalizer.
- [ ] libass / ASS styling engine; PGS `.sup` and VobSub positioning/scale; custom subtitle fonts folder; subtitles in black bars; subtitle delay for *embedded* tracks (today external files only).
- [ ] IPv6 and long host names on video network shares/scan.
- [x] Per-video pinch / proportional zoom; seek-preview thumbnails while scrubbing; mark watched at credits start.
- [x] Library browse by genre, year, duration, rating.
- [x] Forced display mode / HDMI refresh-rate switch for frame matching.

When a Nova-inspired item lands, update `readme.md`, `docs/docs/user-guide/telos/video/`, `THIRD_PARTY_NOTICES.md` (already lists Nova), and this checklist.

## Documentation

Docs live in `docs/` (a VitePress site, published as GitHub Pages at https://koukomin.github.io/Telos-Launcher/ and historically at https://telos.mm20.de). Every user-visible or architectural change must update, **in the same change**:

- `readme.md` (feature lists, based-on table, status text);
- the matching pages under `docs/docs/` (user guide and developer guide);
- `THIRD_PARTY_NOTICES.md` when a library or license changes.

Check `docs/docs/developer-guide/` before structural changes. Do not describe anything that is not implemented.

## UI design rules for every agent

1. **Always build UI for new features (Mandatory):** Every new feature, engine, or system capability added by any agent MUST include a corresponding, functional, and user-facing UI interface (Settings toggle, status card, preference category, or control panel) whenever applicable. Never leave a feature as a silent background capability without explicit user control, configuration, or status feedback in the UI.
2. **Follow Cyber-Tech design language:** Use existing UI components (`.telosTechCard`, `TelosCyber.NeonCyan`, `PreferenceCategory`, `SwitchPreference`, `TextPreference`, `ShapedLauncherIcon`) so new UI elements blend seamlessly with the launcher's glass/HUD aesthetics.
3. **Mandatory Crash Protection & Error Isolation:** Every Telos application and module (Telos Media, Radio, TV, YouTube, Stremio, Weather, Akou, Files, Network, etc.) MUST implement defensive crash protection. Wrap all external IPC, network calls, media player initialization, stream extraction, and database reads in `runCatching { ... }` or `try-catch` blocks with safe fallback states. Never allow a stream failure, missing artwork, corrupted cache, or OEM audio/media exception to crash the launcher or SystemUI.
4. **Preserve Working Features & Prevent Regressions (Mandatory):** All AI coding agents must be extremely careful to preserve existing working features and behaviors in Telos Launcher. Never break, regress, or accidentally delete features or settings that worked in previous versions unless the user explicitly requested their removal. Always verify that edits maintain compatibility with all existing flows.
5. **Mandatory High-Contrast Text on Selected Pills/Chips:** When rendering selectable pills, chips, or tab buttons (`TelosTechPill`, `FilterChip`, `Surface`), text color MUST ALWAYS have high contrast against the pill container background color. Never render white text on a light/bright neon pill background (e.g. AMOLED theme white-on-white bug). If the selected container color is light or bright neon (`NeonCyan`, `NeonGreen`, `NeonYellow`, `White`), the text color MUST be dark (`Color.Black` or dark `onPrimary`).

## Contributing conventions

- For bug fixes and smaller enhancements, PRs can be sent directly.
- For bigger new features, an issue should be opened first to discuss design before implementation.
- All contributed code must be GPL-3.0-or-later licensed (except contributions to `plugins/sdk` / `core/shared`, which are Apache-2.0).

## Performance, memory and APK size rules

Telos runs as the home screen, so every agent (Devin, Copilot, ChatGPT, Claude) working on this repo follows these rules. Fix real problems; do not refactor working code only to match a checklist.

**Main thread**
- No disk, network, database, `ContentResolver` or call-log work on the main thread. Use `suspend` functions with `withContext(Dispatchers.IO)` (or `Default` for CPU work), and collect `Flow`s instead of reading them once.
- No new `runBlocking` in app code. Inside a coroutine, call `first()` directly. Outside one, launch in a scope (`containedScope(...)` from `core:base`, `lifecycleScope`, `viewModelScope`) and come back to `Dispatchers.Main` to touch the UI.
- `SharedPreferences`: use `apply()`. `commit()` is only for writes that must be on disk before the process can die (crash-recovery state such as `VirtualAppGuard`), and never on the main thread.
- Do not start heavy work in `Application.onCreate`. Create engines, decoders and services on first use.
- Battery: no GPS/network location loops on the home screen. Search location and weather use coarse, cached updates. Periodic WorkManager jobs require `setRequiresBatteryNotLow(true)` unless the user asked for a live check. Do not poll CallScreening or the dialer blocklist; it stays event-driven when enabled. Do not add wake locks or foreground services for launcher idle. Sensor listeners unregister when the lifecycle is below STARTED. Never trade home-screen frame time for extra battery savings.

**Compose**
- Wrap derived values in `remember(keys)` or `derivedStateOf`. No sorting, filtering, parsing, `Regex(...)`, `SimpleDateFormat(...)` or object allocation directly in a composable body or in `drawBehind`/`onDraw`.
- Long or unbounded lists use `LazyColumn`/`LazyRow`/`LazyVerticalGrid` with stable `key`s.
- Pass lambdas or `State` down instead of rapidly changing values (scroll offsets, animations) so only the reader recomposes.

**Memory**
- Never keep an `Activity`, `View` or composable-scoped `Context` in a static field, `object`, singleton or long-lived scope. Use `context.applicationContext` there.
- Close `Cursor`s, streams and `ParcelFileDescriptor`s with `use { }`. Recycle or cache bitmaps through the existing caches (`FileThumbs`, Coil); decode them at the size shown.
- Compile `Regex` once (top-level or class-level `val`), not per call or per loop iteration.
- Prefer primitive types (`Int`, `Long`, `IntArray`) in hot loops; avoid boxing collections there.

**APK size**
- Before adding a dependency, check if an existing one already does the job. Pin shared libraries (Bouncy Castle, OkHttp, Kotlin) to one version.
- Keep rules must be narrow: keep only what is loaded by reflection or JNI, never `-keep class some.library.** { *; }` for a whole library without a reason written next to it.
- Large assets (fonts, models, lookup tables) need a reason. Exclude unused library data files in `packaging.resources.excludes`.
- A new language needs its code added to `localeFilters` in `app/app/build.gradle.kts`, or its translations will not be packaged.
- Native libraries stay split per ABI (`-Ptelos.abi`). Do not add x86 or universal builds.
- Release and nightly builds keep R8 minification and resource shrinking on.

## Keeping README, docs and Pages up to date

`readme.md` is the public face of the project. The VitePress tree in `docs/` is the GitHub Pages site. Whenever you add or change a user-visible feature, or you port, adapt or take design from another project, update **readme, docs and Pages in the same commit**:

- add the feature to the matching list under "Features" (move it out of "Planned" if it was there);
- update the matching user-guide page under `docs/docs/user-guide/` and, for internals, `docs/docs/developer-guide/`;
- add or update the project in the "Projects Telos is based on" table with its link and license
  (check the license is GPL-3.0 compatible before copying code) and keep its copyright notice in
  `THIRD_PARTY_NOTICES.md`;
- do not describe anything that is not implemented.

## Translations

Every new or changed user-visible string must be translated into **all** supported languages **in the same change**. English goes in `core/i18n/src/main/res/values/` first. Greek (`values-el`) is the first locale after English. Then fill every other `values-*` folder. Never leave a language with an English fallback for a string you added.

Supported: Greek, German, Spanish, French, Italian, Portuguese (pt, pt-BR), Russian, Turkish, Dutch, Polish, Czech, Slovak, Slovenian, Croatian, Bulgarian, Romanian, Hungarian, Danish, Swedish, Finnish, Estonian, Latvian, Lithuanian, Irish, Maltese, Ukrainian, Norwegian, Chinese (zh-CN, zh-TW), Japanese, Korean, Arabic, Hindi, Bengali.

Use `tools/i18n/` (see its README): `extract.py` for missing keys, `build.py` to write `strings_telos_translations.xml`. Keep placeholders (`%1$s`, `%d`, XML tags) unchanged.

Do not duplicate translated text. For common labels (Cancel, Save, Settings, Search, Close) reuse existing keys (`hc_cancel`, `hc_save`, `action_settings`, …) or alias with `@string/hc_cancel`. Do not add a second copy of the same English (or Greek) sentence.

## User workflow preferences

- Add necessary UI translations for every change, for all supported languages, with Greek as the priority alongside English.
- Update README, docs and Pages source content when the behavior changes.
- Push development changes to the working PR branch. Do not merge or create a release without the user explicitly asking.

## UI design rules for every agent

Read `docs/docs/developer-guide/virtual-app-surfaces.md` before changing launcher,
widget or Telos app chrome. Preserve the shared static/video wallpaper blur and
single root backing. Only root background/surface roles may be transparent;
`surfaceContainer` must retain an opaque tonal color for popup menus. Navigation
drawers explicitly use that container so underlying text cannot show through.
Never use a cleared `surface` as an icon foreground: use paired Material roles
(e.g. primaryContainer/onPrimaryContainer) for playback controls, including TV.
Home clock, resting transparent search and dock page dots have no extra plate.
Files workspace tabs get their own horizontally scrolling row, with actions in a
separate row; preserve user font scale and minimum touch targets.
- **Per-App & Per-Tab Password Protection:** Every Telos Virtual App (and major sub-tabs like Video and Stremio in Telos Media, Photos and Documents in Telos View) MUST provide a "Password Protection" toggle in its settings/preferences (`lockOnOpen` / `lockTab`). If no lock method (device PIN/biometrics or custom lock) is configured on the device yet, toggling the switch must direct the user to Security & App Lock settings (`SettingsLockRoute`) to set up their PIN/biometrics first.
Dialer Recents
search shows live call matches first and matching contacts afterwards in one lazy
list, retaining hidden-contact rules and call confirmation. Reuse translated
labels. Verify bright/dark wallpaper, video wallpaper, Greek text, large fonts,
narrow screens, menu/drawer overlays and playing/paused states. Clearly state
when build or device validation could not be performed.


## Restart and update continuity

New Store profiles default to automatic non-Play updates. Preserve an existing
explicit opt-out. The global auto-install switch is a master switch; per-app
false, pinning, tracking-only and background exclusion must still win. Never
automatically take over an install managed by com.android.vending. Session
installers still require Android confirmation; do not promise silent updates
without a supported privileged installer. Defer launcher self-updates while an
alarm is scheduled, without blocking unrelated app updates.

Use PersistentUiState for small navigation choices and PersistNavigation for
virtual-app route stacks in standalone and embedded hosts. Do not persist
passwords, confirmation dialogs or pending destructive actions. Keep snapshots
bounded, load/serialize them off the main thread, and retain the route-name R8
rule. Files owns its existing workspace persistence. Alarm definitions and Network
intent/configuration are durable independently of screen navigation. Never claim
crash/update recovery is device-verified based solely on reading the code.

Virtual-app task redirects must finish and remove a redirect-only Settings root on both onCreate and onNewIntent. Do not retain explicitly finished virtual-app document tasks in Recents. Keep unfinished-task/process recovery separate from explicit close; no lifecycle callback should relaunch a closed app.

Media playback controls must respond to taps across the full player surface, including portrait letterbox regions. Keep system bars synchronized with controls visibility instead of hiding them on each recomposition. Do not pause TV merely on app switching with background playback enabled. Every media session needs its own notification ID, including local and isolated video; preserve stop/pause and user opt-outs after background-policy migration.

Stremio playback preferences use ordered primary/secondary audio and subtitle languages; empty primary subtitles disables text tracks and automatic subtitle lookup. Scope these preferences to Stremio launches, including the isolated player process. The 1/2/5/10/20 GB choice is an LRU HTTP cache per player process, not a total torrent staging quota. Never describe it as a cap on all torrent disk usage. Network/speed controls reuse the shared TorrentSession settings rather than create a second torrent engine.

Subtitle selection uses a searchable, scrollable bottom sheet with explicit selected/off state and fixed file/online actions; keep it usable in landscape and with large fonts. Stremio autoplay is opt-in, uses only catalog-provided episode IDs and the same add-on/transport, with one bounded request on actual playback end. Never autoplay external-browser streams or random files from a multi-file torrent. Resolution/size/screener preferences only filter metadata, never alter playback: preserve unknown metadata and fail open for manual browsing, but stop automatic continuation if no candidate matches.

## Theme contract for every Telos app

The wallpaper blur belongs to the single shared root. Material container roles
(lowest/low/normal/high/highest) inside virtual apps are opaque tonal surfaces;
never apply another per-card alpha or use transparent surface as a text/icon
color. Clear only root alpha, retaining its RGB tone for legacy opacity restoration.
ListPreference, AlertDialog, Dialog, Scaffold, and other pickers/bars over glass use `virtualAppPopup()`
(`surfaceContainer` at alpha 1) or `MaterialTheme.colorScheme.background`. Never leave Scaffolds, top bars,
bottom bars, or dialogs transparent without an explicit container color.
Preference rows use opaque `surfaceContainerLow`.
Settings → Appearance (theme, shapes, transparency, dynamic-color source) must stay
as frosted as other Telos surfaces; do not leave dialogs on the cleared root `surface`. Any scoped MaterialTheme must also provide LocalContentColor from its
own onSurface. Embedded subprojects (like Aether/Amethyst) must NEVER define `app_name` or `ic_launcher` resources that collide with Telos Launcher's icon or label. Telos virtual app labels must remain clean in the UI (e.g. "Phone", "Network", "Store", "Files", "Fit"), while `TelosAppKeywords` retains `telos` as a search keyword so searching "Telos" lists all virtual apps. Push notifications in embedded apps must default to internal background connections without prompting for third-party UnifiedPush apps. Radio's default appearance inherits the launcher palette. Its explicit appearance
override, station bar, popups and mini players must obey the same foreground/background pairing. Full-screen camera,
video and screen-light content may intentionally own black or illuminated pixels.
Keep zoom and utility actions compact in landscape without shrinking touch targets.

Every new virtual app must be registered in SettingsDeepLinkContract.virtualAppTaskId,
SettingsActivity task-domain mapping, its static Android activity-alias metadata,
TelosAppLabels and TelosAppIcons, and must ship the three Rondo drawables from
`docs/ICON_DESIGN.md`. A manifest
label alone cannot represent several document tasks. Test launcher, notifications,
rotation, process recreation and explicit close independently. Biometric screens
reattach their callbacks to the retained AndroidX prompt after rotation; do not
start another prompt from every new composition or persist an unlocked flag to disk.

### Mandatory Cyber-Tech UI & Theming Guidelines (all coding agents)

All Telos virtual apps, mini players, and launcher controls must adhere to the Cyber-Tech design language:
- **Glowing Tech Borders**: Cards and container items must use `Modifier.telosTechCard(borderColor, shape, borderWidth, alpha)` with neon accent highlights (Neon Green `#00E676`, Neon Cyan `#00F0FF`, Neon Magenta `#FF007F`, Neon Orange `#FF9100`).
- **Telemetry & Dot Matrix**: Header labels, status HUDs, and technical metrics must use `TelosDotMatrixText` and `TelosRadialGauge` / `CyberGauges` for visual hierarchy and high-tech telemetry readouts.
- **Command HUD (mandatory for list apps)**: Search, filters and bulk actions (update all, pause all, refresh) use `TelosCommandHud` / `TelosHudIcon` in `app/ui/.../TelosCommandHud.kt`. Search is an icon until opened. Filters are 48dp icons with `contentDescription` and long-press `Tooltip` labels. Counts use badges. Status (last check, scanning) uses `TelosDotMatrixText` under the strip. Do not add a full-width search field plus a Filters button plus an Update-all button as three stacked rows. Categories that are names may be 1–2 letter `TelosTechPill`s with tooltip of the full name. Apply this in Store, Downloads, Freeze, ART Optimizer, and any new list/filter dashboard. Keep 48dp targets and font scale.
- **Morphe-Style Tech Pills**: Destination tabs and short named modes still use `TelosTechPill`. Filter *rows* of many options belong on the command HUD, not a second chip row.
- **Cyber-Tech Icon System**: All virtual app navigation bars, bottom bars, and icon controls must use `TelosCyberIcon`. When Cyber-Tech style is enabled, icons MUST dynamically use category neon accent colors (Neon Cyan `#00F0FF`, Neon Green `#00E676`, Neon Magenta `#FF007F`, Neon Orange `#FF9100`, Red `#FF1744`, Purple `#D500F9`), ambient halo glow, active scale micro-animations, and bracket/dot indicators instead of plain flat tinting.
- **Mini Player Surface**: The mini player across Telos Media, Radio, Music, TV, and Stremio must feature `telosTechCard` translucent glass borders, neon playback status indicators, marquee titles, and instant full-surface touch controls.
- **Opaque Popups Over Glass**: All dialogs, pickers, and popups over glass must use `virtualAppPopup()` (`surfaceContainer` at alpha 1) with opaque background tones to prevent background text bleed.

Do not reintroduce an embedded terminal or bootstrap downloader. Termux is an external Store recommendation; its app, prefix and sessions belong to com.termux. Keep any external launch integration separate from Telos virtual-app registration.

HWUI property values are skiavk/skiagl; the process chooses its pipeline once.
Restoring the property after launcher startup does not retroactively switch its
already-created renderer. Explain app-process restart rather than promise that
Activity.recreate or restarting System UI switches every app. Keep restart notices
on by default with an explicit preference to hide them. Never restart system UI
or kill unrelated apps automatically.

Saved Wi-Fi credentials require explicit reveal and device authentication. Do not
persist, log or copy them to telemetry. Associate keys with their own network block,
never fall back to the first saved password for an unknown current SSID. Clear
revealed values on backgrounding. Shizuku availability does not guarantee that an
OEM permits reading its Wi-Fi store; show a failure rather than fabricated data.
## Mandatory Telos UI and icon design contract (all coding agents)

These instructions are binding for any AI coding assistant or contributor working in this repository. Read `AGENTS.md` and `docs/ICON_DESIGN.md` before editing any Telos virtual app, Dialer, launcher icon, UI resource or icon pipeline. Treat these as acceptance criteria, not suggestions. Do not claim implementation from documentation alone.

### Dialer: large contact photograph

- Incoming, outgoing and in-call screens must show a prominently large contact photograph, inspired by the visual prominence in Google Phone, without copying proprietary assets.
- Use a responsive edge-to-edge photo region where appropriate, preserving clear caller identity, number, call status, controls, accessibility and safe areas. Account for compact screens, tablets, landscape, large font sizes, cutouts and gesture/navigation insets.
- Support contact photo fallback to a polished initials/avatar design; never stretch low-resolution images or obscure critical actions.
- Keep the existing call-state logic, telecom permissions, accessibility labels and functional call controls intact. Add UI previews and tests for photo/no-photo, light/dark, incoming/outgoing/active and large text.

### Rondo icon pack (mandatory on every new virtual app)

A new Telos app is incomplete until its Rondo icon exists. Read
`docs/ICON_DESIGN.md` and copy **Phone / Files / Messages**, not Store or
Weather.

- Disc: `pathData="M24,2A22,22 0 1,0 24,46A22,22 0 1,0 24,2Z"` with one unused
  saturated Material colour.
- Long shadow: `#20000000` and `pathData="M14,14 L32,32 L26,44 L10,28 Z"`.
- White filled 24 dp Material glyph in a group `translate 9,9` `scale 1.25`.
- Ship three vectors in `core/base/src/main/res/drawable/`:
  `ic_app_<slug>_full.xml` (48 dp tile), `ic_app_<slug>_fg.xml` (108 dp white
  glyph), `ic_glyph_<slug>.xml` (24 dp). Same `pathData` on the glyph.
- Register `TelosAppIcons`, `VirtualAppAppearance.glyph` (fg, never `_full` as
  a notification small icon), labels, deep link, manifest `android:icon`, Store
  catalog, user-guide and this catalog, in the same change.
- No gloss, gradients, brand logos, baked squircles, or Material Icons
  Extended. Honor a user-selected icon pack on launcher surfaces.

## Mandatory Feature Reuse & Built-in Capabilities Catalog (All Coding Agents)

Every AI coding agent (Claude, Codex, Copilot, Cursor, Devin, ChatGPT, Gemini, Grok) working in this repository MUST comply with the following rule:
**NEVER write redundant or duplicate code from scratch when a built-in feature, service, or UI component already exists in Telos.** When implementing new requirements or capabilities, agents MUST inspect this index, reuse existing implementations via Koin DI / KMP interfaces, or extend and improve the built-in feature.

### Comprehensive Telos Feature & Module Index

1. **Search & Navigation (`:services:search`, `:core:base`, `:app:ui`)**:
   - Tiered match ranking (exact > prefix > substring > fuzzy search across apps, files, contacts, calendar, notes, web, actions).
   - 4 Cyber-Tech App Drawer animation styles (Classic Slide, Cyber-Matrix Reveal, Holo-Portal Expansion, Command Deck HUD) with live demo preview.
   - Android desktop / Dex-style windowing (`:services:desktop-mode`). The JVM `:desktop-linux` module and desktop binary CI are retired.

2. **Phone & Communications (`:services:comms`, `:data:contacts`)**:
   - Telos Phone: Dialer, recents, contacts, dual SIM support, call recording (VOICE_CALL, silence retry, Shizuku/root CAPTURE_AUDIO_OUTPUT), call screening (prefix/regex/outgoing, max priority), SIP.
   - Telos Messages: Default SMS/MMS conversations, scheduled messaging, spam repository.

3. **File Management & Storage (`:data:files`, `:libs:webdav`, `:libs:nextcloud`, `:libs:owncloud`)**:
   - Telos Files: Local/USB/remote storage, ISO/ZIP navigation, RAW/HEIC/HEVC previews, SMB by name/IP, archives, Cryptomator vaults, SSH keygen, Shizuku storage access, cross-storage search, direct network audio/video streaming.

4. **Media Suite (`:services:music`, `:services:feed`, `:app:ui`)**:
   - Telos Media: Central hub for Music, Radio, YouTube Music, local Video, YouTube, TV, and Stremio Fork. Features Listen/Watch/Live tabs, source chip memory, unified mini player, brightness/volume gesture rails.
   - Telos TV: Live IPTV channels (iptv-org), M3U import, playlist failover, Greek EPG & playlists, background playback, reconnecting & TV static effects.
   - Stremio Fork: Add-on manager & protocol client, stream discovery (web, torrent, YouTube), subtitles, Trakt watch sync, library/continue watching.
   - Telos Music & Video & Radio: Local library, artwork-tinted Now Playing, scrobbling, lyrics, tag editor, stream recording, Media3 + NextLib FFmpeg decoders (AC3, DTS, TrueHD).

5. **Network, Firewall & Tor (`:services:network`)**:
   - Telos Network: Rethink DNS VPN firewall engine, NextDNS profile analytics, allow/deny lists, DNS rewrites, Android system Private DNS via Shizuku, per-app/connection-type firewall, WireGuard per app, LibreSpeed network test.
   - Centralized Tor Service (`TorController`): Manages global Guardian Project Tor Android daemon (`org.torproject.jni.TorService`) with SOCKS5 & DNS proxy routing. Embedded modules (like Aether/Amethyst) MUST reuse `TorController` via `TorBackendBridge` instead of spinning separate native Arti instances.

6. **Store, App Management & Smart Freeze (`:services:store`, `:services:freeze`, `:services:app-management`)**:
   - Telos Store: GitHub, F-Droid & Play Store app manager. Unfreeze & update pipeline.
   - Smart Freeze: Shizuku, root, Device Owner, and Island app freezing/hiding directly from launcher home screen.
   - ART Optimizer: Background compilation / profile optimization via Shizuku/root.

7. **Tools & Virtual Apps**:
   - Ermis (`:services:comms`): Native IMAP/SMTP email client with verified TLS, offline HTML rendering, folder management, Cc/Bcc, attachment support.
   - Telos Calendar (`:data:calendar`), Calculator (`:data:calculator`), Viewer (Photos & Documents), Camera (`:data:locations`), Voice Recorder, Notes, Screenshot & Screen Recorder, Keyboard (`:core:compat`).
   - Telos System (`:app:ui/system`): System HUD (CPU, RAM, IP addresses, processes, saved Wi-Fi, AppOps, tweaks, Privacy Shield, screen-off battery governor, built-in Shizuku server).

8. **Cyber-Tech UI Design System (`app/ui/.../component`)**:
   - `Modifier.telosTechCard(...)` / `telosTechSurface(...)` for neon border glass cards.
   - `TelosTechPill` for capsule tabs and mode choices.
   - `TelosDotMatrixText` and `CyberGauges` / `TelosRadialGauge` for telemetry HUDs and metrics.
   - `TelosCommandHud` / `TelosHudIcon` for search, filter strips, and bulk action HUDs.
   - `virtualAppPopup()` for opaque popups over glass.

### Delivery gates

- Implement and verify behavior in code, not only in screenshots or prose. Do not mark tasks complete without a passing build and relevant tests or an explicit explanation of what could not be tested.
- Preserve existing launcher functionality and avoid unrelated UI changes.
- Submit changes in a PR; do not merge or release unless explicitly instructed.

## Mandatory UI design for all AI coding agents

Before modifying virtual apps, Dialer, icons or app surfaces, read `docs/ICON_DESIGN.md` and `docs/docs/developer-guide/rondo-icons.md` and comply with their acceptance criteria. A new virtual app always includes the three Rondo drawables in the same change. Dialer must show a large contact photo (Google Phone-inspired prominence, no copied proprietary assets) on incoming, outgoing and active calls; provide initials fallback, responsive layout, safe controls, large-text accessibility and tests. Keep user-selected icon packs and custom icons on launcher-controlled surfaces. Update translations, README and docs with implemented changes. Never claim completion without build and visual QA.

## UI consistency and adaptation (mandatory)

Read [the adaptive UI contract](docs/docs/developer-guide/adaptive-ui.md) before UI changes and
keep [validation evidence](docs/docs/developer-guide/ui-validation.md) accurate.

- Reuse `LauncherTheme` semantic colors/typography/shapes, `UiSpacing`, shared preference/search/
  navigation components and `LauncherCard` composited foregrounds. Preserve explicit theme,
  transparency and wallpaper-readability settings; do not introduce an independent palette.
- Decide layout from actual available width **and height**, after padding/insets; use
  `AdaptiveLayoutPolicy` for existing shared space decisions. Never infer content fit from
  orientation, screen/device class or system display metrics alone.
- Never clamp/replace system fontScale or shrink essential text to fit. Let text wrap and heights
  grow; reduce columns, collapse panes or scroll. Keep important values/actions reachable.
- Apply/consume Scaffold, cutout/system-bar and IME insets once. Maintain 48dp targets, labeled
  toggle/tab semantics, disabled behavior and non-color-only state. Keep navigation/drafts/scroll
  in existing saveable state/ViewModels across layout changes; do not reset them on resize.
- Validate compact/medium/expanded and short landscape at font 0.85 (where supported), 1.0, 1.3,
  2.0 plus enlarged display size, both themes, wallpaper contrast and IME. Add behavioral regression
  coverage for changed policies/components. Record commands, commit, screenshots and untested
  states. Compilation/previews/static tests are not device or visual verification; do not label
  an unreviewed screen or the entire UI phase complete.

- Keep min-SDK compatibility explicit: use existing AndroidX compat calls or SDK guards, never
  suppress a real NewApi failure. Do not let JDK 21 collection inference introduce SequencedMap
  into Android paths that support older APIs. CI screenshots must survive test-APK uninstall;
  follow the documented MediaStore collection pattern and verify artifact retrieval.

Locale gender variants inherit their base language. Do not fill a feminine or
masculine resource directory with English copies of already translated base
strings; keep only actual variant-specific translations and let Android inherit.

Notification identity is separate from Recents metadata. Use VirtualAppAppearance
for built-in notification glyphs and large icons. Media3 providers must explicitly
set their small icon after build(); retain station/album/video artwork. Never use
a colored full app tile as a status-bar small icon (Android masks it). Notification
content intents must open the relevant virtual-app route, not the launcher home.

Launcher typography stores lineHeight in em. Never call Density.toDp() on an
arbitrary TextUnit: it only accepts sp. For header/toolbar sizing, measure text
with the actual TextStyle and font scale; cover em, sp and unspecified heights in
Settings regression tests, including the real MainSettingsScreen.
