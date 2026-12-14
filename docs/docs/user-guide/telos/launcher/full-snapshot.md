# Telos Full Snapshot

Open **Settings → Advanced settings → Backup and restore** and select **Telos Full Snapshot**. Use **Create backup** to choose components and save a `.telosbak` file. Use **Restore** to open and verify a snapshot, then confirm which of its components to replace. Existing ZIP backups still use the legacy controls.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:fd9756912fe6867992701ca17df526bbdf282142961e58b2ba15b6ffa1a5d8d5 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:db58f1169a1ab4ca92f6aa791b8e73896c0d443e73aa90211a2d5f881b31134e -->

## Recover from the first-launch setup

In Backup and restore, open **Auto-Backup & Recovery Setup** to choose a folder or change
protection. Reopening a password-protected setup keeps password protection selected. If you
apply the setup again, enter and confirm the password before enabling it.


<!-- /coderabbit-ai-generated:v1 -->

On first launch, **Auto-Backup & Recovery Setup** lets you choose a folder for recurring recovery copies or select **Restore** to pick an existing backup. Restore checks the file, prompts for its password if needed, and lets you review the components before applying them. Selecting a backup folder grants access for future writes; it never imports the folder's contents.

The setup sheet uses the regular launcher backup format, including its encrypted variant. Open **Telos Full Snapshot → Restore** for an archive created with the distinct Full Snapshot tool. The folder chosen in first-launch setup gets recovery copies after supported launcher data changes settle. The **Schedule automatic backups** controls later on this page instead run Full Snapshots at a selected interval.

## Full Snapshot components

| Component | What the snapshot carries |
| --- | --- |
| Launcher | Portable launcher settings and a checkpointed image of the launcher Room tables, including saved items, widgets, themes and quick actions |
| Freeze | Smart Freeze policy and package ownership records, excluding temporary maintenance and thaw state |
| Network | Firewall and DNS rules, bypass lists and blocklist settings. Per-app rules are mapped by installed package sets because Android UIDs differ across devices. |
| Store | Tracked app sources and portable options, plus non-secret Ermis account setup. Reconnect imported mail accounts in Ermis. |
| Notes | Local notes. The destination device keeps its own sync links for matching notes. |

<!-- /coderabbit-ai-generated:v1 -->

Use the Android folder picker for a local or supported document provider folder. For a saved **SMB**, **WebDAV** or **Nextcloud** connection, choose **Telos Files remote folder**. Manual export stages a complete snapshot before publishing it. The selected provider must support rename. Remote import verifies the archive before changing local data.

Enter and confirm a passphrase to enable AES-256-GCM authentication and encryption. Keep the passphrase separately. Without one, the archive carries SHA-256 integrity checks and its contents are readable. Account passwords, device-bound keys and connection credentials are excluded in both modes. Notes, app lists and URLs can still contain private information.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3b25f652bd1174c763aece5f59589367168eab6409dd254505e99a10c164f9da -->

If Android recreates the screen while you choose a destination folder, the selections are kept. For a protected snapshot, enter the passphrase again before confirming. For a regular launcher backup, restart the export if Android killed Telos while the file picker was open.

Restore validates the archive header, authentication tags when encrypted, all entry hashes and the selected component data before it updates live state. Room uses a transaction and requires the same database schema. DataStore and Notes replace validated data through their local atomic write mechanisms. If an adapter fails during restore, Telos attempts to roll back the components already touched. The operations span separate stores, so a process kill at that point can interrupt the restore.

<!-- /coderabbit-ai-generated:v1 -->

For recurring backups, use **Schedule automatic backups**, choose a folder through Android or a saved Telos Files connection and set the interval and the number of copies to keep. WorkManager waits for a sufficient battery level and for a network connection when the destination is remote. Telos retains the most recent snapshots created by that schedule in the folder. If you enter an encryption passphrase, Telos wraps it with the Android Keystore so the scheduled job can run unattended.
