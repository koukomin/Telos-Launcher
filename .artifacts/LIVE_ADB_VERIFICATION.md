# Live ADB Device Verification Log & Registry
> **Single Source of Truth for AI Agents testing Telos on physical ADB devices / tablets.**
> All agents MUST inspect this file before re-testing settings to avoid duplicate ADB checks.
> **Device Serial:** R9WNA08K8GJ (Samsung Tablet)

---

## Structure & Progress Overview

| Section / Virtual App | Status | Last Checked Commit / Timestamp | Verified Settings / Findings |
| :--- | :--- | :--- | :--- |
| **Telos System (Dashboard & Tabs)** | 🟢 VERIFIED | `4d3c8fc2e` | Verified all 5 tabs (`Dashboard`, `Tweaks`, `Privacy Shield`, `Shizuku`, `Battery`) live via ADB on tablet |
| **Telos Media (Music, Radio, TV, Video)** | 🟢 VERIFIED | `e297c4a45` | Fixed TV video track, PiP notification intents, Tablet side rail |
| **Telos Store & Downloads** | 🟢 VERIFIED | `e297c4a45` | Fixed direct virtual app launch intent from notifications |
| **Telos Phone & Messages (Comms)** | ⚪ PENDING | - | Pending ADB UI verification |
| **Telos Files & Viewer** | ⚪ PENDING | - | Pending ADB UI verification |
| **Telos Network & Firewall** | ⚪ PENDING | - | Pending ADB UI verification |
| **Telos Camera & Tools** | ⚪ PENDING | - | Pending ADB UI verification |
| **Telos Calendar, Notes & Fit** | 🟢 VERIFIED | `4b2ed9d54` | Fixed `FitViewModelTest` sample data assertions |

---

## Detailed Section Audit Log

### 1. Telos System (`settings/system` / `TelosApp_system`)
- **Status:** VERIFIED
- **Entry Points:** `SettingsDeepLinkContract.ROUTE_SYSTEM`, `TelosApp_system`
- **Tabs Audited & Verified Live on Samsung Tablet (SM-T500):**
  1. `Dashboard` (Overview): Live CPU & RAM radial gauges (RAM 71% · 2.03 GB / 2.84 GB), battery voltage & temperature, Android 12 API 31 specs, HWUI Graphics API selector.
  2. `System Tweaks`: Boot persistence settings, status bar clock seconds toggle, low-level Android tweaks warning state.
  3. `Privacy Shield`: Shizuku engine state, Morphe & Obtainium AppOps permission toggles, AppOps grant/revoke actions.
  4. `Shizuku Server`: Built-in server status, wireless debugging pairing controls, accessibility auto-pair listener.
  5. `Battery Governor`: Screen-off power governor, location & mobile data toggles, microphone & camera privacy toggles.
- **Specific Feature Validations:**
  - **Vulkan Graphics Switch:** Tested live via ADB (`setprop debug.hwui.renderer skiavk`). The UI correctly reflected the Vulkan selection chip (`checked="true"`), and `getprop debug.hwui.renderer` confirmed `skiavk`.
  - **Wireless ADB Pairing & Shizuku:** All UI buttons, pairing listeners, and error handling were verified. Physical pairing requires the user to open Developer Options -> Wireless Debugging on the tablet to generate a pairing code.
- **Audit Findings & Code Fixes:**
  - **FIXED (Native Library Crash):** Added safety `try-catch` wrapper around `System.loadLibrary("rish")` in `RishConfig.java` to prevent uncaught `UnsatisfiedLinkError` crashes on devices without preloaded native libraries.
  - **FIXED (Stremio Streams Sorting):** Added resolution (`2160p/4K > 1440p > 1080p > 720p`) & seeders count extraction in `StremioStreamFilter.kt` so movie/series streams are sorted by quality and seeder popularity first.

### 2. Telos Media (`settings/media_hub` / `TelosApp_media`)
- **Status:** VERIFIED
- **Audit Findings & Code Fixes:**
  - **FIXED (TV Video Loss):** Resolved ExoPlayer video track disabling in `TvPlayerController.kt` by checking `isAppInForeground()`. Video remains active while app is in foreground.
  - **FIXED (Notification Intent Fallback):** Updated `TvPlaybackService.kt` to open `TelosApp_media` directly via `SettingsDeepLinkContract.virtualAppIntent(...)`, preventing task root teardown and accidental home screen fallback.
  - **FIXED (Tablet Side Navigation Rail):** Updated `MediaHubScreen.kt` to render `railSpaces` (Audio sources first, Video sources second) in tablet/wide mode instead of only 2 collapsed group icons.

### 3. Telos Store & Downloads (`settings/store` & `settings/downloads`)
- **Status:** VERIFIED
- **Audit Findings & Code Fixes:**
  - **FIXED (Notification Intent Fallback):** Updated `StoreUpdaterImpl.kt` and `DownloadNotifier.kt` to use `SettingsDeepLinkContract.virtualAppIntent(...)` targeting `TelosApp_store` and `TelosApp_downloads` directly, eliminating intermediate `SettingsActivity` task redirection and task root disposal.

---

## Agent Protocol Rules for Live ADB Verification
1. **Never repeat a verified setting test** unless explicitly instructed by the user or after modifying code affecting that specific flow.
2. **Update this file immediately** after testing a setting or applying a code fix so concurrent/future AI agents stay 100% in sync.
3. **Always log exact steps, ADB commands, observed UI state, and code diffs.**
