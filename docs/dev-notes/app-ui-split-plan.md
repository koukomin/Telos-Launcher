# Splitting the `:app:ui` god-module — staged plan

`:app:ui` currently depends on almost every `data:`/`services:` module and
carries heavy infra libraries (Vosk, Tesseract, CameraX, Health Connect,
sshj/smbj, pdfbox, zip4j, Shizuku). Every change in a data/service module
therefore recompiles the whole UI module, and UI/infra boundaries are fuzzy.

This is a staged extraction. Each step is one commit, verified by CI compile
of `:app:ui` plus the affected-module unit tests, before the next step.

## Stage 1 — infra out of the UI layer (no UI code moves)
- Move sshj/smbj/commons-net/commons-compress/zip4j/libarchive/bouncycastle
  usage behind `:data:files` (or a new `:services:files`) and depend on that
  from `:app:ui` instead of the raw libraries.
- Move pdfbox usage behind the same boundary.
- Keep the public API surface identical so no call sites change.

## Stage 2 — feature modules
- `:feature:files`, `:feature:camera`, `:feature:media`, `:feature:comms`
  extracted from `app/ui/.../ui/<feature>` packages, each depending only on
  the `data:`/`services:` modules it actually uses.
- `:app:ui` keeps the launcher shell, navigation graph and settings host.

## Stage 3 — shrink the shell
- Settings navigation entries split per domain (the ~170 `entry<...>` in
  `SettingsActivity.kt`) into the feature modules that own them.
- Re-run the dependency audit (`tools/validation/check-api-dependencies.py`)
  and layering check (`tools/validation/check-layering.py`) after each move.

## Guardrails
- No behavior changes in extraction commits; moves only.
- Screenshot tests (Roborazzi) for drawer/search/settings before Stage 2.
- Expect circular dependencies to surface; break them by moving the shared
  type down to `core:`/`data:`, never by adding a new `api()` leak without
  an allowlist justification.

## Stage 1 inventory (verified against `app/ui/build.gradle.kts`)

Direct infra dependencies currently declared in `:app:ui` that belong
behind the `:data:files` / `:services:files` boundary, grouped by the
feature that pulls them in:

- **Telos Files — network/cloud storage and archives:** `okhttp`, `sshj`,
  `smbj`, `commons-net`, `commons-compress`, `tukaani-xz` (optional
  commons-compress dependency for .xz/.tar.xz/LZMA), `zip4j` (password
  zips), `libarchive-android` (`defaultImplementation` only — prebuilt
  native code, not for F-Droid; the flavor split must move with it),
  `bouncycastle`.
- **Telos PDF tools:** `pdfbox-android`.
- **Speech/OCR:** `vosk-android`, `jna` (AAR), `tesseract4android`.
- **Camera/health:** CameraX (`core`, `camera2`, `lifecycle`, `view`,
  `video`, `extensions`), `health-connect-client`.
- **System bridges:** `shizuku-api`, `hiddenapibypass`.

Constraints that must move together with the Files/PDF group:

- The Bouncy Castle deduplication at the bottom of
  `app/ui/build.gradle.kts`: `bcprov/bcpkix/bcutil-jdk15to18` exclusions
  (pdfbox) versus the `jdk18on` builds (sshj), plus the
  `useVersion(libs.versions.bouncycastle)` pin. Splitting the
  dependencies without this block reintroduces duplicate classes.
- The `default`/`fdroid` flavor split for `libarchive-android`.

Execution order for Stage 1, one commit each, CI compile of `:app:ui`
after each: (1) create the boundary module with the Files group and the
Bouncy Castle block, move usages, drop the direct declarations from
`:app:ui`; (2) same for pdfbox; (3) speech/OCR; (4) camera/health;
(5) system bridges. Do not start a step without a green compile of the
previous one — usage sites are spread across the UI tree and a missed
import only surfaces at compile time.

## Progress

- Boundary module `:services:files` created (convention plugin, namespace
  `de.mm20.launcher2.services.files`, depends on `:core:base` + `:data:files`;
  `:app:ui` now depends on it). No infra group has moved yet.
