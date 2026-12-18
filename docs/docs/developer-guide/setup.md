---
sidebar_position: 1
---

# Setup

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:604c55ab873265f449819758346f120166efa15377bbb9d44a0193b3a1d6ca49 -->

## Set up the build environment

1. Install [Android Studio](https://developer.android.com/studio/preview) and Android SDK Platform 37.2.
2. Clone Telos: `git clone https://github.com/koukomin/Telos-Launcher.git`.
3. Open the `Telos-Launcher` directory in Android Studio. Use the project's Gradle wrapper
   with JDK 21 and make JDK 17 available for the `:libs:kotpass` toolchain.
4. Sync the project and select the `defaultDebug` variant. From the repository root,
   run `./gradlew :app:app:assembleDefaultDebug` to build a debug APK.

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
