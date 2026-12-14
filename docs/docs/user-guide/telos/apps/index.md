# Applications

Applications is a virtual app for installed packages. Open it from the app grid or search for **Applications**, **Εφαρμογές**, **apps** or **freeze**.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:0ababcdd983fc639689eff9c2e17dcdc96d400be4341270094ad523668d49b28 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:70c16496f8913d611a66e9c1585b2fb347287a6c96daa2d9ef0838fc0bae6579 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f96e79caaf25e8115d1bcc49eaf491ae9b26badbacf16513b3d7f65c3e99c6a1 -->

Search and profile filters are inside the Applications tab. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:729eec4453081fcee3e171e8f049107291a0c29de50673f097eafcebba2efe8e -->

Work, private and clone profile locks also apply in the All list, counts and profile-copy actions. Unlock a protected Work profile in Applications before installing an app there.

<!-- /coderabbit-ai-generated:v1 --> <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:295274b71c0168f326823233142faae7868646725d9e458a7fc73668622b7d62 -->

Applications waits for saved app and tab lock settings before showing content; profile authentication is requested again after screen recreation. Turning off an app or tab lock requires authentication.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 --> Open an installed app and choose **Install in work profile** to make its existing version available there. An unlocked work profile and authorized Shizuku or root are required; administrator policy may block installation.

<!-- /coderabbit-ai-generated:v1 -->

## Tabs

<!-- /coderabbit-ai-generated:v1 -->

| Tab | What it does |
| --- | --- |
| Apps | Installed packages: freeze badges, filters, details |
| Freeze | Smart Freeze dashboard (same freeze backends as before) |
| AppOps | Embedded AppOps (Shizuku or root) |
| Firewall | Per-app Wi-Fi/mobile rules stored in **Telos Network**. The VPN, DNS and global firewall stay in Network |
| ART / dex | Compilation audit from the ART optimizer |

The firewall tab uses the same `FirewallController` and `NetworkEngine` as Telos Network. Turning the VPN on or off is done in Network. Applications only edits per-app rules.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:3a6a10f0a4ccce236bc048f7b2e45aac0d206925ffd4d1260bd0dcd0fc1fc962 -->

The overflow menu opens Freeze settings and password protection (whole app, plus Work / Private / Clone). Work, Private and Clone are locked by default. In **ART / dex**, tap **Advanced** for the full optimizer.

<!-- /coderabbit-ai-generated:v1 -->

**Copy to other profiles** on the Apps list copies freeze, AppOps modes and ART compile from Personal onto Work, Private and Dual when the package is installed there. Firewall rules are stored per app id in Telos Network and already apply across users of the same package.

Closing a freeze-candidate or Telos-owned app from Recents freezes it again (default on, Shizuku or root). Switch: Freeze settings → **Freeze after removal from Recents**.

Packages frozen in Applications are remembered. If another freezer thaws them, Telos freezes them again (default on). A thaw done in Telos Applications/Freeze is kept. Turn this off in Freeze settings: **Re-freeze packages thawed outside Telos**.
