package de.mm20.launcher2.ui.tiles

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import de.mm20.launcher2.applock.AppLockManager
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.freeze.AutoFreezeController
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.network.NetState
import de.mm20.launcher2.network.NetworkEngine
import de.mm20.launcher2.network.api.NetworkSettings
import de.mm20.launcher2.network.tor.TorController
import de.mm20.launcher2.network.tor.TorStatus
import de.mm20.launcher2.preferences.applock.AppLockSettings
import de.mm20.launcher2.ui.settings.SettingsActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject

abstract class TelosActionTile : TileService() {
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var operation: Job? = null

    protected fun performUnlocked(action: suspend () -> Unit) {
        val run = Runnable {
            if (!isLocked && operation?.isActive != true) operation = scope.launch { safely(action) }
        }
        if (isLocked) unlockAndRun(run) else run.run()
    }

    protected suspend fun safely(action: suspend () -> Unit) {
        runCatching { action() }.onFailure {
            if (it is CancellationException) throw it
            render(Tile.STATE_UNAVAILABLE, getString(I18nR.string.startup_action_failed))
        }
    }

    protected fun render(state: Int, subtitle: String? = null) {
        val tile = qsTile ?: return
        tile.state = state
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = subtitle
        tile.updateTile()
    }

    protected fun openSettings(route: String, requestCode: Int, systemTab: String? = null) {
        val intent = Intent(this, SettingsActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, route)
        if (systemTab != null) intent.putExtra(SettingsDeepLinkContract.EXTRA_SYSTEM_TAB, systemTab)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, requestCode, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

class FreezeNowTileService : TelosActionTile() {
    private val freeze: FreezeManager by inject()
    private val autoFreeze: AutoFreezeController by inject()

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { safely { refresh() } }
    }

    override fun onClick() = performUnlocked {
        val count = withContext(Dispatchers.IO) { autoFreeze.freezeQuickSettingsApps() }
        refresh(count)
    }

    private suspend fun refresh(frozen: Int? = null) {
        val remaining = withContext(Dispatchers.IO) { freeze.thawedQuickFreezeApps().size }
        val message = if (frozen == null) getString(I18nR.string.tile_freeze_thawed, remaining)
        else getString(I18nR.string.tile_freeze_result, frozen, remaining)
        render(if (remaining > 0) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE, message)
    }
}

class TorTileService : TelosActionTile() {
    private val tor: TorController by inject()
    private val engine: NetworkEngine by inject()
    private val settings: NetworkSettings by inject()
    private val appLock: AppLockManager by inject()
    private val locks: AppLockSettings by inject()
    private var listening: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        listening = scope.launch {
            safely {
                combine(tor.status, engine.state, settings.values) { torState, network, config ->
                    when {
                        !config.torEnabled -> TorStatus.Off
                        network is NetState.Starting -> TorStatus.Starting
                        else -> torState
                    }
                }.collect { state ->
                    val subtitle = when (state) {
                        TorStatus.Off -> I18nR.string.nwg_status_off
                        TorStatus.Waiting -> I18nR.string.nt_waiting
                        TorStatus.Starting -> I18nR.string.nwg_status_connecting
                        TorStatus.Ready -> I18nR.string.nwg_status_up
                        TorStatus.Unavailable -> I18nR.string.nwg_status_down
                    }
                    render(if (state == TorStatus.Off || state == TorStatus.Unavailable) Tile.STATE_INACTIVE
                    else Tile.STATE_ACTIVE, getString(subtitle))
                }
            }
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        super.onStopListening()
    }

    override fun onClick() = performUnlocked {
        val protected = appLock.isLocked(packageName) ||
            locks.lockedVirtualApps.first().any { it == "network" || it == "telos_network_app" } ||
            locks.lockedVirtualAppTabs.first().any { it.startsWith("network:") || it.startsWith("telos_network_app:") }
        if (isLocked) return@performUnlocked
        if (protected) {
            openSettings(SettingsDeepLinkContract.ROUTE_NETWORK, 7121)
            return@performUnlocked
        }
        withContext(Dispatchers.IO) {
            if (isLocked) return@withContext
            val enable = !settings.current.torEnabled || engine.state.value !is NetState.On && engine.state.value !is NetState.Starting
            engine.setTorEnabled(enable)
            if (enable) engine.start()
        }
        if (!isLocked && engine.state.value is NetState.NeedsPermission) {
            openSettings(SettingsDeepLinkContract.ROUTE_NETWORK, 7121)
        }
    }
}

class PrivacyShieldTileService : TelosActionTile() {
    override fun onStartListening() {
        super.onStartListening()
        render(Tile.STATE_INACTIVE)
    }

    override fun onClick() = performUnlocked {
        openSettings(SettingsDeepLinkContract.ROUTE_SYSTEM, 7122, "shield")
    }
}

/** Fallback entry to the assistant chooser for OEMs that do not route Home to the assistant. */
class AssistantTileService : TelosActionTile() {
    override fun onStartListening() {
        super.onStartListening()
        render(Tile.STATE_INACTIVE)
    }

    override fun onClick() {
        val intent = de.mm20.launcher2.ui.assistant.AssistantChooserActivity.intent(this, forceChooser = true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 7123, intent, PendingIntent.FLAG_IMMUTABLE),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
