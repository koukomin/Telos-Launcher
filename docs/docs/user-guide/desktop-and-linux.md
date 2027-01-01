# Desktop VM & Native Linux Desktop Environment

Telos extends beyond Android phones with two complementary desktop experiences:

1. **Cross-Platform Desktop Android VM** (active Avalonia host: `tools/telos-android-vm/`; `tools/windows-android-vm/` is the legacy Windows host) — is designed to run Android with optional encrypted storage on **Windows (`x64` & `arm64`)**, **macOS (Apple Silicon `arm64` & Intel `x64`)**, and **Linux (`x64` & `arm64`)**.
2. **Native Linux Desktop Environment** (`tools/telos-linux-de/`) — turns Telos's own **Kotlin + Compose Multiplatform** interface into a native Linux desktop session selectable directly from **GDM, SDDM, or LightDM**.

---

## 1. Cross-Platform Desktop Android VM

| OS | Architecture | Acceleration | Android Guest | Release Assets |
| --- | --- | --- | --- | --- |
| Windows | `x64` | `WHPX` | BlissOS `x86_64` | Portable `.zip` + Setup `.exe` |
| Windows | `arm64` *(Win 11 24H2+)* | `WHPX` (`qemu-system-aarch64`) | Compatible ARM64 image, selected manually | Portable `.zip` + Setup `.exe` |
| macOS | `arm64` *(Apple Silicon)* | `HVF` | Compatible ARM64 image, selected manually | `.dmg` (contains `.app`) |
| macOS | `x64` *(Intel)* | `HVF` | BlissOS `x86_64` | `.dmg` (contains `.app`) |
| Linux | `x64` / `arm64` | `KVM` | BlissOS `x86_64` / manually selected compatible ARM64 image | Portable `.tar.gz` + `.AppImage` |

Check the latest Android release notes for verified direct desktop download links and [all GitHub Releases](https://github.com/koukomin/Telos-Launcher/releases) for newer independent desktop versions. New VM releases are named `desktop-v2.0.N-<source SHA>` and native Linux releases `linux-de-v2.0.N-<source SHA>`. They are published separately and marked as GitHub prereleases so they never replace the stable Android download. Existing old combined releases remain available. If you have a pre-split VM host (version 1.x), download and install the new 2.0.x host manually from the desktop link; the legacy updater may still look for desktop assets in the latest Android release. This is a host update, not a guest-data reset. Back up your VM vault before installing the new host. Download the package for your host OS and architecture and compare its SHA-256 with `SHA256SUMS.txt` from the same published desktop or native Linux tag. Desktop VM packages are experimental; a successful compile is not a guest boot or device test.

### Key Features
- **Encrypted Growable Storage (`LUKS AES-256 qcow2`)**: defaults to **64 GB** quota (selectable `16 / 32 / 64 / 128 / 256 GB` during setup). The quota is virtual capacity; qcow2 allocates physical space as data and image metadata are written. Includes **Grow** (up to 512 GB) and **Compact (keep quota)**, which can reclaim unused physical space without reducing the virtual quota. Compaction checks the candidate with `qemu-img check` before replacing the vault and retains a `.bak` backup.
- **Portable or Installed Mode**: choose self-contained portable mode (`portable.flag`) or full install with **Start Menu / Applications & Desktop shortcuts** using the official Telos icon.
- **OS Keychain Integration**: optional Vault passphrase storage via **Windows DPAPI**, **macOS Keychain**, or **Linux Secret Service (`libsecret`)**.
- **Update checks enabled by default**: new VM hosts fetch the current verified stable Telos Launcher APK for the guest ABI (ARM64 or x86_64), with no bundled APK; the host and Android OS have separate update channels. Android image verification requires a published expected SHA-256; a missing checksum does not establish verification.
- **Opt-in data sharing**: drag-and-drop files or explicitly install APKs; automatic Android-to-host clipboard reception, host notification summaries, manual clipboard typing and ADB folder copies each require separate confirmation in Studio. Legacy preferences remain visible for review but do not grant new consent. Automatic folder copies use `TelosShared/ToAndroid` and `TelosShared/FromAndroid` (64 MiB per file, 512 MiB / 128 files per session), never overwrite files or install APKs. Optional 9p shares only `FastShare` after explicit confirmation and a restart. scrcpy clipboard autosync is disabled; automatic sharing is suspended in Incognito.

### Setup requirements

The VM needs QEMU, `qemu-img`, ADB and scrcpy. Check the bundled tools and install any missing host-architecture tools separately. On macOS/Linux they can be located through your system or PATH. Windows ARM64 also needs a compatible QEMU build.

On Intel/AMD hosts, the configured stable guest is BlissOS x86_64. The ARM64 guest channels currently have no automatic image URL: select a compatible, independently verified ARM64 system image in **Updates → Custom System Image**. Do not use the x86_64 ISO on ARM64. If Telos installs but does not become the home app, select it manually in the guest's **Settings → Apps → Default apps → Home app** (the stable package is `com.dimitris.telos.release`).

> On Windows ARM64, WHPX availability depends on the OS and QEMU build. Guest graphics may use software rendering.

---

## 2. Native Linux Desktop Environment (`tools/telos-linux-de/`)

Telos Linux DE is a standalone **Kotlin JVM 21 + Compose Multiplatform (Material 3)** desktop shell — with a Telos-inspired visual style and no Android VM required for native apps. The shell still uses the JVM and needs Java 21 and a compatible compositor/session environment.

### What Works Natively (Without Waydroid or a VM)
- **Login Manager Integration**: installs `/usr/share/wayland-sessions/telos.desktop` (`labwc` / `cage`) and `/usr/share/xsessions/telos.desktop` (`openbox` fallback) for **GDM, SDDM, and LightDM**.
- **Linux App Discovery**: automatically scans `/usr/share/applications`, `~/.local/share/applications`, **Flatpak**, and **Snap** `.desktop` entries with instant search and category filters.
- **Telos Virtual Apps**: built-in native **Files**, **Calculator**, and **Notes** apps run directly inside the Compose Desktop shell without Android.

### Optional Android App Support (No VM Required)
Standard Android `.apk` files require an Android runtime (`ART`, Android Framework, `bionic` libc). When you launch an Android app or tap **Run .APK**, Telos shows a **modern runtime picker dialog** letting you choose:

1. **Waydroid (LXC Container)** — runs Android in a container without a VM and requires suitable `binder` kernel support. Application and hardware compatibility depend on the host and guest.
2. **ATL (`android_translation_layer`)** — experimental lightweight translator with no container and no VM (best for simple FOSS APKs).

For **both** runtimes, you can install directly from inside the UI via either:
- **Distro Repository** (`apt`, `dnf`, `pacman`, or `zypper`)
- **Built-in Telos Installer** (`scripts/install-android-runtime.sh`)

You can tick **"Remember my runtime choice"** or leave it on **Always Ask**.

### Quick Install on Linux
```bash
# Replace this with the exact downloaded tarball name.
archive="telos-linux-de-VERSION-linux.tar.gz"
mkdir -p telos-linux-de
tar -xzf "$archive" -C telos-linux-de
cd telos-linux-de
./scripts/install.sh                  # Standalone Desktop Environment
./scripts/install.sh --with-waydroid  # Optional: include Waydroid
./scripts/install.sh --with-atl       # Optional: include ATL
```
The archive contains its install script and the JVM application distribution. The installer uses sudo to install session files. Ensure Java 21 and your chosen compositor are installed before logging out.

Then log out and select **`Telos Desktop (Wayland)`** or **`Telos Desktop (X11)`** from your login manager.
