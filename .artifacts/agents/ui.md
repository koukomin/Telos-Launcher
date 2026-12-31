# UI, theme and icon rules

Part of `AGENTS.md`; binding when your change touches this area.

## UI design rules for every agent

Across Telos apps, reserve title space at 320dp and 2x font scale. Keep icons in dp with 48dp targets. Move excess actions to scrollable overflow menus, allow labels to wrap and keep toolbar counts and status lines on one line with accessible full labels. Check Greek in portrait and short landscape.


The image-first Telos Viewer uses rounded floating controls over the open photo as an authorized exception to the general Cyber-Tech bar style. On Android 12+ the photo toolbar may blur a small local copy of the displayed still; use an opaque, theme-paired fallback on older Android and for video. Keep labels readable, minimum 48dp touch targets, all actions reachable by scrolling and system insets applied once. Test large text, portrait, short landscape and tablet layouts; do not claim device verification from compilation.


Settings across Telos use the shared preference cards and the active theme. Show the current choice under each language or list setting; give every option a readable, localized label and a reachable selection dialog. At large font scales and narrow widths, wrap labels, stack controls and scroll content instead of clipping or shrinking text. Keep destructive actions accurate and functional. Verify phone portrait, short landscape and tablet windows, including 2× text and TalkBack; compilation alone is not visual evidence.


1. **Always build UI for new features (Mandatory):** Every new feature, engine, or system capability added by any agent MUST include a corresponding, functional, and user-facing UI interface (Settings toggle, status card, preference category, or control panel) whenever applicable. Never leave a feature as a silent background capability without explicit user control, configuration, or status feedback in the UI.
2. **Follow Cyber-Tech design language:** Use existing UI components (`.telosTechCard`, `TelosCyber.NeonCyan`, `PreferenceCategory`, `SwitchPreference`, `TextPreference`, `ShapedLauncherIcon`) so new UI elements blend seamlessly with the launcher's glass/HUD aesthetics.
3. **Mandatory Crash Protection & Error Isolation:** Every Telos application and module (Telos Media, Radio, TV, YouTube, Stremio, Weather, Akou, Files, Network, etc.) MUST implement defensive crash protection. Wrap all external IPC, network calls, media player initialization, stream extraction, and database reads in `runCatching { ... }` or `try-catch` blocks with safe fallback states. Never allow a stream failure, missing artwork, corrupted cache, or OEM audio/media exception to crash the launcher or SystemUI.
4. **Preserve Working Features & Prevent Regressions (Mandatory):** All AI coding agents must be extremely careful to preserve existing working features and behaviors in Telos Launcher. Never break, regress, or accidentally delete features or settings that worked in previous versions unless the user explicitly requested their removal. Always verify that edits maintain compatibility with all existing flows.
5. **Mandatory High-Contrast Text on Selected Pills/Chips:** When rendering selectable pills, chips, or tab buttons (`TelosTechPill`, `FilterChip`, `Surface`), text color MUST ALWAYS have high contrast against the pill container background color. Never render white text on a light/bright neon pill background (e.g. AMOLED theme white-on-white bug). If the selected container color is light or bright neon (`NeonCyan`, `NeonGreen`, `NeonYellow`, `White`), the text color MUST be dark (`Color.Black` or dark `onPrimary`).
6. **Launcher tiles follow `IconShape`:** Virtual apps load `TelosAppIcons.foreground` plus a color plate via `VirtualAppIcon.adaptive`/`tile`. Do not put `_full` candy discs on the home/drawer/search grid. `_full` is the Store/catalog brand tile. Labels wrap or ellipsize; do not rotate text 90° to fit. Home remains a search-focused stack. Foldables use measured width/height plus `AdaptiveLayoutPolicy.hingeHorizontalPadding` / extra cutout clearance — not a Pixel cell grid or `:core:devicepose`.



Cybertech borders must animate their colors along the actual fixed shape; never rotate the outline or clip its corners. Respect the selected border effect and reduced-motion preference. Test wide and compact cards, rounded corners and multiple animation phases.

Read `docs/docs/developer-guide/virtual-app-surfaces.md` before changing launcher,

