package de.mm20.launcher2.ui.desktopmode
import de.mm20.launcher2.ui.utils.batteryIcon
import de.mm20.launcher2.i18n.R as I18nR

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

private data class DesktopBatteryState(
    val percent: Int = 0,
    val charging: Boolean = false,
)

@Composable
internal fun DesktopBatteryTrayIcon() {
    val context = LocalContext.current
    val state by remember { batteryStateFlow(context) }.collectAsState(DesktopBatteryState())

    DesktopTrayIconButton(
        icon = batteryIcon(state.percent, state.charging),
        contentDescription = stringResource(I18nR.string.desktop_mode_tray_battery),
        onClick = {
            runCatching {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        },
    )
    Text(
        text = "${state.percent}%",
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(end = 8.dp),
    )
}


private fun batteryStateFlow(context: Context): Flow<DesktopBatteryState> = callbackFlow {
    val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)

    fun stateFrom(intent: Intent?): DesktopBatteryState {
        intent ?: return DesktopBatteryState()
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val percent = if (level >= 0 && scale > 0) (level * 100 / scale) else 0
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return DesktopBatteryState(percent = percent, charging = charging)
    }

    val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            trySendBlocking(stateFrom(intent))
        }
    }
    val sticky = ContextCompat.registerReceiver(
        context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
    )
    trySendBlocking(stateFrom(sticky))

    awaitClose { context.unregisterReceiver(receiver) }
}
