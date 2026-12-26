package de.mm20.launcher2.network.vpn

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.text.format.Formatter
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Quick Settings tile showing live External VPN status and 1-tap access to the VPN app or settings. */
class ExternalVpnTileService : TileService(), KoinComponent {
    private val monitor: ExternalVpnMonitor by inject()

    override fun onStartListening() {
        super.onStartListening()
        syncTile()
    }

    override fun onClick() {
        super.onClick()
        val state = monitor.state.value
        val intent = (state.packageName?.let { packageManager.getLaunchIntentForPackage(it) }
            ?: Intent(Settings.ACTION_VPN_SETTINGS))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            val pi = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun syncTile() {
        val tile = qsTile ?: return
        val s = monitor.state.value
        if (s.isExternalActive) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = s.appName ?: "External VPN"
            if (Build.VERSION.SDK_INT >= 29) {
                val iface = s.interfaceName ?: "tun0"
                val rx = Formatter.formatShortFileSize(this, s.rxBytesPerSec)
                tile.subtitle = "$iface · ↓$rx/s"
            }
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.label = "External VPN"
            if (Build.VERSION.SDK_INT >= 29) {
                tile.subtitle = if (s.droppedAlertActive) "Dropped" else "Off"
            }
        }
        tile.updateTile()
    }
}
