# Document viewer

Telos Viewer also opens documents. Android offers it for PDF, plain text and code, Office, OpenDocument, RTF and EPUB
files. It shows documents with their structure and can **edit and save** text files, Word, Excel, PowerPoint and
OpenDocument files, see [Office editing and PDF search](./office-editing). PDFs have their own set of
[PDF tools](./pdf-tools). It is not a full office suite.

## How documents reach the viewer

| From | Behavior |
| --- | --- |
| "Open with" in another app, for the types below | Telos Viewer is listed as **Telos Viewer** |
| [Telos Files](../files/browsing#opening-and-sharing-files) | PDF, text, code and RTF open directly. `docx`, `xlsx`, `pptx`, `odt`, `ods` and `epub` first show the archive dialog, where **Open with...** leads to Telos Viewer |
| A file shared with a "view" action | Opens in the viewer |

The registered media types are PDF, plain text, Markdown, CSV, XML, JSON, RTF (`application/rtf` and `text/rtf`),
EPUB, and the Word, Excel, PowerPoint and OpenDocument types. File types are also recognized by their extension
when the sender gives a generic type.

## Formats

| Format | How it is shown |
| --- | --- |
| PDF | Continuous vertical pages, pinch to zoom (1x to 4x), page counter, **Search in PDF**, **Go to page**, **Night pages**, **Highlight mode** (drag over text; snaps to glyphs and stores the words; **Highlight all** from search), **PDF tools**. Marks stay on the device, they are not written into the PDF. Password-protected PDFs ask for the password in the PDF tools |
| Comics (CBZ, CBR, CBT, CB7) | Page pager of the images in the archive. CBR uses the same RAR reader as Telos Files (not in the F-Droid build) |
| SVG | Vector preview |
| PSD, AI, CDR | Flattened preview only: PSD thumbnail, AI as PDF when the file is PDF-based otherwise an embedded bitmap, CDR an embedded PNG/JPEG if present. Layers and vectors are not editable |
| Plain text and code | Monospace, selectable. **Edit** and **Save** write back to the file |
| Word (`.docx`) | Headings, paragraphs, lists, tables and pictures. Editable |
| Excel (`.xlsx`) | One table per sheet, with formulas. Editable |
| PowerPoint (`.pptx`) | Titles, text boxes and pictures per slide. Editable |
| OpenDocument (`.odt`, `.ods`, `.odp`) | Like the matching Office format. Editable |
| Old Office (`.doc`, `.xls`, `.ppt`) | Read-only, with **Convert to ... and edit** |
| RTF | Extracted text |
| EPUB | Readable text with larger/smaller type, serif or sans, and a night theme (remembered on the device) |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:40ed42855f639410a940eeb00f0b91950073e71ba6e3a1ab32c3a06388952022 -->

PDF and comic reading positions are remembered locally per document URI and restored when the same document is opened again. A saved page is limited to the pages available in the current file.

Recognised text and code extensions: `txt md markdown csv tsv log json xml html htm yml yaml ini conf prop properties kt java py js css sh c cpp h rs go toml sql gradle srt vtt ass gpx kml tex bat`.

<!-- /coderabbit-ai-generated:v1 -->

::: info Layout is not reproduced
Text, structure, tables and pictures are shown. Fonts, page layout and slide design are not reproduced. Old binary
files (`.doc`, `.xls`, `.ppt`) are read-only; they can be converted to a new `.docx`, `.xlsx` or `.pptx` file.
Encrypted Office files are not supported.
:::

## The screen

| Element | Behavior |
| --- | --- |
| Top bar | The file name and a back arrow |
| **Edit**, **Save**, **Cancel** | For text and editable Office files. See [Office editing](./office-editing) |
| **Open with** | Sends the file to another app through Android's chooser, with a read permission |
| Content | A progress circle while loading, then the document, or a message |
| Message line | "Saved", "Could not save", shown at the bottom for about 2.5 seconds |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6db730f95ba40426935e95ed55c9633cfebcf87e5110c1774526df454a5a84a4 -->

In the Documents library, long-press a file, then tap or drag across others to select them. The selection bar offers cut, copy, delete and share. Cut and copy can be pasted in Telos Files when the selected files are accessible there. Sharing uses temporary read access.

<!-- /coderabbit-ai-generated:v1 -->

### Messages you can see

| Message | Meaning |
| --- | --- |
| "Nothing to show in this file. Use Open with to open it in another app." | The file has no readable text |
| "This PDF is protected with a password." | Encrypted PDFs are not supported |
| "This file cannot be opened here (reason). Use Open with." | The file is damaged or unusual |
| "The file is longer, only the first 2 MB are shown." | A text file is longer than 2 MB |

## Editing text files

1. Tap **Edit**. The text becomes an editable monospace field.
2. Change it and tap **Save**. Telos writes the file back in place when the sender allows it.
3. If the file cannot be written back, Android's **Save as** dialog appears so you can save it as a new file.
4. **Cancel** leaves editing without saving.

::: tip Long files are read only
Text files are read only up to **2 MB**. If a file is longer, the **Edit** button is not shown, so the shortened
text can never be written back over the original. Open long files in another app to edit them.
:::

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1c4aa2ebb27e0b160af150a009a7990aebe4a38b7492a3ecccd9b689f9e14366 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ddc6c63bed22dd964775bb95e19e2f8faa5d0a72e052d16190cf8fc2e3079e47 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:41af04671cddc9cd1816ec4ffaa550db67adcee59c7234caf6d9ea0ba8b88ff8 -->

The PDF reader and tools preserve each page’s proportions, including documents with mixed page sizes. If a page fails to render in the reader, use **Retry** on that page. For PDFs with some non-embedded CID fonts, the reader uses the file’s Unicode map to find the right glyphs in a substitute font. It does not change the original file.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b1f101b0d7fca3d6847f9cc188e4daa513e446d05af51826dd1d87836fb28304 -->

In PDFs, the bottom bar opens **Search in PDF**, **Preview**, and **PDF tools** for the current file. Editable text and Office files offer **Edit** and **Open with** in the same area. DOCX and ODT also offer a styled **Preview**. It remains separate from editing.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

## Limits and behavior

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:defec4cbc5d30242be401acda6694afbc14c2f3766a3941bebf434eeb71cd6a6 -->

| Topic | Detail |
| --- | --- |
| Text size | The first 2 MB, with a note when the file is longer |
| Office blocks | At most 20,000 paragraphs, headings or table blocks of an OpenDocument file, and 3,000 rows per table |
| PDF | Rendered with Android's own PDF renderer; processed with PdfBox-Android in the PDF tools |
| Cache | The document is copied into the app cache (`doc_view`) because a PDF needs a real file. Copies older than two hours are deleted |
| Searching in a document | In a PDF (**Search in PDF**) |
| Annotations | Not available |
| Printing | Use **Printing** in the PDF reader menu. For other formats, use **Open with**. |
| Layout of Office files | Not reproduced |
| Images inside documents | Not shown |

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:b1bc279f8574820d6b47e01f8dfe12e2f067c2bd540ba216b768d4d97a1be2e8 -->

## Try the multilingual preview

Open the [Telos Viewer workspace demo](/demos/telos-viewer-workspace.html) and choose a sample language. The PDF and document views include Arabic and Hebrew with right-to-left text, as well as Greek, Ukrainian, Hindi, Simplified Chinese, Japanese, and Korean. The demo uses sample text and does not open or upload files.

## Privacy and permissions

<!-- /coderabbit-ai-generated:v1 -->

- The viewer needs no storage permission: the sender hands it the file.
- Nothing is uploaded. The copy in the cache stays on the device.
- The copy is plain text/bytes. Clear the Telos cache in Android settings if you opened something sensitive.

## Limitations

- No layout, fonts or slide design; macros, comments, charts and tracked changes are kept but not shown.
- Encrypted Office files cannot be opened. Old `.doc`, `.xls` and `.ppt` are read-only.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2453b66f716aee7544f34627af232dacb01713b99bcde993d6b3d67d6954b8cb -->

- Choose **Bookmarks** in the reader overflow to jump to an existing PDF bookmark. Use PDF tools to edit the outline.

<!-- /coderabbit-ai-generated:v1 -->
- Large spreadsheets and documents are cut at the limits above.

## Troubleshooting

| Problem | What to check |
| --- | --- |
| "Nothing to show in this file" | The file has no readable text. Use **Open with** |
| PDF says it is protected | Open the [PDF tools](./pdf-tools) and enter the password, or use Unlock |
| A `.docx` from Files shows an archive dialog | Choose **Open with...** and pick Telos Viewer |
| "Could not save" | The sender did not allow writing. Use the **Save as** dialog |
| A CSV looks cramped | CSV is shown as plain text, not as a table |
| A `.doc` cannot be saved | Use **Convert to .docx and edit** |
