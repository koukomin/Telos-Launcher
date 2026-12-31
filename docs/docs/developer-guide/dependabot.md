# Dependabot alerts

Coding agents must fetch open Dependabot alerts and apply the patched versions
without waiting for a separate user request.

## Priority

1. **CRITICAL**
2. **HIGH**
3. **MODERATE**
4. **LOW**

CRITICAL and HIGH run before unrelated feature work in the same session.

## Where to read them

- GitHub GraphQL: `repository.vulnerabilityAlerts(states: OPEN)`
- REST: `/repos/koukomin/Telos-Launcher/dependabot/alerts`
- `.github/daily-dependency-check.json` only records that the daily job ran. It
  is not the alert list.

## How to fix

**Gradle / Maven.** Many alerts point at `settings.gradle.kts` because GitHub
attributes plugin-classpath transitives (Dokka, AGP, Kotlin) to that file.
Pin those on `gradle.beforeProject { buildscript.configurations }` in
`settings.gradle.kts` (Guava `-jre` on the plugin classpath). Jackson core/databind may be 2.22.4; pin `jackson-annotations` to `2.22`
(there is no 2.22.4 annotations artifact). Do not `useVersion` the core patch
onto annotations. Pin app graphs in
the root `allprojects { configurations.configureEach { resolutionStrategy.eachDependency } }`
block (Guava `-android` there). Keep one Bouncy Castle version
(`libs.versions.bouncycastle`, currently 1.87). App `useVersion` calls must use
that catalog entry. The managed automatic Gradle submission uploads the resolved
graph. `.github/workflows/dependency-graph.yml` verifies host and included-build
security without duplicating that submission.

AGP 9.5.3 requests Kotlin Gradle plugin 2.2.10 transitively. For GHSA-r937-wjx7-w2jp,
the root and included `build-logic` classpaths select Kotlin Gradle plugin 2.4.21,
matching the existing catalog. CI checks the resolved convention-build compile and
runtime graphs against the stable 2.4.20 minimum; a catalog version alone does not
establish that the vulnerable transitive dependency is gone.

**Docs (npm).** VitePress pulls vite, esbuild, postcss, nanoid, rollup and Vue.
Bump `docs/package.json` and set `overrides`, then regenerate
`docs/package-lock.json`. `npm audit` in `docs/` must be clean or each leftover
must be explained.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:225d2a0570432bdbf82051e3e6a2815162314b45455353a0434c651b3902b670 -->

Document the reason before dismissing a false positive. Reject GPL-incompatible dependency upgrades, and merge or release only when requested by the user. Search calculations use EvalEx under Apache-2.0. Do not add mXparser 5 or later (dual commercial license).

<!-- /coderabbit-ai-generated:v1 -->

Dependabot version updates (`.github/dependabot.yml`) cover GitHub Actions,
Gradle and the docs npm lockfile on a daily Europe/Athens schedule.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3b785ea7ad339620e33de2d4e78a783597b765450ae29ae67099b4aaddb0dd1c -->

## Verify dependency upgrades

Camera uses Media3 Effect and Transformer at the shared Media3 version. LiteRT is pinned separately for the bundled Apache-licensed MediaPipe selfie segmentation model. When updating either dependency, verify Android packaging in the F-Droid variant and test the creative export path on a device.

<!-- /coderabbit-ai-generated:v1 -->

Guava is pinned to **33.8.0**, jsoup to **1.24.1**, and Wire runtime (`com.squareup.wire:wire-runtime` / `wire-runtime-jvm`, pulled transitively by `:baselineprofile` via `androidx.benchmark:benchmark-traceprocessor-android`) to **6.4.5** (CVE-2026-63126 / GHSA-9rm7-3qhh-h2mc). The app uses Guava's
`-android` artifact; Gradle's plugin classpath uses `-jre`. Update both the
`telosPluginCvePins` list and its `eachDependency` rules in `settings.gradle.kts`,
as well as the catalog entries. Leaving an old resolution rule behind silently
undoes a dependency upgrade. App modules should reference `libs.guava.android`
instead of declaring a separate literal version.

