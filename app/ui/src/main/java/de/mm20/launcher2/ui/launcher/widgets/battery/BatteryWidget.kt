package de.mm20.launcher2.ui.launcher.widgets.battery
import de.mm20.launcher2.ui.launcher.widgets.batteryWidgetReadings
import de.mm20.launcher2.ui.utils.batteryIcon
import de.mm20.launcher2.i18n.R as I18nR

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.utils.formatPercent
import de.mm20.launcher2.widgets.BatteryWidget
import kotlinx.coroutines.flow.Flow

@Composable
fun BatteryWidget(widget: BatteryWidget) {
    val context = LocalContext.current
    val batteryInfo by remember(context) { batteryInfoFlow(context) }.collectAsState(null)
    val info = batteryInfo ?: return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(batteryIcon(info.level, info.charging)),
            contentDescription = null,
            modifier = Modifier.size(40.dp),
        )
        Column(
            modifier = Modifier.padding(start = 16.dp),
        ) {
            Text(
                text = formatPercent(info.level.toFloat()),
                style = MaterialTheme.typography.titleLarge,
            )
            if (info.charging) {
                Text(
                    text = info.fullIn?.let {
                        val minutes = (it / 60000).toInt()
                        pluralStringResource(
                            I18nR.plurals.battery_part_remaining_charge_time,
                            minutes,
                            minutes,
                        )
                    } ?: stringResource(I18nR.string.battery_part_charging),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text(
                    text = stringResource(I18nR.string.battery_widget_not_charging),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}


private data class BatteryWidgetInfo(
    val level: Int,
    val charging: Boolean,
    val fullIn: Long?,
)

private fun batteryInfoFlow(context: Context): Flow<BatteryWidgetInfo> =
    batteryWidgetReadings(context, ::BatteryWidgetInfo)
