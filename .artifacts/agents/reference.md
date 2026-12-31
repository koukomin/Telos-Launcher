# Architecture and built-in feature index

Part of `AGENTS.md`; binding when your change touches this area.

## Architecture

The codebase is split into ~4 dozen Gradle modules under four top-level groups, from highest to lowest level:

- **`:app`** — `:app:app` is almost empty, just the `Application` class (`LauncherApplication`, in `app/app/src/main/java/de/mm20/launcher2/LauncherApplication.kt`). `:app:ui` holds most of the UI; screens are being extracted into `:feature:*` modules.
- **`:services`** — higher-level business-logic APIs, one module per feature area (`:search`, `:icons`, `:widgets`, `:favorites`, `:tags`, `:badges`, `:music`, `:accounts`, `:backup`, `:plugins`, `:global-actions`, `:feed`, `:store`, `:freeze`, `:app-management`).
- **`:data`** — lower-level implementations, usually implementing interfaces defined in `:core:base` so that `:services` don't need to depend on `:data` directly (e.g. `:data:applications`, `:data:files`, `:data:calendar`, `:data:contacts`, `:data:websites`, `:data:wikipedia`, `:data:widgets`, `:data:database` (Room), `:data:plugins`, `:data:locations`).
- **`:core`** — foundational, mostly UI-agnostic building blocks: `:core:base` (core interfaces like `Searchable`/`SavableSearchable`, common data classes, utilities), `:core:preferences` (AndroidX Datastore), `:core:permissions`, `:core:i18n`, `:core:ktx`, `:core:compat`, `:core:profiles`, `:core:devicepose`, `:core:crashreporter`.
- **`:libs`** — standalone modules/forked third-party code with no dependency on `:core:base` (`:material-color-utilities`, `:nextcloud`, `:owncloud`, `:webdav`, `:address-formatter`).
- **`:plugins:sdk`** — public SDK (published to Maven Central as `de.mm20.launcher2:plugin-sdk`) that lets third-party apps implement search/weather/calendar plugins via content providers, without depending on internal launcher modules.

Note module naming is not perfectly consistent between directory layout and Gradle path — check `settings.gradle.kts` for the authoritative module list.

Dependency injection: **Koin**. Nearly every module has a `Module.kt` at its root defining a Koin module exposing that module's APIs to others. All per-module Koin modules are aggregated and started in `LauncherApplication.onCreate()`.

Other key libraries: Jetpack Compose + Accompanist (UI), Coil (images), KotlinX coroutines/serialization, AndroidX Room (database) and Datastore (preferences), Ktor (HTTP).

### Search architecture

Search is the core feature. `core/base` defines the common `Searchable`/`SavableSearchable` abstractions and `SearchableRepository` interface; each `:data:*` module (applications, files, contacts, calendar, calculator, websites, wikipedia, locations, unit converter, search-actions, etc.) implements search for its domain, and `:services:search` composes these into the unified search experience surfaced by `:app:ui`.

### Plugin system

External apps can extend Kvaesitso (weather, file/contact/places search, calendar) by implementing content providers using `plugins/sdk`, without needing the launcher's internal modules. `:data:plugins` holds low-level plugin APIs/access control; `:services:plugins` is the higher-level plugin management service (enable/disable/list). See `docs/docs/developer-guide/plugins/` for the plugin type contracts and `docs/docs/developer-guide/plugins/access-control.md` for the security model.

## Mandatory Feature Reuse & Built-in Capabilities Catalog (All Coding Agents)

Every AI coding agent working in this repository MUST comply with the following rule:
**NEVER write redundant or duplicate code from scratch when a built-in feature, service, or UI component already exists in Telos.** When implementing new requirements or capabilities, agents MUST inspect this index, reuse existing implementations via Koin DI / KMP interfaces, or extend and improve the built-in feature.

### Comprehensive Telos Feature & Module Index

1. **Search & Navigation (`:services:search`, `:core:base`, `:app:ui`)**:
   - Tiered match ranking (exact > prefix > substring > fuzzy search across apps, files, contacts, calendar, notes, web, actions).
   - 4 Cyber-Tech App Drawer animation styles (Classic Slide, Cyber-Matrix Reveal, Holo-Portal Expansion, Command Deck HUD) with live demo preview.
   - Android desktop / Dex-style windowing (`:services:desktop-mode`). The old JVM desktop module is gone; the native Linux desktop lives in `tools/telos-linux-de/`.

2. **Phone & Communications (`:services:comms`, `:data:contacts`)**:
   - Telos Phone: Dialer, recents, contacts, dual SIM support, call recording (VOICE_CALL, silence retry, Shizuku/root CAPTURE_AUDIO_OUTPUT), call screening (prefix/regex/outgoing, max priority), SIP.
   - Telos Messages: Default SMS/MMS conversations, scheduled messaging, spam repository.

3. **File Management & Storage (`:data:files`, `:libs:webdav`, `:libs:nextcloud`, `:libs:owncloud`)**:
   - Telos Files: Local/USB/remote storage, ISO/ZIP navigation, RAW/HEIC/HEVC previews, SMB by name/IP, archives, Cryptomator vaults, SSH keygen, Shizuku storage access, cross-storage search, direct network audio/video streaming.

