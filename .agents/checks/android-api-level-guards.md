---
files:
  - "**/*.kt"
  - "**/*.java"
  - "!**/src/test/**"
  - "!**/src/androidTest/**"
  - "!**/src/commonTest/**"
  - "!tools/**"
---

# Android APIs above API 26 need a runtime SDK check

Telos supports Android 8.0 and newer (`minSdk = "26"` in
`gradle/libs.versions.toml`). Any class, method or non-constant field added in
a later Android version must only be reached when
`Build.VERSION.SDK_INT >= Build.VERSION_CODES.<level>` (or inside a function or
class annotated `@RequiresApi(<level>)` whose callers check it), with a working
fallback on older versions. Without it the launcher crashes with
`NoSuchMethodError`, `NoClassDefFoundError`, `NoSuchFieldError` or a `null`
system service on older devices.

Compile-time constants (`static final` primitives and strings, such as
`Build.VERSION_CODES.TIRAMISU`, `Manifest.permission.POST_NOTIFICATIONS` or newer
`Intent`/`Settings` action strings) are inlined into the caller as literal
values, so referencing them never loads a newer field and is not by itself a
problem; comparing `SDK_INT` with a newer `VERSION_CODES` value is the guard,
not a violation. What matters is where the value goes: flag it only when it is
passed to an API that does not accept or understand it on the older device
(for example a new flag bit that an old method rejects, or an intent action
that no older activity handles) and nothing checks the SDK level or provides a
fallback.

Nothing else catches this reliably: lint is non-fatal
(`lint.abortOnError = false` in `app/app/build.gradle.kts`), and
`libs/appops-next` declares `minSdk = 35` while `app/ui` merges it with
`tools:overrideLibrary`, so lint there accepts API 27–35 calls that still run
inside the API 26 launcher. Code in `libs/appops-next` and any other module
listed in `tools:overrideLibrary` must be guarded the same way as the rest of
the app.

Flag a change when it calls such an API without a guard, for example
`LocaleManager` / `applicationLocales` (33), `PackageManager.PackageInfoFlags`
(33), `Context.registerReceiver(..., flags)` with `RECEIVER_EXPORTED` (33),
`signingInfo` (28), `HiddenApiBypass` (28), Java 9+ library methods such as
`InputStream.readNBytes()` / `readAllBytes()` (33), `Notification`/`PendingIntent` options
from 31+, or `getSystemService(X::class.java)` for a service that does not
exist on older versions. Also flag a guard that checks a lower level than the
API needs, and a guarded branch whose fallback crashes or silently does
nothing where the user expects an action.

A `minSdk` higher than 26 in a module's own `build.gradle.kts` is not a guard
when the module is merged into the launcher with `tools:overrideLibrary`.
`androidx.core` compat helpers (`ContextCompat`, `PackageInfoCompat`,
`AppCompatDelegate.setApplicationLocales`) are fine without a check.

Incorrect (crashed on Android below 13):

```kotlin
private val localeManager = context.getSystemService(LocaleManager::class.java)
fun currentLanguage() = AppLanguage.fromLanguageTags(localeManager.applicationLocales.toLanguageTags())
```

Correct:

```kotlin
fun currentLanguage(): AppLanguage {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        appContext.getSystemService(LocaleManager::class.java)?.let {
            return AppLanguage.fromLanguageTags(it.applicationLocales.toLanguageTags())
        }
    }
    return AppLanguage.fromLanguageTags(appContext.resources.configuration.locales.toLanguageTags())
}
```
