---
sidebar_position: 1
---

# Setup

## Setup the build environment

- Install [Android Studio](https://developer.android.com/studio), JDK 21, the Android SDK required by `gradle/libs.versions.toml`, and NDK 27.0.12077973.
- Clone Telos: `git clone https://github.com/koukomin/Telos-Launcher.git`
- Open `Telos-Launcher` in Android Studio. Use the checked-in Gradle wrapper (9.9.4 at the time of writing; the wrapper is authoritative).

From the repository root, `./gradlew :app:app:assembleDefaultDebug` builds an Android development APK. The application ID is `com.dimitris.telos.debug` for the debug build and `com.dimitris.telos.release` for the stable release. The source namespace and plugin API remain `de.mm20.launcher2`.

The desktop VM and native Linux shell are separate projects in `tools/telos-android-vm` (.NET 8) and `tools/telos-linux-de` (JDK 21 and Compose Desktop). See [Desktop setup](/docs/user-guide/desktop-and-linux).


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