The root rule also selects the Android artifact for Android compile/runtime
classpaths even when a transitive dependency requests `-jre`. JVM modules and
compiler/tool classpaths retain `-jre`. Verify the selected artifact in
`dependencyInsight`; the declaration alone does not establish which artifact won.

The root project must be included: Dokka's generator and publication resolvers
are separate from both app dependencies and the Gradle plugin classpath. Alert
**#57 / CVE-2026-84939 / GHSA-27j2-h3m2-8237** was reproduced with FreeMarker
2.3.32 in those resolvers despite a 2.3.35 catalog pin. Applying the rules to
`allprojects` also patches the root Jackson and jsoup dependencies. The
dependency-submission workflow now runs a regression check against the actual
Dokka graph before submitting the resolved graph. It fails if vulnerable
versions remain, resolution fails, or the expected packages are not checked.

Inspect the resolved versions, not just Dependabot's manifest diff:

```sh
./gradlew :app:app:dependencyInsight --dependency com.google.guava:guava --configuration defaultDebugRuntimeClasspath
./gradlew :app:app:dependencyInsight --dependency org.jsoup:jsoup --configuration defaultDebugRuntimeClasspath
./gradlew buildEnvironment
./gradlew -I tools/validation/security-dependencies.init.gradle verifyDokkaSecurityDependencies --no-configuration-cache
./gradlew :core:base:testDebugUnitTest :services:app-management:testDebugUnitTest
npm ci --prefix docs
npm audit --prefix docs
npm run docs:build --prefix docs
```

A successful docs audit does not establish that GitHub's Dependabot, code
scanning, or code quality alerts are closed. Read those reports separately with
authorized GitHub access and recheck their status after the PR's checks finish.
The daily dependency stamp and a successful CodeQL workflow are not substitutes
for reading the alert list.

