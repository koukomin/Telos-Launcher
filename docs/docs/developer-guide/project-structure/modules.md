---
sidebar_position: 3
---

# Modules

The project consists of multiple Gradle modules. `settings.gradle.kts` is the authoritative
list; this page describes what each group is for. Screens are being extracted from the
`:app:ui` shell into `:feature:*` modules (see `docs/dev-notes/app-ui-split-plan.md`), so
trust `settings.gradle.kts` over older paths elsewhere in the docs.

- `:app`:
    - `:app`: The app module. Contains almost nothing except the `Application` class (
      `de.mm20.launcher2.LauncherApplication`)
    - `:ui`: The launcher shell: home/search/dock, the navigation graph, the settings host and
      the screens that have not moved to a `:feature:*` module yet. Depends on the feature
      modules; feature modules must not depend back on `:app`.
- `:feature`: Screen-level feature modules extracted from `:app:ui` (Jetpack Compose,
  `default`/`fdroid` flavors via the `telos.android.library.compose` convention plugin).
  Kotlin package names were kept unchanged during the extraction, so imports and manifest
  class names stay compatible.
    - `:ui-common`: Shared UI foundation: theme, composition locals, layout/spacing, gauges,
      search/share chrome and the cross-feature contracts (`TelosActivityIntents`, `AppLaunch`,
      `SyncTrash`) that let features reach shell activities without depending on `:app:ui`.
    - `:calculator`, `:notes`, `:weather`, `:camera`, `:fit`, `:files`: The first extracted
      screens (stage 5 of the split plan).
    - `:sync`, `:keyboard`, `:downloads`, `:store`, `:network`, `:games`, `:desktopmode`,
      `:system`: Extracted in stage 6, together with the media sub-features and comms.
    - `:media-akou`, `:media-music`, `:media-photos`, `:media-trim`, `:media-tv`,
      `:media-youtube`, `:media-docs`, `:media-hub`, `:media-video`: Media screens, one module
      per subpackage (`:media-video` also contains Stremio; they import each other).
    - `:comms`: Phone, Messages and contacts screens, including the direct-call/recents
      widget layouts (manifest entries stay in `:app:ui`, resources merge from the feature).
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
    - `:files`, `:speech`, `:camera`, `:health`, `:feed`, `:freeze`, `:wallpapers`,
      `:context-profiles`, `:desktop-mode`, `:applock`, `:app-management`, `:store`,
      `:network`, `:downloads`, `:keepasstl`: Newer service modules; see each module's
      `Module.kt` for its API surface.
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
    - `:themes`, `:webappshortcuts`, `:search-actions`, `:searchable`, `:store`, `:comms`,
      `:i18n`: Theme storage, web-app shortcut search, search actions, the searchable-item
      contracts, and store/comms/i18n data layers.
- `:core`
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
    - `:shared`: Shared contracts (Apache-2.0, like `plugins/sdk`); re-exported by `:core:base`.
- `:plugins:sdk`: The published plugin SDK (`de.mm20.launcher2:plugin-sdk`, Apache-2.0).
  Its coordinates and the `de.mm20.launcher2` namespace must not be renamed.
- `:baselineprofile`: Baseline Profile generation for startup performance.
- `:ui-kmp`: Compose Multiplatform (`commonMain`, JVM, Android) shared screens and palette. Hosted from `:app:ui`. **Not** a direct dependency of `:app:app`.
- `:libs`: Somewhat standalone modules and 3rd party libraries that do not depend on `:core:base`
    - `:address-formatter`: Fork of https://github.com/woheller69/AndroidAddressFormatter (because
      the upstream library is only available as a `-SNAPSHOT` version)
    - `:material-color-utilities`: This
      library: https://github.com/material-foundation/material-color-utilities (not available as
      Gradle package yet)
    - `:nextcloud`: Nextcloud APIs and Nextcloud sign-in; used by `:accounts` and `:files`
    - `:owncloud`: Owncloud APIs and Owncloud sign-in; used by `:accounts` and `:files`
    - `:webdav`: common APIs for WebDAV search, used by `:nextcloud` and `:owncloud`
    - `:appops-next`, `:shizuku-next`: App Ops and Shizuku/root helper libraries.
    - `:kotpass`: KeePass database library (vendored).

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
