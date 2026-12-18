---
sidebar_position: 1
---

# Setup

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:544c48b6a21854008e78267ebd4e5eb3a1c734314a49271d7d4ee85090a7aa27 -->

## Set up the build environment

1. Clone Telos: `git clone https://github.com/koukomin/Telos-Launcher.git`.
2. Open the `Telos-Launcher` directory in [Android Studio](https://developer.android.com/studio).
3. Install Android SDK Platform 37.2 in SDK Manager. The `compileSdk` and `compileSdkMinor` entries in `gradle/libs.versions.toml` set the required version.
4. Select JDK 21 as the Gradle JDK and make JDK 17 available for the `:libs:kotpass` toolchain. Use the project's Gradle wrapper and sync the project.
5. Select the `defaultDebug` variant of `:app:app`, or run `./gradlew :app:app:assembleDefaultDebug` from the project root.

Telos builds the Android launcher only. `:app:ui` may depend on `:ui-kmp`.

<!-- /coderabbit-ai-generated:v1 -->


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
