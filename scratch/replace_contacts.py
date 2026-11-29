import re

with open('app/ui/src/main/java/de/mm20/launcher2/ui/comms/ContactsScreen.kt', 'r') as f:
    content = f.read()

replacement = """
    val appLockVm: de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM = viewModel()
    val lockedApps by appLockVm.lockedVirtualApps.collectAsStateWithLifecycle()
    val isLocked = lockedApps.contains("contacts")
    var authGateUnlocked by remember { mutableStateOf(false) }

    de.mm20.launcher2.ui.component.AuthGate(
        enabled = isLocked,
        title = stringResource(I18nR.string.widget_name_contacts),
        unlocked = authGateUnlocked,
        onUnlocked = { authGateUnlocked = true },
        onCancelled = { (context as? android.app.Activity)?.finish() }
    ) {
    if (!hasPermission) {
"""
content = content.replace("    if (!hasPermission) {", replacement, 1)

content = content.replace("            }\n        }\n    }\n}\n\n@Composable\ninternal fun ContactRow(", "            }\n        }\n    }\n    }\n}\n\n@Composable\ninternal fun ContactRow(", 1)

with open('app/ui/src/main/java/de/mm20/launcher2/ui/comms/ContactsScreen.kt', 'w') as f:
    f.write(content)
