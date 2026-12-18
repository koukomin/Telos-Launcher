---
sidebar_position: 1
---

# Setup

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b37aa36814b3b922bddce207e24475356121e0e98a6f4ca7962c55863e66fd8c -->

## Set up the build environment

1. Clone Telos and open the checkout in Android Studio:

   ```sh
   git clone https://github.com/koukomin/Telos-Launcher.git
   cd Telos-Launcher
   ```

2. In SDK Manager, install Android SDK Platform 37.2. The required platform
   comes from `compileSdk` and `compileSdkMinor` in `gradle/libs.versions.toml`.
3. Select JDK 21 as the Gradle JDK and make JDK 17 available to Gradle for
   `:libs:kotpass`. For terminal builds, point `JAVA_HOME` at JDK 21.
4. Sync the project, then run `./gradlew :app:app:assembleDefaultDebug` from
   the repository root. The wrapper downloads the pinned Gradle version.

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
