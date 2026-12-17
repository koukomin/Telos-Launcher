---
sidebar_position: 1
---

# Setup

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:dc4c0a13bee40c86dc953c594593a6dc858f49917161d28afded0368285fd6d1 -->

## Set up the build environment

1. Clone Telos: `git clone https://github.com/koukomin/Telos-Launcher.git`.
2. Open the `Telos-Launcher` directory in [Android Studio](https://developer.android.com/studio) and install the Android SDK components requested during Gradle sync.
3. Use the project's Gradle wrapper with JDK 21. Make JDK 17 available to Gradle for the Kotpass module.
4. From the repository root, run `./gradlew :app:app:assembleDefaultDebug` to build the debug APK.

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
