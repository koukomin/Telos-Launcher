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
| Apps | Installed packages with compact Command HUD, inline Freeze / Firewall / UAD safety badges, multi-select batch bar (Freeze, Unfreeze, Block network, Hardening Presets, ART Optimize), and 2-pane Master-Detail on wide screens |
| Firewall | Per-app Wi-Fi/mobile rules stored in **Telos Network**, blocked hit counts, and a **Recently blocked** filter. The VPN, DNS and global firewall stay in Network |
| AppOps | Embedded AppOps (Shizuku or root) |
| Tools | Connected switcher for **ART / dex** compilation audit, **Virtual / Cloned Apps**, and the **Smart Freeze dashboard** |

### Unified App Control Center & Hardening Presets

Opening an app displays a unified control surface with quick actions (Freeze/Unfreeze, Force Stop, ART Optimize, Clear Cache, Policy, Launch, System Settings, Share), **1-Tap Hardening Presets** (**Deep Sleep**, **Offline Only**, **Privacy Shield**, **Reset to default**), inline **Network & Firewall** toggles, inline **Key Privacy AppOps** switches, Audio Modes, and collapsible **Certificates & Trackers** and **Component Blocker** sections.

### Recent Changes & 1-Tap Undo

The top bar includes a **Recent changes** button with a live counter recording Freeze/Unfreeze, Firewall rule, AppOps, Preset, and ART actions (up to 50 persisted entries) with 1-tap **Undo** for reversible operations.

The firewall tab uses the same `FirewallController` and `NetworkEngine` as Telos Network. Turning the VPN on or off is done in Network. Applications only edits per-app rules.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3a6a10f0a4ccce236bc048f7b2e45aac0d206925ffd4d1260bd0dcd0fc1fc962 -->

The overflow menu opens Freeze settings and password protection (whole app, plus Work / Private / Clone). Work, Private and Clone are locked by default. In **Tools → ART / dex**, tap **Advanced** for the full optimizer.

<!-- /coderabbit-ai-generated:v1 -->

**Copy to other profiles** on the Apps list copies freeze, AppOps modes and ART compile from Personal onto Work, Private and Dual when the package is installed there. Firewall rules are stored per app id in Telos Network and already apply across users of the same package.

Closing a freeze-candidate or Telos-owned app from Recents freezes it again (default on, Shizuku or root). Switch: Freeze settings → **Freeze after removal from Recents**.

Packages frozen in Applications are remembered. If another freezer thaws them, Telos freezes them again (default on). A thaw done in Telos Applications/Freeze is kept. Turn this off in Freeze settings: **Re-freeze packages thawed outside Telos**.
