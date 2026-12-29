---
files:
  - "**/*.kt"
  - "!**/src/test/**"
  - "!**/src/androidTest/**"
  - "!**/src/commonTest/**"
  - "!tools/**"
---

# Every Koin dependency must be registered in a loaded module

Koin resolves dependencies at runtime. A class that is requested through
`get()`, `by inject()`, `koinInject()`, `koinViewModel()` or a module
definition must have a definition (`single`, `factory`, `viewModel`, ...) for
that exact type and qualifier in a loaded module. Modules usually live in a
`Module.kt`, but any `val xxxModule = module { ... }` counts (for example
`snapshotFilesModule` in `SnapshotFilesPicker.kt`); the module must be listed in
`startKoin { modules(...) }` or `koin.loadModules(...)` in
`app/app/src/main/java/de/mm20/launcher2/LauncherApplication.kt`. Otherwise the
code compiles and then crashes with `NoDefinitionFoundException` (or
`InstanceCreationException`) the first time it runs, often in
`LauncherApplication.onCreate()`, which takes the whole home screen down.

CI does not catch this: `tools/validation/check-koin-graph.py` only checks that
`startKoin` exists, and the repository has no Koin `verify()` test. AGENTS.md
lists it as a hard guardrail ("Koin Runtime DI Safety").

Flag a change when:

- a class is newly requested from Koin (`by inject()`, `get<T>()`,
  `koinInject<T>()`, `koinViewModel<T>()`) and no loaded module registers `T`
  with the same qualifier (or registers it only under a different type, such
  as the implementation instead of the interface it is bound to). Type and
  qualifier form one binding: `get<T>()` without a qualifier does not resolve
  a definition registered only with `named<X>()`, and `get(named<X>())` does
  not resolve an unqualified definition or one under another name;
- a qualifier is added, removed or changed on a lookup or on its definition so
  that the two no longer match. For example, `services/search/.../Module.kt`
  requests `get(named<Application>())`, which only resolves because
  `applicationsModule` registers `SearchableRepository<Application>` with
  `named<Application>()`;
- a constructor of a Koin-built class gains or changes a parameter type and the
  module definition still passes `get()` for it while nothing provides the new
  type, or the definition was not updated at all;
- a new `val xxxModule = module { ... }` is added, in a `Module.kt` or any
  other file, but is not passed to `startKoin`/`loadModules` in `LauncherApplication`;
- a definition is removed or renamed while callers still request it;
- code that runs in another process or very early (keyboard service,
  isolated player process, `ContentProvider`, `BroadcastReceiver` started
  before the application finished loading modules) hard-requires a definition
  that may not be loaded there. Use `getOrNull()` with a fallback in that case;
- code that may run where no Koin container exists at all uses Koin without a
  guard. The isolated player process (`:player`) returns from
  `LauncherApplication.onCreate()` before `startKoin` (see `ProcessInfo`), and
  a `ContentProvider` is created before `Application.onCreate()`. There
  `inject()`, `get()`, `getKoin()` and even `getKoin().getOrNull<T>()` throw
  because the container itself is missing; `getOrNull()` only covers a missing
  definition in a started container. Code that only runs after
  `LauncherApplication.onCreate()` (activities, services, screens) may check
  `ProcessInfo.isolatedPlayer` first. That flag is only set by
  `ProcessInfo.init()` inside `onCreate()` and is `false` before it, so it does
  not prove a container exists in code that can run earlier: a
  `ContentProvider` (`onCreate()`, `query()`, ...) or anything it calls must
  use `GlobalContext.getOrNull()?.getOrNull<T>()` or defer the lookup until
  after application startup, and still handle `null`. Flag a provider that
  relies on the `ProcessInfo.isolatedPlayer` check alone.

Optional dependencies that may legitimately be missing must use `getOrNull()`
and handle `null`, not `get()`.

Incorrect — `AutoSnapshotManager` was injected by the home screen scaffold and
the backup screens but never registered, so composing them crashed:

```kotlin
// LauncherScaffold.kt
val autoSnapshotManager = koinInject<AutoSnapshotManager>()

// services/backup/.../Module.kt
val backupModule = module {
    single { BackupManager(androidContext(), getAll(), getAll()) }
    single { SnapshotSchedule(androidContext(), getOrNull()) }
}
```

Correct — the definition is added next to the class and the module is loaded
in `LauncherApplication`:

```kotlin
val backupModule = module {
    single { BackupManager(androidContext(), getAll(), getAll()) }
    single { SnapshotSchedule(androidContext(), getOrNull()) }
    single { AutoSnapshotManager(androidContext(), get()) }
}
```

Incorrect — the IME service hard-requires a definition that may be missing in
its process:

```kotlin
private val otp: OtpDetector by inject()
```

Correct — the keyboard service runs where Koin is started, so only the
definition may be missing:

```kotlin
private val otp: OtpDetector? by lazy { getKoin().getOrNull() }
```

Incorrect — code reachable from the isolated player process, where no Koin
container was started, so `getKoin()` throws before `getOrNull()` runs:

```kotlin
val dataStore: LauncherDataStore? = getKoin().getOrNull()
```

Correct — in a screen that runs after `LauncherApplication.onCreate()`, check
the process first, as `VideoPlayerScreen` does:

```kotlin
if (ProcessInfo.isolatedPlayer) return // use PlayerBridge or plain files instead
val dataStore: LauncherDataStore? = getKoin().getOrNull()
```

Incorrect — a `ContentProvider` is created before `Application.onCreate()`,
where `ProcessInfo.isolatedPlayer` is still `false` and no container exists yet:

```kotlin
override fun onCreate(): Boolean {
    if (ProcessInfo.isolatedPlayer) return true
    val dataStore: LauncherDataStore? = getKoin().getOrNull()
    // ...
}
```

Correct — look up the container nullably as well, or defer the lookup until
after application startup:

```kotlin
val dataStore: LauncherDataStore? = GlobalContext.getOrNull()?.getOrNull()
```

Only report a missing definition after following every module listed in
`LauncherApplication` to the file that declares it (start with the `Module.kt`
files, but do not stop there) and searching those modules for the type with the
same qualifier, including definitions bound with `bind`, `binds`,
`single<Interface> { Impl(...) }` or a qualifier such as
`factory<T>(named<X>()) { ... }`.
