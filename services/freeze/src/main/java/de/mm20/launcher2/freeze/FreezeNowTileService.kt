package de.mm20.launcher2.freeze

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import de.mm20.launcher2.base.containedScope
import de.mm20.launcher2.i18n.R as I18nR
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

class FreezeNowTileService : TileService(), KoinComponent {
    private val freezeManager: FreezeManager get() = get()
    private val autoFreezeController: AutoFreezeController get() = get()
    private val scope = containedScope(Dispatchers.Default)

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        unlockAndRun {
            scope.launch {
                try {
                    autoFreezeController.freezeAllCandidatesNow()
                } catch (_: Exception) {}
                refresh()
            }
        }
    }

    private fun refresh() {
        scope.launch {
            val candidates: Set<String> = try { freezeManager.autoFreezeCandidates.first() } catch (_: Exception) { emptySet() }
            var thawedCount = 0
            for (pkg in candidates) {
                if (!freezeManager.isFrozen(pkg)) thawedCount++
            }

            val tile = qsTile ?: return@launch
            tile.label = getString(I18nR.string.freeze_now_tile_label)
            tile.icon = Icon.createWithResource(this@FreezeNowTileService, de.mm20.launcher2.base.R.drawable.lock_24px)
            tile.state = if (thawedCount > 0) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = if (thawedCount > 0) {
                    getString(I18nR.string.freeze_tile_thawed_count, thawedCount)
                } else {
                    getString(I18nR.string.freeze_tile_all_frozen)
                }
            }
            tile.updateTile()
        }
    }
}
