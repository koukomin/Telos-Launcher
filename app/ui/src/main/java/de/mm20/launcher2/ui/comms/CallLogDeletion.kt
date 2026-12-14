package de.mm20.launcher2.ui.comms

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import de.mm20.launcher2.i18n.R as I18nR

/** Pending destructive actions are intentionally not restored after recreation. */
@Composable
internal fun rememberCallLogDeletion(viewModel: RecentsViewModel): (List<Long>) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<List<Long>?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val ids = pending
        pending = null
        if (granted && ids != null) viewModel.deleteCalls(ids)
        else if (!granted && ids != null) {
            Toast.makeText(context, I18nR.string.au_phonea_grant_calllog, Toast.LENGTH_SHORT).show()
        }
    }
    return { ids ->
        if (ids.isNotEmpty() && pending == null) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALL_LOG) == PackageManager.PERMISSION_GRANTED) {
                viewModel.deleteCalls(ids.toList())
            } else {
                pending = ids.toList()
                try {
                    permission.launch(Manifest.permission.WRITE_CALL_LOG)
                } catch (_: Exception) {
                    pending = null
                    Toast.makeText(context, I18nR.string.hc_failed_try_again, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
