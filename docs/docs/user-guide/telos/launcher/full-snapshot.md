# Telos Full Snapshot

Open **Settings → Advanced settings → Backup and restore** and select **Telos Full Snapshot**. Use **Create backup** to choose components and save a `.telosbak` file. Use **Restore** to open and verify a snapshot, then confirm which of its components to replace. Existing ZIP backups still use the legacy controls.

| Component | What the snapshot carries |
| --- | --- |
| Launcher | Portable launcher settings and a checkpointed image of the launcher Room tables, including saved items, widgets, themes and quick actions |
| Freeze | Smart Freeze policy and package ownership records, excluding temporary maintenance and thaw state |
| Network | Firewall and DNS rules, bypass lists and blocklist settings. Per-app rules are mapped by installed package sets because Android UIDs differ across devices. |
| Store | Tracked app sources and portable options, plus non-secret Ermis account setup. Reconnect imported mail accounts in Ermis. |
| Notes | Local notes. The destination device keeps its own sync links for matching notes. |

Use the Android folder picker for a local or supported document provider folder. For a saved **SMB**, **WebDAV** or **Nextcloud** connection, choose **Telos Files remote folder**. Manual export stages a complete snapshot before publishing it. The selected provider must support rename. Remote import verifies the archive before changing local data.

Enter and confirm a passphrase to enable AES-256-GCM authentication and encryption. Keep the passphrase separately. Without one, the archive carries SHA-256 integrity checks and its contents are readable. Account passwords, device-bound keys and connection credentials are excluded in both modes. Notes, app lists and URLs can still contain private information.

Restore validates the archive header, authentication tags when encrypted, all entry hashes and the selected component data before it updates live state. Room uses a transaction and requires the same database schema. DataStore and Notes replace validated data through their local atomic write mechanisms. If an adapter fails during restore, Telos attempts to roll back the components already touched. The operations span separate stores, so a process kill at that point can interrupt the restore.

For recurring backups, use **Schedule automatic backups**, choose a folder through Android or a saved Telos Files connection and set the interval and the number of copies to keep. WorkManager waits for a sufficient battery level and for a network connection when the destination is remote. Telos retains the most recent snapshots created by that schedule in the folder. If you enter an encryption passphrase, Telos wraps it with the Android Keystore so the scheduled job can run unattended.
