# Performance

Telos has far more in it than a plain launcher: a phone app, players, a store, a file manager, overlays.
This page explains how it stays light, what you can tune, and what it costs. It is written from the build
files and settings screens, not from benchmarks: **no measured numbers are published**, and the baseline
profile is hand-written, not measured on a device.

## What you can tune

Settings > Advanced > **Performance** (summary: "Animations, search speed, caching").

## ColorOS app switching and Recents

On OnePlus, OPPO and realme devices, Telos leaves UI thread scheduling and
launcher process importance to Android. Earlier builds applied manual priority
overrides during launcher startup. Starting with 1.45.75, those overrides are
skipped on ColorOS-family devices to improve compatibility with system task
animations. ART compilation and the normal Android task history are retained.
Device verification of the reported black or empty Recents screen is pending.

## Graphics API (Vulkan / OpenGL)

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:d3973f7edb67801c35d06b83c18ec2eec0acf86d5be383983c76e62fe10d99d0 -->

Open [Telos System → Dashboard → Graphics API](../system/#where-to-change-settings). This is Android's HWUI override, not an API override for games or other apps that choose their own renderer. The property row confirms what Android reports, and its new value takes effect in a process after that process restarts. Shizuku, root, or an authorized ADB shell is required to write the override. With **Restore after reboot** enabled, Telos restores the last verified override when a privileged backend becomes available.

<!-- /coderabbit-ai-generated:v1 -->

| Setting | Where | Default | Range | What it does |
| --- | --- | --- | --- | --- |
| Reduce animations | Performance > Animations | Off | On or off | Makes transitions instant and also switches the bounce off. Covers most, but not all, motion |
| Animation speed | Same | 1.0 | 0.5 to 2.0 (steps of 0.25) | Scales the duration of fade and effect motion. Only shown while reduce animations is off |
| Bounce physics | Same | No bounce | 0 to 100 percent | How much gesture release animations overshoot before settling |
| Search delay | Performance > Search | Off (0 ms) | 0 to 500 ms (steps of 50) | Wait this long after the last keystroke before searching |
| Icon cache size | Performance > Caching | 200 | 50 to 500 (steps of 50) | Number of icons kept in memory |
| **ART App Optimizer** | Performance > ART App Optimizer | Off | On or off | Pre-compiles Android apps using Shizuku or root (`cmd package compile -m speed -f`) |
| • Profile mode | Same | `speed-profile` | `speed-profile`, `speed`, `everything`, `--reset` | Target AOT compilation level |
| • Differential Audit | Same | Live scan | Auto | Categorizes apps into Up-to-Date, Needs Optimization, and Degraded |
| • Smart Optimization | Same | Default action | Button | Compiles only degraded and unoptimized apps to minimize time and NAND wear |
| • Skip & Strip Frozen Apps | Same | Off (`false`) | Off / Skip / Strip | Off keeps frozen apps compiled for instant launch; On can strip `--reset` binaries |
| • Profile Diagnostic | Same | Auto | Auto | Detects Baseline/Cloud profiles; auto-upgrades empty profiles to full `speed` |
| • Cold-Start Benchmark | Same | Per app | Button | Tests cold startup latency (`am force-stop` + `am start -W`) before and after |
| • SQLite Maintenance | Same | Off | Button | Executes `VACUUM; REINDEX;` to defragment internal SQLite databases |

Reading the table:

- **ART app list.** Scroll down to the per-app section to search by name or package and filter
  All, Needs optimization, Optimized, Degraded or Frozen apps. Swipe the filter strip horizontally
  to reach every option, including when using large text.
  Selecting a filter only changes the displayed list; optimization still requires its own action.

- **Search delay.** With 0 ms every keystroke starts a search. A value of 100 to 150 ms means that while you
  type fast, only the final text is searched. It saves work on slow devices and feels less instant on fast
  ones.
- **Icon cache size.** A larger cache means less re-decoding when you scroll back through results, at the
  cost of memory. The cache is resized live.
- **Background note.** The page itself points out that background updates (currency rates, weather) already
  wait for a network connection, and currency updates also wait until the battery is not low.

## Settings that cost something

Not in the Performance page, but worth knowing:

| Setting | Cost | Cheaper option |
| --- | --- | --- |
| [Video wallpaper](./home-screen#wallpaper) | Continuous decoding and drawing | Keep **Pause in Battery Saver** and **Pause on overheating** on (both default), or use a photo |
| Blur wallpaper | A blur effect over the wallpaper (on by default, radius 32) | Turn it off, or lower the radius |
| [Floating launcher](./desktop-and-overlays#floating-launcher), [Dynamic Island](./desktop-and-overlays#dynamic-island), [App Lock](./privacy-protection#app-lock) | Each is a foreground service with an overlay window, only while switched on | Leave off what you do not use |
| Online results as default filter | Network on every keystroke, see [Search](./search#online-results) | Leave online off by default |
| Many search sources | Each enabled source runs per query | Switch off sources you never use (Settings > Search) |
| Places, Wikipedia | Delayed by 250 and 750 ms so they do not run per letter | Already throttled |
| Notification badges | A notification listener | Switch off badges if not needed |

## How Telos keeps itself light

### Startup

On every process start the application class does a fixed amount of work:

1. Starts the dependency injection container with all feature modules (about 50).
2. Installs the crash guard exception handler, see [Privacy and protection](./privacy-protection#crash-guard).
3. Restarts the overlays that you have switched on (floating launcher, Dynamic Island, App Lock), only if the
   overlay permission is still granted.
4. Schedules the Store update check as one unique periodic job (safe to call on every start).
5. Runs the virtual app guard and the video settings mirror on a background dispatcher, not on the main
   thread.

What is **not** done at startup: decoders, the torrent engine and the SIP stack are created on first use,
and player services start only when something plays.

In the separate video player process the application class returns right away, with no dependency
injection and no settings store.

### Baseline profile

The file `app/app/src/main/baseline-prof.txt` tells Android which code to compile ahead of time, so the
first launch is faster. It is **hand-written** and covers the application class, the launcher UI, the
theme, the base UI package and the preferences. Compose and AndroidX ship their own profiles, which the
Android Gradle plugin merges in.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a7fa8964191d3f94e4af0d1d53b26d540fc6bfaaf17321694139d4990e8861d0 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e6d6ca6781ce984b96524636090d4cb2624b69cdcc319bd14ef158a392268892 -->

::: warning Not a measured profile
The checked-in rules are hand-written; no Samsung measurement has been collected.
:::

The `:baselineprofile` module contains a launcher-startup profile generator targeting the default release package. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:01055eae701657fcae65fee04c30b2f43556fe05149f5a5c1f78b1e048c2f655 -->

The generator requires Android 9/API 28 or later: API 28–32 devices must be rooted, while Android 13/API 33 and later can be unrooted.

<!-- /coderabbit-ai-generated:v1 --> <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:aa277de339d4a7167039872df0dc7d2ca684f5d2e076b85c62a3896e5f0eee03 -->

With USB debugging enabled, run `./gradlew :app:app:generateDefaultReleaseBaselineProfile`. This installs a non-minified target and the generator test on the connected device. The task graph and generator APK were checked without a device; actual collection is unverified. Inspect the generated rules and compare startup times on the same physical device before and after.

<!-- /coderabbit-ai-generated:v1 --> Keep the existing hand-written rules until the generated profile has been reviewed. Generation and measurement require a suitable device. See the [Android Baseline Profile guide](https://developer.android.com/topic/performance/baselineprofiles/create-baselineprofile).

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

### Search work

- App search normalizes each app name once and caches the result per normalizer, then keeps only matches
  with a score of at least 0.8.
- Local file search stops after ten matches or 500 scanned rows. Contact search stops at about fifteen.
- Slow remote sources are delayed, and their results arrive as they finish.

### Apps that are switched off cost nothing

A Radio, Music, Video or Photos app that is hidden has its manifest components disabled and its service
stopped. See [Privacy and protection](./privacy-protection#idle-behavior).

## APK size choices

These are visible in the build files. The final size depends on the build, and none is promised here.

| Choice | Effect |
| --- | --- |
| One APK per CPU type: **arm64-v8a**, **armeabi-v7a** and **x86_64** (`-Ptelos.abi`) | Each stable release APK includes native libraries for its selected ABI rather than bundling every ABI. Actual package size depends on the build |
| R8 minification and resource shrinking in release and nightly builds | Removes unused code and resources. Debug builds skip it |
| R8 full mode, with optimization enabled | Inlining, dead code removal and constant propagation (an old setting that disabled optimization was removed) |
| `Log.v` and `Log.d` calls stripped in release builds | Less code and no logging cost |
| R8 obfuscation is **on** in release and nightly builds | Shorter class and member names, so smaller DEX. Stack traces need the build's `mapping.txt` (kept as a CI artifact) and `retrace` to be read. `-Ptelos.keepNames=true` turns renaming off |
| One APK, two flavors (`default` and `fdroid`) | No separate APK per feature |
| Bouncy Castle uses the version pinned in `gradle/libs.versions.toml` | Keeps the provider version consistent; see the dependency security guide for current advisory status |
| Bouncy Castle keep rule limited to its security providers | R8 removes the Bouncy Castle classes that neither Telos nor the providers use |
| Picnic lookup tables left out of the APK | About 1 MB of Bouncy Castle data files for a signature scheme Telos does not use |
| Only the translated languages are packaged (`localeFilters`) | Library translations for languages Telos does not support are dropped from `resources.arsc`, which is stored uncompressed |
| Minimum Android 8.0 (API 26) | One APK for every supported release |

::: tip Keep rules in mind
Libraries that use reflection or JNI (Shizuku, the SSH, SMB and FTP clients used by Telos Files, libtorrent4j,
firestack, Tor, baresip) have keep rules, which limits how much R8 can remove or rename.
:::

## Low-end device checklist

1. Settings > Performance: switch on **Reduce animations**, set **Search delay** to 100 or 150 ms.
2. Use a photo wallpaper (or none), turn off **Blur wallpaper**.
3. Switch off search sources and widgets you do not use, and keep **Online results** off by default.
4. Leave the floating launcher, Dynamic Island and App Lock off unless you need them.
5. Switch off Telos apps you do not use in the [Store](../store/). Their components are then disabled.
6. Use [Smart Freeze](../freeze/) for apps you rarely open.

## Limitations

- No benchmark numbers exist for startup time, memory or APK size.
- The baseline profile is a first guess.
- The application class still starts all feature modules eagerly.
- Some motion is not covered by **Reduce animations**.


<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:fec39597efa063c577ee99d2d28f5b3d54616213d2cf06e4df6350cf24acd230 -->

## Scrolling through launcher icons

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:9265f757da04a83f7e7bc6f78de4fa5ed12a74759c056bd97a9b466497d1f020 -->

Rendered icons are kept in a shared byte-bounded cache, separate from the configurable icon-count cache above. With automatic optimization enabled, its budget is 1–8 MiB based on the app memory class, device RAM and Android memory-pressure signals; low-memory devices are capped at 2 MiB and pressure can reduce the limit to 1 MiB. Android memory-pressure callbacks clear it. The budget is re-evaluated when the launcher resumes or the setting changes. With automatic optimization off it uses 4 MiB. These are heuristics; actual smoothness and memory use require measurement.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->


<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:0687bcee4ea4d468dbde450c76f4e97499da67a5344d4c884f80fd9a48afa932 -->

## Automatic device optimization

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:05dddbf6c5b4feb89cb8fdade6e3ad04576040acdce8603634c99ce63850813b -->

The launcher checks Android’s low-memory flag, total RAM and CPU count locally. On devices reported as low memory, with at most 2.5 GiB RAM or at most two CPU cores, it skips preloading every app icon in the background; icons still load when needed.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:bc833a70305d6cb13c7f7f031256878073ad50eae47d494e852eaa62c732d052 -->

While the launcher is resumed and the drawer is scrolling, Android reports window frame durations. Telos compares each valid frame with its deadline (or the display refresh interval on Android 11 and older). After two complete 60-frame windows with at least 40% late frames, animated decorative borders become solid and glass highlights are suppressed. Four complete windows with at most 15% late frames restore them; 30 seconds without scrolling also resets the adjustment. Windows with dropped reports do not change the setting. This is a local heuristic, not a benchmark or proof that it improves a particular device. Wallpaper blur and saved appearance settings are unchanged. Turning **Automatic device optimization** off under **Performance → Caching** stops sampling and restores the chosen effects.

<!-- /coderabbit-ai-generated:v1 -->

### Measure on an Android device

Connect the device with USB debugging enabled and use the package installed on that device. For the debug build use `com.dimitris.telos.debug`; for the release build use `com.dimitris.telos.release`. Reset Android’s graphics statistics with `adb shell dumpsys gfxinfo com.dimitris.telos.debug reset`, scroll the drawer, then capture `adb shell dumpsys gfxinfo com.dimitris.telos.debug framestats`. The system report covers the app window, so compare equivalent scrolls and device conditions. On debug builds, `adb shell setprop log.tag.TelosFrameStats DEBUG` followed by an app restart enables `adb logcat -s TelosFrameStats:D`; each completed sample reports frame count, late frames, mean duration in nanoseconds, dropped metric reports and whether decorative effects are reduced. No measurements from the Samsung tablet have yet been collected.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->


<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:0a6f60a54b8ff66b143320f6fa428393dd8c4afd9e9dbd63b105b625627224e2 -->

## Performance status and repeatable captures

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:353ef52ab414a17cf3c0c4ef995a77ec9d4b244a1f424680d820583233e286ae -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3949342f0f075a3716adfcb6479bd9af2d8b4edd46761a4efea43a857365e8de -->

**Performance → Performance status** shows the last 60-frame drawer sample: mean and 95th-percentile duration, late-frame count, and the number of dropped metric reports. A dropped report means a measurement callback was lost; it is not a count of frames that missed the display deadline. Incomplete samples may not represent the whole scroll. The page also shows whether decorative effects are reduced and icon preloading is limited. RAM and cache usage are snapshots taken when the page opens or automatic mode changes; the cache limit updates when its budget changes. The latest sample stays in memory until the process ends. An unknown value means no sample or memory reading is available.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:d2efd963d859b0d7a270ae14f3253058a7907676e67db444b0da40d1e1ba76af -->

Under **Drawer comparison**, scroll until a sample is available, then choose **Save** to keep it as a baseline. Scroll again and return to compare the latest sample, including the 95th percentile and dropped metric reports. Baselines saved before these details were added show them as unknown. One user-saved aggregate persists locally across app restarts and updates; **Clear** removes it. It is excluded from Android cloud backup and device transfer. Compare equivalent scrolling, screen refresh rates, settings and device conditions; the numbers do not prove a cause or improvement.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

To collect comparable samples, connect a device, open Telos and run `python3 tools/performance/collect_drawer_sample.py --serial SERIAL --package com.dimitris.telos.debug --output before --seconds 30`. Scroll the drawer during the timed capture. Repeat on the same device after installing the candidate build, with the same settings and scroll pattern, using `--output after`. Replace the package ID with the installed build’s ID. Each new directory contains the device model and Android version, frame statistics, and memory snapshots before and after scrolling. The tool resets Android graphics counters for the selected package. No Samsung device result has been collected in this sandbox.

<!-- /coderabbit-ai-generated:v1 -->


<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e733be06072957ee0832b52d42ebcfed3377f2bc0950c2f7f59fe9c2d7e961b8 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:37be480c35e3e912b922c92116c27e932ce561dffeda971a7a4bad20f2a9f490 -->

Icon cache entries include their requested pixel size. On devices where background preloading is enabled, the launcher preloads the configured drawer icon size rather than a fixed size. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:93058bb7439d880764ee2abf1a32ed350feeb41165a83ae7def0da10608324fe -->

Drawer items use bounded movable Compose content to retain state when uniquely keyed items move between composed rows.

<!-- /coderabbit-ai-generated:v1 --> The registry holds at most 500 entries; duplicate keys use normal row content. An Android test covers movement between visible rows, but execution on a device is still outstanding. No device timing result has been collected.

Digital and binary clocks without seconds observe minute changes; clocks with seconds and styles with second-dependent motion continue to update every second. On wide tablet layouts, **Settings → Icons → App drawer** can place the compact search bar at the start edge or end edge according to the language direction.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->
