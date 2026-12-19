# Viewer, metadata and editor

The full screen picture viewer, the EXIF tools (view, edit, remove location, remove everything, share without
metadata) and the non-destructive editor. Documents are on [Document viewer](./documents), the gallery on the
[overview](./).

## The viewer

Open a picture from the gallery, from Telos Files, or from another app's "Open with" or share menu.

| Gesture or control | Effect |
| --- | --- |
| Swipe left or right | Next or previous item. The counter shows `3 / 120` |
| Pinch | Zoom from 1x up to 8x |
| Double tap | Zooms to 2.5x, or back to fit when already zoomed |
| Drag while zoomed | Pans the picture, limited to its edges |
| Swipe down (not zoomed) | Closes the viewer |
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:92e82e949f87145649a0d51a11f68eb42117066c8eb1b563f5fc97c0ba126b04 -->

| Tap once | Hides or shows the viewer controls |

<!-- /coderabbit-ai-generated:v1 -->
| Back arrow (top left) | Closes the viewer |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:05563011c346b49bd3d66137607000c71a4a9d8be34989734434c58e38bf8d50 -->

A picture sent by another app opens alone, without the other pictures of the gallery. Opened from Telos Files, the viewer pages through the pictures of that folder.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:fcbeff4099583227a55db523abedbaa1f94f96e4ec95fd6de61c8ed1b874c192 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:bd937f7f8157425e25a4af5d7e99ee4842210ff610a2447556f670c630d8c0de -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a0514ea0349cc23e7a0a56d73077d5f03b9c6e7358c7d06022c6b7587e9536b2 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7aba8a6fd6c34d36d5df304a648165ff96783f9e679ebb264e10f05153bd5249 -->

Choose **Slideshow** in the overflow menu to play photos every 3, 5 or 10 seconds. Shuffle visits every photo before repeating. Playback pauses in the background and skips videos. Selections up to 100,000 items and 24 MiB are saved temporarily in private cache for restoration after process death. Only the five most recent selections are kept for up to seven days. If the cache is cleared, exceeds those limits or cannot be written, the viewer falls back to the 400 nearby items saved at launch. Access is checked again when restoring the selection.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->


<!-- /coderabbit-ai-generated:v1 -->
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:407986e7dd9ace6f68be681f2aec54086d3b538f630840a6c6212b5e88f987ff -->

### Bottom bar

The floating bar offers Share, Favorite, Edit, Delete (when supported) and Details. Swipe the bar sideways if the labels need more room. On Android 12 and newer it uses a blurred, low-resolution rendering of an open local still photo; video, animated GIFs and older versions use the theme surface. OCR is in the top overflow menu.

<!-- /coderabbit-ai-generated:v1 -->

