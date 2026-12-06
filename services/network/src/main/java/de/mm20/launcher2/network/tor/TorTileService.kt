package de.mm20.launcher2.network.tor

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import de.mm20.launcher2.base.containedScope
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.network.R as NetworkR
import de.mm20.launcher2.network.api.NetworkSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

class TorTileService : TileService(), KoinComponent {
    private val torController: TorController get() = get()
    private val networkSettings: NetworkSettings get() = get()
    private val scope = containedScope(Dispatchers.Default)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch {
            torController.status.collectLatest { render(it) }
        }
    }

    override fun onClick() {
        super.onClick()
        unlockAndRun {
            scope.launch {
                try {
                    val current = networkSettings.values.first().torEnabled
                    networkSettings.update { it.copy(torEnabled = !current) }
                    networkSettings.flush()
                } catch (_: Exception) {}
            }
        }
    }

    private fun render(status: TorStatus) {
        val tile = qsTile ?: return
        tile.label = getString(I18nR.string.tor_tile_label)
        tile.icon = Icon.createWithResource(this, NetworkR.drawable.ic_network_notification)
        tile.state = when (status) {
            TorStatus.Ready -> Tile.STATE_ACTIVE
            TorStatus.Starting, TorStatus.Waiting -> Tile.STATE_ACTIVE
            TorStatus.Off -> Tile.STATE_INACTIVE
            TorStatus.Unavailable -> Tile.STATE_UNAVAILABLE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(when (status) {
                TorStatus.Off -> I18nR.string.nwg_status_off
                TorStatus.Waiting -> I18nR.string.nt_waiting
                TorStatus.Starting -> I18nR.string.nwg_status_connecting
                TorStatus.Ready -> I18nR.string.nwg_status_up
                TorStatus.Unavailable -> I18nR.string.nwg_status_down
            })
        }
        tile.updateTile()
    }
}
