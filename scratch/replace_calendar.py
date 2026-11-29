import re

with open('app/ui/src/main/java/de/mm20/launcher2/ui/calendar/CalendarScreen.kt', 'r') as f:
    content = f.read()

replacement = """
    val appLockVm: de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM = viewModel()
    val lockedApps by appLockVm.lockedVirtualApps.collectAsStateWithLifecycle()
    val isLocked = lockedApps.contains("calendar")
    var authGateUnlocked by remember { mutableStateOf(false) }

    de.mm20.launcher2.ui.component.AuthGate(
        enabled = isLocked,
        title = stringResource(I18nR.string.widget_name_calendar),
        unlocked = authGateUnlocked,
        onUnlocked = { authGateUnlocked = true },
        onCancelled = { (context as? android.app.Activity)?.finish() }
    ) {
    Box(Modifier.fillMaxSize().background(de.mm20.launcher2.ui.component.virtualAppSurface()).systemBarsPadding()) {
"""
content = content.replace("    Box(Modifier.fillMaxSize().background(de.mm20.launcher2.ui.component.virtualAppSurface()).systemBarsPadding()) {", replacement, 1)

content = content.replace("            }\n        }\n    }\n}\n\n@Composable\nprivate fun CalendarContent(vm: CalendarViewModel) {", "            }\n        }\n    }\n    }\n}\n\n@Composable\nprivate fun CalendarContent(vm: CalendarViewModel) {", 1)

with open('app/ui/src/main/java/de/mm20/launcher2/ui/calendar/CalendarScreen.kt', 'w') as f:
    f.write(content)