| Button | Action |
| --- | --- |
| Share | Sends the picture or video, unchanged, to another app through Android's share sheet |
| Edit | Opens the [editor](#the-editor) for a still picture |
| Details | Shows and edits [metadata](#metadata-exif) |
| Favorite | Stars the item in the Recents / Favorites strip of the gallery |
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e831a8bb5b594120f8446b4b9014c755ff6ef697debb2410701ffc390b12827b -->

| Overflow | OCR for pictures, slideshow, wallpaper and other actions |
| Delete | Requests deletion for media-library items on Android 11 and later |

<!-- /coderabbit-ai-generated:v1 -->

After a confirmed delete the viewer closes. The system delete request removes the picture for good.

## Metadata (EXIF)

Tap **Details** to see the image size, the GPS position (if present, as `Location: 12.34567, 23.45678`) and these
fields: date taken, camera make and model, lens, exposure, aperture, ISO, focal length, software, artist,
description and copyright. When nothing is stored the sheet says "No metadata available".

| Action | What it does |
| --- | --- |
| Edit | Turns the fields into text boxes. Change them and **Save**. A blank field removes that tag |
| Remove location | Deletes the GPS tags only (latitude, longitude, altitude, time, date, processing method, speed, direction and the destination position) |
| Remove all | Deletes the GPS tags, all fields listed above, and further identifying tags: date and time tags, maker note, user comment, body and lens serial numbers, camera owner name and the unique image id |
| Share without metadata | Creates a clean copy and shares it. Your original is not touched |

::: warning These actions change the original file
Edit, **Remove location** and **Remove all** modify the picture file itself. On Android 11 and later Android asks
for write permission for that picture the first time. If the format
cannot hold EXIF data you see "This file format does not support metadata changes". Use **Share without metadata**
if you want to keep the original intact.
:::

### How "Share without metadata" works

1. The picture is decoded. A very large picture is scaled down while it is read so that its longer side is **at most
   about 4096 pixels**. Without this a 50 megapixel photo would not fit in memory.
2. It is rotated according to its orientation tag.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:efda3b071db130ba2f848afad51374083e461a68bb58771f071daf4c2b1c30d9 -->

3. Choose **JPEG** or **PNG** to share a new copy from the app cache. PNG preserves transparency. The original stays in the gallery.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f848cb9466db1a1eb35aef77a11f9c28eacc3ce8253bb4e7ac21a82acc25d60b -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:45b5632ece35f6623a60cff53210a7bfceb39eb0e0345a10f0cf9bac19817d87 -->

Re-encoding discards the original metadata and may reduce the image dimensions or change its file size. If the copy cannot be encoded, Viewer reports the failure without opening the share menu.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

::: tip
Use "Share without metadata" before posting photos publicly. The location can reveal where you live. For a quick fix
of the original you can also use **Remove location**.
:::

### What is not guaranteed

Removal cleans the **known EXIF fields** listed above. It does not guarantee that every kind of embedded data is
gone: XMP packets, thumbnails inside the file, and format-specific data may survive in the original. The clean copy is
re-encoded and is the safe option.

## The editor

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:359f3739df3326c32e8e751b2dceab74559b6b12e815c3bb4f61f9ef6b0f4a3e -->

<Badge type="info" text="non-destructive" /> Open it with **Edit** in the viewer. The result is always saved as a **new file**, `Telos_<time>.jpg` or `Telos_<time>.png`, in `Pictures/Telos`. The original stays untouched. A message says "Saved to Pictures/Telos" or "Saving failed". Cancel leaves without saving.


<!-- /coderabbit-ai-generated:v1 -->
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:194a2cec693a89d1e6b56365ec00c40761a5483ecdbe077594e0b215e6410852 -->

| Tool | Options |
| --- | --- |
| Rotate | Left or right, in 90 degree steps |
| Flip | Horizontal |
| Crop ratio | No ratio, 1:1, 4:3, 3:4, 16:9, 9:16. With no ratio selected, drag a corner of the crop frame on the photo. Use the width and height sliders for precise changes or when a fixed ratio is selected |
| Adjustments | Brightness, contrast and saturation sliders |
| Filters | Original, Mono, Sepia, Warm, Cool, Invert |

<!-- /coderabbit-ai-generated:v1 -->

- Rotation and flip are applied first, then the crop, then the colour adjustments and the filter.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:15b22c19e29e2cd0a67e9534185c1261a56dc34e27cda3fa4d84282fb33e21f8 -->

- Free crop mode shows the full image with the crop frame. Close Crop to preview the exported crop and adjustments. Choose Original to compare it with the unedited picture. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:fa748edf6aee71528b1b7dc790476e49458411853d09696466d41d6898700a7e -->

Undo restores up to 30 previous edits; Redo reapplies undone edits. Making a new edit clears the redo history.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7fcad4064beda75b434aed7c800a2cc148ee7f48a8c43086ed56485f6b96b3a7 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:949e9bf2ca91ee980ea0dedc3afd183751d319afc5fb4ef2a75c93d6315fcac8 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:394bf5efd407e3725cb4cff6bc1b95312a15169f950106ae272c7abf9d696fcb -->

- Use the lower tool strip to choose Crop, Perspective, Color, Filters or Draw. Swipe the strip to reach Undo, Redo and Original. Tap the active tool again to make more room for the preview.
- Tap **Save copy** to choose JPEG or PNG, quality and resolution, then confirm. JPEG quality goes from 1 to 100 and defaults to 95.

<!-- /coderabbit-ai-generated:v1 --> <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:0172de5fff424d3494909ec812c92137eac1b3cf5e4673fd2b0b90cad446ef79 -->

PNG remains lossless and preserves transparency in the rendered copy. **Resolution** caps the longest side of the edited copy at 1080, 2048 or 4096 pixels. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a0cc86a6c10e781ef3a1ea50b87b6ca42f1ef4647afe49cdfbf5e36b58b06a62 -->

Smaller images keep their size. Open **Perspective** and use its X and Y sliders to straighten a tilted frame before saving. Reset both sliders to the center for the original perspective. The correction applies to the cropped image before text and drawings.

<!-- /coderabbit-ai-generated:v1 --> **Automatic** uses the normal export resolution, which can be reduced when device memory is limited.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:eae5e3011c53470dd1058f666527a1d009266b73ace782f261a66d362c2cda8b -->

- **Save copy** shows "Saving..." while it works. If encoding fails, the editor reports the failure and removes the incomplete copy. If it cannot read the original, it shows an error instead of leaving the preview loading.

<!-- /coderabbit-ai-generated:v1 -->
- The editor registers with the launcher's app lock for Telos apps, so it follows your App Lock settings.

### Typical edits

1. Open the picture, tap **Edit**.
2. Pick **16:9** to crop to a wide frame, then **Rotate right** if needed.
3. Raise **Saturation** a little, or choose **Sepia**.
4. Tap **Save copy**. Find `Telos_...jpg` in the **Telos** album in the gallery.

## Settings

| Item | Where | Default | Effect |
| --- | --- | --- | --- |
| Save folder of edits | fixed | `Pictures/Telos` | Not configurable |
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1f5dc4747a294fd62be32a135fb64183916713ad9f2b25f2961f5e996b2a12c3 -->

| JPEG quality | editor slider | 95 | Choose 1–100 for each JPEG copy |

<!-- /coderabbit-ai-generated:v1 -->
| Maximum side of clean copies | fixed | about 4096 px | Not configurable |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:648457073ff9bab064ff91f4ce3b0c86ebaf07dd74a6c5814ee83068936cf01f -->

The JPEG quality selection applies to the current editing session; behavior also follows the system permissions.

<!-- /coderabbit-ai-generated:v1 -->

## Privacy and permissions

- All work happens on the device. The clean copy is created in the app cache and shared only when you choose an app.
- Write access is requested per picture by the system (Android 11 and later), never for the whole library.
- The location permission for photos is only used to read GPS tags that Android would otherwise redact.

## Limitations

- Editing and deleting need a picture from the media library on Android 11 and later; for other sources only
  non-destructive actions work.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:85886c372e635d6109a86e17457e15cd5880a1161e439ec30c1c88d5ff815a62 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e331d2173160596ba44290a44bfa352cdb2c94b382f48bddd6288588ba640465 -->

- Choose **Draw**, **Text** or **Emoji**. Pick a size and color or emoji, then draw on the preview or drag your label into position and release. Each mark supports Undo and Redo. Up to 96 marks stay anchored to the final frame, even if you later crop or rotate the photo. Marks are rendered after filters on the saved copy. RAW development and batch editing are unavailable.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ed779eeb98a1714cf8aeea5a56b003ffaf10aefca5b5544a11bc692971ccf8b0 -->

- JPEG and PNG copies are available in the editor.

<!-- /coderabbit-ai-generated:v1 -->
- EXIF writing works for the formats Android's EXIF interface can write, mainly JPEG.
- No undo after **Remove location** or **Remove all** on the original file. Keep a copy first if unsure.

## Troubleshooting

| Problem | What to check |
| --- | --- |
| "This file format does not support metadata changes" | The format cannot hold EXIF. Use **Share without metadata** |
| "Could not create a copy" | Not enough space in the cache, or the picture could not be read |
| Delete button missing | The picture is not from the media library, or Android is older than 11 |
| The saved edit is not in the gallery | Wait for the media scanner, then open the Albums tab and look for **Telos** |
| The copy is smaller than the original | Clean copies are scaled to at most about 4096 pixels on the longer side |

## File previews

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a86ce03bd53b6795203c262333398e4024798ec1732518adece1a348383acec9 -->

Viewer uses bounded previews for images, videos and PDF pages, plus available embedded office previews and text snippets. Unsupported or unreadable formats keep a file-type fallback. Reused rows clear the previous file's preview before loading a new URI.

When a file provider supplies a recognized type, Viewer can open documents such as PDFs and spreadsheets even if their names have no extension. If a document provider no longer grants access, Viewer shows an open error. Clearing **Recents** removes the history entries without deleting the underlying files.

<!-- /coderabbit-ai-generated:v1 -->
