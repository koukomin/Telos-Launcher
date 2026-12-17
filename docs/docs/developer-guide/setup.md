---
sidebar_position: 1
---

# Setup

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1f0129b44c9b7aa2e3cd98e6d7681fb3308ba61ded942b57b01688bda014f589 -->

## Set up the build environment

1. Install [Android Studio](https://developer.android.com/studio) and use SDK Manager
   to install Android SDK Platform 37.2 and NDK (Side by side) 27.0.12077973.
2. Clone Telos and enter the project directory:

   ```sh
   git clone https://github.com/koukomin/Telos-Launcher.git
   cd Telos-Launcher
   ```

3. Open the directory containing `settings.gradle.kts` in Android Studio. Use the
   project's Gradle wrapper with JDK 21. Make JDK 17 available to Gradle for
   `:libs:kotpass`, then sync the project.
4. Select `defaultDebug` for `:app:app` in Build Variants, or run
   `./gradlew :app:app:assembleDefaultDebug` from the project root.

<!-- /coderabbit-ai-generated:v1 -->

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
