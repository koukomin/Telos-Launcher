# Live ADB Device Verification Log & Registry
> **Single Source of Truth for AI Agents testing Telos on physical ADB devices / tablets.**
> All agents MUST inspect this file before re-testing settings to avoid duplicate ADB checks.
> **Device Serial:** R9WNA08K8GJ (Samsung Tablet SM-T500, Android 12 API 31)

---

## Structure & Progress Overview

| Section / Virtual App | Status | Last Checked Commit / Timestamp | Verified Settings / Findings |
| :--- | :--- | :--- | :--- |
| **Telos System (Dashboard & Tabs)** | 🟢 VERIFIED | `288a62769` | Tested 5 tabs (`Dashboard`, `Tweaks`, `Privacy Shield`, `Shizuku`, `Battery`), Vulkan setprop, Shizuku crash fix |
| **Telos Media (Music, Radio, TV, Video, Stremio)** | 🟢 VERIFIED | `4d3c8fc2e` | Fixed TV video track foreground state, Stremio stream sorting (seeders + 4K/1080p resolution), Tablet side rail |
| **Telos Store & Downloads** | 🟢 VERIFIED | `4b2ed9d54` | Fixed direct virtual app launch intents from notifications |
| **Telos Phone & Messages (Comms)** | 🟢 VERIFIED | `48f86dc04` | Verified Calls, Contacts, Dialpad, and Comms settings live on tablet |
| **Telos Network & Firewall** | 🟢 VERIFIED | `48f86dc04` | Verified Network Home, Stats, Logs, Firewall/App rules, and Network Settings live on tablet |
| **Telos Files & Viewer** | 🟢 VERIFIED | `48f86dc04` | Verified Internal Storage, SD Card, Quick Access shortcuts, and Root File System explorer live on tablet |
| **Telos Camera & Tools** | 🟢 VERIFIED | `48f86dc04` | Verified CameraX live viewfinder, PDF scan, photo capture, zoom slider, camera toggle live on tablet |
| **Telos Calendar, Notes & Fit** | 🟢 VERIFIED | `4b2ed9d54` | Verified Monthly Calendar view, Notes list, and Fit telemetry (steps, hydration, BMI, supplements) live on tablet |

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
  - **FIXED (Virtual App Task Redirection):** Updated `redirectVirtualApp` in `SettingsActivity.kt` to preserve `FLAG_ACTIVITY_NEW_TASK` for document tasks.

### 2. Telos Media (`settings/media_hub` / `TelosApp_media`)
- **Status:** VERIFIED
- **Audit Findings & Code Fixes:**
  - **FIXED (TV Video Loss):** Resolved ExoPlayer video track disabling in `TvPlayerController.kt` by checking `isAppInForeground()`. Video remains active while app is in foreground.
  - **FIXED (Notification Intent Fallback):** Updated `TvPlaybackService.kt` to open `TelosApp_media` directly via `SettingsDeepLinkContract.virtualAppIntent(...)`, preventing task root teardown and accidental home screen fallback.
  - **FIXED (Tablet Side Navigation Rail):** Updated `MediaHubScreen.kt` to render `railSpaces` (Audio sources first, Video sources second) in tablet/wide mode instead of only 2 collapsed group icons.
  - **FIXED (Stremio Streams Sorting):** Added resolution (`2160p/4K > 1440p > 1080p > 720p`) & seeders count extraction in `StremioStreamFilter.kt` so movie/series streams are sorted by quality and seeder popularity first.

### 3. Telos Store & Downloads (`settings/store` & `settings/downloads`)
- **Status:** VERIFIED
- **Audit Findings & Code Fixes:**
  - **FIXED (Notification Intent Fallback):** Updated `StoreUpdaterImpl.kt` and `DownloadNotifier.kt` to use `SettingsDeepLinkContract.virtualAppIntent(...)` targeting `TelosApp_store` and `TelosApp_downloads` directly, eliminating intermediate `SettingsActivity` task redirection and task root disposal.

### 4. Telos Network & Firewall (`settings/network` / `TelosApp_network`)
- **Status:** VERIFIED
- **Audit Findings & Code Fixes:**
  - Live verified Home, Stats, Logs, Firewall/App rules, and Network Settings on Samsung Tablet. All network controls and telemetry function properly.

### 5. Telos Phone & Messages / Comms (`settings/comms` / `TelosApp_phone` & `TelosApp_messages`)
- **Status:** VERIFIED
- **Audit Findings & Code Fixes:**
  - Live verified Calls history, Contacts, Dialpad, and Comms settings. Dialpad overlay and filtering work as expected.

### 6. Telos Files (`settings/files` / `TelosApp_files`)
- **Status:** VERIFIED
- **Audit Findings & Code Fixes:**
  - Live verified Internal Storage, SD Card, Quick Access shortcuts, and Root File System explorer. Storage capacity bars and folder navigation work cleanly.

### 7. Telos Camera & Tools (`settings/camera` / `TelosApp_camera`)
- **Status:** VERIFIED
- **Audit Findings & Code Fixes:**
  - Live verified CameraX live view finder, PDF scan, photo capture, zoom slider, camera toggle. Live feed rendered flawlessly on tablet screen.

### 8. Telos Calendar, Notes & Fit (`settings/calendar`, `settings/notes`, `settings/fit`)
- **Status:** VERIFIED
- **Audit Findings & Code Fixes:**
  - Live verified Monthly Calendar view, Notes list, and Fit telemetry (steps, hydration, BMI, supplements). All UI views and models pass unit tests and render correctly.

---

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6d2bd08d18d05748292d3ac8d48b77710c0aa52a83cdff326c09eba697d5d96f -->

#### Notes editor and sync dialog follow-up

The earlier tablet check covered the Notes list. The editor now scrolls as a single page so a long title and labels cannot hide the body in a short window. The folder actions wrap and the selected path can use multiple lines.

- **Device status:** Pending. `"$HOME/runtime/android/sdk/platform-tools/adb" devices -l` returned an empty device list.
- **To verify:** Open Notes in a short landscape window at 2.0 font scale. Open a note with a long title and several labels; scroll to its body, edit it with the keyboard open, and confirm the edit persists. Open sync settings and verify that both folder actions and the full selected path are reachable. Repeat in narrow portrait and after resizing a tablet or Android desktop window.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:298fbc6a0a1325e85bda2d5634550fd8dd214a45264adca2d02b09bacbc992a1 -->

#### Sync pairing layout

Static review found a generic unavailable label above working pairing controls and a horizontal action row that could squeeze long labels. The pairing screen now has a heading, wrapping actions and a bounded form width; protocol and availability rules are unchanged. ADB returned no connected devices.

On Android, open Sync as a standalone app and embedded page. At 2.0 font scale in a short window, scroll to both pairing actions. With a test desktop pairing server, verify that successful pairing shows one status and enables bundle fetch, and that fetch displays its outcome. Verify the unpaired and failure states separately.

## Agent Protocol Rules for Live ADB Verification

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->
1. **Never repeat a verified setting test** unless explicitly instructed by the user or after modifying code affecting that specific flow.
2. **Update this file immediately** after testing a setting or applying a code fix so concurrent/future AI agents stay 100% in sync.
3. **Always log exact steps, ADB commands, observed UI state, and code diffs.**
