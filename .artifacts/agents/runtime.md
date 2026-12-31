# Performance, persistence and playback rules

Part of `AGENTS.md`; binding when your change touches this area.

## Performance, memory and APK size rules

Telos runs as the home screen, so every agent (Devin, Copilot, ChatGPT, Claude) working on this repo follows these rules. Fix real problems; do not refactor working code only to match a checklist.

**Main thread**
- No disk, network, database, `ContentResolver` or call-log work on the main thread. Use `suspend` functions with `withContext(Dispatchers.IO)` (or `Default` for CPU work), and collect `Flow`s instead of reading them once.
- No new `runBlocking` in app code. Inside a coroutine, call `first()` directly. Outside one, launch in a scope (`containedScope(...)` from `core:base`, `lifecycleScope`, `viewModelScope`) and come back to `Dispatchers.Main` to touch the UI.
- `SharedPreferences`: use `apply()`. `commit()` is only for writes that must be on disk before the process can die (crash-recovery state such as `VirtualAppGuard`), and never on the main thread.
- Do not start heavy work in `Application.onCreate`. Create engines, decoders and services on first use.
- Battery: no GPS/network location loops on the home screen. Search location and weather use coarse, cached updates. Periodic WorkManager jobs require `setRequiresBatteryNotLow(true)` unless the user asked for a live check. Do not poll CallScreening or the dialer blocklist; it stays event-driven when enabled. Do not add wake locks or foreground services for launcher idle. Sensor listeners unregister when the lifecycle is below STARTED. Never trade home-screen frame time for extra battery savings.

**Compose**
- Wrap derived values in `remember(keys)` or `derivedStateOf`. No sorting, filtering, parsing, `Regex(...)`, `SimpleDateFormat(...)` or object allocation directly in a composable body or in `drawBehind`/`onDraw`.
- Long or unbounded lists use `LazyColumn`/`LazyRow`/`LazyVerticalGrid` with stable `key`s.
- Pass lambdas or `State` down instead of rapidly changing values (scroll offsets, animations) so only the reader recomposes.

**Memory**
- Never keep an `Activity`, `View` or composable-scoped `Context` in a static field, `object`, singleton or long-lived scope. Use `context.applicationContext` there.
- Close `Cursor`s, streams and `ParcelFileDescriptor`s with `use { }`. Recycle or cache bitmaps through the existing caches (`FileThumbs`, Coil); decode them at the size shown.
- Compile `Regex` once (top-level or class-level `val`), not per call or per loop iteration.
- Prefer primitive types (`Int`, `Long`, `IntArray`) in hot loops; avoid boxing collections there.

**APK size**
- Before adding a dependency, check if an existing one already does the job. Pin shared libraries (Bouncy Castle, OkHttp, Kotlin) to one version.
- Keep rules must be narrow: keep only what is loaded by reflection or JNI, never `-keep class some.library.** { *; }` for a whole library without a reason written next to it.
- Large assets (fonts, models, lookup tables) need a reason. Exclude unused library data files in `packaging.resources.excludes`.
- A new language needs its code added to `localeFilters` in `app/app/build.gradle.kts`, or its translations will not be packaged.
- Native libraries stay split per ABI (`-Ptelos.abi`). Do not add x86 or universal builds.
- Release and nightly builds keep R8 minification and resource shrinking on.

## Restart and update continuity

New Store profiles default to automatic non-Play updates. Preserve an existing
explicit opt-out. The global auto-install switch is a master switch; per-app
false, pinning, tracking-only and background exclusion must still win. Never
automatically take over an install managed by com.android.vending. Session
installers still require Android confirmation; do not promise silent updates
without a supported privileged installer. Defer launcher self-updates while an
alarm is scheduled, without blocking unrelated app updates.

Use PersistentUiState for small navigation choices and PersistNavigation for
virtual-app route stacks in standalone and embedded hosts. Do not persist
passwords, confirmation dialogs or pending destructive actions. Keep snapshots
bounded, load/serialize them off the main thread, and retain the route-name R8
rule. Files owns its existing workspace persistence. Alarm definitions and Network
intent/configuration are durable independently of screen navigation. Never claim
crash/update recovery is device-verified based solely on reading the code.

Virtual-app task redirects must finish and remove a redirect-only Settings root on both onCreate and onNewIntent. Do not retain explicitly finished virtual-app document tasks in Recents. Keep unfinished-task/process recovery separate from explicit close; no lifecycle callback should relaunch a closed app.

Media playback controls must respond to taps across the full player surface, including portrait letterbox regions. Keep system bars synchronized with controls visibility instead of hiding them on each recomposition. Do not pause TV merely on app switching with background playback enabled. Every media session needs its own notification ID, including local and isolated video; preserve stop/pause and user opt-outs after background-policy migration.

Stremio playback preferences use ordered primary/secondary audio and subtitle languages; empty primary subtitles disables text tracks and automatic subtitle lookup. Scope these preferences to Stremio launches, including the isolated player process. The 1/2/5/10/20 GB choice is an LRU HTTP cache per player process, not a total torrent staging quota. Never describe it as a cap on all torrent disk usage. Network/speed controls reuse the shared TorrentSession settings rather than create a second torrent engine.

Subtitle selection uses a searchable, scrollable bottom sheet with explicit selected/off state and fixed file/online actions; keep it usable in landscape and with large fonts. Stremio autoplay is opt-in, uses only catalog-provided episode IDs and the same add-on/transport, with one bounded request on actual playback end. Never autoplay external-browser streams or random files from a multi-file torrent. Resolution/size/screener preferences only filter metadata, never alter playback: preserve unknown metadata and fail open for manual browsing, but stop automatic continuation if no candidate matches.