widget or Telos app chrome. Preserve the shared static/video wallpaper blur and
single root backing. Only root background/surface roles may be transparent;
`surfaceContainer` must retain an opaque tonal color for popup menus. Navigation
drawers explicitly use that container so underlying text cannot show through.
Never use a cleared `surface` as an icon foreground: use paired Material roles
(e.g. primaryContainer/onPrimaryContainer) for playback controls, including TV.
Home clock, resting transparent search and dock page dots have no extra plate.
Files workspace tabs get their own horizontally scrolling row, with actions in a
separate row; preserve user font scale and minimum touch targets.

Dialer Recents search shows live call matches first and matching contacts afterwards in one lazy
list, retaining hidden-contact rules and call confirmation. Reuse translated
labels. Verify bright/dark wallpaper, video wallpaper, Greek text, large fonts,
narrow screens, menu/drawer overlays and playing/paused states. Clearly state
when build or device validation could not be performed.

## Theme contract for every Telos app

The wallpaper blur belongs to the single shared root. Material container roles
(lowest/low/normal/high/highest) inside virtual apps are opaque tonal surfaces;
never apply another per-card alpha or use transparent surface as a text/icon
color. Clear only root alpha, retaining its RGB tone for legacy opacity restoration.
ListPreference, AlertDialog, Dialog, Scaffold, and other pickers/bars over glass use `virtualAppPopup()`
(`surfaceContainer` at alpha 1) or `MaterialTheme.colorScheme.background`. Never leave Scaffolds, top bars,
bottom bars, or dialogs transparent without an explicit container color.
Preference rows use opaque `surfaceContainerLow`.
Settings → Appearance (theme, shapes, transparency, dynamic-color source) must stay
as frosted as other Telos surfaces; do not leave dialogs on the cleared root `surface`. Any scoped MaterialTheme must also provide LocalContentColor from its
own onSurface. Telos virtual app labels must remain clean in the UI (e.g. "Phone", "Network", "Store", "Files", "Fit"), while `TelosAppKeywords` retains `telos` as a search keyword so searching "Telos" lists all virtual apps. Push notifications in embedded apps must default to internal background connections without prompting for third-party UnifiedPush apps. Radio's default appearance inherits the launcher palette. Its explicit appearance
override, station bar, popups and mini players must obey the same foreground/background pairing. Full-screen camera,
video and screen-light content may intentionally own black or illuminated pixels.
Keep zoom and utility actions compact in landscape without shrinking touch targets.



Embedded subprojects must not define `app_name` or `ic_launcher` resources that collide with the launcher.

Every new virtual app must be registered in SettingsDeepLinkContract.virtualAppTaskId,

SettingsActivity task-domain mapping, its static Android activity-alias metadata,
TelosAppLabels and TelosAppIcons, and must ship the three Rondo drawables from
`docs/ICON_DESIGN.md`. A manifest
label alone cannot represent several document tasks. Test launcher, notifications,
rotation, process recreation and explicit close independently. Biometric screens
reattach their callbacks to the retained AndroidX prompt after rotation; do not
start another prompt from every new composition or persist an unlocked flag to disk.

### Mandatory Cyber-Tech UI & Theming Guidelines (all coding agents)

