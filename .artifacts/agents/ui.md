# UI, theme and icon rules

Part of `AGENTS.md`; binding for UI, strings, icons and app locks. Details: `docs/docs/developer-guide/adaptive-ui.md`, `docs/docs/developer-guide/virtual-app-surfaces.md`, `docs/ICON_DESIGN.md` (read before icon work). Record evidence in `docs/docs/developer-guide/ui-validation.md`.

## Reuse these primitives

| Need | Use | Never |
| --- | --- | --- |
| App root | `TelosAppScaffold` | raw `Scaffold` + custom header |
| Nested tab / embedded | automatic via `LocalTelosChromeOwner` | `embedInApps` flags, second header or back button |
| Back | `canShowTelosBackButton` + `rememberTelosNavigateBack` | `backStack.isNotEmpty()` |
| Settings | `PreferenceScreen` + `TelosAppStandardSettingsSection` | custom settings scaffolds, lock toggles on main tabs |
| Dialog / sheet / menu | `TelosDialog`, `TelosBottomSheet`, `TelosDropdownMenu` (opaque, `virtualAppPopup()`) | raw ones without that container colour |
| App lists and icons | `TelosPackageListRow`, `TelosInstalledAppIcon` | uncached `getApplicationIcon` |
| Search, filters, bulk actions | `TelosCommandHud` / `TelosHudIcon` | stacked search + filter + action rows |
| Library headers | `MediaLibraryHeader`; `AdaptiveLayoutPolicy.thumbnailGridColumns` | second chip row, `GridCells.Fixed` |

Also: `telosTechCard`, `TelosTechPill`, `TelosDotMatrixText`, `TelosRadialGauge`, `TelosCyberIcon`, `LauncherTheme`, `UiSpacing`, `LauncherCard`. `check-ui-contract.py` enforces much of this.

## Layout and accessibility

- Decide from measured width **and height** after insets (`BoxWithConstraints`, `AdaptiveLayoutPolicy`), never orientation or device class.
- Never override `fontScale` or shrink essential text. Wrap, grow, reflow or scroll. 48dp targets, icons in dp, title space at 320dp and 2x.
- App top bars: one row, `titleMedium`, `maxLines = 1`, actions in a horizontal scroll strip, 2-4dp vertical padding; hide status labels when compact. Files: tabs and actions on separate rows.
- `>= 600.dp`: `NavigationRail`. Two panes only when `AdaptiveLayoutPolicy.sideBySide` allows it (width, height and font scale). Lists max 840dp, `GridCells.Adaptive`. Sheets use `heightIn`, not fixed height.
- Apply insets once. Bottom bars reach the screen edge with `navigationBarsPadding()` on the icon row.
- Every swipe action also has a labelled control usable by TalkBack and keyboard. Keep RTL working.
- Contrast: text 4.5:1, icons 3:1, including selected, disabled and overlay states. Light or neon pills take dark text.
- Tabs use `rememberVirtualTabHistory`: Back walks visited tabs, then route, then closes. Dialogs, selection, editing, playback and auth keep their own Back priority. Keep drafts and state on resize.
- No root `BackHandler` on `TelosAppActivity`. Keep `density|fontScale|locale|layoutDirection` in `configChanges` there and in `SettingsActivity`. Keep `Esc`/`Alt+Left`, `Ctrl+,` and right-click.

## Theme

