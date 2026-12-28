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
that exact type in a `Module.kt`, and that module must be listed in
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
  `koinInject<T>()`, `koinViewModel<T>()`) and no module registers `T`
  (or registers it only under a different type, such as the implementation
  instead of the interface it is bound to);
- a constructor of a Koin-built class gains or changes a parameter type and the
  module definition still passes `get()` for it while nothing provides the new
  type, or the definition was not updated at all;
- a new `Module.kt` (or a new `val xxxModule = module { ... }`) is added but is
  not passed to `startKoin`/`loadModules` in `LauncherApplication`;
- a definition is removed or renamed while callers still request it;
- code that runs in another process or very early (keyboard service,
  isolated player process, `ContentProvider`, `BroadcastReceiver` started
  before the application finished loading modules) hard-requires a definition
  that may not be loaded there. Use `getOrNull()` with a fallback in that case.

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

Correct:

```kotlin
private val otp: OtpDetector? by lazy { getKoin().getOrNull() }
```

Only report a missing definition after searching every `Module.kt` and the
module lists in `LauncherApplication` for the type, including definitions
bound with `bind`, `binds` or `single<Interface> { Impl(...) }`.