All Telos virtual apps, mini players, and launcher controls must adhere to the Cyber-Tech design language:
- **Glowing Tech Borders**: Cards and container items must use `Modifier.telosTechCard(borderColor, shape, borderWidth, alpha)` with neon accent highlights (Neon Green `#00E676`, Neon Cyan `#00F0FF`, Neon Magenta `#FF007F`, Neon Orange `#FF9100`).
- **Telemetry & Dot Matrix**: Header labels, status HUDs, and technical metrics must use `TelosDotMatrixText` and `TelosRadialGauge` / `CyberGauges` for visual hierarchy and high-tech telemetry readouts.
- **Command HUD (mandatory for list apps)**: Search, filters and bulk actions (update all, pause all, refresh) use `TelosCommandHud` / `TelosHudIcon` in `app/ui/.../TelosCommandHud.kt`. Search is an icon until opened. Filters are 48dp icons with `contentDescription` and long-press `Tooltip` labels. Counts use badges. Status (last check, scanning) uses `TelosDotMatrixText` under the strip. Do not add a full-width search field plus a Filters button plus an Update-all button as three stacked rows. Categories that are names may be 1–2 letter `TelosTechPill`s with tooltip of the full name. Apply this in Store, Downloads, Freeze, ART Optimizer, and any new list/filter dashboard. Keep 48dp targets and font scale.
- **Morphe-Style Tech Pills**: Destination tabs and short named modes still use `TelosTechPill`. Filter *rows* of many options belong on the command HUD, not a second chip row.
- **Cyber-Tech Icon System**: All virtual app navigation bars, bottom bars, and icon controls must use `TelosCyberIcon`. When Cyber-Tech style is enabled, icons MUST dynamically use category neon accent colors (Neon Cyan `#00F0FF`, Neon Green `#00E676`, Neon Magenta `#FF007F`, Neon Orange `#FF9100`, Red `#FF1744`, Purple `#D500F9`), ambient halo glow, active scale micro-animations, and bracket/dot indicators instead of plain flat tinting.
- **Mini Player Surface**: The mini player across Telos Media, Radio, Music, TV, and Stremio must feature `telosTechCard` translucent glass borders, neon playback status indicators, marquee titles, and instant full-surface touch controls.
- **Opaque Popups Over Glass**: All dialogs, pickers, and popups over glass must use `virtualAppPopup()` (`surfaceContainer` at alpha 1) with opaque background tones to prevent background text bleed.



### Virtual-app visual consistency

Apply the [virtual-app theming guidance](../../docs/docs/developer-guide/virtual-app-surfaces.md)
and [adaptive UI contract](../../docs/docs/developer-guide/adaptive-ui.md) to every built-in
app and both standalone and embedded entry points. Use shared theme tokens and
Cyber-Tech chrome to make headers, status, commands, selection and navigation
recognizable across apps. Keep content, editing, camera and playback layouts suited
to their tasks. Preserve existing features, user settings, Back priority, app locks
and drafts; adapt to measured space without shrinking text or touch targets.



Keep the shared HUD Help list and its labeled actions discoverable. For recoverable
search-empty and error states, offer the appropriate clear, retry or permission action
without resetting unrelated state. Retain progress and existing alternatives.

