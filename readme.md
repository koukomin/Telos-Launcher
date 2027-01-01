<div align="center">

<p align="center">
  <a href="https://keepandroidopen.org/" target="_blank">
    <img src="https://img.shields.io/badge/Keep%20Android%20Open-Software%20Freedom-1e3c72?style=for-the-badge&logo=android&logoColor=white" alt="Keep Android Open">
  </a>
</p>

<img src="docs/public/icon.png" alt="Telos" width="128" height="128">

# Telos Launcher

**A search-focused, free and open source Android launcher with a set of built-in apps.**

Telos is a personal fork of [Kvaesitso](https://github.com/MM2-0/Kvaesitso). It extends the original launcher’s core search and home-screen features with a phone app, messages, a file manager, a gallery, media players, an app store and an app freezer.

[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE.txt)
[![Platform: Android](https://img.shields.io/badge/platform-Android-3DDC84.svg)](https://github.com/koukomin/Telos-Launcher/releases)
[![Development artifacts](https://img.shields.io/badge/development-Actions%20artifacts-orange.svg)](https://github.com/koukomin/Telos-Launcher/actions/workflows/build-debug.yml)
[![Wiki](https://img.shields.io/badge/wiki-Shizuku%20%26%20adb-informational.svg)](https://github.com/koukomin/Telos-Launcher/wiki)

<p align="center">
  <a href="https://obtainium.imranr.dev/add?url=https://github.com/koukomin/Telos-Launcher">
    <img src="https://img.shields.io/badge/Obtainium-Add%20App-7B2CBF?style=for-the-badge&logo=android&logoColor=white" height="38" alt="Add to Obtainium">
  </a>
  &nbsp;&nbsp;
  <a href="https://github.com/koukomin/Telos-Launcher/releases">
    <img src="https://img.shields.io/badge/GitHub-Releases-181717?style=for-the-badge&logo=github&logoColor=white" height="38" alt="Get it on GitHub">
  </a>
</p>

[**Documentation**](https://koukomin.github.io/Telos-Launcher/) &nbsp;|&nbsp; [**Download**](https://github.com/koukomin/Telos-Launcher/releases) &nbsp;|&nbsp; [**The launcher**](https://koukomin.github.io/Telos-Launcher/docs/user-guide/telos/launcher/) &nbsp;|&nbsp; [**Built-in apps**](https://koukomin.github.io/Telos-Launcher/docs/user-guide/telos/) &nbsp;|&nbsp; [**Changelog**](CHANGELOG.md)

`version.properties` identifies the Android source version. Published APKs may lag behind it until the release checks pass. Check the [latest published stable Android release](https://github.com/koukomin/Telos-Launcher/releases/latest) for downloads.

</div>

## Contents

- [What is Telos](#what-is-telos)
- [Download](#download)
- [Development screenshots](#development-screenshots)
- [Desktop VM & Native Linux DE](#desktop-vm--native-linux-de)
- [The launcher](#the-launcher)
- [The built-in apps](#the-built-in-apps)
- [Languages](#languages)
- [Honest status](#honest-status)
- [The story behind Telos](#the-story-behind-telos)
- [Build](#build)
- [Contributing](#contributing)
- [Credits](#credits) · [License](#license)

## What is Telos

Telos combines a search-focused Android launcher, built-in apps and app-management controls. It is a free and open-source personal fork of [Kvaesitso](https://github.com/MM2-0/Kvaesitso), with the original plugin API and launcher foundations.

| Feature | What it offers |
| --- | --- |
| Unified search | Apps, contacts, files, calendar entries, calculations, unit conversions, quick actions and web results |
| Smart Freeze | Hide and freeze selected apps, then thaw and launch them through an authorized backend |
| [Camera](docs/docs/user-guide/telos/camera/index.md) | A shutter that stays on the same physical edge, compact fixed-scale text, metered Pro exposure, burst HDR and sensor-matched RAW pairs on supported devices |
| Viewer | Pinch or double-tap to zoom and pan within the photo bounds. |
| Built-in apps | Phone, Messages, Contacts, Files, Photos, Media, Notes, Calendar, Store, Network, System and more |
| Home & customization | Widgets, dock, adaptive app drawer, themes, icon packs, fonts, presets and wallpaper |
| Privacy controls | App permissions, firewall and network settings, Shizuku and optional root-backed actions |
| Backups | Launcher backups and component-based Full Snapshot recovery |

See the [complete documentation](https://koukomin.github.io/Telos-Launcher/) and [feature catalogue](docs/docs/user-guide/telos/index.md). The [changelog](CHANGELOG.md) and [release notes](https://github.com/koukomin/Telos-Launcher/releases) track recent changes. The former extended README is [preserved as a historical snapshot](https://github.com/koukomin/Telos-Launcher/blob/6f2064063a045a06c220eaaf725222eaa7e71251/readme.md), not current installation instructions.

## Download

Android 8.0 (API 26) or newer. Some features require a newer Android version. Stable APKs are signed with the Telos release key.

| File | Choose it for |
| --- | --- |
| `telos-arm64-v8a.apk` | Most modern Android devices (64-bit ARM) |
| `telos-armeabi-v7a.apk` | Older devices running 32-bit ARM Android |
| `telos-x86_64.apk` | x86_64 Android VM; not an ARM phone |

- [Stable releases](https://github.com/koukomin/Telos-Launcher/releases/latest)
- [Add to Obtainium](https://obtainium.imranr.dev/add?url=https://github.com/koukomin/Telos-Launcher)
- [Development APK artifacts](https://github.com/koukomin/Telos-Launcher/actions/workflows/build-debug.yml)
- [Installation and first steps](docs/docs/user-guide/index.md)
- [Update troubleshooting](docs/docs/user-guide/troubleshooting/update-not-installed.md)

The new Android release inventory includes all three APKs, their `.apk.idsig` sidecars and `SHA256SUMS.txt`. Download from one published tag and compare the APK SHA-256 with that release's manifest. Do not install an `.idsig` sidecar or desktop package on your phone. A debug build is a separate application and is not an update to the stable APK. Back up before changing variants or uninstalling.

Desktop VM and Native Linux DE installers are released separately from Android. New Android release notes link to the latest verified installers available at publication. See [all releases](https://github.com/koukomin/Telos-Launcher/releases) for later desktop versions (`desktop-v2.0.*` and `linux-de-v2.0.*`). New VM packages fetch the matching verified Android APK at runtime rather than bundling one.

## Development screenshots

<p align="center">
  <img src="docs/public/img/telos-development-01-launcher.webp" width="180" alt="Launcher home and search">
  <img src="docs/public/img/telos-development-13-phone.webp" width="180" alt="Built-in Phone">
  <img src="docs/public/img/telos-development-06-files.webp" width="180" alt="Telos Files">
  <img src="docs/public/img/telos-development-02-media-listen.webp" width="180" alt="Telos Media">
</p>

[View all 30 real development captures](docs/docs/user-guide/telos/screenshots.md), including capture metadata. These are historical API 35 x86_64 debug screenshots with English UI, not certification of every device, feature or current release.

## Desktop VM & Native Linux DE

Telos also has separate experimental desktop projects:

- **Desktop Android VM**: Windows, macOS and Linux on x64 and ARM64, with a QEMU-based guest, optional encrypted storage and an app/file bridge. Check the actual release assets for successful packages. ARM64 currently needs a compatible image selected manually.
- **Native Linux Desktop Environment**: Kotlin/JVM 21 and Compose Desktop, with native shell features and optional Waydroid/ATL Android runtime integration.

Read the [desktop setup guide](docs/docs/user-guide/desktop-and-linux.md) for host dependencies, actual package formats, image requirements and installation. Successful build artifacts do not guarantee guest boot, hardware acceleration or real-device compatibility.

## The launcher

- [Search and quick actions](docs/docs/user-guide/telos/launcher/search.md)
- [Home screen, dock and widgets](docs/docs/user-guide/telos/launcher/home-screen.md)
- [Customization](docs/docs/user-guide/telos/launcher/customization.md)
- [Privacy, protection and recovery](docs/docs/user-guide/telos/launcher/privacy-protection.md)
- [Full Snapshot backup](docs/docs/user-guide/telos/launcher/full-snapshot.md)

## The built-in apps

| Area | Guides |
| --- | --- |
| Communication | [Phone](docs/docs/user-guide/telos/phone/index.md), [Messages](docs/docs/user-guide/telos/messages/index.md), [Contacts](docs/docs/user-guide/telos/contacts/index.md), [Ermis](docs/docs/user-guide/telos/ermis/index.md), [Keyboard](docs/docs/user-guide/telos/keyboard/index.md) |
| Trash | Retry interrupted scans after storage access changes. |
| Compact Files toolbar | Rename with the pencil and find extra actions under More. |
| Video wallpaper | Set a local video from Files, Viewer or Videos and confirm in Android before replacing the playlist. |
| File selection | Hold to select one file. Drag deliberately to extend the selection. |
| Files & media | [Files](docs/docs/user-guide/telos/files/index.md), [Viewer & PDF](docs/docs/user-guide/telos/photos/index.md), [Media](docs/docs/user-guide/telos/media/index.md), [Video & Stremio](docs/docs/user-guide/telos/video/index.md), [Camera](docs/docs/user-guide/telos/camera/index.md) |
| Organization | [Notes](docs/docs/user-guide/telos/notes/index.md), [Calendar](docs/docs/user-guide/telos/calendar/index.md), [Sync](docs/docs/user-guide/telos/sync/index.md), [Fit](docs/docs/user-guide/telos/fit/index.md) |
| System | [Smart Freeze](docs/docs/user-guide/telos/freeze/index.md), [System & Shizuku](docs/docs/user-guide/telos/system/index.md), [Network](docs/docs/user-guide/telos/network/index.md), [Store](docs/docs/user-guide/telos/store/index.md) |

See [all Telos apps](https://koukomin.github.io/Telos-Launcher/docs/user-guide/telos/) for their feature matrices, permissions and limitations. Shizuku, root, account integrations and other optional backends are not necessary for basic launcher use.

## Languages

The launcher includes multiple translations, including English and Greek. See [language settings and localization](docs/docs/user-guide/telos/launcher/languages.md).

## Honest status

Telos is a work in progress. The feature guides distinguish implemented, experimental and untested behavior. MMS, SIP, some root features and desktop guest compatibility depend on device, configuration and available build assets. Legacy Office formats and some cloud/vault providers have documented limitations. Test with your own device and keep backups; screenshots and compilation alone are not end-to-end verification.

## Planned

See the [issue tracker](https://github.com/koukomin/Telos-Launcher/issues) and the limitations in the relevant feature guide. No planned feature is guaranteed in a particular release.

## The story behind Telos

Telos started as a personal project, and I want to be upfront about how it was made: **I built it with zero coding knowledge.** The development has been done with AI assistants — [ChatGPT](https://chatgpt.com), [Claude](https://claude.ai), Grok and Gemini. I couldn't have written this software by hand. What I could do was describe what I wanted, test each build on my own phone, and keep iterating with the AI until it worked. In that sense Telos is as much an experiment in AI-assisted development as it is a launcher.

It all comes down to one missing feature. I was already a happy user of [Kvaesitso](https://github.com/MM2-0/Kvaesitso), which I think is an excellent launcher. But a few things I really wanted weren't there — above all **freezing apps and launching frozen apps straight from the launcher.** For me that is the single most important feature, for two reasons:

- **Battery.** A frozen app can't wake up, run in the background, sync or drain power. Freeze the apps you only open once in a while and the battery lasts noticeably longer.
- **Privacy.** A frozen app can't phone home, track you, or quietly listen in the background. (You know the feeling — you talk about something near your phone and suddenly see an ad for it? A frozen app simply isn't running. *Are you listening, Facebook?*) Being able to freeze an app and still open it on demand, right from the home screen, gives you the convenience without leaving it running all day.

Once that worked, I kept going. I started adding the things I use every day — a dialer, messaging, a file manager, a gallery, music, video, radio, downloads, a firewall and more — not as separate apps you install, but as **virtual apps built into the launcher itself.** Little by little the project grew, and at some point it stopped feeling like "a launcher with a few extras" and started feeling like something closer to a small **operating system on top of Android**: one place that does most of what I need a phone to do, built around my own priorities of speed, battery and privacy.

Telos is still a personal fork and a work in progress, shaped by what one person actually wanted from their phone. If any of that resonates with you, you're welcome to use it.

## Build

Android uses JDK 21, the checked-in Gradle wrapper (currently 9.9.4), the SDK versions in `gradle/libs.versions.toml` and NDK 27.0.12077973. The root and included convention build pin the Kotlin Gradle plugin to the patched 2.4.21 version. Source namespace: `de.mm20.launcher2`. Stable application ID: `com.dimitris.telos.release`; debug: `com.dimitris.telos.debug`.

```sh
git clone https://github.com/koukomin/Telos-Launcher.git
cd Telos-Launcher
./gradlew :app:app:assembleDefaultDebug
./gradlew :app:app:installDefaultDebug
```

See [developer setup](docs/docs/developer-guide/setup.md), [release procedure](docs/docs/developer-guide/releases.md), and [dependency security](docs/docs/developer-guide/dependabot.md). Desktop projects have separate .NET and JVM build requirements.

## Contributing

Issues and focused pull requests are welcome. Read the [contributor guide](docs/docs/contributor-guide/index.md) and [repository guidance](AGENTS.md). Report vulnerabilities through [SECURITY.md](SECURITY.md).

## Credits

Telos builds on [Kvaesitso](https://github.com/MM2-0/Kvaesitso), by MM2-0 and its contributors. Thanks to the original project, translators and all third-party open-source projects.

### Projects Telos is based on

See [third-party notices](THIRD_PARTY_NOTICES.md), [license](LICENSE.txt), and the [historical detailed acknowledgments](https://github.com/koukomin/Telos-Launcher/blob/6f2064063a045a06c220eaaf725222eaa7e71251/readme.md#projects-telos-is-based-on).

## License

This software is free software licensed under the GNU General Public License 3.0.

```
Copyright (C) 2021–2026 MM2-0 and the Kvaesitso contributors
Copyright (C) 2026 koukos (Telos Launcher fork)

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <https://www.gnu.org/licenses/>.
```

The plugin SDK modules (`plugins/sdk` and `core/shared`) are licensed under the Apache License 2.0.