The [PR #80 audit record](https://github.com/koukomin/Telos-Launcher/blob/main/.github/dependencies/security-audit-pr80.json)
records the GitHub Advisory Database revision, the 18 reproduced advisory
matches (1 critical, 8 high, 9 moderate), and the corrected graph's zero matches
across 649 resolved module versions. This comparison excludes two JitPack
modules whose downloads were blocked in the cloud environment; it does not
claim a complete APK build or a completed CodeQL/Code Quality scan. The audit
does not dismiss GitHub alerts.

## Built-in Shizuku pairing crypto

Pairing builds `io.github.vvb2060.ndk:boringssl:20251124` (non-LTO prefab) for the pinned
NDK. The packaged headers and pinned source carry Apache-2.0 notices; the Maven POM's
older OpenSSL/ISC license metadata is stale. Source revision and full license/author notices
are recorded in `THIRD_PARTY_NOTICES.md` and APK assets. Do not replace it with the older
20250114 artifact without checking its different licensing.

Certificate construction uses `bcpkix-jdk18on` at `libs.versions.bouncycastle`, with the
existing root resolution pin keeping Bouncy Castle modules at one version. The existing
Jackson/jsoup/FreeMarker security pins are retained. The pairing regression workflow checks
both ARM native payloads and compiles the actual UI; physical-device evidence is recorded in
the [pairing audit](./shizuku-pairing.md).

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5f27d2f294ecce7a7ed7e11d6d83a0157a9baa36d843a34d1ac101b843c580ed -->

## Historical embedded Aether build (2026-11-18)

The Aether client and its embedded build have since been removed. The following section records earlier dependency and security checks.

<!-- /coderabbit-ai-generated:v1 -->

The included Amethyst build has its own dependency catalog. Its direct jsoup
and Jackson versions are aligned to Telos (1.24.1 and 2.23.0), so independently
building the library does not fall back to the upstream snapshot's older parser
versions. The host substitutes Quartz's exact JitPack revision and Tink Android
to avoid two crypto implementations on the APK classpath. Both build paths need
validation; an included build does not inherit the host resolution strategy.

The open-alert API returned Forbidden in this cloud session. This is an access
limitation, not evidence that there are zero open alerts. The known FreeMarker
alert remains covered by the resolved Dokka graph check and the 2.3.35 pin.
An additional Actions request with `security-events: read` also returned
`Resource not accessible by integration (HTTP 403)` in
[run 44343924927](https://github.com/koukomin/Telos-Launcher/actions/runs/44343924927).

The local resolved Dokka security task passed on 2026-11-18: four sensitive
packages verified across four root resolvers. `npm audit --package-lock-only`
reported eight high entries, all propagated from **GHSA-fc5q-39xc-vjpf**
(picomatch repeated extglob ReDoS, affected through 4.0.7). At that checkpoint the npm registry's
latest version was 4.0.7 and audit reported no fix. The docs dependencies use
repository-defined build/watch globs; the published static site does not execute
picomatch or accept visitor-provided glob expressions. No global major override
or audit suppression is added. At that checkpoint the advisory had no compatible fix; the eight entries
were not eight independent flaws.

The docs SSR renderer is aligned with Vue 3.5.45. A forced 3.5.44 renderer had
installed a second Vue runtime and produced `vitepress data not properly
injected` errors despite a zero build exit status. After alignment, the Pages
build renders successfully without those SSR errors. The lockfile removes the
duplicate runtime; the picomatch warning was still present at that checkpoint.


Gitleaks 8.30.1 scanned the complete Aether branch history relative to main.
The import contains three historical Firebase client-identifier locations in the
now-deleted upstream `google-services.json`; Telos does not use that project and
the F-Droid APK has no Firebase integration. Other matches were reviewed as
preference-key names, runtime request/secret field references, and public or
synthetic Cashu/NIP-49/RFC6455/storage-test fixtures. `.gitleaksignore` records
only their exact import-commit/file/rule/line fingerprints with reasons, not a
whole commit, path or rule. New credentials at those paths remain detectable.
This does not claim that any upstream API identifier was rotated or revoked.

After regenerating the deduplicated Vue lockfile on 2026-11-18, npm audit reported
five high entries propagated from the same advisory, down from eight in the
initial graph. No advisory was suppressed.

Rechecking the unchanged lockfile on 2026-11-19 with
`npm audit --include=dev --package-lock-only` reports **zero vulnerabilities**
across 229 dependencies. The static Pages build also passes. The earlier
paragraphs record the previous registry audit result; no claim about why the
registry result changed is made.


### Included-build advisory follow-up (1.45.71)

Although the private alert-list endpoint remains unavailable, the contents-read
SBOM and dependency-review APIs succeeded through Actions. The submitted graph
confirmed FreeMarker **2.3.35**, so alert #57's package is patched. Comparing
v1.45.69 with the unpublished v1.45.70 candidate exposed older transitives in
Amethyst's independent Gradle build:

| Component | Observed versions | Selected patched version |
| --- | --- | --- |
| Bouncy Castle bcprov-jdk18on | 1.80.2 | 1.87 |
| Guava | 33.4.0-jre / 33.3.1-android | 33.8.0, with the appropriate suffix |
| JDOM 2 | 2.0.6 | 2.0.6.1 |
| jose4j | 0.9.5 | 0.9.7 |
| HttpClient | 4.5.6 | 4.5.14 |
| Commons Lang | 3.16.0 / 3.17.0 | 3.22.0 |
| OpenTelemetry API | 1.41.0 | 1.68.0 |

Bouncy Castle's GHSA-9pwp-9qqc-pr26 / GHSA-qp49-qgx5-5m26 require at least
1.85, Guava GHSA-xxph-c9ww-hj94 requires 33.7.2, and OpenTelemetry
GHSA-rcgg-9c38-7xpx / GHSA-ccrj-gw8r-854m require 1.62.0 / 1.67.0.
Amethyst's settings now constrain both buildscript and project configurations;
the host settings also align OpenTelemetry API/context and remove stale fallback
versions. `verifyBuildSecurityDependencies` checks actual plugin and Android
runtime resolution in both builds. The [follow-up dependency review](https://github.com/koukomin/Telos-Launcher/actions/runs/44355647038)
reports zero added vulnerable components against v1.45.69 for source revision
`6837a4661`. Compile/test validation is still pending; no alert has been dismissed
and no claim that the private alert list is empty is made. The picomatch advisory discussed above is a separate docs-tool issue.

The embedded Tor JNI binaries are rebuilt with Rustls 0.23.46, including all four
Android ABIs and the Linux test fixture. Native provenance checks bind the
actual `.so` files to the patched-source dependency lock and pinned toolchains;
updating only `Cargo.lock` now fails the release gate.

### Retired graph snapshots and Cargo review (2026-11-19)

The public SBOM still contained old Maven versions from the retired custom
`Submit Gradle dependency graph` job. Its last main snapshot was source
`4912fb056`, with correlator `submit_gradle_dependency_graph-dependency-submission`.
The authoritative managed submission on current main `a48e12f0a`
([run 44415622395](https://github.com/koukomin/Telos-Launcher/actions/runs/44415622395))
contains 1,597 resolved packages and the patched FreeMarker, Guava, Bouncy Castle,
OpenTelemetry, Commons Lang, HttpClient, jose4j and JDOM versions. Removing a
workflow does not remove its historical dependency snapshot.
[Run 44475873501](https://github.com/koukomin/Telos-Launcher/actions/runs/44475873501)
verified those patched versions and retired only the old detector/correlator
with an empty snapshot (accepted snapshot ID 124650838). It did not dismiss
alerts or remove the managed graph. The follow-up SBOM in run 44476101576
contains 2,581 package URLs and no longer lists the superseded Maven versions.

An OSV batch audit of 2,584 package URLs in the combined public SBOM also exposed
Cargo findings. The older `anyhow` version belongs to the optional Rust
interoperability test workspace; the shipped Tor lock already selected 1.0.104.
Both workspaces need review independently. Compatible Tor fixes select ctutils
0.4.4, Tokio 1.53.3, rustix 1.1.6, rustls-webpki 0.103.17, zstd 0.14.3,
zstd-safe 8.2.0 and zstd-sys 2.1.2. Interoperability fixtures also update anyhow,
Tokio, quinn-udp and WebPKI roots. The native provenance gate checks patched
version floors in addition to binary/input hashes.
[Run 44474665043](https://github.com/koukomin/Telos-Launcher/actions/runs/44474665043)
rebuilt all four Android ABIs and the Linux JNI fixture with these selections.

The raw Cargo advisory count also includes maintenance notices for bincode,
chrono, humantime, paste, rustls-pemfile and test-only audiopus_sys. Those notices
have no patched versions. The selected feature graph and inherited source-level risks require scoped review:

- crypto-bigint 0.5.5 appears in the lock through optional P-256/P-384/P-521
  dependencies of the SSH key-format crate. On the actual client
  feature graph, both `cargo tree --locked --target aarch64-linux-android -i crypto-bigint`
  and `--target all` report no selected dependency. [Run 44477062642](https://github.com/koukomin/Telos-Launcher/actions/runs/44477062642)
  records the feature traces. This establishes the selected build, not
  that the optional crate itself is patched.
- `rsa` 0.9.10: RSA timing advisories concern secret-dependent
  operations. The pinned Arti RSA wrapper explicitly documents that Tor clients
  never need RSA private keys; this build enables client functionality. This is
  not a claim that the affected crates are patched or suitable for a relay or
  RSA-signing service.
- Bundled SQLite in libsqlite3-sys 0.37.0: CVE-2026-119375 needs an attacker-written
  database/WAL pair. Arti opens its own `dir.sqlite3` under the isolated private
  Tor cache and, on Android, checks directory/file permissions with `fs_mistrust`; Aether
  provides no external SQLite/WAL import. Upstream's patched libsqlite3-sys 0.39
  requires a different rusqlite dependency line. This records the current trust
  boundary, not a patched SQLite claim.

No Cargo advisory or private Dependabot alert is dismissed by this review.


### Kotpass

The `:libs:kotpass` build relocates the Commons Lang classes bundled by Kotpass
0.13.0. Android modules use the relocated JAR. Check
`:app:app:checkDefaultDebugDuplicateClasses` and the KeePass unit tests when
upgrading Kotpass.

### Firestack

Telos tracks the Firestack revision pinned by upstream Rethink. Revision
`525c343dde` preserves the DNS measurement API. Its VPN callbacks include an
engine connection ID, DoH bootstrap IPs use `addDoHTransport2`, and custom
servers take a type and a separate identifier. The Maven POM advertises a JAR
so the dependency selects the published Android artifact with `@aar`.

