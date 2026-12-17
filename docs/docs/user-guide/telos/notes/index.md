# Telos Notes

![Telos Notes](https://raw.githubusercontent.com/koukomin/Telos-Launcher/main/docs/public/img/telos-development-09-notes.webp)


A notes app that keeps your notes on the phone and can copy them to a folder of Markdown files or to Nextcloud Notes.

::: tip At a glance
Colours, pins, labels, archive and trash. Sync with a Markdown folder (Obsidian, Logseq, Syncthing, a cloud app's folder)
and with Nextcloud Notes. Import from Google Keep, Evernote, Markdown and text files. The notes are part of the Telos backup.
:::

## What it is

Telos Notes is a [virtual app](../#how-the-built-in-apps-work), part of the launcher. The notes are stored on the phone,
one file per note, in the private storage of Telos. Nothing leaves the phone unless you set up a sync. Switching it off in
[Telos Store](../store/) hides its icon.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ee48cd8ad3170514aac1bb885a50a73c5d061ad1cbaa91754d34b3537d52499b -->

To use your Google account’s notes, open **More → Google Keep**. This opens Google Keep outside Telos. To use a copy in Telos Notes, import a Google Takeout export. The [Google Keep API](https://developers.google.com/workspace/keep/api/guides) is intended for enterprise administration and does not provide consumer Keep synchronization for this launcher.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f6927ba96819d68bb1ba775b85fa7eeb4b3cebb7c94c5c02106935380ffd40e2 -->

## Writing notes

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:26a017c708dcb05f69ed0dc12931df890e942b093aa9f58c8d2bf7d5baf58cce -->

When enough width and height are available, Notes keeps the list beside the editor. Selecting a different note saves the current draft the same way Back does. The editor and list fit into one pane in a smaller window. In More, choose Pin · More actions and tap stars to add or remove shortcuts beneath the header.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

| Action | How |
| --- | --- |
| New note | The **+** button |
| Pin, colour, labels, archive, share, delete | The icons above the note |
| Search | The magnifier. It looks in titles, text and labels |
| Filter by label | The chips under the title |
| Archive or restore from the archive | Long-press a note in the list |
| Trash | Menu > **Trash**. Tap a note to restore it, long-press to delete it for good, menu > **Empty the trash** |

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:03638e6ac1d7a6dadbd73ceffd5ec1cf4e5dc6e74e6e15293cc1b06e9ab5aad7 -->

Checklists are plain Markdown lines: `- [ ] item` and `- [x] done`. An empty note is not saved.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7d3db24e3170f5e39ea35798f4910c41e68713baa3c54f9b0b5657304809315f -->

Back saves your edits. If you only read a note, closing it does not change its modification time. Undo after archiving restores the previous archive status and keeps any newer content.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:c9357f79a1ed591f384e4d2d32784bae9f235c93350c999812888db8b4b0bae7 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1be0c69d668dfb12150ef542518472f95aef977f26856dfaf194a3231cb16f24 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6954dc39e93a734c876c9cc446efa6b947550cc2b9ed69864c900a7463113b93 -->

The header shows when sync is running, the last successful sync, and a separate retry message when the latest attempt failed or skipped work. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:37c4e82689c03ff7e56d51a4a8b3fadc64f14578a6c57a17571d32ac8f603702 -->

If Sync now has no configured destination, Notes reports that and offers a shortcut to sync settings. Notes also shows the latest result for each configured destination. Use Retry beside a failed destination to sync only that destination; the combined last-success timestamp changes only after a successful full sync.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 --> Older run timestamps are not treated as successes. Sync settings explain that the latest change is kept and edits are not merged.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

## Search

Notes that match what you type in the launcher search (title, text or label) show up under the other results, up to five of them, when the **Tools** filter is on. A tap opens Telos Notes.

## Sync

Menu > **Sync**. The newest change wins, there is no merge inside a note. Telos syncs when you tap **Sync now** or save the
settings, not in the background.

| Target | How it works |
| --- | --- |
| **Markdown folder** | Pick any folder. Every note becomes a `.md` file with a small front matter block (`title`, `pinned`, `tags`). Files that are new in the folder become notes. Use an Obsidian or Logseq vault, a Syncthing folder or the folder of a cloud app (Dropbox, Google Drive, OneDrive) to carry the notes to other devices |
| **Nextcloud Notes** | Server address and an **app password** (Nextcloud > Settings > Security). The password is stored encrypted with an Android Keystore key and is not part of any backup; on a new phone you enter it again. Notes are created, updated and deleted both ways. A note in the Telos trash stays on the server, it is deleted there when you delete it for good (or empty the trash) and sync The first label is the Nextcloud category |

The sync login is kept in the private preferences of Telos. It is **not** part of the backup.

### What can and cannot be synced

| App | Support |
| --- | --- |
| Obsidian, Logseq, Joplin (file sync), any Markdown app | Yes, through the Markdown folder |
| Nextcloud Notes | Yes |
| Syncthing and cloud folders | Yes, through the Markdown folder |
| Google Keep | **Import only** (Google Takeout). Google offers no API that a launcher can use |
| Evernote | **Import only** (.enex export) |
| Notion | **Import only** (export as Markdown, then import the zip). The Notion API needs a developer integration per workspace |
| Microsoft OneNote, Microsoft Sticky Notes | Not possible. They only sync through Microsoft's own apps. Export to Markdown from there and import |
| Apple Notes | Not possible. There is no API outside Apple devices |

## Import

Menu > **Import notes**, choose one or more files:

- Google Keep: the `.json` files from Google Takeout (or the whole `.zip`), with colours, pins, labels, archive and checklists
- Evernote: `.enex` files
- Markdown and text: `.md`, `.markdown`, `.txt`, and `.zip` archives of them (Notion and Joplin exports, Obsidian vaults)

Importing the same files again does not duplicate notes: a note with the same title and text as one you already have (also in the trash) is skipped, and the message says how many were skipped as duplicates.

## Backup

The notes are the **Notes** part of the Telos backup (Settings > Advanced > Backup and restore). You can back up and restore
them on their own, see [Backup and restore](../launcher/privacy-protection#backup-and-restore). On restore, a note that
exists on both sides stays as the newer one.

## Limitations

- Notes are not encrypted
- Plain text with Markdown lines, no images or attachments, no formatting toolbar
- No background sync, no merge of two changes to the same note
- Notes deleted in the Markdown folder go to the trash in Telos, but a note you trash in Telos stays in the folder until you delete it for good. To protect your notes, nothing is trashed when the folder cannot be listed, when it is empty and cannot be reached (offline cloud folder, lost permission), or when a single sync would trash more than half of the synced notes. The sync then reports how many deletions it skipped
- Deleting a synced note for good (also by emptying it) removes its file and its Nextcloud note on the next sync, so it does not come back

To import Google Keep notes, export Keep with Google Takeout, then choose
**Notes → overflow menu → Import** and select the ZIP or individual JSON files.
This imports note text, checklists, labels and supported flags; it is not live
Google Keep synchronization and does not import every attachment type.

## Share a note

Use Share in the editor, or long-press a note. Plain text includes both the title and body; Markdown remains available. **Share as image** renders readable PNG pages from the whole note, not a screenshot of the visible editor. Long notes produce multiple images in the Android share sheet. Images retain the note color (a light background for the default color). To bound memory, image export permits at most 100,000 characters and 32 pages; larger notes report failure and can still be shared as text or Markdown. Export files stay in the private share cache and are eligible for cleanup after 24 hours on a later image export.
