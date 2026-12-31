# Build, dependencies, security gate and release

Part of `AGENTS.md`; binding when your change touches this area.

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
- **Verification Rule:** `./gradlew :module:test` returns `NO-SOURCE` on modules without tests (`:app:ui` has tests: `testDefaultDebugUnitTest`). When modifying `:app:ui` or untested modules, run `./gradlew :app:ui:compileDefaultDebugKotlin` or `./gradlew assembleDefaultDebug`. Run `./gradlew assembleFdroidDebug` when touching dependencies, flavors, permissions, or store/updater code.
- Run all unit tests: `./gradlew test`
- Run tests for a single module: `./gradlew :core:base:test` (module paths mirror the directory structure, e.g. `:data:locations:test`)
- Run a single test class: `./gradlew :core:base:test --tests "de.mm20.launcher2.OpeningScheduleTest"`
- Lint is non-fatal (`lint.abortOnError = false` in `app/app/build.gradle.kts`).
- Unit tests exist in several modules, including `app/ui`; check for `src/test` before assuming there are none.
- CI (`.github/workflows/build-nightly.yml`) builds `assembleDefaultNightly` nightly.
- Automated Daily Dependency Check: Scheduled GitHub Action (`.github/workflows/daily-dependency-check.yml`) executes daily at 06:00 UTC and updates `.github/daily-dependency-check.json`. That stamp is not the vulnerability list.
- Automated pre-push AI audit: `python3 tools/ai-cli.py audit` or `python3 tools/validation/ai-audit.py`.

## Pre-Merge / Pre-Release Gate Checklist

- [ ] Security Gate: Ran `python3 tools/ai-cli.py audit --strict-security` (or `python3 tools/validation/check_github_security_gate.py`) — verified 0 open alerts.
- [ ] Dependencies: Ran `./gradlew -I tools/validation/security-dependencies.init.gradle verifyDokkaSecurityDependencies --no-configuration-cache`.
- [ ] Versioning: never bump in a PR. After merging a change that qualifies for `Auto Release Bump` (it skips docs, Markdown, `.artifacts/`, fastlane and version-only changes, and versions already ahead of the tags), check that the new `versionName` is higher than the releases before it.
- [ ] Documentation & Translations: Updated `readme.md`, `docs/`, `THIRD_PARTY_NOTICES.md`, and all `values-*` translations.

Sourcery reviews pull requests in this repository. After opening or pushing to a pull request, wait for the `Sourcery review` check to finish, read its summary, and follow the `<agent_instructions>` in it. If no `Sourcery review` check appears within 5 minutes, carry on without it.
