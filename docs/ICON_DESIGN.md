# Telos Rondo Flat Adaptive icon specification

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5e3cf2ef381d9adfe2cb4827c2dc355f02e4e2a8cfd2eba871cc09b8005bdf5e -->

This document is binding for every new or changed Telos virtual-app icon. Build launcher icons from a separate foreground and a background that fills the selected launcher shape.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:4b196dc7efeb7f1851e2764ca7029cffae6d230963d5ed3d2626e1e136bf163c -->

## Adaptive launcher icons

Use a flat, saturated background and a centered white glyph. The foreground must be transparent outside its artwork; do not include a circular disc, rounded rectangle, mask, or precomposed `_full` tile in that foreground. The launcher applies the user's chosen shape to the full background, including circle, square and squircle.

Construct virtual-app icons with `VirtualAppIcon.adaptive(context, foreground, backgroundColor)`. The background must be a solid opaque color and the foreground a separate drawable inside the adaptive safe zone. Use the optional foreground scale only when the source artwork needs it. Keep app colors and glyphs recognizable in both light and dark themes.

## Artwork files

Keep three resources under `core/base/src/main/res/drawable/`:

- `ic_app_<slug>_fg.xml`: transparent, unmasked 108 dp foreground, centered within the safe zone; it also supplies the notification small icon.
- `ic_glyph_<slug>.xml`: 24 dp monochrome glyph for in-app controls.
- `ic_app_<slug>_full.xml`: static artwork for Android Recents, notification large icons and catalog surfaces that cannot consume launcher layers. Do not use it as a launcher foreground.

Keep glyph geometry consistent across resources. Do not add gloss, gradients, tiny detail or third-party brand marks. Verify that each layer is registered with explicit resource references so shrinking retains it.



<!-- /coderabbit-ai-generated:v1 -->

### Canonical `_glyph`

Reference: `ic_glyph_files.xml` / `ic_glyph_phone.xml`.

```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="M10,4H4c-1.1,0 -1.99,0.9 -1.99,2L2,18c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V8c0,-1.1 -0.9,-2 -2,-2h-8l-2,-2z" />
</vector>
```

## Glyph rules

- One filled silhouette from the Material Icons 24 dp set (filled, not outlined).
- White `#FFFFFFFF` on the disc. Dark-on-amber (Flashlight) is an existing
  exception; do not introduce more dark glyphs.
- Prefer a metaphor that reads at 24 dp: phone handset, chat bubble, folder,
  camera body, note, calculator grid.
- At most two path elements. No text, no letters of the app name, no photos.

## Colour

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:06f6c2d65fc73309fba821f7c942e51b82c1d4b709fe6c2a8c95a888c14bad12 -->

Pick a saturated background color that keeps neighboring apps distinguishable. The table records existing static artwork colors; preserve an existing launcher color unless a design change is requested.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7e9dc9c4a598444b51874c9e91b210a0df7d22922a080756a9d9b01a2c10c053 -->

| App | Disc |
| --- | --- |
| Phone | `#4CAF50` |
| Contacts | `#4527A0` |
| Radio | `#2E9E3F` |
| Messages | `#00897B` |
| Voice recorder | `#00838F` |
| YouTube | `#00796B` |
| Sync | `#00A896` |
| Network | `#0B6B4D` |
| Calendar | `#1E88E5` |
| Screenshot | `#1A6DFF` |
| Viewer | `#3F6BE8` |
| Store | `#1E69B8` |
| Weather | `#0288D1` |
| Backup / Magnifier | `#3F51B5` |
| Downloads / Media | `#5E35B1` |
| Music / YouTube Music | `#7B2FC9` |
| Akou | `#8E24AA` |
| Camera / Photos | `#E91E63` |
| Ermis | `#D93025` |
| Trash / Video | `#E53935` |
| Screen recorder | `#E64A19` |
| Files | `#FF9800` |
| Flashlight | `#FF9F00` |
| Notes | `#F9A825` |
| Calculator | `#37474F` |
| System | `#102A43` |
| Clock | `#1F1A3A` |
| TV | `#3949AB` |

<!-- /coderabbit-ai-generated:v1 -->

For a **new** app, choose a colour that is not already in this table, or a
clearly darker/lighter sibling of a related app (example: a new mail tool next
to Ermis uses a distinct red, not `#D93025`).

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:eda519f8e508badde3164cc13872db5ccd69145d6341f333e26f65dc56bfa526 -->

## Cyberpunk / Neo-Candy

Theme overrides must retain the separate foreground and maskable background. Keep text and glyphs legible and respect reduced-motion settings.



<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e2318ee5a37260565aeec593575b809829a1767cb460fcff9cee77a8d4c77135 -->

## Registration (same change as the XML)

1. Give the virtual app a `VirtualAppIcon.adaptive` foreground and solid background; never pass `_full` into it.
2. Register the static `_full` resource in `TelosAppIcons.forDomain` and the monochrome foreground in `VirtualAppAppearance.glyph`.
3. Register labels, keywords, routes, activity-alias metadata and Store catalog entries.
4. Keep search results maskable by using a foreground glyph rather than static `_full` artwork.
5. Update user documentation and translations for a new app.



<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:0091780aabc385011df68ea8a5976f75e78907f2c4c9579f2e74c2dff9de809e -->

## Agent workflow for a new virtual app

1. Inspect existing app foregrounds and `VirtualAppIcon.adaptive`.
2. Create separate foreground, glyph and static artwork, then register every consumer.
3. Verify all launcher entry points use the selected shape and do not contain a nested baked circle.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:de35f1ddd6ff0431b0a7fc1b827006ecd07fafaf1683ed41d3c0cd5f30a5eed1 -->

4. Honor user-selected icon packs on launcher surfaces and verify theme behavior, notifications, Recents and Store surfaces.

<!-- /coderabbit-ai-generated:v1 -->
5. Add a regression test for shape changes and record any device verification that could not run.



<!-- /coderabbit-ai-generated:v1 -->

## Visual QA

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:9f79b81ab96ba94779cfed34826d402b242ec51a290c4ea98187e73831a7dbdf -->

Check each launcher icon on light and dark wallpaper in the drawer, dock and search. Switch among circle, square and rounded-square shapes; the background must fill the selected outline and the glyph must remain centered and visible. Check static Recents and notification artwork separately.

<!-- /coderabbit-ai-generated:v1 -->
