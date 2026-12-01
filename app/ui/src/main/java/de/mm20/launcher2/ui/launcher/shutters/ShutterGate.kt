package de.mm20.launcher2.ui.launcher.shutters

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.launcher.search.listItemViewModel
import de.mm20.launcher2.ui.launcher.search.common.SearchableItemVM
import de.mm20.launcher2.preferences.ui.ShutterSettings
import de.mm20.launcher2.searchable.SavableSearchableRepository
import de.mm20.launcher2.ui.common.SearchablePicker
import de.mm20.launcher2.ui.component.DismissableBottomSheet
import android.os.Process
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.compose.koinInject

/**
 * Swiping up on an app icon either launches the app/shortcut/etc already assigned as that app's
 * "shutter", or - on first use - shows a picker to assign one, then launches it immediately.
 */
@Composable
fun ShutterGate(
    packageName: String,
    shutterKey: String?,
    onDismiss: () -> Unit,
) {
    val shutterSettings = koinInject<ShutterSettings>()
    val searchableRepository = koinInject<SavableSearchableRepository>()
    val apps = koinInject<de.mm20.launcher2.applications.AppRepository>()
    val context = LocalContext.current
    val launcher: SearchableItemVM = listItemViewModel(key = "shutter-launch-$packageName")

    if (shutterKey != null) {
        LaunchedEffect(shutterKey) {
            val fromDb = withTimeoutOrNull(2_000) {
                searchableRepository.getByKeys(listOf(shutterKey)).firstOrNull()?.firstOrNull()
            }
            val pkg = shutterKey.substringAfter("://", "").substringBefore(":").substringBefore("/")
            val fromApps = if (fromDb == null && pkg.isNotEmpty()) {
                withTimeoutOrNull(2_000) {
                    apps.findOne(pkg, Process.myUserHandle()).firstOrNull()
                }
            } else null
            val target = fromDb ?: fromApps
            if (target != null) {
                launcher.launchTarget(context, target)
            } else {
                shutterSettings.setApp(packageName, null)
            }
            onDismiss()
        }
    } else {
        DismissableBottomSheet(
            expanded = true,
            onDismissRequest = onDismiss,
        ) {
            SearchablePicker(
                applicationsOnly = true,
                modifier = Modifier.padding(bottom = 16.dp),
                value = null,
                onValueChanged = { picked ->
                    if (picked != null) {
                        searchableRepository.insert(picked)
                        shutterSettings.setApp(packageName, picked.key)
                        launcher.launchTarget(context, picked)
                    }
                    onDismiss()
                },
            )
        }
    }
}
