# Telos Launcher — Unified UI, Theme & Responsive Architecture Plan (Crash-Recovery Tracker)

> **Crash-Recovery Protocol for AI Agents:**
> If Android Studio crashes or the session resets, open this file FIRST, run `git status` and `git diff --stat`, find the first unchecked (`[ ]` or `[~]`) step below, verify compilation of completed steps (`./gradlew :app:ui:compileDefaultDebugKotlin`), and resume from that exact step. Update checkmarks (`[x]`) on disk **before** running heavy Gradle builds.

## Baseline State
- **Started From:** `main` at `69f073270` / `release` at `590ab6e34` (`v1.46.94`)
- **Audit Baseline (`:app:ui` — 1,168 files / 214,288 LOC):**
  - `24` custom header composables, `35` raw `TopAppBar`s, `40` raw `Scaffold`s, `65` manual back buttons.
  - Double headers & double back buttons when child screens (`FreezeDashboardScreen`, `VirtualAppsManagerScreen`, `ContactsScreen`, etc.) render inside hub tabs (`AppsScreen`, `CommsDashboardScreen`, `SystemDashboardScreen`, `MediaHubScreen`, etc.).
  - Phantom back buttons on Launcher horizontal pages (`TelosAppPageComponent`) due to `backStack.isNotEmpty()` (`size == 1`) and unconditional `PreferenceScreenTopBar` back arrows.
  - Host `WindowInsets` mismatch between `SettingsActivity` (`OverlayHost` consuming full `safeDrawing` outside glass) vs `TelosAppPageComponent` (`Horizontal` + `imePadding` inside `VirtualAppTheme`).
  - `168 / 262` `AlertDialog`s and `22 / 36` `ModalBottomSheet`s missing `virtualAppPopup()` opaque container color.
  - `5` fragmented settings UX patterns across Virtual Apps.
  - `86` fixed `.height(>= 48.dp)` modifiers, hardcoded `280.dp` drawer width, and `4` `LocalConfiguration.current.orientation` usages breaking `0.85x–2.0x` font scales and `360dp` short landscape.

---

## Execution Checkpoints

### Phase 1: Core Scaffold, Chrome Locals & Popup Primitives
- [x] **1.0** Sync with GitHub (`origin/main`, `origin/release`, tags) and persist this crash-recovery plan.
- [x] **1.1** Create `app/ui/src/main/java/de/mm20/launcher2/ui/component/scaffold/TelosChromeLocals.kt`:
  - `LocalTelosChromeOwner`: `Boolean` (`false` at root; `true` inside an active `TelosAppScaffold` body so nested screens automatically suppress duplicate headers, duplicate back buttons, and duplicate `VirtualAppWindow` glass layers).
  - `LocalTelosEmbeddedLauncherPage`: `Boolean` (`true` inside `TelosAppPageComponent` horizontal launcher pages; `false` in standalone `SettingsActivity` / `TelosAppActivity`, enabling deterministic root back-button visibility).
  - `canShowTelosBackButton(backStackSize: Int, isEmbeddedPage: Boolean, hasTabBackHistory: Boolean): Boolean` + unified `performTelosNavigateBack(...)`.
- [x] **1.2** Create `app/ui/src/main/java/de/mm20/launcher2/ui/component/scaffold/TelosAppScaffold.kt`:
  - Wraps in `VirtualAppWindow` once when `!LocalGlassSurface.current`.
  - Optional `appId: String?` automatically wiring `ProvidePerAppFontScale` and optional `AuthGate` / settings gear action (`onOpenSettings: (() -> Unit)?`).
  - Adaptive Cyber-Tech top bar (`TelosCyberAppBarTitle` / custom title slot):
    - Portrait / tall windows (`maxHeight >= 480.dp`): clean `heightIn(min = 56.dp)` bar (grows naturally for 2-line titles at `2.0x` font scale without forcing 2-line height on 1-line titles) + optional secondary `subHeader` row (tabs / `TelosCommandHud`).
    - Short landscape (`maxHeight < 480.dp`): compact `heightIn(min = 48.dp)` bar (`maxLines = 1` title) preserving >80% vertical viewport for content.
  - When `LocalTelosChromeOwner.current == true` (nested inside a hub tab): skips outer `Scaffold`, skips duplicate top bar & back button, skips `WindowInsets` re-application, and renders optional `embeddedToolbar` (only tab-specific actions/filters if provided) + `content`.
  - Sets `LocalTelosChromeOwner provides true` inside `content`.
