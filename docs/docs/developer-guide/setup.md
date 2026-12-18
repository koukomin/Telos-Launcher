---
sidebar_position: 1
---

# Setup

## Setup the build environment

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:72dbb1c13675018db3a801f7633d4d4d037b568a176f7432256e8d136b437c1e -->

1. Clone Telos Launcher: `git clone https://github.com/koukomin/Telos-Launcher.git`.
2. Open the `Telos-Launcher` directory in [Android Studio](https://developer.android.com/studio/preview). Set the Gradle JDK to 21 and make JDK 17 available for `:libs:kotpass`.
3. In SDK Manager, install Android SDK Platform 37.2 and NDK 27.0.12077973. Sync the project using its Gradle wrapper.
4. From the repository root, run `./gradlew assembleDefaultDebug` to build the debug APK.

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
