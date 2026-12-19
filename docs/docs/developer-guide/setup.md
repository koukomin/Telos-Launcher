---
sidebar_position: 1
---

# Setup

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1bb3d09f0a37f1193ff9ac3f38002a8814de176d842dbba6178bef11c9037f9f -->

## Set up the build environment

Clone Telos Launcher and open the repository root in Android Studio:

```sh
git clone https://github.com/koukomin/Telos-Launcher.git
cd Telos-Launcher
```

1. Set the Gradle JDK to 21. Make JDK 17 available to Gradle for the `:libs:kotpass` toolchain.
2. In SDK Manager, install Android SDK Platform 37.2 and NDK 27.0.12077973.
3. Sync the project using its Gradle wrapper. From the repository root, run `./gradlew assembleDefaultDebug` to build a debug APK or `./gradlew installDefaultDebug` to install it on a connected device.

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