- [x] **1.3** Create `app/ui/src/main/java/de/mm20/launcher2/ui/component/dialogs/TelosPopups.kt`:
  - `TelosDialog`: shared `LauncherTheme`-compliant dialog enforcing `containerColor = virtualAppPopup()`, `TelosCyberHeading` title, vertically scrollable content area safe in `360dp` landscape & `2.0x` font scale, and FlowRow/wrapping action buttons when font scale >= `1.4x`.
  - `TelosBottomSheet`: shared `ModalBottomSheet` enforcing `containerColor = virtualAppPopup()`, `sheetMaxWidth = 640.dp`, and safe navigation-bar/IME insets.
  - `TelosDropdownMenu`: shared `DropdownMenu` enforcing `containerColor = virtualAppPopup()`.
- [x] **1.4** Extend `AdaptiveLayoutPolicy.kt` with `isCompactHeight(heightDp: Float): Boolean = heightDp < 480f` and `boundedDrawerWidth(availableWidthDp: Float): Float = minOf(320f, (availableWidthDp * 0.82f).coerceAtLeast(220f))`.

### Phase 2: Host Insets Alignment & `PreferenceScreen` Unification
- [x] **2.1** Update `TelosAppPageComponent.kt` to provide `LocalTelosEmbeddedLauncherPage provides true` and integrate cleanly with `TelosChromeLocals`.
- [x] **2.2** Align `SettingsActivity.kt` host `VirtualAppTheme` + `WindowInsets` with `TelosAppPageComponent.kt` so standalone Virtual Apps and embedded Launcher pages share identical frosted-glass edge-to-edge backing and deterministic single-pass `safeDrawing` insets (zero double status/nav bar padding), and add `safeDrawing`/`TelosAppScaffold` to the 5 previously bare routes (`SyncDashboard.kt`, `SystemAppOpsScreen.kt`, `MagnifierScreen.kt`, `TrashUnlockScreen.kt`, `TelosKeyboardSettingsScreen.kt`).
- [x] **2.3** Refactor `PreferenceScreen.kt` (and `DragAndDropPreferenceScreen`) onto `TelosChromeLocals` + adaptive compact top bar:
  - Suppress outer `Scaffold` / `PreferenceScreenTopBar` automatically when `LocalTelosChromeOwner.current == true` (immediately fixing `FreezeDashboardScreen`, `VirtualAppsManagerScreen`, and any other `PreferenceScreen` embedded inside a hub tab!).
  - Hide root Back button when `LocalTelosEmbeddedLauncherPage.current && backStack.size <= 1`.
  - Fix `expandedHeight` so single-line titles don't waste 2-line height in landscape while multi-line titles still expand cleanly at `2.0x` font scale.
- [x] **2.4** Compile checkpoint: `./gradlew :app:ui:compileDefaultDebugKotlin`.

### Phase 3: Eliminate Duplicate Headers, Blur Layers & Phantom Back Buttons Across Hubs
- [x] **3.1** Migrate `AppsScreen.kt` + embedded tabs (`SystemAppsTab`, `FreezeDashboardScreen`, `EmbeddedAppOpsScreen`, `NetworkFirewallScreen`, `DexOptimizationTab`, `FavoriteMediaDrawerPage`, `VirtualAppsManagerScreen`):
  - Use `TelosAppScaffold`, remove `embedInApps` hack, move scattered lock toggles into a unified `AppsSettingsRoute` (`PreferenceScreen`) accessed via standard gear icon, and extract hardcoded `"Favorite Media"` / `"Virtual Apps"` strings to `:core:i18n` (`values` + `values-el`).
- [x] **3.2** Audit & fix `CommsDashboardScreen.kt` + child tabs (`ContactsScreen`, `MessagesScreen`, `CallRecordingsScreen`):
  - Provide `LocalTelosChromeOwner provides true` to tab children, bound `ModalDrawerSheet` width via `AdaptiveLayoutPolicy.boundedDrawerWidth`, replace hardcoded `"Font Size / Γραμματοσειρά"` with `I18nR.string`, and ensure clean short-landscape top/bottom chrome.
