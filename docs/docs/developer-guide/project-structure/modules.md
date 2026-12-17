---
sidebar_position: 3
---

# Modules

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ab477a9559823aa0b009122bc9d6b49cc4b113bc9f4290234b5ad55970eb3e6f -->

The Gradle project paths in `settings.gradle.kts` mirror the source directories.
For example, `:app:ui` lives in `app/ui/`.

- `:app`:
    - `:app`: Launcher application, activity entry points, and package update handling.
    - `:ui`: Launcher screens, navigation, and built-in app interfaces in Jetpack Compose.
- `:baselineprofile`: Baseline profile generation for the launcher.
- `:plugins:sdk`: Public plugin interfaces and provider contracts.
- `:services`: Higher level APIs for the app's business logic. Each module represents a specific
  functionality of the launcher
    - `:accounts`: Common APIs to manage different account types (Nextcloud, Owncloud)
    - `:backup`: Backup and restore functionality
    - `:badges`: Provide different types of badges that are displayed on app icons
    - `:favorites`: Handles pinned items and item visibility
    - `:global-actions`: Handles global system actions like turning the screen off, and opening the
      notification drawer
    - `:icons`: Used to retrieve icons for items. Handles icon packs, themed icons and also custom
      icons (on a higher level)
    - `:comms`: Built-in Phone, Messages, Media (music, radio, video, TV, YouTube, Stremio), Files helpers and the Media3 / NextLib playback stack (`MediaDecoderPack`)
    - `:music`: Manage media sessions and extract metadata
    - `:plugins`: Plugin service to list, enable and disable plugins.
    - `:search`: Search service
    - `:tags`: Edit, copy and delete tags
    - `:widgets`: High-level APIs to manage widgets
    - `:app-management`, `:applock`, `:freeze`: App policies, access controls, and freezing.
    - `:context-profiles`, `:desktop-mode`, `:wallpapers`: Context rules, desktop mode, and wallpaper management.
    - `:downloads`, `:network`, `:store`: Downloads, network services, and app store logic.
    - `:feed`: Feed services.
    - `:keepasstl`: KeePass vault services.
- `:data`: Lower level APIs. Usually, these modules implement interfaces from the `:core:base`
  module, so that `:services` don't need to depend on `:data` modules directly.
    - `:applications`: Implements APIs for app grid and app search
    - `:appshortcuts`: Implements app shortcuts (search and shortcuts)
    - `:calendar`: Implements calendar search
    - `:calculator`: Implements the calculator.
    - `:contacts`: Implements contact search
    - `:currencies`: APIs to fetch currency conversion rates, used by `:data:unitconverter`
    - `:customattrs`: common (low-level) APIs to store per-app customizations (custom labels, custom
      icons, tags)
    - `:database`: The launcher database, uses AndroidX Room
    - `:files`: Implements file search
    - `:locations`: Implements location search
    - `:notifications`: APIs to read notifications. Contains the app's `NotificationListenerService`
    - `:plugins`: Low level plugin APIs.
    - `:unitconverter`: Implements unit and currency converter.
    - `:weather`: APIs to fetch weather data
    - `:websites`: Implements website search
    - `:widgets`: CRUD operations to store and retrieve widgets in/from the database
    - `:wikipedia`: Implements Wikipedia search
    - `:comms`, `:store`: Communications and store data sources.
    - `:i18n`: String normalization.
    - `:search-actions`, `:searchable`, `:webappshortcuts`: Search actions, searchable items, and web app shortcuts.
    - `:themes`: Theme data.
- `:core`
    - `:shared`: Types and serializers shared with plugins.
    - `:base`: Interface definitions for the most commonly used data types. Commonly used data
      classes, helper functions and utilities.
    - `:compat`: Compatibility helpers for old Android versions
    - `:crashreporter`: Crash reporter; based on https://github.com/MindorksOpenSource/CrashReporter
    - `:devicepose`: Location and positioning APIs.
    - `:i18n`: All resources that require localization. Mainly strings but can also be used for icon
      resources if they need localization.
    - `:ktx`: Commonly used Kotlin extension functions
    - `:permissions`: Request and observe permission status for this app
    - `:preferences`: Store user preferences; uses AndroidX Datastore
    - `:profiles`: Manage user profiles on the device
- `:ui-kmp`: Compose Multiplatform (`commonMain`, JVM, Android) shared screens and palette. Hosted from `:app:ui`. **Not** a direct dependency of `:app:app`.
- `:libs`: Supporting libraries. Check each module’s build file for dependencies on `:core`.
    - `:appops-next`: App operations management and Compose screens.
    - `:shizuku-next`: Shizuku integration.
    - `:kotpass`: KeePass database library. Requires a JDK 17 toolchain alongside JDK 21.
    - `:address-formatter`: Fork of https://github.com/woheller69/AndroidAddressFormatter (because
      the upstream library is only available as a `-SNAPSHOT` version)
    - `:material-color-utilities`: This
      library: https://github.com/material-foundation/material-color-utilities (not available as
      Gradle package yet)
    - `:nextcloud`: Nextcloud APIs and Nextcloud sign-in; used by `:accounts` and `:files`
    - `:owncloud`: Owncloud APIs and Owncloud sign-in; used by `:accounts` and `:files`
    - `:webdav`: common APIs for WebDAV search, used by `:nextcloud` and `:owncloud`

<!-- /coderabbit-ai-generated:v1 -->

Most of the modules have a `Module.kt` file in their root which contains Koin definitions to make
the APIs accessible to other modules.

## Built-in app tasks

`SettingsActivity` routes built-in app deep links to the non-exported `TelosAppActivity`,
which reuses the same screen host with `documentLaunchMode="intoExisting"` and standard launch mode.
A stable `telos-task://app/<id>` data URI identifies each app task; payload extras are preserved.
`SettingsDeepLinkContract.virtualAppTaskId` groups the Media spaces and Viewer aliases,
and distinguishes Phone from Messages. Ordinary settings and embedded launcher pages keep
their existing navigation. Test Files → Home → Media → Recents, reopening each app,
Phone versus Messages, notifications, shared links, rotation, Back and task removal on a device.
