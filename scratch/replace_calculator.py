import re

with open('app/ui/src/main/java/de/mm20/launcher2/ui/calculator/CalculatorScreen.kt', 'r') as f:
    content = f.read()

replacement = """
    val appLockVm: de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM = viewModel()
    val lockedApps by appLockVm.lockedVirtualApps.collectAsStateWithLifecycle()
    val isLocked = lockedApps.contains("calculator")
    var authGateUnlocked by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current

    de.mm20.launcher2.ui.component.AuthGate(
        enabled = isLocked,
        title = stringResource(I18nR.string.calculator_title),
        unlocked = authGateUnlocked,
        onUnlocked = { authGateUnlocked = true },
        onCancelled = { (context as? android.app.Activity)?.finish() }
    ) {
    de.mm20.launcher2.ui.component.VirtualAppWindow {
"""
content = content.replace("    de.mm20.launcher2.ui.component.VirtualAppWindow {", replacement, 1)

content = content.replace("        }\n    }\n    }\n}\n\n@Composable\nprivate fun TopBar(", "        }\n    }\n    }\n    }\n}\n\n@Composable\nprivate fun TopBar(", 1)

with open('app/ui/src/main/java/de/mm20/launcher2/ui/calculator/CalculatorScreen.kt', 'w') as f:
    f.write(content)
