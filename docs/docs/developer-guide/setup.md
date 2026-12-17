---
sidebar_position: 1
---

# Setup

## Setup the build environment

- Download and install the latest canary version of Android Studio and the Android SDK: https://developer.android.com/studio/preview.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f1f1147da42f64d5f12675ae103e05f5c203e4756f2ed7836a300f6884934f3c -->

- Clone Telos: `git clone https://github.com/koukomin/Telos-Launcher.git`.
- Open the `Telos-Launcher` directory in Android Studio. Use JDK 21 for Gradle and make JDK 17 available for the `:libs:kotpass` toolchain.
- From the project root, run `./gradlew :app:app:assembleDefaultDebug` to build a debug APK with the project's Gradle wrapper.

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
