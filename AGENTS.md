# AGENTS.md

**Single source of truth for every AI coding agent.** Do not add parallel instruction files
(`CLAUDE.md`, `GEMINI.md`, `.cursorrules`, `*-instructions.md`, …). The files in `.artifacts/agents/` below are parts of this one.

## Read only what the task needs

| Your change touches | Also read |
| --- | --- |
| UI, theme, icons, strings, app locks | `.artifacts/agents/ui.md` |
| Performance, background work, persistence, playback, updates | `.artifacts/agents/runtime.md` |
| Gradle, dependencies, flavors, permissions, Store/updater code, security alerts, merge or release | `.artifacts/agents/build.md` |
| New feature (check for reuse first), architecture, docs, Python tooling | `.artifacts/agents/reference.md` |

Do not read the others. Screens are moving from `:app:ui` to `:feature:*` modules: trust `settings.gradle.kts` over older paths in docs, and compile `:app:ui` too after changing a feature module.

## Project & Target Platform

Telos — a search-focused, free and open source Android launcher (`package de.mm20.launcher2`). Kotlin/Gradle multi-module Android project. Licensed under GPL-3.0, except `plugins/sdk` and `core/shared` which are Apache-2.0. Telos is a fork maintaining plugin compatibility.

The Android launcher is the primary product. Desktop targets are supported again as separate companion projects:

| Target | Path | Workflow |
| --- | --- | --- |
| Android VM (Windows, macOS, Linux) | `tools/telos-android-vm/` | `build-desktop-vm.yml` (`build-windows-vm.yml` only forwards to it) |
| Native Linux desktop environment | `tools/telos-linux-de/` | `build-linux-de.yml` |

Keep desktop changes scoped to these paths, and never let a desktop build block or delay an Android APK release.

## Workflow

1. `git fetch origin`. Stay on the assigned PR branch if there is one; otherwise branch from `origin/main`. Check open PRs that touch the same files. Fetch again and sync before pushing. Open critical/high security alerts come before unrelated features (see `build.md`).
2. Locate with `python3 tools/ai-cli.py locate <feature>`. Use `grep` and bounded reads; never scan the tree or read large files whole.
3. Reuse existing code before writing new code. Make the smallest change that solves the task; keep working features intact.
4. Fix the cause, not the symptom. For a bug, add a test that fails without the fix when the module can be tested.
5. Verify before pushing:
   - Compile every module you edited: `compileDefaultDebugKotlin` (modules with flavors, e.g. Compose ones), `compileDebugKotlin` (flavorless Android libraries), `compileKotlin` (JVM).
   - Run existing tests, e.g. `./gradlew :app:ui:testDefaultDebugUnitTest`.
   - `python3 tools/validation/check-koin-graph.py`, `check-diff-safety.py`, and `check-ui-contract.py` for UI.
   - No Android SDK: run the Python checks and write `UNVERIFIED: no Android SDK in sandbox` in the PR.
6. PR title uses a type accepted by `.github/workflows/semantic-pr-title.yml` (`feat`, `fix`, `perf`, `docs`, `ci`, `chore`, `refactor`, `test`, `build`, `style`, `revert`).
7. After pushing, read the checks and the review bots (including `Sourcery review`, wait up to 5 minutes) and fix failures from their logs. A red check is not done. Never disable or skip a test to get green.
8. Never merge or release unless the user asks.

## Hard guardrails

1. **Namespace & SDK Coordinate Lock:** Never rename `package de.mm20.launcher2`, ContentProvider authorities, or published Maven coordinates (`de.mm20.launcher2:plugin-sdk`).
2. **Scoped PRs:** Keep each change tightly scoped to the requested feature or bugfix. Never mix speculative Gradle wrapper bumps, library upgrades, or sweeping reformatting into unrelated feature/bugfix PRs.
3. **Secure-by-Default Android Coding Rules:**
   - **Intents:** Always use `PendingIntent.FLAG_IMMUTABLE` unless system mutation is strictly required. Implicit intents wrapping `PendingIntent` trigger CodeQL `java/android/implicit-pendingintents` alerts.
   - **Zip Slip:** Always validate extracted archive entries (Zip/Tar) with canonical path bounds checks (`!outPath.startsWith(targetDirCanonicalPath)` -> abort) to prevent `java/zipslip` directory traversal alerts.
   - **Networking:** Always use HTTPS. Cleartext `http://` in production code triggers `java/cleartext-storage-shared-prefs` or similar CodeQL alerts.
4. **Koin Runtime DI Safety:** Any constructor parameter modification in a Koin-wired class MUST immediately update its corresponding module definition in `Module.kt`. Koin resolves dependencies at runtime in `LauncherApplication.onCreate()`, so constructor mismatches cause instant application startup crashes.
5. **Room Database Safety (`:data:database`):** Never modify existing `Migration` classes or enable `fallbackToDestructiveMigration()`. Every entity schema change requires bumping the database version, providing an explicit `Migration`, and committing the updated Room schema JSON.
6. **Versions are bumped by CI:** Do not edit `version.properties` or run `tools/release-bump.py` in a PR; the `Auto Release Bump` workflow does it on `main`. Bumping in a PR causes merge conflicts between agents.
7. **Zero Open Security & Quality Alerts Gate:** Never merge a PR to `main` or publish a release while open Code Scanning/Quality, Secret Scanning, or Dependabot alerts exist on GitHub.
8. **English Response Rule:** Always respond strictly in English across all user messages to minimize token usage for every AI coding agent.

## File map (start here)

| Area | Open |
| --- | --- |
| Locate any feature | `python3 tools/ai-cli.py locate <name>` then `.artifacts/CONTEXT_MAP.json` |
| Home / search / dock | `app/ui/.../launcher/` |
| Weather | `data/weather/`, `feature/weather/` |
| Camera, Fit, Notes, Calculator screens | `feature/<name>/` |
| Shared theme, gauges, UI parts | `feature/ui-common/` |
| Files / thumbs | `data/files/`, `app/ui/.../files/` |
| Calculator | `data/calculator/CalculatorExpression.kt` (EvalEx) |
| Island overlay | `app/ui/.../islandoverlay/` |
| System hub | `app/ui/.../system/SystemDashboardScreen.kt` |
| Shizuku / freeze | `libs/shizuku-next/`, `services/freeze/` |
| Network / Tor | `services/network/` |
| DI | module `Module.kt` next to the class |
| Strings | `core/i18n/src/main/res/values/` then `values-el` |
| Invariants | `.artifacts/SUBSYSTEM_INVARIANTS.md` |

- Reusable parts: `.artifacts/COMPONENT_REGISTRY.md`. Subsystem/OEM quirks: `.artifacts/SUBSYSTEM_INVARIANTS.md`.
- Open work: `.artifacts/SESSION_TRACKER.md`; record only durable decisions and blockers, briefly.

## Always

- Translate every new string into all supported languages (Greek first after English); see `.artifacts/agents/ui.md`.
- Update `readme.md` and `docs/` in the same change when behaviour changes; never document what is not implemented.
- Record lessons at the lowest level: test plus `// INVARIANT:` comment, then `SUBSYSTEM_INVARIANTS.md`; only repo-wide rules belong here.
- Licences: contributions are GPL-3.0-or-later (`plugins/sdk` and `core/shared`: Apache-2.0). Discuss big new features in an issue first.
