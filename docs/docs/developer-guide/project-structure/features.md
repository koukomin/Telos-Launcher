# Virtual-app feature modules

The first extraction is `:feature:keyboard`. Keyboard layout, gesture handling, dictionaries, and the IME lifecycle implementation live in that library. `:app:ui` retains the concrete `de.mm20.launcher2.ui.keyboard.TelosKeyboardService` Android component and supplies the same launcher theme. The manifest, IME metadata, settings route, and preferences retain their existing identities.

New feature libraries apply the Android library and Compose plugins and declare a unique library namespace. The root feature convention configures compile SDK, minimum SDK, Compose, and Java compatibility for modules under `:feature`. Keep user-facing strings in `:core:i18n`. The app and its UI library resolve the same unflavored feature artifact for Default and F-Droid, and the launcher’s existing nightly fallback selects release.

Feature libraries can depend on core or service APIs. Host-specific navigation and theme wiring belong in the host or behind a small interface implemented by it. Keyboard already receives its theme from the host and has no Koin module of its own.

Use `./gradlew :feature:keyboard:compileDebugKotlin` for fast compilation. Run `./gradlew :feature:keyboard:test :app:ui:test`, build both APK flavors, and use the existing UI instrumentation to check the installed IME when a device is available.
