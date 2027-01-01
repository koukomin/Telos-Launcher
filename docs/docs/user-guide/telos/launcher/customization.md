# Customization

Telos can be restyled almost completely: colors, shapes, fonts, transparency, icons, grids, badges,
animations and per-item names and icons. Most of it lives in **Settings > Appearance** and **Settings >
Grid and icons**. This page lists every option with its default. Colors, themed icons and per-item
customization also have their own pages from the original launcher: [Color
schemes](../../customization/color-schemes), [Themed icons](../../customization/themed-icons) and
[Per-item customization](../../customization/per-item-customization).

## Theme at a glance

| Setting | Where | Default | What it does |
| --- | --- | --- | --- |
| Theme | Appearance | Follow system | Follow system, Light, Dark, or **Time of day** |
| Dark theme starts at, light theme starts at | Appearance | 20:00 and 07:00 | Only used by "Time of day" |
| Text size | Appearance | 1.0 | A launcher-only multiplier on top of the system font size, with a live preview |
| Text size per Telos app | Each Telos app, or Appearance > Text size per app | 1.0 | 75 to 150 percent for that app. Follows the slider immediately. Telos System: System tab only |
| Source for dynamic colors | Appearance > Advanced | System | System colors, or colors taken from the wallpaper (compat mode) |
| Presets | Appearance > Presets | n/a | Apply a ready-made bundle |
| Color scheme, Typography, Shapes, Transparency | Appearance | Default | Each has its own list of schemes to pick, edit or duplicate |
| Drawer Animation Style | Settings > Search & Apps | Classic Slide | Select the presentation animation: Classic Slide, Cyber-Matrix Reveal, Holo-Portal Expansion, or Command Deck HUD, with a live interactive preview |
| AMOLED theme in Battery Saver | Appearance | off | While power saving is on, colors switch to AMOLED Black. When it turns off, the previous scheme returns. If you already use AMOLED or Cyberpunk, nothing changes. |
| Import theme, Export theme | Appearance | n/a | Share a theme as a `.kvtheme` file |

The "Time of day" mode switches by the clock hours you set, not by sunrise.

## Cyber-Tech Drawer Styles

Configure the app drawer presentation in **Settings > Search & Apps > Drawer Animation Style**:

- **Classic Slide**: Standard smooth Material 3 slide-up animation.
- **Cyber-Matrix Reveal**: Holographic laser scanline sweep (`TelosScanlineOverlay`) and pixel de-fragmentation with `TelosDotMatrix` headers.
- **Holo-Portal Expansion**: The interactive preview scales and fades the drawer frame into view, using a violet gradient, glowing border, and holographic status header.
- **Command Deck HUD**: Tactical Cyber-HUD with live animated CPU/RAM telemetry gauges (`CyberGauges`), Dot-Matrix headers, and `TelosTechBorder` cards.

::: tip Live Demo Preview
Settings includes an interactive **Live Preview** device frame. Tap **Replay Demo** to audition animations and color palettes in real-time before applying.
:::

## Presets

Presets are bundles shipped with the app. A bundle can set colors, a layout, or both.

| Preset | What it changes |
| --- | --- |
| Telos | Glass transparencies, transparent search bar, drawer blur, glass widgets (listed first) |
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:db5fe5dbe6033279a319997210fc54476ec1cae37f845b704352d10da15df254 -->

| Telos Mint | Colors: deep teal and mint in dark mode, with a matching light palette |
| Telos Mint AMOLED | Colors: mint with pure black surfaces in dark mode |
| AMOLED Black | Colors |

<!-- /coderabbit-ai-generated:v1 -->
| AMOLED Red, Green, Yellow, Light Blue, Magenta, Orange | Colors: pure black, that accent, white type |
| Cyberpunk | Colors |
| Colorful Grid | Colors and layout |
| Classic Grid | Layout |
| Clean Grid | Layout |
| Pixel-style | Layout |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:9aaa392ffa0e425e50543772aa8c5f290219daf702fe3821f36a44b40a4da4d2 -->

Select **Telos Mint** or **Telos Mint AMOLED** under Settings > Appearance > **Presets** or the color scheme picker. For the preview’s dark appearance, choose Dark mode; the AMOLED variant uses pure black surfaces in Dark mode. Existing transparency and wallpaper settings still apply.

Open Settings > Appearance > **Presets** and tap one.

<!-- /coderabbit-ai-generated:v1 --> It is applied **immediately**, without a
confirmation step, and creates or updates the matching color, shape, typography, transparency or layout
settings. A layout preset overwrites grid and home screen settings, so note your current values first if
you want to return to them.

