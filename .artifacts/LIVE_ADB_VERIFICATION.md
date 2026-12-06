# Live ADB Device Verification Log & Registry
> **Single Source of Truth for AI Agents testing Telos on physical ADB devices / tablets.**
> All agents MUST inspect this file before re-testing settings to avoid duplicate ADB checks.
> **Device Serial:** R9WNA08K8GJ (Samsung Tablet)

---

## Structure & Progress Overview

| Section / Virtual App | Status | Last Checked Commit / Timestamp | Verified Settings / Findings |
| :--- | :--- | :--- | :--- |
| **Telos System (Dashboard & Tabs)** | 🟡 IN_PROGRESS | `e297c4a45` | Testing `shield`, `shizuku`, `tweaks`, `battery` tabs & settings |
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
- **Status:** IN_PROGRESS
- **Entry Points:** `SettingsDeepLinkContract.ROUTE_SYSTEM`, `TelosApp_system`
- **Tabs Audited:**
  1. `Dashboard` / Overview telemetry: CPU, RAM, Battery, IP, Storage
  2. `Privacy Shield`: Shizuku / Root permission toggles, AppOps integration
  3. `Shizuku Server`: Built-in Shizuku pairing status & process binding
  4. `System Tweaks`: HWUI renderers, ART optimization, memory governor
  5. `Battery Governor`: Screen-off governor, battery optimization whitelist
- **Audit Findings & Code Fixes:**
  - *In Progress...*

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