- Files group dependencies moved behind `:services:files` as transitional
  `api()` declarations (with the `default`/`fdroid` flavor split for
  libarchive and the Bouncy Castle block); `:app:ui` no longer declares
  them directly and call sites are unchanged. Moving the usages themselves
  still needs a full checkout with `grep -rn` over `app/ui/src` and a green
  CI compile of `:app:ui` after each group; code search over the API
  returned zero results for known imports, so it cannot prove the
  call-site list. Pdfbox moved the same way; Speech/OCR moved behind the new `:services:speech`, CameraX behind
  `:services:camera`, Health Connect behind `:services:health`, and
  Shizuku/HiddenApiBypass behind `:core:compat`, all as transitional
  `api()` declarations. Stage 1 dependency relocation is complete;
  `:app:ui` declares none of the inventoried infra libraries directly.
  Remaining stage 1 work is moving the usages themselves behind these
  boundaries and dropping each `api()` back to `implementation()`, which
  needs a full checkout, grep-verified call sites and green CI compile
  per group.

## Stage 2 progress — usage moves (2026-12-31)

Call sites were mapped by downloading `app/ui/src` (1,438 of 1,449
`.kt`/`.java` files; 11 files stayed unreadable after GitHub rate
limiting — none of them in the moved groups' packages) and grepping
infra imports locally, since API code search returns zero results.

Moved behind their boundaries, one commit per group, with the
transitional `api()` dropped to `implementation()` and the allowlist
entries removed:

- **Vosk/JNA** — `OfflineSpeechEngine` + `OfflineSttModelManager` to
  `:services:speech`.
- **pdfbox** — `PdfEngine`, `PdfFontFallback`, `PdfPrint`,
  `PdfPageText`, `PdfTextSearch` and the `PdfSource`/`ResultFile`/
  `ImageItem` models to `:services:files` (`services.files.pdf`);
  `PdfTools.ensureInit` now delegates to `PdfEngine.ensureInit`.
- **Tesseract** — `DocumentScanEngine` + `CameraOcrModels` to
  `:services:speech` (plus an `exifinterface` implementation dep).

Still transitional `api()`, with the blocker for each:

- **Files infra** (okhttp/sshj/smbj/commons-net/compress/tukaani-xz/
  zip4j/libarchive/bouncycastle): `ArchiveFs` implements the UI-owned
  `Fs` interface and the remote clients share `Fs`/`FsEntry`/
  `RemoteModel` types with the Files UI, so these move with the
  `:feature:files` extraction, not before it. OkHttp also appears in
  notes sync and the webapp reader.
- **CameraX**: used directly by the camera screens
  (`CameraScreen`, `NativeCamera`, `CameraVideoSettings`); needs the
  `:feature:camera` extraction or a camera-session API, not a move.
- **Health Connect**: record/aggregate types are used throughout the
  Fit screens; needs a health repository API in `:services:health`
  returning domain types before the declaration can drop.
- **Shizuku/HiddenApiBypass**: `PrivilegedWifiStore` uses binder
  wrapping and hidden-API invocation directly; a `core:compat`
  bridge could cover the connection effect and tweaks probe first,
  but the wifi store keeps the `api()` until it moves.

## Stage 3 progress — boundary APIs (2026-12-31)

- **Shizuku/HiddenApiBypass done**: all five `:app:ui` call sites
  (`PrivilegedConnectionEffect`, `TweaksSettingsScreenVM`,
  `PrivilegedWifiStore`, `Fs.ShizukuShell`, `TelosSelfOptimizer`) go
  through `ShizukuBridge` in `:core:compat`; both declarations dropped
  to `implementation()` and the allowlist entries were removed.
- **Health partially done**: trend reads (steps/sleep/weight),
  sleep-stage summarizing and the permission-request contract moved
  behind domain APIs in `:services:health`
  (`HealthTrendRepository`, `FitSleepStages`, `HealthPermissions`).
  Still transitional `api()`: `FitHealthHub`, `FitHealthSharing` and
  `FitWeeklyWorkouts` use Health Connect types directly and are blocked
  on UI-owned types (`FitJournalRepository`, `LoggedExercise`,
  `FitSleepStage` now lives in `:services:health`); they move with a
  `:feature:fit` extraction or a journal-repository interface.
- **CameraX partially done**: `CameraVideoQuality` and
  `CameraVideoSupport` are domain types and extension modes go through
  `CameraExtensionModes` in `:services:camera`. Still transitional
  `api()`: `NativeCamera` (the capture engine) and `PreviewView` in
  `CameraScreen`; the engine cascades into `CameraSessionToken`,
  `CameraVideoExport`, `CameraCodeDecoder` and the photo/video option
  types, so it moves with `:feature:camera`, not as a lone file.
- **Files infra partially done**: the two OkHttp usages outside Files
  moved behind `:services:network` (`ProtectedHttpFetch` for the
  webapp reader, `NextcloudNotesClient` for notes sync). Still
  transitional `api()` in `:services:files`: `ArchiveFs`/
  `ArchiveWriter`, the remote clients (cloud/OAuth/SMB/FTP/SSH/WebDAV),
  `CryptomatorCrypto` and `ComicArchive`, all sharing the UI-owned
  `Fs`/`FsEntry`/`RemoteModel` types — these move with
  `:feature:files`, starting from the `Fs` interface and models.

## Stage 4 progress — feature boundaries (2026-12-31)

All transitional `api()` declarations from stage 1 are gone; the usages
moved behind their boundaries and every declaration dropped back to
`implementation()` (allowlist entries removed):

- **Files**: `Fs`/`FsEntry`/path helpers/`CancelFlag` and the whole
  `Fs.kt` (Local/Root/Shizuku shell) moved to `:services:files`
  (`FsEntry.kind` stayed as a UI extension in `FsModel.kt`). The archive
  engine followed (`ArchiveFs`/`ArchiveWriter`/`ArchiveCrypto`/
  `ArchiveRar`/`Iso9660`/`ComicArchive`, RAR flavor backends in the
  module's `default`/`fdroid` source sets, tests moved with it), then the
  remote clients and vault (`services.files.remote` /
  `services.files.vault`; `ConnectionStore` keeps using `SecretBox` from
  `:services:comms`). OkHttp/sshj/smbj/commons-net/compress/tukaani-xz/
  zip4j/libarchive/bouncycastle are all `implementation()` now. The
  Files UI screens themselves stay in `:app:ui`; a `:feature:files`
  extraction of the screens is still possible but no longer blocked on
  infra types.
- **Health**: `FitHealthHub`, `FitHealthSharing` and
  `FitWeeklyWorkouts` moved to `:services:health`. The journal blocker
  was broken with a `FitShareQueue` outbox interface plus a
  `FitSharedExercise` domain type, both implemented/mapped by
  `FitJournalRepository`; `FitHealthShareWorker` stays in `:app:ui`
  because it constructs the repository. Health Connect is
  `implementation()`; tests moved with the code.
- **Camera**: the capture engine moved to `:services:camera`
  (`NativeCamera`, `CameraSessionToken`, `CameraCodeDecoder`,
  `CameraVideoExport`, `CameraRawCapture`, video option domain types).
  The engine API no longer leaks CameraX or Compose types:
  `createPreview` returns a plain `View`, `bind`/`focus` take `View`,
  zoom/exposure/rotation are exposed as domain values, and photo
  encoding is injected as a lambda so `CameraPhotoOptions` and the
  export pipeline stay in the UI. CameraX is `implementation()`;
  `CameraScreen` and the other camera UI stay in `:app:ui` pending a
  possible `:feature:camera` screen extraction.

Remaining `:app:ui` split work is screen-level feature extraction
(`:feature:files`, `:feature:camera`, `:feature:fit`, media, comms)
and shrinking the settings shell, per stages 2-3 above. No infra
library is re-exported through a boundary module any more.

## Stage 5 progress — screen-level feature extraction (2026-12-31)

Extracted feature modules (Kotlin package names kept unchanged, so
navigation routes, manifest class names and imports stay compatible;
`:app:ui` depends on each feature):

- `:feature:ui-common` — shared foundation first: composition locals,
  layout/spacing, theme (incl. `LauncherTheme`), virtual-app chrome,
  search/share chrome, weather chrome, photo helpers, files/media
  helpers (`FsModel`, `PreviewCatalog`, `DocumentTypes`,
  `GraphicPreviews`, trash dialogs, `RemoteVideo`), gauges, and the
  cross-feature contracts (`TelosActivityIntents` component-name
  intents for shell activities, `SyncTrash` hook registered by the
  shell at startup).
- `:feature:calculator` (6 main files + tests; QS tile manifest entry
  stays in `:app:ui`).
- `:feature:notes` (10 main files + tests; `notesModule` moved,
  `:app:app` depends on the feature directly).
- `:feature:weather` (12 main files + tests; settings weather screen
  stays in the shell, its route object lives in `:feature:ui-common`).
- `:feature:camera` (23 main files + unit tests; androidTests that
  reference shell routes stayed in `:app:ui`).
- `:feature:fit` (43 main files + tests; fit screens still use Health
  Connect record types directly, so the feature declares
  `androidx.health.connect.client` itself).
- `:feature:files` (34 main files incl. `remote/`, + tests; opens
  photo/document/trim/installer activities through
  `TelosActivityIntents`, sync trash through `SyncTrash`).

`:app:ui` still holds ~959 main-source files. Largest remaining
packages: settings (202), launcher shell (187), media (121),
component (83), comms (59), network (35), sync (23), keyboard (23),
desktopmode (22), system (20), downloads (19), store (12), games (11).

Remaining blockers / next steps, most isolated first:

1. Move the rest of `component/preferences/*`, `component/dialogs/*`
   and small shared pieces (`BaseActivity`, `MediaFrame`,
   `UriDeleteDialog`, `WebAppProfiles`, `DesktopLanPairClient`) into
   `:feature:ui-common`; that unblocks `:feature:sync`,
   `:feature:downloads`, `:feature:store`, `:feature:keyboard`.
2. Media (121 files: akou/docs/hub/music/photos/stremio/trim/tv/
   video/youtube) needs sub-feature extraction per subpackage, not a
   single move; docs/photos/video activities are already addressed
   through `TelosActivityIntents` from files.
3. Comms (59 files) is coupled to contacts/messages/calls activities,
   services and widgets; extract after media subpackages it uses.
4. Settings shell (202 files) shrinks last: move domain settings
   screens into the feature modules that own them once those exist
   (weather settings screen is the first candidate).

No Gradle compile was run for stage 5 (no Android SDK in the working
environment); CI must confirm the new modules, same-package splits
across modules, internal-to-public visibility changes, feature
dependency lists, manifest class resolution and androidTest deps.

## Stage 6 progress — remaining feature extraction (2026-12-31)

Extracted in bulk commits (package names unchanged; `:app:ui` depends on
each feature; deletions of the old copies follow as separate commits):

- **6a `:feature:ui-common` growth** — `component/preferences/*`,
  `component/view/*`, `component/colorpicker`, `component/dragndrop`,
  `component/emojipicker`, `component/markdown`,
  `RestrictedSettingsBanner`, `PerAppFontScaleSetting`, all of `ui/ktx`,
  `BaseActivity`, `UriDeleteDialog`, `WebAppProfiles`,
  `DesktopLanPairClient` (+ test), `AppLockSettingsRoute` (route object
  split from its settings screen, same pattern as weather).
- **6b feature modules** — `:feature:sync`, `:feature:keyboard`,
  `:feature:downloads`, `:feature:store`, `:feature:network`,
  `:feature:games`, `:feature:desktopmode`, `:feature:system`
  (including the `settings/freeze` screens and the
  `TelosShizukuAppsPanel` split out of the security hub).
  Shared pieces moved to `:feature:ui-common` first: `MediaFrame`
  (`MediaCommon`), `BlockListsSection`, `TelosPackageListRow`,
  `StatusTagChip`, `ShapedLauncherIcon`, `SearchablePicker`,
  `TelosFeatureHub`, `PrivilegedConnectionEffect`,
  `MissingPermissionBanner`, `ProvideLocals`/`ProvideCurrentTime`,
  `ui/modifier/*`, `BatteryIcon`. New contracts in
  `TelosContracts.kt`: `TelosActivityIntents.settings(...)` and the
  `AppLaunch` hook (shell registers `registerAppLaunchHook`, games use
  it instead of the shell `SearchableItemVM`); store opens the photo
  viewer through `TelosActivityIntents.photoViewer`.
- **6c media sub-features** — `:feature:media-akou`, `-music`,
  `-photos`, `-trim`, `-tv`, `-youtube`, `-docs` (including the
  `dev.ronova.docforge` Java sources), `-hub`, and `-video`
  (video + stremio combined: they import each other, so they are one
  module until the stream-cache types move down). Media root pieces
  (`MediaLibraryHeader`, `MediaTabButton`, `MediaPip`, `ViewerZoom`,
  `AudioSpectrumVisualizer`), `MediaAnimations`, `FileSelectionBar`,
  `PlaybackSleepTimerDialog`, `LauncherCard`, `MediaDuration` and
  `MicroGCheckHelper` moved to `:feature:ui-common`;
  `dragSelectList`/`dragSelectGrid` became public there.
- **6d `:feature:comms`** — comms + contacts together, including the
  direct-call/recents widget layouts and widget-info XML (manifest
  entries stay in `:app:ui`, resources merge from the feature);
  `CommsSettingsRoute` route object lives in `:feature:ui-common`.
- **6e settings domain start** — weather integration settings screen +
  VM moved into `:feature:weather` (own `BuildConfig.DEBUG`);
  `LocaleSettingsRoute` route object lives in `:feature:ui-common`.
  The settings shell itself remains in `:app:ui` and shrinks domain by
  domain from here.

Remaining in `:app:ui` after stage 6 (main sources, approximate):
settings shell (~180), launcher shell (187), component root pieces,
and the smaller packages (apps, applock, calendar, clock, common,
ermis, floating, help, islandoverlay, keepass, overlays, performance,
screenrec, screenshot, tiles, tools, trash, utils, voice, webapp,
webappspanel, agents, aether, assistant, backup, appmanagement, kmp).

No Gradle compile was run for stage 6 (no Android SDK in the working
environment): UNVERIFIED. CI must confirm the new modules and their
dependency lists, same-package splits across modules,
internal-to-public visibility changes, the `AppLaunch` hook
registration, widget resource merging, manifest class resolution for
activities/services/receivers that moved, and androidTest deps
(notably `:feature:system` Shizuku tests). Call-site mapping was done
from a recursive listing plus local grep over downloaded sources;
launcher/settings/media test sources were initially rate-limited
(HTTP 429) and the missing media files were fetched afterwards, so
internal-visibility call sites in still-unread launcher/settings
files are covered by making moved top-level `internal` declarations
public rather than by exhaustive grep.

### Stage 6 integration cleanup

The 339 duplicate app/UI paths are removed only after verifying their unique
feature-module counterpart and preserving their package declarations. The app UI
manifest remains in place. The media instrumentation suite must run the same
regressions in their owning feature APKs, and unit-test selection follows moved
sources even when the diff only removes the old copy. The shared UI boundary
now owns the previously missing settings/widget providers, surface tokens,
page transitions, tooltip and frame-monitor support; activity host interfaces
keep the settings and launcher-specific behavior without a feature-to-shell
dependency. Video intents preserve explicit components and preference/extra keys;
the document text decoder is shared without a reverse dependency.

Android compilation and tests remain subject to GitHub CI (no SDK in the
editing environment). Do not merge until the real builds and tests pass.