## Colors, shapes, typography, transparency

Each of these is a list of **schemes**. Pick one, or create your own with the **+** button, and use the
menu to edit, duplicate or delete it.

| Area | Built-in schemes | Custom |
| --- | --- | --- |
| Color scheme | Default (Material You on Android 12+), High contrast, Black and white, AMOLED Black, AMOLED Red / Green / Yellow / Light Blue / Magenta / Orange, Cyberpunk | Key colors, then generated tones. Palette, custom or "from primary color" |
| Shapes | Default, Cut, Extra round, Rectangular | Base shape plus per-size overrides (extra small to extra extra large) |
| Typography | Google Sans, Google Sans (Rounded), System default, Serif, Monospace | Add or remove font styles and choose a device or generic font for each |
| Transparency | Default, Semi-transparent | Opacity of the Background, Surface and Elevated surface layers |

::: tip Custom scheme how-to
1. Settings > Appearance > Color scheme, tap **+** (New color scheme) or the menu of an existing scheme
   and **Duplicate**.
2. Set the key colors. A color can come from the palette, be a custom color, or be generated from the
   primary color. The original [Color schemes](../../customization/color-schemes) page lists every key
   color.
3. Go back and select the scheme.
:::

Themes are exported as `.kvtheme` files (the name comes from the original launcher). Exporting lets you
add a name and author, and share the file or save it as a file. Importing shows the
contents first and says if a theme of that name already exists and will be updated.

## Grid

Settings > Grid and icons.

| Setting | Default | What it does |
| --- | --- | --- |
| Number of columns | 5 | Columns of the grid. Home screen, search and dock can override it separately |
| Icon size | 48 dp | Icon size, with per-area overrides |
| Show labels | On | The name below the icon |
| Label size | 12 | Text size of labels |
| Label max lines | 1 | How many lines a label may use |
| Label shadow | Off | A text shadow for readability on busy wallpapers |
| Label color | Auto | Fixed label color |
| Show apps in a list | Off | A list instead of a grid, with optional icons (Settings > Search > Apps) |
| Override home grid | Off | Separate columns and icon size for the home screen |
| Override search grid | Off | Separate columns and icon size for the drawer |
| Drawer background | Off | A plate behind the drawer with color and opacity (default 90 percent) |
| Folder background color | Theme | Folder popups |
| Folder covers | On | A fading cover icon while a folder opens |