Validate affected screens and states in light, dark and custom themes, with varied
wallpaper, larger text and compact, short landscape and expanded windows. Use the
[frame measurement protocol](../../docs/dev-notes/runtime-performance.md#virtual-app-frame-measurements)
for glass and animation comparisons on physical hardware. Record device evidence and
remaining gaps; a prototype, compilation or policy test does not establish visual,
functional or battery completion.



Do not reintroduce an embedded terminal or bootstrap downloader. Termux is an external Store recommendation; its app, prefix and sessions belong to com.termux. Keep any external launch integration separate from Telos virtual-app registration.

HWUI property values are skiavk/skiagl; the process chooses its pipeline once.
Restoring the property after launcher startup does not retroactively switch its
already-created renderer. Explain app-process restart rather than promise that
Activity.recreate or restarting System UI switches every app. Keep restart notices
on by default with an explicit preference to hide them. Never restart system UI
or kill unrelated apps automatically.

Saved Wi-Fi credentials require explicit reveal and device authentication. Do not
persist, log or copy them to telemetry. Associate keys with their own network block,
never fall back to the first saved password for an unknown current SSID. Clear
revealed values on backgrounding. Shizuku availability does not guarantee that an
OEM permits reading its Wi-Fi store; show a failure rather than fabricated data.

## Mandatory Telos UI and icon design contract (all coding agents)

These instructions are binding for any AI coding assistant or contributor working in this repository. Read `AGENTS.md` and `docs/ICON_DESIGN.md` before editing any Telos virtual app, Dialer, launcher icon, UI resource or icon pipeline. Treat these as acceptance criteria, not suggestions. Do not claim implementation from documentation alone.

### Dialer: large contact photograph

- Incoming, outgoing and in-call screens must show a prominently large contact photograph, inspired by the visual prominence in Google Phone, without copying proprietary assets.
- Use a responsive edge-to-edge photo region where appropriate, preserving clear caller identity, number, call status, controls, accessibility and safe areas. Account for compact screens, tablets, landscape, large font sizes, cutouts and gesture/navigation insets.
- Support contact photo fallback to a polished initials/avatar design; never stretch low-resolution images or obscure critical actions.
- Keep the existing call-state logic, telecom permissions, accessibility labels and functional call controls intact. Add UI previews and tests for photo/no-photo, light/dark, incoming/outgoing/active and large text.



### Adaptive Telos app icons (mandatory)

Follow `docs/ICON_DESIGN.md` for new and changed virtual-app icons. In launcher surfaces, use `VirtualAppIcon.adaptive` with a separate transparent foreground and an opaque background that fills the selected icon shape. Do not put a baked disc, squircle or `_full` image in the foreground. Keep glyphs within the adaptive safe zone, preserve app identity, and test circle, square and rounded-square masks. Register `TelosAppIcons.foreground` for notifications and search, `forDomain` (`_full`) for Recents and Store, and all labels, routes and resources in the same change. Honor a user-selected icon pack on launcher surfaces. `ShapedLauncherIcon` applies the user `IconShape` to the `_fg` + plate layers.

Aether/Amethyst is disabled: do not re-register `telos_aether_app`, restore `libs/amethyst`, or add Amethyst as an included build unless the user explicitly re-enables it.

## UI consistency and adaptation (mandatory)



Every Telos app and its standalone and embedded entry points must remain usable with enlarged Android text, landscape, tablets and large or resizable windows. Preserve full-size essential text, controls, actions and state; reflow, wrap or scroll content rather than clipping it or reducing the user’s font scale. Check actual width and height at the active font scale, including short landscape and enlarged display size. Add regression coverage and record device or screenshot evidence for affected flows; leave untested apps and states explicitly outstanding.



For every tabbed Telos virtual app, record user-selected tabs with `rememberVirtualTabHistory`. System and toolbar Back return through the actual visited sequence before leaving the current route or closing the app task. Nested routes, dialogs, selection, editing, playback and authentication retain their own Back priority; preserve drafts and saveable state across resize or rotation. Test repeated selections, nested tabs and A → B → C → Back → B → Back → A → Back → close in both standalone and embedded hosts.

For every Telos app, pair text, icons and controls with their actual composited background in light, dark and custom themes. Use semantic theme surface and on-surface colors; verify normal text contrast of at least 4.5:1 and meaningful icons and controls at least 3:1. Check selected, disabled, overlay and transparent states as well as wallpaper backgrounds; retain explicit functional dark media overlays with matching foregrounds. Add coverage for shared styling changes and record visual device evidence.




Read [the adaptive UI contract](../../docs/docs/developer-guide/adaptive-ui.md) before UI changes and
keep [validation evidence](../../docs/docs/developer-guide/ui-validation.md) accurate.

### Unified UI & Theme Decision Table (Mandatory — Enforced by `check-ui-contract.py`)

| UI Need | Required Canonical Primitive | Never Do |
| --- | --- | --- |
| Virtual App / Hub Root | `TelosAppScaffold` (`app/ui/.../component/scaffold/TelosAppScaffold.kt`) | Raw `Scaffold` + custom header + nested `VirtualAppWindow` |
| Nested Tab / Embedded Child | Automatic via `LocalTelosChromeOwner` (`TelosAppScaffold` & `PreferenceScreen` suppress duplicate chrome) | Custom `embedInApps` booleans or rendering a 2nd header/back button inside tabs |
| Back Button Visibility & Action | `canShowTelosBackButton(...)` + `rememberTelosNavigateBack()` (`TelosChromeLocals.kt`) | `backStack.isNotEmpty()` (shows phantom back arrows on embedded Launcher pages where `size == 1`) |
| Settings Screen | `PreferenceScreen` + `TelosAppStandardSettingsSection` (`PerAppFontScalePreference` + `VirtualAppLockPreference`) | Custom settings `Scaffold`s, raw `Column` settings, or scattering lock toggles onto main tabs |
| Modal Dialog | `TelosDialog` (or `AlertDialog` with `containerColor = virtualAppPopup()`) | Raw `AlertDialog` without `containerColor = virtualAppPopup()` |
| Bottom Sheet / Dropdown | `TelosBottomSheet` (`640dp` max width, opaque) / `TelosDropdownMenu` (opaque) | Raw `ModalBottomSheet` or `DropdownMenu` without `virtualAppPopup()` |
| Package Lists & App Icons | `TelosPackageListRow` + `TelosInstalledAppIcon` / `TelosPackageIconCache` | Per-screen uncached `packageManager.getApplicationIcon()` calls |
| Responsive Sizing / Orientation | `BoxWithConstraints`, `LocalWindowInfo.current.containerSize`, `AdaptiveLayoutPolicy.isCompactHeight` / `boundedDrawerWidth` | `LocalConfiguration.current.orientation`, hardcoded `280.dp` drawers, or fixed `.height()` on text rows/bars |
| Edge-to-edge bottom chrome (selection, share/copy, destination bars) | Opaque `Surface` to the screen edge; `navigationBarsPadding()` on the **icon/label row** (`FileSelectionBar`, `AdaptiveNavigationBar`) so 48dp targets sit above the system navigation bar / gesture handle | Pin share/copy/delete icons under the navigation bar; skip bottom insets because a parent `Scaffold` used `WindowInsets(0)` |
| Library chrome at large fonts (View, Media, YouTube) | One `MediaLibraryHeader` + `TelosCommandHud` for kind/category filters (48dp icons, tooltips). Photo/album grids use `AdaptiveLayoutPolicy.thumbnailGridColumns` (min cell ~96dp, **not** scaled by font). Document/list rows compact when `compactLibraryChrome`. Photos/Documents stay destination tabs (`MediaFilterButton` / `TelosTechPill`) | A second `MediaLibraryFilters` chip row (Images/Video/GIF/PDF) under a large title card; `GridCells.Fixed(2)` 1:1 album tiles on a phone; `titleLarge` + 64dp thumbs that eat the grid at 2× text |

- Reuse `LauncherTheme` semantic colors/typography/shapes, `UiSpacing`, shared preference/search/
  navigation components and `LauncherCard` composited foregrounds. Preserve explicit theme,
  transparency and wallpaper-readability settings; do not introduce an independent palette.
- Decide layout from actual available width **and height**, after padding/insets; use
  `AdaptiveLayoutPolicy` for existing shared space decisions. Never infer content fit from
  orientation, screen/device class or system display metrics alone.
- Never clamp/replace system fontScale or shrink essential text to fit. Let text wrap and heights
  grow; reduce columns, collapse panes or scroll. Keep important values/actions reachable.


- Apply/consume Scaffold, cutout/system-bar and IME insets once. Maintain 48dp targets, labeled
  toggle/tab semantics, disabled behavior and non-color-only state. Keep navigation/drafts/scroll
  in existing saveable state/ViewModels across layout changes; do not reset them on resize.
- Any destination or action available by swipe must also have a visible, labeled control reachable
  with TalkBack and a keyboard or D-pad. Test it in both hosts, with RTL and nested horizontal
  lists, so gestures do not steal scrolling or hide the alternative at large text sizes.

- Validate compact/medium/expanded and short landscape at font 0.85 (where supported), 1.0, 1.3,
  2.0 plus enlarged display size, both themes, wallpaper contrast and IME. Add behavioral regression
  coverage for changed policies/components. Record commands, commit, screenshots and untested
  states. Compilation/previews/static tests are not device or visual verification; do not label
  an unreviewed screen or the entire UI phase complete.

- Keep min-SDK compatibility explicit: use existing AndroidX compat calls or SDK guards, never
  suppress a real NewApi failure. Do not let JDK 21 collection inference introduce SequencedMap
  into Android paths that support older APIs. CI screenshots must survive test-APK uninstall;
  follow the documented MediaStore collection pattern and verify artifact retrieval.

Locale gender variants inherit their base language. Do not fill a feminine or
masculine resource directory with English copies of already translated base
strings; keep only actual variant-specific translations and let Android inherit.

Notification identity is separate from Recents metadata. Use VirtualAppAppearance
for built-in notification glyphs and large icons. Media3 providers must explicitly
set their small icon after build(); retain station/album/video artwork. Never use
a colored full app tile as a status-bar small icon (Android masks it). Notification
content intents must open the relevant virtual-app route, not the launcher home.

Launcher typography stores lineHeight in em. Never call Density.toDp() on an
arbitrary TextUnit: it only accepts sp. For header/toolbar sizing, measure text
with the actual TextStyle and font scale; cover em, sp and unspecified heights in
Settings regression tests, including the real MainSettingsScreen.

## 2026 UI, M3 Expressive, Adaptive & APK Size Standards (Mandatory)

All coding agents must strictly follow these repo-wide standards:

- **Zero Legacy & Deprecated APIs**:
  - Never re-add `androidx-compose-material2` or `accompanist-systemuicontroller`.
  - Never use `MaterialTheme.colorScheme.surfaceVariant` (use `surfaceContainerHigh` / `surfaceContainer*`) or `MaterialTheme.colorScheme.background` inside Virtual Apps (use `surfaceContainerLow` / `surfaceContainer` so `VirtualAppTheme` never makes surfaces unexpectedly transparent).
  - Use M3 1.6 trailing `content` lambda for `ListItem(...)` (never deprecated `headlineContent =`), prefer `TextFieldState` for new text fields, and guard `window.navigationBarColor` with `SDK_INT < 35`.
  - In Gradle 9 / AGP 9 build scripts, use `tasks.register<Type>(name)` and `directories.add/addAll` (never deprecated `by tasks.registering`, `srcDir`, or `setSrcDirs`).
- **M3 Expressive & Precision Glass Theming**:
  - Keep all 12 `*Fixed*` color roles populated in `ColorScheme.kt` and include `dark` in `systemCorePalette` `remember` keys. AMOLED Battery Saver presets must always force `darkTheme = true`.
  - Preserve `onSurfaceVariant` hierarchy in `LauncherCard` (never flatten it to solid `onSurface`) and pass all Cyber-Tech accent text through `readableTechTextColor(...)`.
  - Use `PreferenceCategory` expressive grouped cards (`20.dp` rounded + `0.75.dp` specular rim + `2.dp` gap), `TelosTechPill` spring corner-morphing (`fastSpatialSpec`), `TelosConnectedButtonGroup`, `TelosFloatingGlassToolbar`, and `tabularNumbers()` (`fontFeatureSettings = "tnum"`) on live numbers/metrics/speeds.
  - Keep `TelosTechBorder` sweeps harmonized with `MaterialTheme.colorScheme` plus a subtle top specular rim on dark cards.
- **Multi-Form-Factor, Predictive Back & Desktop UX**:
  - **Compact Single-Row Top Bars & Information Density (Mandatory)**: Every Telos virtual app top bar (`TelosAppScaffold`, `MediaLibraryHeader`, `MediaToolbarHeader`, and any custom header) MUST stay compact and single-row to maximize vertical content space, especially under large system/per-app font scales (`fontScale >= 1.2f`):
    - Use `MaterialTheme.typography.titleMedium` with `maxLines = 1, overflow = TextOverflow.Ellipsis` for top bar titles (never `titleLarge` or `maxLines = 2` in app bars).
    - Keep action icons inline on the same single row (`horizontalScroll` strip if needed) — NEVER wrap actions onto a second row below the title.
    - Keep top bar vertical padding tight (`2.dp`–`4.dp`, `heightIn(min = 44.dp..48.dp)`) and hide secondary status labels in headers when `compact` or `fontScale >= 1.3f`.
  - Switch bottom bars to `NavigationRail` on windows `>= 600.dp` (`TelosAppScaffold(navigationRail = ...)` / `CommsDashboardScreen`), use `AdaptiveLayoutPolicy.sideBySide(...)` 2-pane split layouts on wide screens (KeePass, Calendar, Messages, Store), cap single-column lists at `widthIn(max = 840.dp)`, and use `GridCells.Adaptive(...)` instead of `GridCells.Fixed(...)`.
  - Use `heightIn(min, max)` instead of hardcoded `.height(...)` on scrollable sheets/lists so short landscape windows never clip.
  - Never register an active root `BackHandler` on `TelosAppActivity` (`backStack.size == 1`) — let Android handle Android 14–17 Predictive Back-to-Home natively. Keep `density|fontScale|locale|layoutDirection` in `configChanges` for `TelosAppActivity` and `SettingsActivity`.
  - Preserve hardware keyboard shortcuts (`Esc`/`Alt+Left` back, `Ctrl+,` settings in `TelosAppScaffold`) and mouse right-click (`isSecondaryPressed`) in Desktop Mode.
- **Routing, Virtual Apps & List Performance**:
  - Never create duplicate `NavKey` route files; keep every route registered in both `SettingsActivity` and `TelosAppPageComponent`, and every `SettingsSearchRepository` route handled in `SettingsStartRoute.kt`.
  - All built-in Virtual Apps must implement `VirtualApplication` with dynamic `get()` labels (never `NullSerializer()` or eager `val` labels).
  - Never render unbounded app lists with `forEach` inside a `Column`; always use `LazyColumn` with stable `key`s and explicit empty states.
- **APK Size, R8 & On-Demand Runtimes**:
  - Keep `android.enableR8.fullMode=true`, `android.enableResourceOptimizations=true`, `android.r8.optimizedResourceShrinking=true`, and `app/ui/compose_stability.conf` enabled.
  - Never re-add broad ProGuard wildcard keeps (`androidx.compose.material.icons.**`, `org.bouncycastle.pqc.**`).
  - Keep heavy optional runtimes (`librclone.so` behind `-Ptelos.rclone=true`, Tor `geoip`/`geoip6` via `TorGeoIpManager` with 0-byte `res/raw` placeholders) out of the default APK using HTTPS + SHA-256 on-demand downloads.

## Per-App & Per-Tab Password Protection

Every Telos Virtual App (and major sub-tabs like Video and Stremio in Telos Media, Photos and Documents in Telos View) MUST provide a "Password Protection" toggle in its settings/preferences (`lockOnOpen` / `lockTab`). If no lock method (device PIN/biometrics or custom lock) is configured on the device yet, toggling the switch must direct the user to Security & App Lock settings (`SettingsLockRoute`) to set up their PIN/biometrics first.

## Translations

Every new or changed user-visible string must be translated into **all** supported languages **in the same change**. English goes in `core/i18n/src/main/res/values/` first. Greek (`values-el`) is the first locale after English. Then fill every other `values-*` folder. Never leave a language with an English fallback for a string you added. Whenever missing or un-translated strings are discovered anywhere in the repository, all AI coding agents must immediately add, translate, and link those strings across all supported locales using `tools/i18n/fill_all_translations.py` (or `extract.py`/`build.py`), keeping key definitions optimized, consistent, and fully translated without string duplication.

Supported: Greek, German, Spanish, French, Italian, Portuguese (pt, pt-BR), Russian, Turkish, Dutch, Polish, Czech, Slovak, Slovenian, Croatian, Bulgarian, Romanian, Hungarian, Danish, Swedish, Finnish, Estonian, Latvian, Lithuanian, Irish, Maltese, Ukrainian, Norwegian, Chinese (zh-CN, zh-TW), Japanese, Korean, Arabic, Hindi, Bengali.

Use `tools/i18n/` (see its README): `extract.py` for missing keys, `build.py` to write `strings_telos_translations.xml`. Keep placeholders (`%1$s`, `%d`, XML tags) unchanged.

Do not duplicate translated text. For common labels (Cancel, Save, Settings, Search, Close) reuse existing keys (`hc_cancel`, `hc_save`, `action_settings`, …) or alias with `@string/hc_cancel`. Do not add a second copy of the same English (or Greek) sentence.
