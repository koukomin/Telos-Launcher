<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:961ae332d2476f698ddf86cd1a1c59c7f96eaa05f23cf2911b725071239fbbd6 -->

# Android releases

The current stable publisher is [Release Telos Android](https://github.com/koukomin/Telos-Launcher/blob/main/.github/workflows/build-release.yml). Check [GitHub Releases](https://github.com/koukomin/Telos-Launcher/releases) for published versions. The repository's `version.properties` supplies the Android version name and code. The tag must match the version and the release code must exceed the previous one.

On the upstream repository, **Auto Release Bump** handles eligible pushes to `main`. It skips documentation-only or desktop-only changes and a head commit that already changed `version.properties`. It commits the version and localized Fastlane notes and atomically pushes `main` and its matching tag. A PAT tag push starts the release workflow automatically; when the default `GITHUB_TOKEN` is used (which does not trigger push workflows), the bump job dispatches it explicitly. There is no separate `main` push publication. Manual publication uses `build-release.yml` on `main` or the matching version tag. Avoid starting another publication for the same tag.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:04c29ef12b2eda1dc02e60ea3de9e0b9350870d9bc8e401b722416e8e34337fb -->

The Android workflow builds all three ABIs (ARM64, ARMv7, x86_64) independently in one run and requires the unchanged security gate. The publisher checks each APK's package/version, ABI, alignment, existing release certificate and v2/v3/v4 signature (including its `.idsig` file). It uploads only a complete draft: six APK/sidecar payloads and `SHA256SUMS.txt`, with SHA-256 for every payload. Device startup still needs a separate Android check.

Desktop packages are now an independent channel, built only when host source, lock files/toolchain, packaging or shared publishing inputs change, or manually on main. The Avalonia Windows/macOS/Linux workflow publishes 10 platform packages; the standalone native Linux DE workflow publishes one installer tarball. Each includes its own complete checksum manifest. The host version is `2.0.<workflow run number>`, encoded with the exact source SHA in `desktop-v2.0.N-<sha>` or `linux-de-v2.0.N-<sha>`. Reruns keep the same run number and tag; a new manual build gets a new immutable version. These releases use GitHub's prerelease flag solely to separate the experimental desktop distributions from stable Android/Obtainium discovery, and never become GitHub's Latest. Existing historical releases remain untouched.

Desktop VM hosts fetch the current verified stable Android APK appropriate to the guest ABI; APKs are not embedded in new desktop packages. This applies to the new host version, not legacy packages. Legacy 1.x users should install the new independent 2.0.x host manually once because their updater expects desktop artifacts on an Android tag; subsequent host updates follow the separate desktop channel. Android releases link to already-published, verified host/native installers by exact tag and filename, with a fallback to the releases page if no verified independent version exists. Android publication does not wait for desktop workflows.

For failed builds use "Re-run failed jobs" in the corresponding workflow. Each publisher verifies the tag resolves to the built commit, compares the full staged inventory, sizes and remote SHA-256 digest values, and publishes only the exact verified draft ID. Retries never replace a published release. The Windows compatibility entry point dispatches the desktop workflow on main. Release Drafter is a read-only notes preview and cannot compete. The `sip-libs` prerelease remains a separate native build input. Tests: `python3 tools/release-assets-test.py`, `python3 tools/release-download-links-test.py`.
 
<!-- /coderabbit-ai-generated:v1 -->

Both PR and production builds verify that the APK contains `.so` files for
exactly the selected ABI. Packaging exclusions follow `telos.abi`, including
`armeabi-v7a`; a Java-only APK cannot pass the release gate.

APK size is measured by `measure-apk-size.yml` on packaging-related PRs (debug
signed, not a merge gate). Compile-only gates that ran `compileDefaultDebugSources`
on every push (`apk-size-guard`, Visual Regression Guard, Edge-to-Edge Insets
Audit, Shizuku IPC compile) were removed; they failed for unrelated Gradle
errors and did not test size, layout, insets or Shizuku.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2cfa950fd97a88c3f981857ed2eeb1027586eb976e69531b609d5aa4a6f9f350 -->

CodeQL uses a manual, uncached compilation for Java/Kotlin, with incremental
compilation disabled. Restoring compiled Gradle outputs would leave CodeQL
without compiler activity and fail analysis with "No source code was seen
during the build". The Actions language uses `build-mode: none` so GitHub can
build overlay databases on pull requests (`manual` cannot overlay).

The repository CodeQL workflow runs on pull requests targeting `main` or `release`. Check the result attached to the current PR revision before merging.

<!-- /coderabbit-ai-generated:v1 -->
`:libs:shizuku-next` applies HiddenApiRefinePlugin for `ActivityManagerHidden`
and similar stub types. `UserService` calls `UserHandle.of` and
`Context.createPackageContextAsUser` through reflection so javac never casts
`Context` to `ContextHidden` against `android.jar`. Maven `dev.rikka.shizuku:api`, `provider`, and `aidl` supply client types
(`ShizukuApiConstants`, `BinderContainer`, `IRemoteProcess`). Those vendored
sources are not compiled into `:libs:shizuku-next`, so R8 does not see the
classes twice. Release R8 uses `-dontwarn` for hidden framework types
(`ContentProviderHolder`, `ContextImpl`, `IProcessObserver`, `SELinux`,
`ServiceManager`, and others) that Shizuku-Next and `rikka.hidden.compat`
reference. Those classes exist on the device, not in `android.jar`.

## GitHub Actions runtime maintenance

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:94a956036be4f79751599feb529fde63d8d5d1d1ceff918fb020f6eb9af52124 -->

GitHub Actions use Node.js 24. The workflow references pin verified action
releases; the Pages artifact action is composite and delegates upload to a
Node 24 action. This runtime is independent of the JDK: Android builds
continue to use JDK 21.

The docs deployment and compatibility workflows install Node 24 from the
repository's `.node-version`; the docs package also requires Node 24. The
runtime smoke test checks the installed major before running npm. Dependabot
checks GitHub Actions, Gradle and the docs npm lockfile daily at 06:00
Europe/Athens, and groups each ecosystem into a PR for CI.

<!-- /coderabbit-ai-generated:v1 -->

Agents also fetch open **Dependabot security
alerts** and apply patched versions (CRITICAL then HIGH) without waiting for
that schedule; see [Dependabot](/docs/developer-guide/dependabot).
On forks, enable **Settings > Advanced Security > Dependabot version updates**
once; committing a config alone does not activate version updates on a fork.

GitHub's managed **Automatic Dependency Submission (Gradle)** is the single
dependency graph writer. `dependency-graph.yml` now verifies resolved dependency
security in the host and included build, without submitting a second snapshot.
It runs for dependency/build-definition changes and remains manually dispatchable.

The runtime compatibility workflow exercises Java, Node, Python, Go, Gradle,
cache, artifact upload/download and Pages artifact packaging, and builds the docs.
It never deploys Pages or publishes a release. Gradle v6 explicitly selects
`cache-provider: basic`, its open-source cache provider; it does not select the
commercial enhanced caching component introduced in v6.

Upstream references: [setup-java](https://github.com/actions/setup-java),
[Gradle Actions](https://github.com/gradle/actions), and
[Dependabot Actions updates](https://docs.github.com/en/code-security/how-tos/secure-your-supply-chain/secure-your-dependencies/auto-update-actions).

## Avoiding duplicate and obsolete runs

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1ea45a81d0ec24db3982c97ad3fc4ba03ab4f5b581a7d2d45c8f81b28bb20224 -->

`build-release.yml` is the sole stable Android publisher. It assembles release notes with `tools/release-notes.sh`, adds verified desktop download links, and validates the complete Android payload before publishing. Independent host and native Linux workflows publish only their own exact commit tags and checksums.

<!-- /coderabbit-ai-generated:v1 -->

Heavy PR workflows group concurrency by PR number. Closing or merging a PR
cancels its older checks through a skipped `closed` run. Publication stays
serialized and is never cancelled by a PR update. Before upload, the publisher
checks that the remote tag still names the built commit and that current main
contains it.

### Selective CI Reruns for Agents & Developers

When AI agents or developers need to retry transient runner failures on an active PR:
- Do **NOT** push dummy or empty commits when code hasn't changed. Creating a new commit cancels all passing checks (`✓`) and restarts the entire 28-workflow suite from scratch.
- Use `gh run rerun <run_id> --failed` to rerun **ONLY** the failed jobs in a workflow run.
- For path-filtered workflows (e.g. `validate-contact-db.yml`), dispatch the workflow directly via `gh workflow run <workflow_file> --ref <branch>` if concurrency canceled an earlier run.

`cancel-obsolete-ci.yml` also cancels checks for already closed PRs and older
ancestor commits on the default branch, including managed dependency-submission
backlogs. It reads trusted default-branch code, never a PR head or its artifacts.
Current main, release tags, manual runs, scheduled runs and unknown/diverged
history are preserved. Historical logs and verification evidence are retained.
Run the selection regression checks with
`python3 tools/validation/test_ci_run_selection.py`.

Full Android compilations use one in-process compiler with a bounded heap so
the two Kotlin versions cannot each start an additional large compiler daemon.
The nightly JDK matches the required JDK 21. Unique APK, AAB, F-Droid, emulator,
CodeQL and native checks remain separate.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:03bdf5a66eb269838f94655e0047b72157c0297063d6552f1c7415177d5e13e1 -->

## GitHub Pages publication

[Deploy static content to Pages](https://github.com/koukomin/Telos-Launcher/blob/main/.github/workflows/deploy-docs.yml) runs when relevant docs or SDK inputs reach `main`, or when maintainers dispatch it. It generates the SDK reference, installs docs dependencies with Node.js 24, builds VitePress, and publishes `docs/.vitepress/dist` to GitHub Pages. To preview locally, run `npm ci`, `npm run docs:build` and `npm run docs:preview` from `docs/` under Node.js 24.

<!-- /coderabbit-ai-generated:v1 -->

## SQLite startup regression

The production `AppDatabase.onOpen` callback must execute `PRAGMA mmap_size = N`
as a query and consume/close its cursor. Even the assignment form returns a row;
Android `execSQL()` rejects it with `unknown error (code 0 SQLITE_OK)`. This crash
was reproduced on an Android 37.1 emulator before the fix. The instrumentation
test opens the real production database callback, checks seeded search actions,
writes a record, closes/reopens the helper, and verifies the record remains.
No schema migration or database reset is part of this fix.

Local verification on a fresh Android 37.1 x86_64 emulator: the unchanged code
failed with the exact `SQLiteException: unknown error (code 0 SQLITE_OK)` at the
mmap statement in `AppDatabase.onOpen`; after the cursor fix,
`DatabaseStartupTest.productionDatabaseOpensAndReopensWithoutLosingData` passed.
The CI startup instrumentation matrix also covers API 26 and API 35.


The tag-time changelog check reads the committed English and Greek Fastlane
files named by the actual version code. It checks that the tag agrees with
`version.properties` and that both notes are present and within 500 characters.
It replaces the old metadata updater, which wrote unused paths and ignored a
failed push from a detached tag checkout. Release workflows do not manufacture
metadata commits after tagging or silently report that a failed push succeeded.

Stable Compose artifacts resolve from Maven Central. The retired JetBrains Space development repository is omitted so availability of that endpoint cannot interrupt Android APK builds.
