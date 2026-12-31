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
