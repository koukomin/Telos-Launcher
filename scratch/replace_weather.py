import re

with open('app/ui/src/main/java/de/mm20/launcher2/ui/weather/WeatherScreen.kt', 'r') as f:
    content = f.read()

replacement = """
    val appLockVm: de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM = viewModel()
    val lockedApps by appLockVm.lockedVirtualApps.collectAsStateWithLifecycle()
    val isLocked = lockedApps.contains("weather")
    var authGateUnlocked by remember { mutableStateOf(false) }

    de.mm20.launcher2.ui.component.AuthGate(
        enabled = isLocked,
        title = stringResource(I18nR.string.widget_name_weather),
        unlocked = authGateUnlocked,
        onUnlocked = { authGateUnlocked = true },
        onCancelled = { (context as? android.app.Activity)?.finish() }
    ) {
        VirtualAppWindow {
"""
content = content.replace("    VirtualAppWindow {", replacement, 1)

content = content.replace("        }\n    }\n}\n\n@Composable\nprivate fun WeatherLocationFavoritesRow(", "        }\n    }\n    }\n}\n\n@Composable\nprivate fun WeatherLocationFavoritesRow(")

with open('app/ui/src/main/java/de/mm20/launcher2/ui/weather/WeatherScreen.kt', 'w') as f:
    f.write(content)
