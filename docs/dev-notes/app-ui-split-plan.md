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
