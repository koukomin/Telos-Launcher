# Applications

Applications is a virtual app for installed packages. Open it from the app grid or search for **Applications**, **Εφαρμογές**, **apps** or **freeze**.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:0ababcdd983fc639689eff9c2e17dcdc96d400be4341270094ad523668d49b28 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:70c16496f8913d611a66e9c1585b2fb347287a6c96daa2d9ef0838fc0bae6579 -->

Search and profile filters are inside the Applications tab. Work, private and clone profile locks continue to apply. Open an installed app and choose **Install in work profile** to make its existing version available there. An unlocked work profile and authorized Shizuku or root are required; administrator policy may block installation.

<!-- /coderabbit-ai-generated:v1 -->

## Tabs

<!-- /coderabbit-ai-generated:v1 -->

| Destination | What it does |
| --- | --- |
| Apps | Installed packages with compact Command HUD, sorting (Name, Size, Recently updated, Least used, Most blocked), **Dormant (30d+)** freeze advisor, pull-to-refresh, fast A–Z scrubber, inline Freeze / Firewall / Dormant / UAD safety badges, multi-select batch bar (Freeze, Unfreeze, Block network, Hardening Presets, Standby Bucket, ART Optimize, Batch APK Export), and 2-pane Master-Detail on wide screens |
| Firewall | Per-app Wi-Fi/mobile rules stored in **Telos Network**, blocked hit counts, and a **Recently blocked** filter. The VPN, DNS and global firewall stay in Network |
| AppOps | Connected switcher for **Embedded AppOps** (Shizuku or root) and the **Privacy Audit Matrix** (inspect all apps currently allowed a sensitive permission, with 1-tap revoke and bulk user-app revoke) |
| Tools | Connected switcher for **ART / dex** compilation audit, **Virtual / Cloned Apps**, and the **Smart Freeze dashboard** |

### Unified App Control Center, Standby Buckets & Custom Hardening Presets

Opening an app displays a unified control surface with installer provenance & ABI badges, quick actions (Freeze/Unfreeze, Force Stop, ART Optimize, Clear Cache, **Export APK / `.apks`**, Policy, Launch, System Settings, Share), **App Standby Bucket (soft freeze)** (`Active`, `Working`, `Frequent`, `Rare`, `Restricted`), **1-Tap Hardening Presets** (built-in **Deep Sleep**, **Offline Only**, **Privacy Shield**, **Reset** plus user-defined **Custom presets**), inline **Network & Firewall** toggles with a direct **Live connections & DNS** shortcut, inline **Key Privacy AppOps** switches, Audio Modes, collapsible **Certificates & Trackers**, and a structured **Component Blocker** (Activities / Services / Receivers / Providers with Tracker & Autostart highlights and a 1-tap **Disable trackers & autostart** button).

### Backend Health Pill, Recent Changes & Policy Backup

The top bar shows a live **Shizuku / Root / Device Owner** health pill (tapping opens Shizuku setup) alongside the **Recent changes** button recording Freeze/Unfreeze, Firewall rule, AppOps, Preset, Standby Bucket, Component toggle, and ART actions (up to 50 persisted entries) with 1-tap **Undo**. In **Applications Settings**, you can also enable opt-in **Prompt to harden new apps** notifications on install, manage custom presets, and **Export / Import policy JSON** backups.

The firewall tab uses the same `FirewallController` and `NetworkEngine` as Telos Network. Turning the VPN on or off is done in Network. Applications only edits per-app rules.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3a6a10f0a4ccce236bc048f7b2e45aac0d206925ffd4d1260bd0dcd0fc1fc962 -->

The overflow menu opens Freeze settings and password protection (whole app, plus Work / Private / Clone). Work, Private and Clone are locked by default. In **Tools → ART / dex**, tap **Advanced** for the full optimizer.

<!-- /coderabbit-ai-generated:v1 -->

**Copy to other profiles** on the Apps list copies freeze, AppOps modes and ART compile from Personal onto Work, Private and Dual when the package is installed there. Firewall rules are stored per app id in Telos Network and already apply across users of the same package.

Closing a freeze-candidate or Telos-owned app from Recents freezes it again (default on, Shizuku or root). Switch: Freeze settings → **Freeze after removal from Recents**.

Packages frozen in Applications are remembered. If another freezer thaws them, Telos freezes them again (default on). A thaw done in Telos Applications/Freeze is kept. Turn this off in Freeze settings: **Re-freeze packages thawed outside Telos**.