- One shared root owns wallpaper blur; only root background/surface roles may be transparent. Container roles stay opaque; no per-card alpha; never use a transparent or cleared `surface` as a foreground.
- Popups, pickers, bars: `virtualAppPopup()`. Preference rows: `surfaceContainerLow`. Never `surfaceVariant` or `colorScheme.background` inside virtual apps (use `surfaceContainer*`).
- Scoped `MaterialTheme` must provide `LocalContentColor`. Radio inherits the launcher palette unless overridden. Camera, video and screen light may own black.
- Cyber-Tech: neon accents Green `#00E676`, Cyan `#00F0FF`, Magenta `#FF007F`, Orange `#FF9100` (icons also Red `#FF1744`, Purple `#D500F9`) via `readableTechTextColor`. Borders animate colour along a fixed shape (no rotation or clipped corners) and respect reduced motion.
- `ColorScheme.kt` keeps all `*Fixed*` roles; `dark` is a key of `systemCorePalette`; AMOLED saver forces dark. Keep `onSurfaceVariant` hierarchy in `LauncherCard`. `tabularNumbers()` on live metrics.
- M3: `ListItem` trailing content lambda, `TextFieldState` for new fields, guard `window.navigationBarColor` with `SDK_INT < 35`. Never re-add material2 or accompanist-systemuicontroller.
- Exception: the Viewer photo toolbar floats rounded over the image (blur on Android 12+, opaque fallback otherwise and for video).
- Never `Density.toDp()` an arbitrary `TextUnit` (launcher `lineHeight` is in em); measure text instead.

## Apps, icons, notifications

- Every new feature ships a user-facing control or status.
- A new virtual app: register in `SettingsDeepLinkContract.virtualAppTaskId`, `SettingsActivity` task mapping, manifest activity-alias, `TelosAppLabels`, `TelosAppIcons`, routes in both `SettingsActivity` and `TelosAppPageComponent` (handled in `SettingsStartRoute.kt`); implement `VirtualApplication` with `get()` labels. UI labels omit "Telos"; search keeps the keyword.
- Icons: `VirtualAppIcon.adaptive` (transparent foreground, full opaque background, safe zone); `_full` only for Store and Recents; honour icon packs and `IconShape`; ship the three Rondo drawables. Test circle, square, rounded.
- Notifications: `VirtualAppAppearance` glyphs; set Media3 small icon after `build()`; never a coloured tile as status-bar icon; taps open the app route.
- Embedded subprojects must not define colliding `app_name` / `ic_launcher`.
- Do not reintroduce the embedded terminal/bootstrap (Termux is external) or Aether/Amethyst unless the user asks.
- Dialer call screens: large responsive contact photo with initials fallback, never stretched; keep call logic and controls; previews/tests for photo and no photo.
- Dialer Recents search: call matches, then contacts, in one lazy list; respect hidden contacts and call confirmation.
- Biometric screens reattach callbacks after rotation; no new prompt per composition; never persist unlocked state.
- HWUI renderer changes need an app-process restart; say so, never restart system UI. Wi-Fi passwords: explicit reveal + device auth, never stored or logged, matched to their own network, cleared on background.

## Per-app and per-tab lock

Every virtual app and major sub-tab (Video, Stremio, Photos, Documents) has a password toggle (`lockOnOpen` / `lockTab`). With no lock method set up, send the user to `SettingsLockRoute`.

## Robustness

Wrap IPC, network, player, extraction and database reads in `runCatching` with a safe fallback. Never remove or break existing features or settings unless asked. Offer clear/retry/permission actions on empty and error states. Keep the HUD Help list discoverable. Guard newer APIs for min SDK (no `SequencedMap` leaks).

## Translations

Translate every new or changed string into **all** languages in the same change: `core/i18n/src/main/res/values/`, then `values-el`, then every other `values-*` (de es fr it pt pt-BR ru tr nl pl cs sk sl hr bg ro hu da sv fi et lv lt ga mt uk no zh-CN zh-TW ja ko ar hi bn). Fill any missing ones you find, with `tools/i18n/`. Keep placeholders; reuse keys (`hc_cancel`, `hc_save`, `action_settings`) instead of duplicating text. Gender variants inherit; no English copies.

## Validation

- Font 0.85, 1.0, 1.3, 2.0 and larger display size; compact, short landscape, expanded; light, dark, custom; wallpaper; Greek; IME; embedded and standalone hosts.
- Add regression tests for changed policies. Compilation or previews are **not** visual verification: list what was not tested.
- Native UI CI runs library tests inside the instrumentation APK. Tests needing the installed launcher run with it installed and must not be skipped. Fetch pinned OCR assets on the CI runner, keep them in the test APK only; do not rely on emulator DNS.
- Keep screenshots retrievable after test-APK uninstall (MediaStore). Compare glass/animation performance with `docs/dev-notes/runtime-performance.md` on hardware.