- [x] **3.3** Audit & fix `SystemDashboardScreen.kt`, `NetworkHomeScreen.kt`, `StoreDashboardScreen.kt`, `FilesScreen.kt`, `ViewerScreen.kt`, `FitDashboardScreen.kt`, `CalculatorScreen.kt`, `WeatherScreen.kt`, `FlashlightScreen.kt`, `ClockScreen.kt`, and `MediaHubScreen.kt` (`MediaFrame` bridged to `LocalTelosChromeOwner`):
  - Remove duplicate `.windowInsetsPadding(WindowInsets.safeDrawing)` in `SystemDashboardScreen.kt`, fix `backStack.isNotEmpty()` phantom back arrows across all screens, and ensure child tabs never render a second top bar.
- [x] **3.4** Compile checkpoint: `./gradlew :app:ui:compileDefaultDebugKotlin`.

### Phase 4: Unified Settings UX Across All Virtual Apps
- [x] **4.1** Create `TelosAppStandardSettingsSection` (`PerAppFontScalePreference` + `VirtualAppLockPreference` + optional tab locks) in `:app:ui/component/preferences/` so every Virtual App settings screen reuses the exact same Appearance & Security cards.
- [x] **4.2** Migrate non-standard settings screens (`RadioSettingsScreen.kt`, `TelosKeyboardSettingsScreen.kt`, `FilterBarSettingsScreen.kt`, `PluginSettingsScreen.kt`, `SearchActionsSettingsScreen.kt`) from custom `Scaffold`/`Column` to `PreferenceScreen`.
- [x] **4.3** Migrate settings dialogs (`MediaSettingsDialog.kt`, `FilesToolbarSettingsDialog.kt`, `FilesSettingsTransferDialog.kt`) to `PreferenceScreen` routes or `TelosDialog` / `TelosBottomSheet` using standard `Preference` controls.
- [x] **4.4** Compile checkpoint: `./gradlew :app:ui:compileDefaultDebugKotlin`.

### Phase 5: Popup Consolidation, Responsive Font/Landscape Sweep & Shared Code Reuse
- [x] **5.1** Migrate raw `AlertDialog` and `ModalBottomSheet` calls across `:app:ui` to `TelosDialog` / `TelosBottomSheet` (or enforce `containerColor = virtualAppPopup()` everywhere) eliminating transparent bleed-through and shrinking duplicate Compose lambda bytecode.
- [x] **5.2** Fix responsive / font-scale (`0.85x–2.0x`) & orientation bugs:
  - Replace `LocalConfiguration.current.orientation` in `CameraScreen.kt`, `ClockScreen.kt`, `BottomSheet.kt`, `DocumentViewerActivity.kt` with container constraints (`BoxWithConstraints` / `AdaptiveLayoutPolicy`).
  - Replace text-clipping fixed `.height(...)` modifiers on rows/headers/bars/cards with `.heightIn(min = ...)`.
- [x] **5.3** Extract shared `TelosPackageListRow` for package management lists to cut duplicate icon/row composition overhead.
- [x] **5.4** Compile checkpoint: `./gradlew :app:ui:compileDefaultDebugKotlin`.

### Phase 6: AI Agent Governance, Blocking Static UI Linter & Verification
- [x] **6.1** Update `AGENTS.md` (clean, unified UI & Theme Decision Table), `.artifacts/COMPONENT_REGISTRY.md`, `tools/templates/TemplateScreen.kt`, and `tools/templates/TemplateDialog.kt`.
- [x] **6.2** Add `tools/validation/check-ui-contract.py` + unit test and wire it into `tools/validation/ai-audit.py` so regressions (raw `AlertDialog` without `TelosDialog`/`virtualAppPopup`, `backStack.isNotEmpty()` back arrows, `LocalConfiguration.current.orientation`, custom settings `Scaffold`s, nested `VirtualAppWindow`s) are blocked automatically.
- [x] **6.3** Run full validation (`python3 tools/validation/ai-audit.py`), unit tests (`:app:ui:testDefaultDebugUnitTest`), androidTest & app compilation (`:app:ui:compileDefaultDebugAndroidTestKotlin`, `:app:app:compileDefaultDebugKotlin`) on synced `v1.46.95` (`db9679b7e`) — ALL PASSED; ready for user confirmation to commit, push, and release-bump.
