<!-- coderabbit-ai-generated:v1 -->

# Telos Sync

Telos Sync can copy, mirror or synchronize two folders with rclone. Copy preserves files that exist only at the destination. Mirror and bidirectional sync can remove files; review the deletion warning before running them.

## Set up a job

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:de1cc4e84705aade680ee890c6e12d7bdb34f2a02c56eae716a6d10fdda84813 -->

1. Open **Remotes**, choose a provider, and enter its connection details or import an rclone configuration. Guided fields are available for supported providers; use Advanced for additional options. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e6d855c3b343ac0a8237ad2f7f5e881c8a9c7bde5ac8ee549b266e0e1ee51f94 -->

For S3, presets are available for Cloudflare R2, Wasabi, MinIO and Storj. Enter the provider’s HTTPS endpoint and region when required. Changing presets clears the entered S3 credentials and endpoint. FTPS uses explicit TLS with certificate verification. For Synology and QNAP, select SMB or SFTP; SFTP can verify a server public key using the host_keys field. Box and Google Cloud Storage use browser sign-in; Azure Blob accepts a storage account and key. These provider flows still require Android and live-provider verification.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1bca4f4960d6d63c31f45572f924e3bd15497c9d7eeb370385bd7d08decfcb7b -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:1b5e4d2c4c7185f83ebdba156720e577be9b22a177a39d96fccd13f564d9fdc8 -->

2. Add a sync job. The setup steps first collect a name, folders and direction, then show safety and advanced settings. You can browse a device-storage folder or select a configured remote for either side.

<!-- /coderabbit-ai-generated:v1 --> Android restricts some folders in its system picker; another document provider may not expose a filesystem path that rclone can use. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:dce356e81b116d403e0d8c1e1bc830b3bb6b5b0bc165074030d37a1c27f5d904 -->

Transfers between different services may pass through the device and use mobile data. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a9b0a6c5ff931f8248df44761182918509651a282c046cd8edffa4576998f601 -->

After saving a remote, use its connection check in the job editor to list the selected folder without changing its files. Some providers may refuse a root listing even when a specific folder is accessible. When available, the check also shows rclone-reported server-side move, copy and checksum features. These are backend capabilities, not a guarantee of access: restore and version history need appropriate write permissions, retention and storage. Without a shared checksum, comparisons may rely on size or modification time; archives may require data transfer when server-side moves are unavailable.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->
3. Choose a direction. Open **Advanced** to set filters, network constraints, deletion limits, retention, and optional versions.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:2b4b54b62372458fa9221851e48ab99eeb49610fba3baf1acbb681e8451ad1b2 -->

4. Select **Save · Preview** to save the job and immediately run a preview, or save first and choose **Preview** from its card. The list shows up to 500 operations; the totals may include more.

<!-- /coderabbit-ai-generated:v1 --> Files may change after the preview. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:af1a7b2f2bbe93d5ffe67dd87bb24aee131614bda11def68f5cbe2b7b544ad8e -->

When rclone reports conflict renames, generated copies may be omitted: inspect both folders before continuing. Open file details to compare each side’s reported size and choose a conflict policy; the chosen policy applies to all conflicting files in that job, not just the displayed file. Saving the policy runs a new preview. A manual mirror or bidirectional run asks for confirmation.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ee72d207bcb66498567ee601da03bea5276bc511b07f3d100fad83bf8be7f8b4 -->

## Activity

Open **History** from the dashboard menu to search recent job activity and filter completed, failed, paused and preview runs. The encrypted setup stores the latest 100 entries.

## Recover files

<!-- /coderabbit-ai-generated:v1 -->

Open **Trash → Telos Sync** to see deleted items, or **Versions** for retained versions. Restore an item to its original path or as a copy. A rollback saves the current file first. Retention can be set per job or globally; a size quota may remove older items sooner. Versioning starts off.

## Constraints and limitations

Internxt uses size comparison and can miss same-size edits. Device permissions, Shizuku/Root availability, provider authentication and Android background restrictions affect operation. Export an encrypted setup before moving devices; it contains job settings and credentials, not the files or bisync listings. Live provider and physical-device verification remain outstanding.
