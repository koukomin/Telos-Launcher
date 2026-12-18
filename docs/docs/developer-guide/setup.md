---
sidebar_position: 1
---

# Setup

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ca5616c39aff4cc755dd40121557fc7579e9631f3106e06a724c0999f4519bee -->

## Set up the build environment

1. Install Android Studio and the Android SDK platform for API 37.2.
2. Use JDK 21 for Gradle. Make JDK 17 available to Gradle as well: `:libs:kotpass`
   selects it through the Java toolchain.
3. Clone Telos and build the default debug APK from the repository root:

   ```sh
   git clone https://github.com/koukomin/Telos-Launcher.git
   cd Telos-Launcher
   ./gradlew :app:app:assembleDefaultDebug
   ```

To work in Android Studio, open the cloned directory and select JDK 21 as the
Gradle JDK. Use the checked-in wrapper for the project's Gradle version.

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
