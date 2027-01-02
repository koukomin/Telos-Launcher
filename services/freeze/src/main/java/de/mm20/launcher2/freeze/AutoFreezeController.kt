package de.mm20.launcher2.freeze
import de.mm20.launcher2.i18n.R as I18nR

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.os.SystemClock
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.network.NetState
import de.mm20.launcher2.network.NetworkEngine
import de.mm20.launcher2.network.api.AppDirectory
import de.mm20.launcher2.network.api.FirewallController
import de.mm20.launcher2.preferences.freeze.FreezeSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/**
 * Watches for screen-off, idle timeout, and battery-saver events and freezes the apps the user
 * explicitly opted in via settings ([FreezeSettings.candidates]) - minus whatever
 * [FreezeExclusionChecker] vetoes (foreground, active notification/media session/foreground
 * service, Android Auto, or a per-app "never freeze" override).
 *
 * Trigger enablement and the idle timeout come from [FreezeProfileManager.resolvedSettings], i.e.
 * whichever [de.mm20.launcher2.preferences.FreezeProfile] the user has selected.
 *
 * It only ever acts on the explicit opt-in candidate list, never on "whatever's running in the
 * background".
 *
 * Also keeps a "N apps ready to freeze" notification in sync (see [updateUnfrozenNotification]),
 * so the user can freeze on demand without waiting for screen-off/idle/battery-saver to trigger.
 *
 * Registered as a Koin singleton so it's created (and starts listening) once, at app start.
 */
