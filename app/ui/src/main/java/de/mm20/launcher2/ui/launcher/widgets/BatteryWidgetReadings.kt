package de.mm20.launcher2.ui.launcher.widgets

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

internal fun <T> batteryWidgetReadings(
    context: Context,
    create: (level: Int, charging: Boolean, fullIn: Long?) -> T,
): Flow<T> = callbackFlow {
    val batteryManager = context.getSystemService(BatteryManager::class.java) ?: run {
        close()
        return@callbackFlow
    }

    fun currentInfo(intent: Intent?) = create(
        batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
        intent?.getIntExtra(
            BatteryManager.EXTRA_STATUS,
            BatteryManager.BATTERY_STATUS_UNKNOWN
        )?.let { it == BatteryManager.BATTERY_STATUS_CHARGING } ?: batteryManager.isCharging,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            batteryManager.computeChargeTimeRemaining().takeIf { it > 0 }
        } else null,
    )

    trySendBlocking(currentInfo(null))

    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            trySendBlocking(currentInfo(intent))
        }
    }
    context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    awaitClose {
        context.unregisterReceiver(receiver)
    }
}
