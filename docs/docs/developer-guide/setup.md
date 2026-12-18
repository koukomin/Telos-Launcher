---
sidebar_position: 1
---

# Setup

## Set up the build environment

1. Clone Telos: `git clone https://github.com/koukomin/Telos-Launcher.git`.
2. Open the `Telos-Launcher` directory in [Android Studio](https://developer.android.com/studio/preview).
3. In SDK Manager, install Android SDK Platform 37.2. The compile SDK is set in
   `gradle/libs.versions.toml`.
4. Use the project’s Gradle wrapper with JDK 21. Make JDK 17 available to
   Gradle as well for the `:libs:kotpass` toolchain.
5. Sync the project, select `defaultDebug` for `:app:app` in Build Variants,
   and build the launcher. From the repository root, the equivalent command
   is `./gradlew :app:app:assembleDefaultDebug`.

Telos builds the Android launcher only. `:app:ui` may depend on `:ui-kmp`.


## Development checks

Use `python3 tools/ai-cli.py locate <feature>` to find entry points and targeted
Gradle tasks. Run `python3 tools/ai-cli.py audit` to inspect local working-tree
changes before creating a commit.

To use the repository's versioned pre-push hook in a fresh clone, run
`git config --local core.hooksPath .githooks`. It checks the committed revisions
Git supplies on push. The GitHub static audit also checks committed pull
request changes. The audit output summarizes successful checks and shows
relevant diagnostics for failed checks.

Dependabot and the [dependency candidate report](./dependabot.md) identify
updates. Validate dependency changes separately and keep the last working pin
when an upstream release fails the affected build.