4. **Media Suite (`:services:music`, `:services:feed`, `:app:ui`)**:
   - Telos Media: Central hub for Music, Radio, YouTube Music, local Video, YouTube, TV, and Stremio Fork. Features Listen/Watch/Live tabs, source chip memory, unified mini player, brightness/volume gesture rails.
   - Telos TV: Live IPTV channels (iptv-org), M3U import, playlist failover, Greek EPG & playlists, background playback, reconnecting & TV static effects.
   - Stremio Fork: Add-on manager & protocol client, stream discovery (web, torrent, YouTube), subtitles, Trakt watch sync, library/continue watching.
   - Telos Music & Video & Radio: Local library, artwork-tinted Now Playing, scrobbling, lyrics, tag editor, stream recording, Media3 + NextLib FFmpeg decoders (AC3, DTS, TrueHD).

5. **Network, Firewall & Tor (`:services:network`)**:
   - Telos Network: Rethink DNS VPN firewall engine, NextDNS profile analytics, allow/deny lists, DNS rewrites, Android system Private DNS via Shizuku, per-app/connection-type firewall, WireGuard per app, LibreSpeed network test.


   - Centralized Tor Service (`TorController`): Manages the Guardian Project Tor Android daemon (`org.torproject.jni.TorService`) with SOCKS5 and DNS proxy routing. Embedded modules must reuse this service rather than starting another Tor daemon.

   - Review the Daily Upstream Projects Sentinel Tor report. Keep Guardian Project tor-android updates in their own PR. Include upstream security notes and verify bootstrap, reconnect, and firewall/DNS routing before merging.

6. **Store, App Management & Smart Freeze (`:services:store`, `:services:freeze`, `:services:app-management`)**:
   - Telos Store: GitHub, F-Droid & Play Store app manager. Unfreeze & update pipeline.
   - Smart Freeze: Shizuku, root, Device Owner, and Island app freezing/hiding directly from launcher home screen.
   - ART Optimizer: Background compilation / profile optimization via Shizuku/root.

7. **Tools & Virtual Apps**:
   - Ermis (`:services:comms`): Native IMAP/SMTP email client with verified TLS, offline HTML rendering, folder management, Cc/Bcc, attachment support.
   - Telos Calendar (`:data:calendar`), Calculator (`:data:calculator`), Viewer (Photos & Documents), Camera (`:data:locations`), Voice Recorder, Notes, Screenshot & Screen Recorder, Keyboard (`:core:compat`).
   - Telos System (`:app:ui/system`): System HUD (CPU, RAM, IP addresses, processes, saved Wi-Fi, AppOps, tweaks, Privacy Shield, screen-off battery governor, built-in Shizuku server).

8. **Cyber-Tech UI Design System (`app/ui/.../component`)**:
   - `Modifier.telosTechCard(...)` / `telosTechSurface(...)` for neon border glass cards.
   - `TelosTechPill` for capsule tabs and mode choices.
   - `TelosDotMatrixText` and `CyberGauges` / `TelosRadialGauge` for telemetry HUDs and metrics.
   - `TelosCommandHud` / `TelosHudIcon` for search, filter strips, and bulk action HUDs.
   - `virtualAppPopup()` for opaque popups over glass.

### Delivery gates

- Implement and verify behavior in code, not only in screenshots or prose. Do not mark tasks complete without a passing build and relevant tests or an explicit explanation of what could not be tested.
- Preserve existing launcher functionality and avoid unrelated UI changes.
- Submit changes in a PR; do not merge or release unless explicitly instructed.

## Python tooling (do not scatter scripts)

Keep Python under `tools/` (and `docs/scripts/` / `.github/scripts/` for docs/CI only). Supported trees: `tools/i18n/`, `tools/translations/`, `tools/validation/`, `tools/performance/`, plus release helpers `tools/release-*.py`. **Do not** leave one-shot `patch_*.py` / `fix_*.py` in the repository root — edit sources directly or add a maintained tool under `tools/` with a README.

## Keeping README, docs and Pages up to date

`readme.md` is the public face of the project. The VitePress tree in `docs/` is the GitHub Pages site. Whenever you add or change a user-visible feature, or you port, adapt or take design from another project, update **readme, docs and Pages in the same commit**:

- add the feature to the matching list under "Features" (move it out of "Planned" if it was there);
- update the matching user-guide page under `docs/docs/user-guide/` and, for internals, `docs/docs/developer-guide/`;
- add or update the project in the "Projects Telos is based on" table with its link and license
  (check the license is GPL-3.0 compatible before copying code) and keep its copyright notice in
  `THIRD_PARTY_NOTICES.md`;
- do not describe anything that is not implemented.

## Documentation

Docs live in `docs/` (a VitePress site, published as GitHub Pages at https://koukomin.github.io/Telos-Launcher/ and historically at https://telos.mm20.de). Every user-visible or architectural change must update, **in the same change**:

- `readme.md` (feature lists, based-on table, status text);
- the matching pages under `docs/docs/` (user guide and developer guide);
- `THIRD_PARTY_NOTICES.md` when a library or license changes.

Check `docs/docs/developer-guide/` before structural changes. Do not describe anything that is not implemented.
