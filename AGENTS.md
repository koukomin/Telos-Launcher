# AGENTS.md

**Single source of truth for every AI coding agent** working in this repository.

Read this file only. Do not create or keep parallel instruction files
(`CLAUDE.md`, `.github/copilot-instructions.md`, `GEMINI.md`, `.cursorrules`,
`.cursor/rules/`, `CODEX.md`, `.windsurfrules`, Aider rule files, or extra
`*-instructions.md`). Put every shared rule here so all agents stay in sync.

## Find the instructions for your change

Start with the feature entry point and verification command from
`python3 tools/ai-cli.py locate <feature>`. Specialist rules stay in this file.

- [Hard Guardrails (Never Violate)](#hard-guardrails-never-violate)
- Build or dependency changes: [Gradle & library versioning](#gradle--library-versioning) and [Pre-Merge & Pre-Release Security & Quality Gate](#pre-merge--pre-release-security--quality-gate).
- UI or launcher changes: [UI design rules for every agent](#ui-design-rules-for-every-agent), [Performance, memory and APK size rules](#performance-memory-and-apk-size-rules), [Translations](#translations), and [Per-App & Per-Tab Password Protection](#per-app--per-tab-password-protection).
- Navigation or persistence: [Restart and update continuity](#restart-and-update-continuity).
- User-facing changes: [Documentation](#documentation) and [Keeping README, docs and Pages up to date](#keeping-readme-docs-and-pages-up-to-date).
- Knowledge retention: [3-Tier Bugfix Knowledge Retention Rule](#3-tier-bugfix-knowledge-retention-rule).
- Open leftover work: [Open leftover work](#open-leftover-work).

## Project & Target Platform

Telos — a search-focused, free and open source Android launcher (`package de.mm20.launcher2`). Kotlin/Gradle multi-module Android project. Licensed under GPL-3.0, except `plugins/sdk` and `core/shared` which are Apache-2.0. Telos is a fork maintaining plugin compatibility.

The Android launcher is the primary product. Desktop targets are supported again as separate companion projects:

| Target | Path | Workflow |
| --- | --- | --- |
| Android VM (Windows, macOS, Linux) | `tools/telos-android-vm/` | `build-desktop-vm.yml` (`build-windows-vm.yml` only forwards to it) |
| Native Linux desktop environment | `tools/telos-linux-de/` | `build-linux-de.yml` |

Keep desktop changes scoped to these paths, and never let a desktop build block or delay an Android APK release.

## Hard Guardrails (Never Violate)

1. **Namespace & SDK Coordinate Lock:** Never rename `package de.mm20.launcher2`, ContentProvider authorities, or published Maven coordinates (`de.mm20.launcher2:plugin-sdk`).
2. **Scoped PRs:** Keep each change tightly scoped to the requested feature or bugfix. Never mix speculative Gradle wrapper bumps, library upgrades, or sweeping reformatting into unrelated feature/bugfix PRs.
3. **Secure-by-Default Android Coding Rules:**
   - **Intents:** Always use `PendingIntent.FLAG_IMMUTABLE` unless system mutation is strictly required. Implicit intents wrapping `PendingIntent` trigger CodeQL `java/android/implicit-pendingintents` alerts.
   - **Zip Slip:** Always validate extracted archive entries (Zip/Tar) with canonical path bounds checks (`!outPath.startsWith(targetDirCanonicalPath)` -> abort) to prevent `java/zipslip` directory traversal alerts.
   - **Networking:** Always use HTTPS. Cleartext `http://` in production code triggers `java/cleartext-storage-shared-prefs` or similar CodeQL alerts.
4. **Koin Runtime DI Safety:** Any constructor parameter modification in a Koin-wired class MUST immediately update its corresponding module definition in `Module.kt`. Koin resolves dependencies at runtime in `LauncherApplication.onCreate()`, so constructor mismatches cause instant application startup crashes.
5. **Room Database Safety (`:data:database`):** Never modify existing `Migration` classes or enable `fallbackToDestructiveMigration()`. Every entity schema change requires bumping the database version, providing an explicit `Migration`, and committing the updated Room schema JSON.
6. **Release Metadata & Fastlane Changelogs:** Updating `versionName` or `versionCode` in `version.properties` ALWAYS requires matching Fastlane changelog files in `fastlane/metadata/android/*/changelogs/<versionCode>.txt`. After completing any user-facing feature or bugfix, run `python3 tools/release-bump.py` to bump the release and update metadata automatically.
7. **Zero Open Security & Quality Alerts Gate:** Never merge a PR to `main` or publish a release while open Code Scanning/Quality, Secret Scanning, or Dependabot alerts exist on GitHub.
8. **English Response Rule:** Always respond strictly in English across all user messages to minimize token usage for every AI coding agent.

## Working in this repository

## File map (open 1–2 files, then stop)

| Area | Open |
| --- | --- |
| Locate any feature | `python3 tools/ai-cli.py locate <name>` then `.artifacts/CONTEXT_MAP.json` |
| Home / search / dock | `app/ui/.../launcher/` |
| Weather | `data/weather/`, `app/ui/.../weather/`, `app/ui/.../widgets/weather/` |
| Files / thumbs | `data/files/`, `app/ui/.../files/` |
| Calculator | `data/calculator/CalculatorExpression.kt` (EvalEx) |
| Island overlay | `app/ui/.../islandoverlay/` |
| System hub | `app/ui/.../system/SystemDashboardScreen.kt` |
| Shizuku / freeze | `libs/shizuku-next/`, `services/freeze/` |
| Network / Tor | `services/network/` |
| DI | module `Module.kt` next to the class |
| Strings | `core/i18n/src/main/res/values/` then `values-el` |
| Invariants | `.artifacts/SUBSYSTEM_INVARIANTS.md` |

Do not scan the whole tree. Prefer `grep` + bounded reads.

- Use `.artifacts/CONTEXT_MAP.json` to locate the feature and its entry points. Read `.artifacts/COMPONENT_REGISTRY.md` when looking for existing reusable behavior. Read `.artifacts/SUBSYSTEM_INVARIANTS.md` for subsystem and OEM-specific edge cases.
- Keep each change scoped to the affected flow. Record durable decisions or known blockers in `.artifacts/SESSION_TRACKER.md`.
- Extract shared behavior when there are concrete callers with matching semantics. Migrate the callers and remove the replaced implementation in the same change. Split files along responsibilities.
- Validate affected modules and existing entry points. For persisted data, check compatibility with existing values and schemas.
- **Cloud/Sandbox Agents Without Android SDK Access:** If Gradle or the Android SDK is unavailable in your execution environment, run static guardrails `python3 tools/validation/check-koin-graph.py` + `python3 tools/validation/check-diff-safety.py`, and explicitly mark `UNVERIFIED: no Android SDK in sandbox` in your PR summary if Gradle could not be executed.
- **Parallel Agent Synchronization Rule:** Always run `git fetch origin main release` and check `git log origin/main..HEAD` / `git status` before committing or pushing to ensure local tree remains 100% synchronized with concurrent cloud/agent pushes (ChatGPT / Devin / Grok / Copilot).
- **Token Efficiency & Fast Verification:** Prefer targeted `grep` / symbol lookup and bounded line reads (`startLine`/`endLine`) over reading huge files (>500 lines) in full. Prefer module-scoped compile/test tasks (e.g., `./gradlew :<module>:compileDefaultDebugKotlin` or `./gradlew :<module>:test`) during iterative edits; reserve full `./gradlew assembleDefaultDebug` for final pre-commit verification or manifest/resource/DI/packaging changes. Keep prompts concise and avoid repeating rules already stated in `AGENTS.md`.
- Use scheduled upstream and dependency checks to identify maintenance work. Review upgrades separately unless the task depends on them.

## Gradle & library versioning

1. **Do NOT upgrade the Gradle wrapper or `gradle/libs.versions.toml` during feature or bugfix tasks** unless explicitly requested or required to resolve a blocking CVE.
2. During dedicated build-maintenance tasks, prefer the newest stable Gradle wrapper (Gradle 10 when published; until then newest 9.x) and the newest stable catalog pins in `gradle/libs.versions.toml`. Prefer `tasks.register<Type>("name")` over `by tasks.registering(...)`.
3. **Keep the last version that builds if the newest one fails.** If the latest Gradle, AGP, Compose, KSP, or an included-build library (AppOps, Nextlib) cannot resolve, compile, or pass tests, **do not leave the tree broken**. Revert or pin that artifact to the last known-good version, write the failure and pin in `.artifacts/SESSION_TRACKER.md`, and continue using the working pin until a follow-up change lands the upgrade.

## Pre-Merge & Pre-Release Security & Quality Gate

Every coding agent must treat open GitHub Dependabot alerts, Code Scanning, and Secret Scanning alerts as mandatory work to do, not optional reading. During scoped feature/bugfix coding, if GitHub security API calls fail due to sandbox or 403 permissions, continue local coding cleanly. Before PR merge or release tag/workflow execution, the Security & Quality Gate is mandatory.

Run `python3 tools/validation/check_github_security_gate.py` to audit all 3 security categories:

1. **Code Scanning & Quality Alerts:** `/repos/koukomin/Telos-Launcher/code-scanning/alerts?state=open` — fix all open CodeQL, static analysis, security, and code quality findings.
2. **Secret Scanning Alerts:** `/repos/koukomin/Telos-Launcher/secret-scanning/alerts?state=open` — if any credential, key, or secret is flagged, abort immediately, purge from code and history, and rotate the secret. Never log or print secret strings.
3. **Dependabot Alerts:** `/repos/koukomin/Telos-Launcher/dependabot/alerts?state=open` — fix ordered `CRITICAL -> HIGH -> MODERATE -> LOW`. CRITICAL and HIGH go before unrelated feature work. Direct versions in `gradle/libs.versions.toml` can be patched while transitives are pinned in the root `allprojects { configurations.configureEach { resolutionStrategy.eachDependency { … } } }` block, including root Dokka generator/publication resolvers, keeping Bouncy Castle / Jackson / Guava / jsoup on one version. App modules that still `useVersion` Bouncy Castle must use `libs.versions.bouncycastle`. Run `./gradlew -I tools/validation/security-dependencies.init.gradle verifyDokkaSecurityDependencies --no-configuration-cache` before submitting the dependency graph.
   - Docs site (`docs/package.json`): bump VitePress/Vue and `overrides` for vite, esbuild, postcss, nanoid, rollup, immutable, then regenerate `docs/package-lock.json`. Run `npm audit` in `docs/` until remaining issues are explained.
   - Do not dismiss an alert without writing why it is a false positive. Do not upgrade a GPL-incompatible library.
   - Update `readme.md`, `docs/docs/developer-guide/dependabot.md`, and `THIRD_PARTY_NOTICES.md` when a library version or license changes.

## Build & common commands

- Build environment: JDK 21 toolchain (see `gradle/gradle-daemon-jvm.properties`). Gradle version is whatever the wrapper currently ships (see `gradle/wrapper/gradle-wrapper.properties`); prefer the newest stable, keep the last working pin if a bump breaks the Android build.
- Build variants are a combination of a build type (`debug`, `release`, `nightly`) and a product flavor (`default`, `fdroid`), e.g. `assembleDefaultDebug`, `assembleFdroidRelease`.
- Build a debug APK: `./gradlew assembleDefaultDebug`
- Install to a connected device/emulator: `./gradlew installDefaultDebug`
- **Verification Rule:** Note that `./gradlew :module:test` returns `NO-SOURCE` on untested modules (including `:app:ui`). When modifying `:app:ui` or untested modules, run `./gradlew :app:ui:compileDefaultDebugKotlin` or `./gradlew assembleDefaultDebug`. Run `./gradlew assembleFdroidDebug` when touching dependencies, flavors, permissions, or store/updater code.
- Run all unit tests: `./gradlew test`
- Run tests for a single module: `./gradlew :core:base:test` (module paths mirror the directory structure, e.g. `:data:locations:test`)
- Run a single test class: `./gradlew :core:base:test --tests "de.mm20.launcher2.OpeningScheduleTest"`
- Lint is non-fatal (`lint.abortOnError = false` in `app/app/build.gradle.kts`).
- Unit tests exist in `core/ktx`, `core/base`, `data/locations`, `services/comms`, `services/store` and `data/store`; most other modules have no test suite.
- CI (`.github/workflows/build-nightly.yml`) builds `assembleDefaultNightly` nightly.
- Automated Daily Dependency Check: Scheduled GitHub Action (`.github/workflows/daily-dependency-check.yml`) executes daily at 06:00 UTC and updates `.github/daily-dependency-check.json`. That stamp is not the vulnerability list.
- Automated pre-push AI audit: `python3 tools/ai-cli.py audit` or `python3 tools/validation/ai-audit.py`.

## Architecture

The codebase is split into ~4 dozen Gradle modules under four top-level groups, from highest to lowest level:

- **`:app`** — `:app:app` is almost empty, just the `Application` class (`LauncherApplication`, in `app/app/src/main/java/de/mm20/launcher2/LauncherApplication.kt`). `:app:ui` contains almost the entire UI and is the only module using Jetpack Compose.
- **`:services`** — higher-level business-logic APIs, one module per feature area (`:search`, `:icons`, `:widgets`, `:favorites`, `:tags`, `:badges`, `:music`, `:accounts`, `:backup`, `:plugins`, `:global-actions`, `:feed`, `:store`, `:freeze`, `:app-management`).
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

## Python tooling (do not scatter scripts)

Keep Python under `tools/` (and `docs/scripts/` / `.github/scripts/` for docs/CI only). Supported trees: `tools/i18n/`, `tools/translations/`, `tools/validation/`, `tools/performance/`, plus release helpers `tools/release-*.py`. **Do not** leave one-shot `patch_*.py` / `fix_*.py` in the repository root — edit sources directly or add a maintained tool under `tools/` with a README.

## 3-Tier Bugfix Knowledge Retention Rule

Do NOT append class-level bugfixes or narrow implementation notes to `AGENTS.md`. Place every new guardrail at the lowest tier that enforces it:

- **Tier 1 (Class or logic invariant):** Add a unit test + concise `// INVARIANT:` KDoc in the Kotlin source file above the relevant class or function.
- **Tier 2 (Subsystem or OEM quirk):** Record in `.artifacts/SUBSYSTEM_INVARIANTS.md` (or `docs/docs/developer-guide/`) and link in `.artifacts/CONTEXT_MAP.json`.
- **Tier 3 (Repo-wide build, CI, architecture, or release failure):** Record in `AGENTS.md`.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6a771a88200ba836430b1964ec0c35458a696e61dd0a01e9b28218876960ab88 -->

  - Native UI CI runs library tests inside the instrumentation APK. Tests that need the installed launcher must run with it installed and require results without skips. Fetch pinned OCR assets on the CI runner and keep them in the test APK only; the emulator's DNS is not part of OCR validation.

<!-- /coderabbit-ai-generated:v1 -->

## Open leftover work

Active tasks, uncompleted items, and session logs are tracked in `.artifacts/SESSION_TRACKER.md`. Treat `.artifacts/SESSION_TRACKER.md` as the canonical living TODO list.

## Documentation

Docs live in `docs/` (a VitePress site, published as GitHub Pages at https://koukomin.github.io/Telos-Launcher/ and historically at https://telos.mm20.de). Every user-visible or architectural change must update, **in the same change**:

- `readme.md` (feature lists, based-on table, status text);
- the matching pages under `docs/docs/` (user guide and developer guide);
- `THIRD_PARTY_NOTICES.md` when a library or license changes.

Check `docs/docs/developer-guide/` before structural changes. Do not describe anything that is not implemented.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a6536511a1ec001bc25b98bb0c1292046c43d2907148e9abf3b86e3f4df2ebcc -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:46d9e6f3eaccdd9f4a8beb9f4263d2b14d179b77bd91eae90702f7fa0f005cc2 -->

## UI design rules for every agent

Across Telos apps, reserve title space at 320dp and 2x font scale. Keep icons in dp with 48dp targets. Move excess actions to scrollable overflow menus, allow labels to wrap and keep toolbar counts and status lines on one line with accessible full labels. Check Greek in portrait and short landscape.


The image-first Telos Viewer uses rounded floating controls over the open photo as an authorized exception to the general Cyber-Tech bar style. On Android 12+ the photo toolbar may blur a small local copy of the displayed still; use an opaque, theme-paired fallback on older Android and for video. Keep labels readable, minimum 48dp touch targets, all actions reachable by scrolling and system insets applied once. Test large text, portrait, short landscape and tablet layouts; do not claim device verification from compilation.

<!-- /coderabbit-ai-generated:v1 -->

Settings across Telos use the shared preference cards and the active theme. Show the current choice under each language or list setting; give every option a readable, localized label and a reachable selection dialog. At large font scales and narrow widths, wrap labels, stack controls and scroll content instead of clipping or shrinking text. Keep destructive actions accurate and functional. Verify phone portrait, short landscape and tablet windows, including 2× text and TalkBack; compilation alone is not visual evidence.

<!-- /coderabbit-ai-generated:v1 -->

1. **Always build UI for new features (Mandatory):** Every new feature, engine, or system capability added by any agent MUST include a corresponding, functional, and user-facing UI interface (Settings toggle, status card, preference category, or control panel) whenever applicable. Never leave a feature as a silent background capability without explicit user control, configuration, or status feedback in the UI.
2. **Follow Cyber-Tech design language:** Use existing UI components (`.telosTechCard`, `TelosCyber.NeonCyan`, `PreferenceCategory`, `SwitchPreference`, `TextPreference`, `ShapedLauncherIcon`) so new UI elements blend seamlessly with the launcher's glass/HUD aesthetics.
3. **Mandatory Crash Protection & Error Isolation:** Every Telos application and module (Telos Media, Radio, TV, YouTube, Stremio, Weather, Akou, Files, Network, etc.) MUST implement defensive crash protection. Wrap all external IPC, network calls, media player initialization, stream extraction, and database reads in `runCatching { ... }` or `try-catch` blocks with safe fallback states. Never allow a stream failure, missing artwork, corrupted cache, or OEM audio/media exception to crash the launcher or SystemUI.
4. **Preserve Working Features & Prevent Regressions (Mandatory):** All AI coding agents must be extremely careful to preserve existing working features and behaviors in Telos Launcher. Never break, regress, or accidentally delete features or settings that worked in previous versions unless the user explicitly requested their removal. Always verify that edits maintain compatibility with all existing flows.
5. **Mandatory High-Contrast Text on Selected Pills/Chips:** When rendering selectable pills, chips, or tab buttons (`TelosTechPill`, `FilterChip`, `Surface`), text color MUST ALWAYS have high contrast against the pill container background color. Never render white text on a light/bright neon pill background (e.g. AMOLED theme white-on-white bug). If the selected container color is light or bright neon (`NeonCyan`, `NeonGreen`, `NeonYellow`, `White`), the text color MUST be dark (`Color.Black` or dark `onPrimary`).
6. **Launcher tiles follow `IconShape`:** Virtual apps load `TelosAppIcons.foreground` plus a color plate via `VirtualAppIcon.adaptive`/`tile`. Do not put `_full` candy discs on the home/drawer/search grid. `_full` is the Store/catalog brand tile. Labels wrap or ellipsize; do not rotate text 90° to fit. Home remains a search-focused stack. Foldables use measured width/height plus `AdaptiveLayoutPolicy.hingeHorizontalPadding` / extra cutout clearance — not a Pixel cell grid or `:core:devicepose`.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2f458803326a2dc31c3d09b3669b08ba78b97b4f16f0462f4c7de42af33dfc35 -->

Cybertech borders must animate their colors along the actual fixed shape; never rotate the outline or clip its corners. Respect the selected border effect and reduced-motion preference. Test wide and compact cards, rounded corners and multiple animation phases.

Read `docs/docs/developer-guide/virtual-app-surfaces.md` before changing launcher,

<!-- /coderabbit-ai-generated:v1 -->
widget or Telos app chrome. Preserve the shared static/video wallpaper blur and
single root backing. Only root background/surface roles may be transparent;
`surfaceContainer` must retain an opaque tonal color for popup menus. Navigation
drawers explicitly use that container so underlying text cannot show through.
Never use a cleared `surface` as an icon foreground: use paired Material roles
(e.g. primaryContainer/onPrimaryContainer) for playback controls, including TV.
Home clock, resting transparent search and dock page dots have no extra plate.
Files workspace tabs get their own horizontally scrolling row, with actions in a
separate row; preserve user font scale and minimum touch targets.

Dialer Recents search shows live call matches first and matching contacts afterwards in one lazy
list, retaining hidden-contact rules and call confirmation. Reuse translated
labels. Verify bright/dark wallpaper, video wallpaper, Greek text, large fonts,
narrow screens, menu/drawer overlays and playing/paused states. Clearly state
when build or device validation could not be performed.

## Contributing conventions

- For bug fixes and smaller enhancements, PRs can be sent directly.
- For bigger new features, an issue should be opened first to discuss design before implementation.
- All contributed code must be GPL-3.0-or-later licensed (except contributions to `plugins/sdk` / `core/shared`, which are Apache-2.0).

## User workflow preferences

- Add necessary UI translations for every change, for all supported languages, with Greek as the priority alongside English.
- Update README, docs and Pages source content when the behavior changes.
- Push development changes to the working PR branch. Do not merge or create a release without the user explicitly asking.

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

Every new or changed user-visible string must be translated into **all** supported languages **in the same change**. English goes in `core/i18n/src/main/res/values/` first. Greek (`values-el`) is the first locale after English. Then fill every other `values-*` folder. Never leave a language with an English fallback for a string you added. Whenever missing or un-translated strings are discovered anywhere in the repository, all AI coding agents must immediately add, translate, and link those strings across all supported locales using `tools/i18n/fill_all_translations.py` (or `extract.py`/`build.py`), keeping key definitions optimized, consistent, and fully translated without string duplication.

Supported: Greek, German, Spanish, French, Italian, Portuguese (pt, pt-BR), Russian, Turkish, Dutch, Polish, Czech, Slovak, Slovenian, Croatian, Bulgarian, Romanian, Hungarian, Danish, Swedish, Finnish, Estonian, Latvian, Lithuanian, Irish, Maltese, Ukrainian, Norwegian, Chinese (zh-CN, zh-TW), Japanese, Korean, Arabic, Hindi, Bengali.

Use `tools/i18n/` (see its README): `extract.py` for missing keys, `build.py` to write `strings_telos_translations.xml`. Keep placeholders (`%1$s`, `%d`, XML tags) unchanged.

Do not duplicate translated text. For common labels (Cancel, Save, Settings, Search, Close) reuse existing keys (`hc_cancel`, `hc_save`, `action_settings`, …) or alias with `@string/hc_cancel`. Do not add a second copy of the same English (or Greek) sentence.

## Per-App & Per-Tab Password Protection

Every Telos Virtual App (and major sub-tabs like Video and Stremio in Telos Media, Photos and Documents in Telos View) MUST provide a "Password Protection" toggle in its settings/preferences (`lockOnOpen` / `lockTab`). If no lock method (device PIN/biometrics or custom lock) is configured on the device yet, toggling the switch must direct the user to Security & App Lock settings (`SettingsLockRoute`) to set up their PIN/biometrics first.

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
own onSurface. Telos virtual app labels must remain clean in the UI (e.g. "Phone", "Network", "Store", "Files", "Fit"), while `TelosAppKeywords` retains `telos` as a search keyword so searching "Telos" lists all virtual apps. Push notifications in embedded apps must default to internal background connections without prompting for third-party UnifiedPush apps. Radio's default appearance inherits the launcher palette. Its explicit appearance
override, station bar, popups and mini players must obey the same foreground/background pairing. Full-screen camera,
video and screen-light content may intentionally own black or illuminated pixels.
Keep zoom and utility actions compact in landscape without shrinking touch targets.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e72472205db655fa5069ed3b69bd52f088c4ec61b6ab8cf5697fe2dd88a536c5 -->

Embedded subprojects must not define `app_name` or `ic_launcher` resources that collide with the launcher.

Every new virtual app must be registered in SettingsDeepLinkContract.virtualAppTaskId,

<!-- /coderabbit-ai-generated:v1 -->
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

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:4d942cdc1966cefb8203150932df8387ca048b466bb88f4c2ff13e135446e547 -->

### Virtual-app visual consistency

Apply the [virtual-app theming guidance](docs/docs/developer-guide/virtual-app-surfaces.md)
and [adaptive UI contract](docs/docs/developer-guide/adaptive-ui.md) to every built-in
app and both standalone and embedded entry points. Use shared theme tokens and
Cyber-Tech chrome to make headers, status, commands, selection and navigation
recognizable across apps. Keep content, editing, camera and playback layouts suited
to their tasks. Preserve existing features, user settings, Back priority, app locks
and drafts; adapt to measured space without shrinking text or touch targets.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ec1c084c3dfa1ed7ad028b97f94273438b18089874e1139777ed70118ada2180 -->

Keep the shared HUD Help list and its labeled actions discoverable. For recoverable
search-empty and error states, offer the appropriate clear, retry or permission action
without resetting unrelated state. Retain progress and existing alternatives.

Validate affected screens and states in light, dark and custom themes, with varied
wallpaper, larger text and compact, short landscape and expanded windows. Use the
[frame measurement protocol](docs/dev-notes/runtime-performance.md#virtual-app-frame-measurements)
for glass and animation comparisons on physical hardware. Record device evidence and
remaining gaps; a prototype, compilation or policy test does not establish visual,
functional or battery completion.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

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

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:74f7d00712ef907c7e2b743fff390d8b5837efb66d7cf316e8db676cb3b6b762 -->

### Adaptive Telos app icons (mandatory)

Follow `docs/ICON_DESIGN.md` for new and changed virtual-app icons. In launcher surfaces, use `VirtualAppIcon.adaptive` with a separate transparent foreground and an opaque background that fills the selected icon shape. Do not put a baked disc, squircle or `_full` image in the foreground. Keep glyphs within the adaptive safe zone, preserve app identity, and test circle, square and rounded-square masks. Register `TelosAppIcons.foreground` for notifications and search, `forDomain` (`_full`) for Recents and Store, and all labels, routes and resources in the same change. Honor a user-selected icon pack on launcher surfaces. `ShapedLauncherIcon` applies the user `IconShape` to the `_fg` + plate layers.

Aether/Amethyst is disabled: do not re-register `telos_aether_app`, restore `libs/amethyst`, or add Amethyst as an included build unless the user explicitly re-enables it.

## Mandatory Feature Reuse & Built-in Capabilities Catalog (All Coding Agents)

Every AI coding agent working in this repository MUST comply with the following rule:
**NEVER write redundant or duplicate code from scratch when a built-in feature, service, or UI component already exists in Telos.** When implementing new requirements or capabilities, agents MUST inspect this index, reuse existing implementations via Koin DI / KMP interfaces, or extend and improve the built-in feature.

### Comprehensive Telos Feature & Module Index

1. **Search & Navigation (`:services:search`, `:core:base`, `:app:ui`)**:
   - Tiered match ranking (exact > prefix > substring > fuzzy search across apps, files, contacts, calendar, notes, web, actions).
   - 4 Cyber-Tech App Drawer animation styles (Classic Slide, Cyber-Matrix Reveal, Holo-Portal Expansion, Command Deck HUD) with live demo preview.
   - Android desktop / Dex-style windowing (`:services:desktop-mode`). The old JVM desktop module is gone; the native Linux desktop lives in `tools/telos-linux-de/`.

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
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b7296d3658d443176c08451225d02e05a86ef63f0e9b7b6fe7eb74a3f37f2224 -->

   - Centralized Tor Service (`TorController`): Manages the Guardian Project Tor Android daemon (`org.torproject.jni.TorService`) with SOCKS5 and DNS proxy routing. Embedded modules must reuse this service rather than starting another Tor daemon.

<!-- /coderabbit-ai-generated:v1 -->
   - Review the Daily Upstream Projects Sentinel Tor report. Keep Guardian Project tor-android updates in their own PR. Include upstream security notes and verify bootstrap, reconnect, and firewall/DNS routing before merging.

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

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:986ec6aba29f6c7dbaf82f537cbcd2af77e3c2dc0b248f37bba02a9b217794d0 -->

## UI consistency and adaptation (mandatory)

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:d32fc35655b62a2a95791318fa33698153aa3bba32bdbac4e034ee34c693a30b -->

Every Telos app and its standalone and embedded entry points must remain usable with enlarged Android text, landscape, tablets and large or resizable windows. Preserve full-size essential text, controls, actions and state; reflow, wrap or scroll content rather than clipping it or reducing the user’s font scale. Check actual width and height at the active font scale, including short landscape and enlarged display size. Add regression coverage and record device or screenshot evidence for affected flows; leave untested apps and states explicitly outstanding.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1e13563d53ab5ca56ea926c81575bcdaf37fbd17a70713cf31d9ad55032fe261 -->

For every tabbed Telos virtual app, record user-selected tabs with `rememberVirtualTabHistory`. System and toolbar Back return through the actual visited sequence before leaving the current route or closing the app task. Nested routes, dialogs, selection, editing, playback and authentication retain their own Back priority; preserve drafts and saveable state across resize or rotation. Test repeated selections, nested tabs and A → B → C → Back → B → Back → A → Back → close in both standalone and embedded hosts.

For every Telos app, pair text, icons and controls with their actual composited background in light, dark and custom themes. Use semantic theme surface and on-surface colors; verify normal text contrast of at least 4.5:1 and meaningful icons and controls at least 3:1. Check selected, disabled, overlay and transparent states as well as wallpaper backgrounds; retain explicit functional dark media overlays with matching foregrounds. Add coverage for shared styling changes and record visual device evidence.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

Read [the adaptive UI contract](docs/docs/developer-guide/adaptive-ui.md) before UI changes and
keep [validation evidence](docs/docs/developer-guide/ui-validation.md) accurate.

### Unified UI & Theme Decision Table (Mandatory — Enforced by `check-ui-contract.py`)

| UI Need | Required Canonical Primitive | Never Do |
| --- | --- | --- |
| Virtual App / Hub Root | `TelosAppScaffold` (`app/ui/.../component/scaffold/TelosAppScaffold.kt`) | Raw `Scaffold` + custom header + nested `VirtualAppWindow` |
| Nested Tab / Embedded Child | Automatic via `LocalTelosChromeOwner` (`TelosAppScaffold` & `PreferenceScreen` suppress duplicate chrome) | Custom `embedInApps` booleans or rendering a 2nd header/back button inside tabs |
| Back Button Visibility & Action | `canShowTelosBackButton(...)` + `rememberTelosNavigateBack()` (`TelosChromeLocals.kt`) | `backStack.isNotEmpty()` (shows phantom back arrows on embedded Launcher pages where `size == 1`) |
| Settings Screen | `PreferenceScreen` + `TelosAppStandardSettingsSection` (`PerAppFontScalePreference` + `VirtualAppLockPreference`) | Custom settings `Scaffold`s, raw `Column` settings, or scattering lock toggles onto main tabs |
| Modal Dialog | `TelosDialog` (or `AlertDialog` with `containerColor = virtualAppPopup()`) | Raw `AlertDialog` without `containerColor = virtualAppPopup()` |
| Bottom Sheet / Dropdown | `TelosBottomSheet` (`640dp` max width, opaque) / `TelosDropdownMenu` (opaque) | Raw `ModalBottomSheet` or `DropdownMenu` without `virtualAppPopup()` |
| Package Lists & App Icons | `TelosPackageListRow` + `TelosInstalledAppIcon` / `TelosPackageIconCache` | Per-screen uncached `packageManager.getApplicationIcon()` calls |
| Responsive Sizing / Orientation | `BoxWithConstraints`, `LocalWindowInfo.current.containerSize`, `AdaptiveLayoutPolicy.isCompactHeight` / `boundedDrawerWidth` | `LocalConfiguration.current.orientation`, hardcoded `280.dp` drawers, or fixed `.height()` on text rows/bars |
| Edge-to-edge bottom chrome (selection, share/copy, destination bars) | Opaque `Surface` to the screen edge; `navigationBarsPadding()` on the **icon/label row** (`FileSelectionBar`, `AdaptiveNavigationBar`) so 48dp targets sit above the system navigation bar / gesture handle | Pin share/copy/delete icons under the navigation bar; skip bottom insets because a parent `Scaffold` used `WindowInsets(0)` |
| Library chrome at large fonts (View, Media, YouTube) | One `MediaLibraryHeader` + `TelosCommandHud` for kind/category filters (48dp icons, tooltips). Photo/album grids use `AdaptiveLayoutPolicy.thumbnailGridColumns` (min cell ~96dp, **not** scaled by font). Document/list rows compact when `compactLibraryChrome`. Photos/Documents stay destination tabs (`MediaFilterButton` / `TelosTechPill`) | A second `MediaLibraryFilters` chip row (Images/Video/GIF/PDF) under a large title card; `GridCells.Fixed(2)` 1:1 album tiles on a phone; `titleLarge` + 64dp thumbs that eat the grid at 2× text |

- Reuse `LauncherTheme` semantic colors/typography/shapes, `UiSpacing`, shared preference/search/
  navigation components and `LauncherCard` composited foregrounds. Preserve explicit theme,
  transparency and wallpaper-readability settings; do not introduce an independent palette.
- Decide layout from actual available width **and height**, after padding/insets; use
  `AdaptiveLayoutPolicy` for existing shared space decisions. Never infer content fit from
  orientation, screen/device class or system display metrics alone.
- Never clamp/replace system fontScale or shrink essential text to fit. Let text wrap and heights
  grow; reduce columns, collapse panes or scroll. Keep important values/actions reachable.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ab551707c5f3f33e9b0068018002214d64e1d9852dabfb485250d43731bdc38a -->

- Apply/consume Scaffold, cutout/system-bar and IME insets once. Maintain 48dp targets, labeled
  toggle/tab semantics, disabled behavior and non-color-only state. Keep navigation/drafts/scroll
  in existing saveable state/ViewModels across layout changes; do not reset them on resize.
- Any destination or action available by swipe must also have a visible, labeled control reachable
  with TalkBack and a keyboard or D-pad. Test it in both hosts, with RTL and nested horizontal
  lists, so gestures do not steal scrolling or hide the alternative at large text sizes.

<!-- /coderabbit-ai-generated:v1 -->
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

## 2026 UI, M3 Expressive, Adaptive & APK Size Standards (Mandatory)

All coding agents must strictly follow these repo-wide standards:

- **Zero Legacy & Deprecated APIs**:
  - Never re-add `androidx-compose-material2` or `accompanist-systemuicontroller`.
  - Never use `MaterialTheme.colorScheme.surfaceVariant` (use `surfaceContainerHigh` / `surfaceContainer*`) or `MaterialTheme.colorScheme.background` inside Virtual Apps (use `surfaceContainerLow` / `surfaceContainer` so `VirtualAppTheme` never makes surfaces unexpectedly transparent).
  - Use M3 1.6 trailing `content` lambda for `ListItem(...)` (never deprecated `headlineContent =`), prefer `TextFieldState` for new text fields, and guard `window.navigationBarColor` with `SDK_INT < 35`.
  - In Gradle 9 / AGP 9 build scripts, use `tasks.register<Type>(name)` and `directories.add/addAll` (never deprecated `by tasks.registering`, `srcDir`, or `setSrcDirs`).
- **M3 Expressive & Precision Glass Theming**:
  - Keep all 12 `*Fixed*` color roles populated in `ColorScheme.kt` and include `dark` in `systemCorePalette` `remember` keys. AMOLED Battery Saver presets must always force `darkTheme = true`.
  - Preserve `onSurfaceVariant` hierarchy in `LauncherCard` (never flatten it to solid `onSurface`) and pass all Cyber-Tech accent text through `readableTechTextColor(...)`.
  - Use `PreferenceCategory` expressive grouped cards (`20.dp` rounded + `0.75.dp` specular rim + `2.dp` gap), `TelosTechPill` spring corner-morphing (`fastSpatialSpec`), `TelosConnectedButtonGroup`, `TelosFloatingGlassToolbar`, and `tabularNumbers()` (`fontFeatureSettings = "tnum"`) on live numbers/metrics/speeds.
  - Keep `TelosTechBorder` sweeps harmonized with `MaterialTheme.colorScheme` plus a subtle top specular rim on dark cards.
- **Multi-Form-Factor, Predictive Back & Desktop UX**:
  - **Compact Single-Row Top Bars & Information Density (Mandatory)**: Every Telos virtual app top bar (`TelosAppScaffold`, `MediaLibraryHeader`, `MediaToolbarHeader`, and any custom header) MUST stay compact and single-row to maximize vertical content space, especially under large system/per-app font scales (`fontScale >= 1.2f`):
    - Use `MaterialTheme.typography.titleMedium` with `maxLines = 1, overflow = TextOverflow.Ellipsis` for top bar titles (never `titleLarge` or `maxLines = 2` in app bars).
    - Keep action icons inline on the same single row (`horizontalScroll` strip if needed) — NEVER wrap actions onto a second row below the title.
    - Keep top bar vertical padding tight (`2.dp`–`4.dp`, `heightIn(min = 44.dp..48.dp)`) and hide secondary status labels in headers when `compact` or `fontScale >= 1.3f`.
  - Switch bottom bars to `NavigationRail` on windows `>= 600.dp` (`TelosAppScaffold(navigationRail = ...)` / `CommsDashboardScreen`), use `AdaptiveLayoutPolicy.sideBySide(...)` 2-pane split layouts on wide screens (KeePass, Calendar, Messages, Store), cap single-column lists at `widthIn(max = 840.dp)`, and use `GridCells.Adaptive(...)` instead of `GridCells.Fixed(...)`.
  - Use `heightIn(min, max)` instead of hardcoded `.height(...)` on scrollable sheets/lists so short landscape windows never clip.
  - Never register an active root `BackHandler` on `TelosAppActivity` (`backStack.size == 1`) — let Android handle Android 14–17 Predictive Back-to-Home natively. Keep `density|fontScale|locale|layoutDirection` in `configChanges` for `TelosAppActivity` and `SettingsActivity`.
  - Preserve hardware keyboard shortcuts (`Esc`/`Alt+Left` back, `Ctrl+,` settings in `TelosAppScaffold`) and mouse right-click (`isSecondaryPressed`) in Desktop Mode.
- **Routing, Virtual Apps & List Performance**:
  - Never create duplicate `NavKey` route files; keep every route registered in both `SettingsActivity` and `TelosAppPageComponent`, and every `SettingsSearchRepository` route handled in `SettingsStartRoute.kt`.
  - All built-in Virtual Apps must implement `VirtualApplication` with dynamic `get()` labels (never `NullSerializer()` or eager `val` labels).
  - Never render unbounded app lists with `forEach` inside a `Column`; always use `LazyColumn` with stable `key`s and explicit empty states.
- **APK Size, R8 & On-Demand Runtimes**:
  - Keep `android.enableR8.fullMode=true`, `android.enableResourceOptimizations=true`, `android.r8.optimizedResourceShrinking=true`, and `app/ui/compose_stability.conf` enabled.
  - Never re-add broad ProGuard wildcard keeps (`androidx.compose.material.icons.**`, `org.bouncycastle.pqc.**`).
  - Keep heavy optional runtimes (`librclone.so` behind `-Ptelos.rclone=true`, Tor `geoip`/`geoip6` via `TorGeoIpManager` with 0-byte `res/raw` placeholders) out of the default APK using HTTPS + SHA-256 on-demand downloads.

## Pre-Submit Checklist

- [ ] Synchronization: Ran `git fetch origin main release` and confirmed zero remote conflicts with cloud agents.
- [ ] Scoped change: Only affected files modified.
- [ ] Koin DI: Updated `Module.kt` if constructor parameters changed.
- [ ] Room DB: Added explicit `Migration` and bumped version if DB schema changed.
- [ ] Verification: Ran `./gradlew :app:ui:compileDefaultDebugKotlin` (or `./gradlew assembleDefaultDebug` / `test`).
- [ ] Fastlane: Created `<versionCode>.txt` in `en-US` and `el-GR` if `version.properties` changed.
- [ ] KDoc Invariants: Added `// INVARIANT:` for class/logic rules (Tier 1) or `.artifacts/SUBSYSTEM_INVARIANTS.md` (Tier 2).

## Pre-Merge / Pre-Release Gate Checklist

- [ ] Security Gate: Ran `python3 tools/ai-cli.py audit --strict-security` (or `python3 tools/validation/check_github_security_gate.py`) — verified 0 open alerts.
- [ ] Dependencies: Ran `./gradlew -I tools/validation/security-dependencies.init.gradle verifyDokkaSecurityDependencies --no-configuration-cache`.
- [ ] Versioning: Verified `versionName` in `version.properties` is strictly higher than all existing releases.
- [ ] Documentation & Translations: Updated `readme.md`, `docs/`, `THIRD_PARTY_NOTICES.md`, and all `values-*` translations.

Sourcery reviews pull requests in this repository. After opening or pushing to a pull request, wait for the `Sourcery review` check to finish, read its summary, and follow the `<agent_instructions>` in it. If no `Sourcery review` check appears within 5 minutes, carry on without it.
