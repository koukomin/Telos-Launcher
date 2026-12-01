# Applications

Applications is a virtual app for installed packages. Open it from the app grid or search for **Applications**, **Εφαρμογές**, **apps** or **freeze**.

## Tabs

| Tab | What it does |
| --- | --- |
| Apps | Installed packages: freeze badges, filters, details |
| Freeze | Smart Freeze dashboard (same freeze backends as before) |
| AppOps | Embedded AppOps (Shizuku or root) |
| Firewall | Per-app Wi-Fi/mobile rules stored in **Telos Network**. The VPN, DNS and global firewall stay in Network |
| ART / dex | Compilation audit from the ART optimizer |

The firewall tab uses the same `FirewallController` and `NetworkEngine` as Telos Network. Turning the VPN on or off is done in Network. Applications only edits per-app rules.

Password protection is in the overflow menu (whole app, plus Work / Private / Clone). Work, Private and Clone are locked by default.

**Copy to other profiles** on the Apps list copies freeze, AppOps modes and ART compile from Personal onto Work, Private and Dual when the package is installed there. Firewall rules are stored per app id in Telos Network and already apply across users of the same package.

Closing a freeze-candidate or Telos-owned app from Recents freezes it again (default on, Shizuku or root). Switch: Freeze settings → **Freeze after removal from Recents**.

Packages frozen in Applications are remembered. If another freezer thaws them, Telos freezes them again (default on). A thaw done in Telos Applications/Freeze is kept. Turn this off in Freeze settings: **Re-freeze packages thawed outside Telos**.