The dock has its own grid and background, see [Home screen](./home-screen#dock).

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:79aee2459f6aa6ada42fc097caf8defe907d3577e623512fefcd40272b9dd596 -->

## Icons

Telos app icons use the selected launcher shape, including square and rounded-square shapes. Their foreground glyphs remain separate from the background.

<!-- /coderabbit-ai-generated:v1 -->

| Setting | Default | What it does |
| --- | --- | --- |
| Shape | Platform default | Platform default, Circle, Square, Rounded square, Squircle, Reuleaux triangle, Hexagon, Pentagon, Teardrop, Pebble |
| Enforce shape | Off | Apply the shape also to icons that do not support it |
| Themed icons | Off | Color icons with the launcher color scheme |
| Enforce themed icons | Off | Apply theming to all icons, not recommended |
| Icon pack | None | Choose one installed icon pack |
| Icon cache size | 200 | Settings > Performance, more cached icons use more memory |

::: warning Fallback icon packs have no setting yet
The icon service can fall back to a second and third icon pack when the first has no icon for an app, and
the setting is stored. Settings does not expose it in this build, so only the single "Icon pack" choice
is usable. See [icon packs](../../../developer-guide/integrations/icon-packs) for how packs are matched.
:::

### Badges

Badges are small marks on an icon. Settings > Grid and icons > Badges.

| Badge | Default | Meaning |
| --- | --- | --- |
| Notification badges | On | Unread notifications. Needs notification access. Style: dot (default) or count |
| Cloud badges | On | A file is stored in the cloud |
| Suspended apps | On | The app is suspended or frozen |
| Shortcut badges | On | Which app a shortcut belongs to |
| Plugin badges | On | Which plugin produced a search result |
| Badge color | Theme tertiary | One color for all badges |

[Frozen apps](../freeze/) can also be shown grayscale or with a snowflake badge (Freeze Manager).

## Animations and motion

| Setting | Where | Default | What it does |
| --- | --- | --- | --- |
| Charging animation | Home screen | On | Bubbles while charging |
| Reduce animations | Performance | Off | Instant transitions, and no bounce |
| Animation speed | Performance | 1.0 | Scales the length of fade and effect motion |
| Bounce physics | Performance | 1.0 (no bounce) | Lower values overshoot before settling after a gesture |

The launcher uses Material 3 expressive motion. More about the cost of animation in
[Performance](./performance).

## Per-item customization

Long-press any app or search result and tap **Customize** (or the pen icon).

| What | Details |
| --- | --- |
| Label | A new name. The original name still matches in search |
| Icon | Default, original icon, adaptive transforms, any icon of an installed pack, a themed icon, a placeholder |
| Tags | See [Favorites and tags](./favorites-tags) |
| Show in | App grid and search, search only, or never (see [Favorites and tags](./favorites-tags#hiding-instead-of-removing)) |
| Shutter | Set, change or remove the app that a swipe up on the icon launches |
| Web apps | Name, URL, icon source, custom CSS, notifications, see [Desktop and overlays](./desktop-and-overlays#web-apps) |

## Language and region

Settings > Language and region.

| Setting | What it does |
| --- | --- |
| Language | Any of the launcher's languages. Greek and German come with Telos in addition to the original locales |
| Form of address | Neutral, feminine or masculine, for every language that ships feminine and masculine variants |
| Cyber-Tech card border | Appearance | Orbiting rainbow | Neon line around tech cards: orbiting rainbow (default), pulse, twin chase, solid, off |
| Preferred transliteration | Which transliterator normalizes text for search. Automatic by default |
| Measurement system | System, metric, UK or US |
| Time format | System, 12-hour or 24-hour |
| Currency | The order of currencies in the unit converter |
| Calendar system | A primary and an optional secondary calendar |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6cef3643a70e99fcc9bac0b9a49f918bdd4752cf051e827ccd9de419ab7f8102 -->

On Android 10 and later, app search uses the selected transliteration for both app names and what you type.

## Limitations

<!-- /coderabbit-ai-generated:v1 -->

- Fallback icon packs, as described above, have no UI.
- A layout preset overwrites settings, there is no one-tap undo.
- Video wallpaper theming and the wallpaper settings are in [Home screen](./features/home-appearance-catalogue#wallpaper).

## Shared frosted glass

Drawer, glass-enabled widgets and Telos app backgrounds and toolbars use the same frosted wallpaper snapshot. In **Appearance → Wallpaper**, browse Telos Viewer (images, video, GIF, folders) or choose a video from the system picker, then apply a still image to **Home** or **Both**. This also creates the small private glass snapshot; lock-screen-only changes leave the home snapshot alone. Existing or externally selected wallpapers require reselecting the home image inside Telos. Telos video wallpapers also provide animated blur. Other live and external wallpapers use tinted translucency.

Drawer opacity covers 0–100% without an extra hidden tint. Blur radius is independent. App and widget opacity comes from the selected transparency theme; the widget-glass switch remains available. Camera/video/photo/document content is not blurred; their toolbars use shared glass. The thumbnail is center-cropped to the window, so external OEM wallpaper scrolling/crops may differ. Selecting a new wallpaper invalidates the old snapshot. The wallpaper-blur preference uses its own cached radius on secondary pages; radius zero disables it. It does not blur the main home wallpaper.

Home images are limited to 32 MiB and 100 megapixels. No wallpaper-read permission is requested. A missing, unavailable or mismatched snapshot falls back to tint. Build and unit-test success does not replace visual confirmation on the device.


Telos video wallpaper glass samples only the service’s own rendered surface with asynchronous PixelCopy, at most 192 pixels per edge and eight updates per second (slower than video playback). One readback can be in flight across engines; CPU blur runs on Default and shares up to four radius/viewport profiles across active Activity providers. No player rebuild, screen capture, permission prompt or extra decoder is needed. Sampling stops when the wallpaper is hidden, playback pauses for battery/thermal policy, or no started glass provider requests frames; failures clear to translucent tint. Preview engines never publish. Compose reads the shared frame state during drawing, avoiding full-page recomposition on each frame. Static wallpaper caching remains unchanged. Physical-device visual/performance verification remains outstanding.


The home clock, transparent resting search bar and dock page dots have no automatic rectangular contrast backing. Wallpaper-aware foreground selection still runs, while the search bar keeps its explicitly selected style and active surface. Other widget/app glass panels and their contrast policy are unchanged. This also removes the extra backing that appeared when wallpaper sampling was unavailable on Android 13 and newer.
