<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:27b7f4712388badcd416dea07bded3f61caeb1cff641579d4d934525e034bd70 -->

# Telos Sync

Telos Sync appears in search as **Sync** (English) or the translated name for your language, including **Συγχρονισμός** in Greek. Searching **sync** also finds it.

The home screen has two paths:

- **Cloud** uses rclone: copy, mirror or two-way sync with Drive, NAS, S3 and similar storage. Copy keeps files that exist only at the destination. Mirror and two-way sync can remove files; review the deletion warning before running them.
- **Devices** uses Syncthing on this phone. Share a local folder (including the whole phone storage or the whole SD card) with another device, or save a folder that another device offers onto this phone, again including the whole SD card.

## Set up a job

1. Open **Remotes**, choose a provider, and enter its connection details or import an rclone configuration. Guided fields are available for supported providers; use Advanced for additional options.
2. Add a sync job. The setup steps first collect a name, folders and direction, then show safety and advanced settings. You can browse a device-storage folder or select a configured remote for either side.
3. Choose a direction. Open **Advanced** to set filters, network constraints, deletion limits, retention and optional versions.
4. Select **Save · Preview** to save the job and immediately run a preview, or save first and choose **Preview** from its card. The list shows up to 500 operations; the totals may include more. Files may change after the preview.

For S3, presets are available for Cloudflare R2, Wasabi, MinIO and Storj. Enter the provider’s HTTPS endpoint and region when required. Changing presets clears the entered S3 credentials and endpoint. FTPS uses explicit TLS with certificate verification. For Synology and QNAP, select SMB or SFTP; SFTP can verify a server public key using the host_keys field. Box and Google Cloud Storage use browser sign-in; Azure Blob accepts a storage account and key. These provider flows still require Android and live-provider verification.

Android restricts some folders in its system picker; another document provider may not expose a filesystem path that rclone can use. Transfers between different services may pass through the device and use mobile data.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e15583a062af9cb9684a93dbb018183668a3309f01b174b8ff398db3abe00ee9 -->

After saving a remote, use its connection check in the job editor to list the selected folder without changing its files. Some providers may refuse a root listing even when a specific folder is accessible. When available, the check also shows rclone-reported server-side move, copy and checksum features. These are backend capabilities, not a guarantee of access: restore and version history need appropriate write permissions, retention and storage. Without a shared checksum, comparisons may rely on size or modification time; archives may require data transfer when server-side moves are unavailable. Expand **More** beneath the check to see how permissions, version history and checksum availability affect these features.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:146f19878fe06bdf3aba73aa37f97a7084fa926321a19fb7b3246001b67bb885 -->

When rclone reports conflict renames, generated copies may be omitted: inspect both folders before continuing. Open file details to compare each side’s reported size and optionally preview up to the first 8 KiB of text from each file. Binary or invalid text is unavailable for preview, and files may change after inspection. Choose a conflict policy; it applies to all conflicting files in that job, not just the displayed file. Saving the policy runs a new preview. A manual mirror or bidirectional run asks for confirmation.

<!-- /coderabbit-ai-generated:v1 -->

## Activity

Open **History** from the dashboard menu to search recent job activity and filter completed, failed, paused and preview runs. The encrypted setup stores the latest 100 entries.

## Recover files

Open **Trash → Telos Sync** to see deleted items, or **Versions** for retained versions. Restore an item to its original path or as a copy. A rollback saves the current file first. Retention can be set per job or globally; a size quota may remove older items sooner. Versioning starts off.

## Constraints and limitations

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:55dca9bbeb976fab9de02b51a25d6f362796a20a63c9b387c87f96f6dca2e0f8 -->

Many Sync labels and safety messages are available in the app’s supported locales. Translations should receive native-speaker review. Internxt uses size comparison and can miss same-size edits. Device permissions, Shizuku/Root availability, provider authentication and Android background restrictions affect operation. Export an encrypted setup before moving devices; it contains job settings and credentials, not the files or bisync listings. Live provider and physical-device verification remain outstanding.

rclone can count archive moves toward the deletion limit. If it stops at that limit, some changes may already have completed. Review a new preview and the job settings before retrying.

<!-- /coderabbit-ai-generated:v1 -->


<!-- /coderabbit-ai-generated:v1 -->