class AutoFreezeController internal constructor(
    private val context: Context,
    private val freezeManager: FreezeManager,
    private val settings: FreezeSettings,
    private val exclusionChecker: FreezeExclusionChecker,
    private val profileManager: FreezeProfileManager,
    private val firewall: FirewallController,
    private val apps: AppDirectory,
    private val networkEngine: NetworkEngine,
    private val usageStatsProvider: AppUsageStatsProvider,
    private val contextProfileManager: de.mm20.launcher2.contextprofiles.ContextProfileManager,
) {
    private val networkIsolation = FreezeNetworkIsolation(context, firewall, apps, networkEngine)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var idleJob: Job? = null
    private val screenCycle = java.util.concurrent.atomic.AtomicLong(0)
    private val screenOffMutex = kotlinx.coroutines.sync.Mutex()
    private val notificationMutex = kotlinx.coroutines.sync.Mutex()
    private fun screenOffAlarm() = PendingIntent.getBroadcast(context, 4830,
        Intent(context, ScreenOffFreezeReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun bootCount() = android.provider.Settings.Global.getInt(
        context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1)
    private fun isScreenOn() = context.getSystemService<PowerManager>()?.isInteractive != false

    private suspend fun clearScreenOffPlan() {
        context.getSystemService<AlarmManager>()?.cancel(screenOffAlarm())
        settings.setScreenOffPending(emptyMap(), bootCount())
    }

    /** Also used by the manifest receiver when Android recreates the launcher for its alarm. */
    suspend fun dispatchScreenOffAlarm() {
        screenOffMutex.lock()
        try {
            if (!screenOffPlanIsValid(isScreenOn(), settings.autoFreezeEnabled.first(),
                settings.screenOffBoot.first(), bootCount())) {
                clearScreenOffPlan()
                return
            }
            val pending = settings.screenOffPending.first()
            val now = SystemClock.elapsedRealtime()
            val due = pending.filterValues { it <= now }.keys
            // Snooze delays a screen-off deadline; do not silently discard its candidate set.
            val snoozeDeadline = activeSnoozeDeadline()
            if (due.isNotEmpty() && snoozeDeadline > now) {
                context.getSystemService<AlarmManager>()?.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP, snoozeDeadline, screenOffAlarm())
                return
            }
            // A snooze may also arrive while a backend/eligibility check is suspended.
            // Retain the due candidates until expiry in that case; already frozen apps
            // are excluded from the next attempt.
            if (due.isNotEmpty() && !isScreenOn()) freezeCandidates(due, requireAutoEnabled = true, requireScreenOff = true)
            val deadlineAfterAttempt = activeSnoozeDeadline()
            val remaining = screenOffPendingAfterAttempt(pending, due, deadlineAfterAttempt, SystemClock.elapsedRealtime())
            settings.setScreenOffPending(remaining, bootCount())
            remaining.values.minOrNull()?.let { deadline ->
                context.getSystemService<AlarmManager>()?.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP, maxOf(deadline, deadlineAfterAttempt), screenOffAlarm())
            }
        } finally { screenOffMutex.unlock() }
    }
    private var playWatchJob: Job? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> onScreenOff()
                Intent.ACTION_SCREEN_ON -> onScreenOn()
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> onPowerSaveModeChanged()
            }
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refreshNotificationLater()
            val pkg = intent.data?.schemeSpecificPart ?: return
            if (intent.action == Intent.ACTION_PACKAGE_REPLACED ||
                intent.action == Intent.ACTION_PACKAGE_ADDED ||
                intent.action == Intent.ACTION_PACKAGE_CHANGED
            ) {
                scope.launch { maybeRefreezeUpdated(pkg) }
            }
            if (intent.action == Intent.ACTION_PACKAGE_ADDED &&
                !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
            ) {
                val store = org.koin.core.context.GlobalContext.getOrNull()?.getOrNull<CustomHardeningPresetsStore>()
                if (store?.newAppPromptEnabled?.value == true) {
                    NewAppHardeningNotifier.showPrompt(context, pkg)
                }
            }
            if (intent.action == Intent.ACTION_PACKAGES_UNSUSPENDED) {
                scope.launch { restoreTelosOwnedFrozen() }
            }
        }
    }

    init {
        freezeManager.onUserUnfreeze = { pkg -> scope.launch { onUserOpenedApp(pkg) } }
        scope.launch {
            var lastProfileId: String? = null
            var lastSweep = false
            contextProfileManager.activeProfile.collect { profile ->
                val idChanged = profile?.id != lastProfileId
                val shouldSweep = profile?.autoFreezeSweep == true || (idChanged && lastSweep)
                lastProfileId = profile?.id
                lastSweep = profile?.autoFreezeSweep == true
                if (idChanged && shouldSweep) {
                    runCatching {
                        freezeCandidates()
                    }
                }
            }
        }
        ContextCompat.registerReceiver(context, packageReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addDataScheme("package")
            }, ContextCompat.RECEIVER_EXPORTED)
        ContextCompat.registerReceiver(context, packageReceiver,
            IntentFilter().apply { addAction(Intent.ACTION_PACKAGES_SUSPENDED); addAction(Intent.ACTION_PACKAGES_UNSUSPENDED) }, ContextCompat.RECEIVER_EXPORTED)
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            },
            ContextCompat.RECEIVER_EXPORTED,
        )
        // Notification actions go to the manifest-declared AutoFreezeActionReceiver, not a
        // dynamically registered one: a dynamically registered receiver is gone when Android
        // kills the launcher process, and the posted notification's tap would silently do
        // nothing. The manifest receiver recreates the process (and Koin) to handle it.
        ContextCompat.registerReceiver(
            context,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    refreezeAfterPlayUpdates()
                }
            },
            IntentFilter(ACTION_PLAY_UPDATE_REFREEZE),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        scope.launch {
            val until = runCatching { settings.playUpdatePauseUntil.first() }.getOrDefault(0L)
            if (until > System.currentTimeMillis()) {
                startPlayWatch(until)
            } else if (until > 0L) {
                refreezeAfterPlayUpdates()
            }
        }

        scope.launch {
            try {
                freezeManager.refreshBackendState()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("AutoFreezeController", "backend refresh failed", e)
            }
        }

        scope.launch {
            while (true) {
                try {
                    restoreTelosOwnedFrozen()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.w("AutoFreezeController", "owned freeze restore failed", e)
                }
                delay(20_000L)
            }
        }

        // Keep the "ready to freeze" notification in sync with the candidate list itself (e.g.
        // the user just added/removed a candidate in settings), on top of the trigger-driven
        // refreshes below. Deliberately not polled continuously - that would work against the
        // whole point of a battery-saving feature; it's refreshed at every point this class
        // already wakes up for, which covers the common cases.
        scope.launch {
            combine(settings.candidates, settings.autoFreezeEnabled, settings.stats, settings.maintenance, settings.playUpdatePauseUntil) { a, b, c, d, e ->
                listOf(a, b, c, d, e)
            }.collectLatest {
                try {
                    updateUnfrozenNotification()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.w("AutoFreezeController", "notification update failed", e)
                }
            }
        }
    }

    private fun refreshNotificationLater() {
        scope.launch {
            try { updateUnfrozenNotification() }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Exception) {
                context.getSystemService<NotificationManager>()?.cancel(NOTIFICATION_ID)
                android.util.Log.w("AutoFreezeController", "notification refresh failed", error)
            }
        }
    }

    private fun onScreenOff() {
        val cycle = screenCycle.incrementAndGet()
        idleJob?.cancel()
        idleJob = scope.launch {
            screenOffMutex.lock()
            try {
                if (screenCycle.get() != cycle) return@launch
                clearScreenOffPlan()
                if (!settings.autoFreezeEnabled.first() || isScreenOn()) return@launch
                exclusionChecker.pinnedScreenOffPackage =
                    usageStatsProvider.currentForegroundPackage() ?: usageStatsProvider.lastForegroundPackage()
                val resolved = profileManager.resolvedSettings.first()
                val now = SystemClock.elapsedRealtime()
                val pending = screenOffFreezeDelays(settings.candidates.first(), settings.screenOffDelays.first(),
                    resolved.freezeOnScreenOff, resolved.freezeOnIdle, resolved.idleTimeoutMinutes)
                    .mapValues { (_, delay) -> now + delay }
                settings.setScreenOffPending(pending, bootCount())
            } finally { screenOffMutex.unlock() }
            dispatchScreenOffAlarm()

            // Continuous ticker while screen remains off to guarantee auto-freeze
            // even if AlarmManager exact alarms are throttled or delayed by Doze mode.
            while (!isScreenOn() && screenCycle.get() == cycle) {
                delay(10_000L)
                if (!isScreenOn() && screenCycle.get() == cycle) {
                    dispatchScreenOffAlarm()
                }
            }
        }
    }

    private fun onScreenOn() {
        val cycle = screenCycle.incrementAndGet()
        idleJob?.cancel()
        idleJob = null
        scope.launch {
            screenOffMutex.lock()
            try {
                if (screenCycle.get() == cycle) {
                    exclusionChecker.pinnedScreenOffPackage = null
                    clearScreenOffPlan()
                }
            } finally { screenOffMutex.unlock() }
        }
        refreshNotificationLater()
    }

    private fun onPowerSaveModeChanged() {
        val powerManager = context.getSystemService<PowerManager>() ?: return
        if (!powerManager.isPowerSaveMode) return
        scope.launch {
            if (!settings.autoFreezeEnabled.first()) return@launch
            if (profileManager.resolvedSettings.first().freezeOnBatterySaver) {
                freezeCandidates(requireAutoEnabled = true)
            }
        }
    }

    /**
     * Manual trigger (e.g. the "Freeze now" widget button, or the "ready to freeze" notification):
     * freezes every candidate the user opted in, same exclusion checks as the automatic triggers
     * above - it does not bypass them.
     */
    fun freezeAllCandidatesNow() {
        scope.launch { freezeNowWithFeedback() }
    }

    /** "Freeze now" from the ready notification is valid only while auto-freeze is enabled. */
    suspend fun freezeNowWithFeedback(fromNotification: Boolean = false) {
        val allowed = notificationMutex.withLock {
            if (fromNotification && !settings.autoFreezeEnabled.first()) {
                context.getSystemService<NotificationManager>()?.cancel(NOTIFICATION_ID)
                false
            } else {
                clearSnooze()
                true
            }
        }
        if (allowed) freezeCandidates(manual = true, notifyResult = true, requireAutoEnabled = fromNotification)
    }

    private val snoozePrefs get() = context.getSharedPreferences(SNOOZE_PREFS, Context.MODE_PRIVATE)
    private fun activeSnoozeDeadline(): Long = autoFreezeSnoozeDeadline(
        SystemClock.elapsedRealtime(),
        snoozePrefs.getLong(KEY_SNOOZE_UNTIL, 0L),
        snoozePrefs.getInt(KEY_SNOOZE_BOOT, -1), bootCount(),
    )
    private fun isSnoozed(): Boolean = autoFreezeSnoozeActive(SystemClock.elapsedRealtime(), activeSnoozeDeadline())

    private suspend fun clearSnooze() {
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            snoozePrefs.edit().remove(KEY_SNOOZE_UNTIL).remove(KEY_SNOOZE_BOOT).commit()
        }
        context.getSystemService<AlarmManager>()?.cancel(snoozeAlarm())
    }
    private fun snoozeAlarm() = PendingIntent.getBroadcast(context, REQUEST_SNOOZE_EXPIRED,
        Intent(context, AutoFreezeActionReceiver::class.java).setAction(ACTION_SNOOZE_EXPIRED),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /**
     * A one-hour snooze uses a monotonic deadline for this boot, survives process recreation,
     * and cannot be extended by changing the wall clock. Explicit manual freeze overrides it.
     */
    suspend fun snoozeAutoFreeze() = notificationMutex.withLock {
        val nm = context.getSystemService<NotificationManager>()
        if (!settings.autoFreezeEnabled.first()) {
            nm?.cancel(NOTIFICATION_ID)
            return@withLock
        }
        val until = SystemClock.elapsedRealtime() + SNOOZE_MS
        // Flush before acknowledging the action so a launcher killed immediately after the tap
        // does not lose its user's snooze. SharedPreferences still updates memory on disk error.
        val persisted = kotlinx.coroutines.withContext(Dispatchers.IO) {
            snoozePrefs.edit().putLong(KEY_SNOOZE_UNTIL, until).putInt(KEY_SNOOZE_BOOT, bootCount()).commit()
        }
        if (!persisted) android.util.Log.w("AutoFreezeController", "Could not persist snooze deadline")
        nm?.cancel(NOTIFICATION_ID)
        context.getSystemService<AlarmManager>()?.setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP, until, snoozeAlarm())
        val time = android.text.format.DateFormat.getTimeFormat(context)
            .format(java.util.Date(System.currentTimeMillis() + SNOOZE_MS))
        notifyFreezeResult(context.getString(I18nR.string.freeze_snoozed_text, time))
    }

    /** Stale expiry deliveries must not clear a newer snooze. */
    suspend fun refreshReadyNotification() {
        if (isSnoozed()) return
        updateUnfrozenNotification()
    }

    /**
     * Thaw [packages] for Play Store updates and pause auto-freeze for [durationMs] as a fallback.
     * Each package is frozen again as soon as its installed versionCode rises.
     * When [blockNetwork] is true and Telos Network VPN is on, those apps cannot use the internet
     * until the user opens them.
     */
    suspend fun pauseForPlayUpdates(
        packages: Collection<String>,
        durationMs: Long = PLAY_UPDATE_PAUSE_MS,
        blockNetwork: Boolean = false,
    ) {
        val vending = CompanionRules.PLAY_STORE
        val playWasFrozen = freezeManager.isFrozen(vending)
        val thawed = packages.filter { freezeManager.isFrozen(it) }.toSet()
        freezeManager.unfreeze(
            (thawed + if (playWasFrozen) setOf(vending) else emptySet()).toList(),
            fromUser = false,
        )
        val watch = thawed.ifEmpty { emptySet() }
        val baselines = watch.associateWith { versionCode(it) }
        val until = System.currentTimeMillis() + durationMs
        val netBlocked = if (blockNetwork && networkEngine.state.value is NetState.On && watch.isNotEmpty()) {
            networkIsolation.applyPlayNetworkBlock(watch)
        } else emptyMap()
        settings.startPlayUpdatePause(
            packages = watch,
            untilMillis = until,
            baselines = baselines,
            netBlocked = netBlocked,
            playStoreHeld = playWasFrozen,
        )
        val am = context.getSystemService<AlarmManager>()
        val pi = PendingIntent.getBroadcast(
            context,
            1,
            Intent(ACTION_PLAY_UPDATE_REFREEZE).setPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (watch.isNotEmpty() || playWasFrozen) {
            am?.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + durationMs, pi)
            notifyPlayUpdatePause(watch.size + if (playWasFrozen) 1 else 0, durationMs)
            startPlayWatch(until)
        }
    }

    private fun startPlayWatch(untilMillis: Long) {
        playWatchJob?.cancel()
        playWatchJob = scope.launch {
            while (System.currentTimeMillis() < untilMillis) {
                val thawed = settings.playUpdateThawed.first()
                if (thawed.isEmpty() && !settings.playUpdatePlayStoreHeld.first()) return@launch
                thawed.forEach { maybeRefreezeUpdated(it) }
                delay(5_000L)
            }
            refreezeAfterPlayUpdates()
        }
    }

    private suspend fun maybeRefreezeUpdated(packageName: String) {
        val thawed = settings.playUpdateThawed.first()
        if (packageName !in thawed) return
        val baseline = settings.playUpdateBaselines.first()[packageName] ?: 0L
        if (versionCode(packageName) <= baseline) return
        refreezePackages(listOf(packageName))
    }

    fun refreezeAfterPlayUpdates() {
        scope.launch {
            val thawed = settings.playUpdateThawed.first()
            refreezePackages(thawed)
        }
    }

    private suspend fun refreezePackages(packages: Collection<String>) {
        val candidates = settings.candidates.first()
        if (packages.isNotEmpty()) {
            val configured = packages.filter { it in candidates }
            val toFreeze = configured - exclusionChecker.excludedPackages(configured)
            settings.removePlayUpdateThawed(packages)
            if (toFreeze.isNotEmpty()) {
                freezeManager.refreshBackendState()
                freezeManager.freezeInBackground(toFreeze)
            }
        }
        if (packages.isEmpty() || settings.playUpdateThawed.first().isEmpty()) {
            playWatchJob?.cancel()
            context.getSystemService<NotificationManager>()?.cancel(PLAY_PAUSE_NOTIFICATION_ID)
            val am = context.getSystemService<AlarmManager>()
            val pi = PendingIntent.getBroadcast(
                context,
                1,
                Intent(ACTION_PLAY_UPDATE_REFREEZE).setPackage(context.packageName),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            am?.cancel(pi)
            val holdPlay = settings.playUpdatePlayStoreHeld.first()
            settings.clearPlayUpdatePause()
            if (holdPlay) {
                val vending = CompanionRules.PLAY_STORE
                val held = settings.companionHolds.first()
                val candidatesNow = settings.candidates.first()
                if (vending in candidatesNow && vending !in held && !freezeManager.isFrozen(vending)) {
                    freezeManager.freeze(vending)
                }
            }
        }
    }

    suspend fun isolateNetworkForUpdate(packageName: String) =
        networkIsolation.isolateNetworkForUpdate(packageName)

    suspend fun endNetworkIsolation(packageName: String) =
        networkIsolation.endNetworkIsolation(packageName)

    suspend fun blockNetworkForPackages(packages: Collection<String>): Map<String, Boolean> =
        networkIsolation.blockNetworkForPackages(packages)

    suspend fun restoreNetworkForPackages(saved: Map<String, Boolean>) =
        networkIsolation.restoreNetworkForPackages(saved)

    private suspend fun onUserOpenedApp(packageName: String) {
        val blocked = settings.playUpdateNetBlocked.first()
        val hadBlockAll = blocked[packageName] ?: return
        networkIsolation.unblockIfWeBlocked(packageName, hadBlockAll)
        settings.clearPlayUpdateNetBlocked(listOf(packageName))
    }

    private fun versionCode(packageName: String): Long {
        return runCatching {
            context.packageManager.getPackageInfo(
                packageName,
                PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS,
            ).longVersionCode
        }.getOrDefault(0L)
    }

    @SuppressLint("MissingPermission")
    private fun notifyPlayUpdatePause(thawedCount: Int, durationMs: Long) {
        val nm = context.getSystemService<NotificationManager>() ?: return
        if (nm.getNotificationChannel(PLAY_PAUSE_CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    PLAY_PAUSE_CHANNEL,
                    context.getString(I18nR.string.play_update_pause_channel),
                    NotificationManager.IMPORTANCE_DEFAULT,
                )
            )
        }
        val hours = (durationMs / 3_600_000L).coerceAtLeast(1L)
        val text = context.getString(I18nR.string.play_update_pause_text, hours.toInt(), thawedCount)
        val notification = NotificationCompat.Builder(context, PLAY_PAUSE_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(context.getString(I18nR.string.play_update_pause_title))
            .setContentText(text)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            NotificationManagerCompat.from(context).notify(PLAY_PAUSE_NOTIFICATION_ID, notification)
        }
    }

    /** A confirmed last-task removal; independent of screen-off timing and the master auto switch. */
    suspend fun freezeAfterRecentsRemoval(packageName: String, stillRemoved: suspend () -> Boolean = { true }) {
        if (!settings.freezeOnRecentsRemoval.first() || freezeManager.isFrozen(packageName) ||
            freezeManager.isLaunching(packageName) || !stillRemoved()) return
        val ownerKey = "${android.os.Process.myUid() / 100000}:$packageName"
        val owned = ownerKey in settings.telosOwnedFrozen.first()
        if (packageName !in settings.candidates.first() &&
            packageName !in settings.recentsThawed.first() &&
            !owned
        ) return
        if (packageName in settings.neverFreezeApps.first() ||
            packageName in settings.refreezeSessions.first() ||
            RefreezeSessionPolicy.recentsDelayMs(settings.refreezeGraceMinutes.first(), packageName, 0L) == null ||
            packageName in settings.companionHolds.first() ||
            settings.maintenance.first().values.any { it.packageName == packageName } ||
            settings.playUpdatePauseUntil.first() > System.currentTimeMillis() || isSnoozed() ||
            exclusionChecker.isExcluded(packageName, confirmedTaskRemoval = true)) return
        freezeManager.refreshBackendState()
        if (!stillRemoved()) return
        freezeManager.freezeAfterTaskRemoval(packageName) {
            settings.freezeOnRecentsRemoval.first() && !isSnoozed() &&
                settings.playUpdatePauseUntil.first() <= System.currentTimeMillis() &&
                (packageName in settings.candidates.first() || packageName in settings.recentsThawed.first() ||
                    ownerKey in settings.telosOwnedFrozen.first()) &&
                !freezeManager.isLaunching(packageName) &&
                !exclusionChecker.isExcluded(packageName, confirmedTaskRemoval = true) && stillRemoved()
        }
    }

    private suspend fun freezableCandidates(excludeForegroundNow: Boolean = false): List<String> {
        // A manual "Freeze now" tapped from the shade must never freeze the app the user is
        // looking at underneath it, whatever the excludeForeground preference says.
        val foregroundNow = if (excludeForegroundNow) {
            usageStatsProvider.currentForegroundPackage() ?: usageStatsProvider.lastForegroundPackage()
                ?: return emptyList()
        } else null
        val candidates = settings.candidates.first()
        if (candidates.isEmpty()) return emptyList()
        val held = settings.maintenance.first().values.map { it.packageName }.toSet()
        // Apps Telos unfroze for a session (assistant chooser) refreeze via the session
        // engine after their grace+idle, never via screen-off/idle candidate sweeps.
        val sessionApps = settings.refreezeSessions.first().keys
        val companionHolds = settings.companionHolds.first().keys
        val eligible = candidates.filter { pkg -> runCatching {
            val info = context.packageManager.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES)
            info.flags and android.content.pm.ApplicationInfo.FLAG_INSTALLED != 0
        }.getOrDefault(false) }.filterNot { it in held }
            .filterNot { it in sessionApps }
            .filterNot { it in companionHolds }
            .filterNot { freezeManager.isFrozen(it) || freezeManager.isLaunching(it) }
            .filterNot { it == foregroundNow }
        return eligible - exclusionChecker.excludedPackages(eligible)
    }

    /** Re-freeze packages Telos Freeze owns if another app thawed them. Skip Telos-initiated thaws. */
    private suspend fun restoreTelosOwnedFrozen() {
        if (!settings.restoreTelosOwned.first() || isSnoozed() ||
            settings.playUpdatePauseUntil.first() > System.currentTimeMillis()) return
        val owned = settings.telosOwnedFrozen.first()
        if (owned.isEmpty()) return
        val recents = settings.recentsThawed.first()
        freezeManager.refreshBackendState()
        for (key in owned) {
            val userId = key.substringBefore(":").toIntOrNull() ?: continue
            // Foreground, role, alarm and notification checks describe this user's Android
            // profile. Do not silently restore a different profile using the wrong identity.
            if (userId != android.os.Process.myUid() / 100000) continue
            val pkg = key.substringAfter(":")
            if (pkg.isBlank() || pkg in recents || pkg in settings.refreezeSessions.first().keys ||
                pkg in settings.companionHolds.first().keys ||
                settings.maintenance.first().values.any { it.packageName == pkg }) continue
            if (freezeManager.isLaunching(pkg)) continue
            if (isSnoozed() || exclusionChecker.isExcluded(pkg)) continue
            if (freezeManager.isFrozen(pkg, userId)) continue
            // Island cannot silently restore a package; do not generate recurring action
            // notifications from the ownership watchdog. Other backends use final guarded admission.
            if (freezeManager.activeBackend.value != FreezeBackendType.Island) {
                freezeManager.freezeInBackgroundWithResult(listOf(pkg), userId) { targets ->
                    freezeManager.activeBackend.value != FreezeBackendType.Island &&
                        !isSnoozed() && settings.restoreTelosOwned.first() && key in settings.telosOwnedFrozen.first() &&
                        settings.playUpdatePauseUntil.first() <= System.currentTimeMillis() &&
                        exclusionChecker.excludedPackages(targets).isEmpty()
                }
            }
        }
    }

    suspend fun freezeQuickSettingsApps(): Int {
        if (settings.playUpdatePauseUntil.first() > System.currentTimeMillis()) return 0
        val foreground = usageStatsProvider.currentForegroundPackage() ?: usageStatsProvider.lastForegroundPackage() ?: return 0
        val eligible = freezeManager.thawedQuickFreezeApps().filterNot {
            it == foreground || exclusionChecker.isExcluded(it)
        }
        freezeManager.refreshBackendState()
        freezeManager.freezeInBackground(eligible)
        updateUnfrozenNotification()
        return eligible.count { freezeManager.isFrozen(it) }
    }

    internal suspend fun freezeCandidatesForContextProfile(packages: Set<String>?) =
        freezeCandidates(onlyPackages = packages)

    private suspend fun freezeRequestAllowed(requireAutoEnabled: Boolean, requireScreenOff: Boolean): Boolean =
        freezeRequestMayProceed(requireAutoEnabled, settings.autoFreezeEnabled.first(), isSnoozed(),
            requireScreenOff, isScreenOn(), settings.playUpdatePauseUntil.first() > System.currentTimeMillis())

    private suspend fun freezeCandidates(
        onlyPackages: Set<String>? = null,
        manual: Boolean = false,
        notifyResult: Boolean = false,
        requireAutoEnabled: Boolean = false,
        requireScreenOff: Boolean = false,
    ) {
        val pauseUntil = settings.playUpdatePauseUntil.first()
        if (pauseUntil > System.currentTimeMillis()) {
            if (notifyResult) notifyFreezeResult(context.getString(I18nR.string.freeze_result_none))
            return
        }
        if (!freezeRequestAllowed(requireAutoEnabled, requireScreenOff)) return
        var attemptedPackages = emptyList<String>()
        // A backend that dies (Shizuku binder gone, root denied, ...) must not crash the launcher
        // from this background scope.
        try {
            val freezable = freezableCandidates(excludeForegroundNow = manual)
                .filter { onlyPackages == null || it in onlyPackages }
            if (freezable.isEmpty()) {
                updateUnfrozenNotification()
                if (notifyResult) notifyFreezeResult(context.getString(I18nR.string.freeze_result_none))
                return
            }
            attemptedPackages = freezable
            freezeManager.refreshBackendState()
            // Backend discovery and candidate checks can suspend. Revalidate permission to act,
            // current selection, and foreground protection immediately before handing off.
            if (!freezeRequestAllowed(requireAutoEnabled, requireScreenOff)) return
            val foreground = if (manual) {
                usageStatsProvider.currentForegroundPackage() ?: usageStatsProvider.lastForegroundPackage()
                    ?: return
            } else null
            val candidatesNow = settings.candidates.first()
            val eligible = freezable.filter { it in candidatesNow && it != foreground && !freezeManager.isLaunching(it) }
            attemptedPackages = eligible
            if (eligible.isEmpty()) {
                updateUnfrozenNotification()
                if (notifyResult) notifyFreezeResult(context.getString(I18nR.string.freeze_result_none))
                return
            }
            // Not freeze(): this runs from a background trigger (screen-off/idle/battery-saver, no
            // foreground activity), and Island's freeze mechanism needs a foreground context to
            // launch its Activity - see FreezeManager.freezeInBackground.
            val outcome = freezeManager.freezeInBackgroundWithResult(eligible) { targets ->
                // Recheck after the manager's operation lock and backend preflight.
                // Recheck live exclusions even if another freeze operation held the manager lock.
                // This covers changed call/media/role/network state as well as policy revocation.
                if (exclusionChecker.excludedPackages(targets).isNotEmpty()) false else {
                    val currentCandidates = settings.candidates.first()
                    val never = settings.neverFreezeApps.first()
                    freezeRequestAllowed(requireAutoEnabled, requireScreenOff) &&
                        targets.all { it in currentCandidates && it !in never && !freezeManager.isLaunching(it) } &&
                        (!manual || (usageStatsProvider.currentForegroundPackage() ?: usageStatsProvider.lastForegroundPackage())
                            ?.let { it !in targets } == true)
                }
            }
            if (notifyResult) {
                val result = freezeAttemptResult(attemptedPackages.size, outcome.frozen.size)
                notifyFreezeResult(
                    if (outcome.islandRequested > 0) {
                        // Island freezes only after its own notification tap; say so instead of
                        // reporting failures that are really "waiting for you".
                        context.getString(I18nR.string.freeze_island_notification_text, outcome.islandRequested)
                    } else {
                        context.getString(I18nR.string.freeze_result_text, result.frozen, result.failed)
                    }
                )
            }
            // Notification refresh failures must not overwrite an already verified result.
            refreshNotificationLater()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("AutoFreezeController", "auto freeze failed", e)
            if (notifyResult) {
                // A backend can throw after changing some packages. Read the actual current
                // frozen state instead of claiming every attempted package failed.
                val verified = attemptedPackages.count { freezeManager.isFrozen(it) }
                val result = freezeAttemptResult(attemptedPackages.size, verified)
                notifyFreezeResult(context.getString(I18nR.string.freeze_result_text, result.frozen, result.failed))
            }
        }
    }

    /** Short-lived result notification; tap opens the Freeze list. */
    @SuppressLint("MissingPermission")
    private fun notifyFreezeResult(text: String) {
        val nm = context.getSystemService<NotificationManager>() ?: return
        ensureReadyChannel(nm)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(context.getString(I18nR.string.freeze_result_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openFreezeListPendingIntent(REQUEST_RESULT_OPEN))
            .setAutoCancel(true)
            .setTimeoutAfter(RESULT_TIMEOUT_MS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            try {
                NotificationManagerCompat.from(context).notify(RESULT_NOTIFICATION_ID, notification)
            } catch (error: SecurityException) {
                // Notification permission may be revoked after the check. It cannot change
                // the operation's verified result or trigger a second freeze attempt.
                android.util.Log.w("AutoFreezeController", "Result notification unavailable", error)
            }
        }
    }

    private fun ensureReadyChannel(nm: NotificationManager) {
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(I18nR.string.freeze_ready_notification_channel),
                    NotificationManager.IMPORTANCE_LOW,
                )
            )
        }
    }

    private fun openFreezeListPendingIntent(requestCode: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode,
            SettingsDeepLinkContract.virtualAppIntent(context, SettingsDeepLinkContract.ROUTE_FREEZE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun actionPendingIntent(requestCode: Int, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, AutoFreezeActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_ONE_SHOT,
        )

    /**
     * Shows (or updates, or cancels) a notification listing how many freeze candidates aren't
     * currently frozen, so the user can freeze them on demand rather than waiting for the next
     * screen-off/idle/battery-saver trigger. Gated by [FreezeSettings.autoFreezeEnabled] - this is
     * part of the auto-freeze feature, not a standalone thing, so it stays quiet if that's off.
     */
    @SuppressLint("MissingPermission")
    private suspend fun updateUnfrozenNotification() {
        val nm = context.getSystemService<NotificationManager>() ?: return
        if (!settings.autoFreezeEnabled.first() || isSnoozed()) {
            notificationMutex.withLock { nm.cancel(NOTIFICATION_ID) }
            return
        }
        val freezable = freezableCandidates(excludeForegroundNow = true)
        if (freezable.isEmpty()) {
            notificationMutex.withLock { nm.cancel(NOTIFICATION_ID) }
            return
        }

        ensureReadyChannel(nm)

        val pm = context.packageManager
        val appLabels = freezable.map { pkg ->
            runCatching {
                pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES)
                    .loadLabel(pm).toString()
            }.getOrDefault(pkg)
        }.sorted()

        val labelsSummary = appLabels.joinToString(", ")
        val title = context.resources.getQuantityString(
            I18nR.plurals.freeze_ready_notification_title, freezable.size, freezable.size
        )

        // Tap opens the Freeze list; freezing is the explicit "Freeze now" action (like Ice
        // Box), never a hidden side effect of tapping the notification body. Android shows at
        // most three actions: freeze, snooze, open list.
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(title)
            .setContentText(labelsSummary)
            .setStyle(NotificationCompat.InboxStyle().also { style ->
                style.setBigContentTitle(title)
                style.setSummaryText(context.getString(I18nR.string.freeze_ready_notification_text_v2))
                appLabels.forEach { style.addLine(it) }
            })
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openFreezeListPendingIntent(REQUEST_OPEN_LIST))
            .addAction(
                android.R.drawable.ic_lock_idle_lock,
                context.getString(I18nR.string.freeze_widget_freeze_now),
                actionPendingIntent(REQUEST_FREEZE_NOW, ACTION_FREEZE_NOW),
            )
            .addAction(
                android.R.drawable.ic_lock_idle_alarm,
                context.getString(I18nR.string.freeze_ready_action_snooze),
                actionPendingIntent(REQUEST_SNOOZE, ACTION_SNOOZE),
            )
            .addAction(
                android.R.drawable.ic_menu_view,
                context.getString(I18nR.string.freeze_ready_action_open_list),
                openFreezeListPendingIntent(REQUEST_OPEN_LIST_ACTION),
            )
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        // areNotificationsEnabled() covers POST_NOTIFICATIONS on API 33+ and the per-app switch below it
        // (checkSelfPermission(POST_NOTIFICATIONS) reports "denied" on API 26-32 even when notifications work).
        notificationMutex.withLock {
            // A concurrent scan must not repost a ready notification after the user snoozes
            // or turns auto-freeze off while app labels are being loaded.
            if (!settings.autoFreezeEnabled.first() || isSnoozed()) {
                nm.cancel(NOTIFICATION_ID)
            } else if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "freeze_ready"
        private const val NOTIFICATION_ID = 4822
        private const val RESULT_NOTIFICATION_ID = 4824
        private const val RESULT_TIMEOUT_MS = 15L * 60L * 1000L
        private const val PLAY_PAUSE_CHANNEL = "play_update_pause"
        private const val PLAY_PAUSE_NOTIFICATION_ID = 4823
        private const val SNOOZE_PREFS = "auto_freeze_snooze"
        private const val KEY_SNOOZE_UNTIL = "snooze_until_elapsed"
        private const val KEY_SNOOZE_BOOT = "snooze_boot"
        private const val SNOOZE_MS = 60L * 60L * 1000L
        private const val REQUEST_OPEN_LIST = 48220
        private const val REQUEST_FREEZE_NOW = 48221
        private const val REQUEST_SNOOZE = 48222
        private const val REQUEST_RESULT_OPEN = 48223
        private const val REQUEST_SNOOZE_EXPIRED = 48224
        private const val REQUEST_OPEN_LIST_ACTION = 48225
        const val ACTION_FREEZE_NOW = "de.mm20.launcher2.freeze.ACTION_FREEZE_NOW"
        const val ACTION_SNOOZE = "de.mm20.launcher2.freeze.ACTION_SNOOZE_AUTO_FREEZE"
        const val ACTION_SNOOZE_EXPIRED = "de.mm20.launcher2.freeze.ACTION_AUTO_FREEZE_SNOOZE_EXPIRED"
        const val ACTION_PLAY_UPDATE_REFREEZE = "de.mm20.launcher2.freeze.ACTION_PLAY_UPDATE_REFREEZE"
        const val PLAY_UPDATE_PAUSE_MS = 60L * 60L * 1000L
    }
}
