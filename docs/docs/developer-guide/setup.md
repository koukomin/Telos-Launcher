---
sidebar_position: 1
---

# Setup

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2e7b53d98198d24db6981613f52c3d1177170f42a1fb03bdf35dc440648333a7 -->

## Set up the build environment

1. Clone the launcher with `git clone https://github.com/koukomin/Telos-Launcher.git`.
2. Open the cloned directory in Android Studio. Use the project Gradle wrapper and set the Gradle JDK to 21.
3. Install JDK 17 alongside JDK 21 for `:libs:kotpass`. If Gradle cannot find both, set
   `org.gradle.java.installations.paths` in your user Gradle properties to their comma-separated installation paths.
4. Install the Android SDK platform and NDK versions specified in `gradle/libs.versions.toml` and
   `app/app/build.gradle.kts`. Run `./gradlew :app:app:assembleDefaultDebug` from the repository root.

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
