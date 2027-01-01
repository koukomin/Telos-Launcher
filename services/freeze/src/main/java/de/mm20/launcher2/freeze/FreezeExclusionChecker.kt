package de.mm20.launcher2.freeze

import android.app.AlarmManager
import android.app.Notification
import android.app.UiModeManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.VpnService
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.content.res.Configuration
import android.media.AudioManager
import android.net.TrafficStats
import androidx.core.content.getSystemService
import de.mm20.launcher2.notifications.NotificationRepository
import de.mm20.launcher2.preferences.FreezeExclusionStrictness
import de.mm20.launcher2.preferences.freeze.FreezeSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Decides whether a freeze candidate must be left alone right now. Checked before every
 * auto-freeze trigger (screen-off, idle, battery saver) so none of them can bypass it.
 *
 * A per-app "never freeze" override ([FreezeSettings.neverFreezeApps]) always wins, regardless
 * of profile. Of the five rules below, only rule 3 (active media session) is ever affected by
 * [FreezeExclusionStrictness] - [FreezeProfile.UltraAggressive][de.mm20.launcher2.preferences.FreezeProfile]
 * is the only profile that relaxes it. Rules 2, 4, and 5 are always enforced, for every
 * profile. Foreground exclusion is separately configurable and off by default.
 */
internal class FreezeExclusionChecker(
    private val context: Context,
    private val notificationRepository: NotificationRepository,
    private val usageStatsProvider: AppUsageStatsProvider,
    private val settings: FreezeSettings,
    private val profileManager: FreezeProfileManager,
) {
    private val criticalGuard = FreezeCriticalPackageGuard(context, notificationRepository)

    @Volatile
    var pinnedScreenOffPackage: String? = null

    suspend fun isExcluded(packageName: String, confirmedTaskRemoval: Boolean = false): Boolean =
        isExcludedBeforeNetworkSample(packageName, confirmedTaskRemoval) ||
            (settings.excludeNetwork.first() && packageName in networkActivePackages(listOf(packageName)))

    /** Sample all remaining candidate UIDs together instead of 500ms per candidate. */
    suspend fun excludedPackages(packages: Collection<String>): Set<String> {
        val excluded = criticalGuard.excludedPackages(packages).toMutableSet()
        excluded += (packages - excluded).filter { isExcludedBeforeNetworkSample(it, false, checkCritical = false) }
        if (settings.excludeNetwork.first()) excluded += networkActivePackages(packages - excluded)
        return excluded
    }

    private suspend fun isExcludedBeforeNetworkSample(packageName: String, confirmedTaskRemoval: Boolean, checkCritical: Boolean = true): Boolean {
        // Critical/default-role packages are never auto-frozen, even if the user (or an import
        // of already-frozen apps) put them on the candidate list: freezing the default
        // launcher/IME/dialer/SMS/browser, the active VPN or the next alarm's app breaks the
        // device in ways the freeze list cannot undo from a lock screen.
        if (checkCritical && packageName in criticalGuard.excludedPackages(listOf(packageName))) return true
        if (settings.neverFreezeApps.first().contains(packageName)) return true // per-app override
        if (isAndroidAutoActive()) return true

        val notifications = notificationRepository.notifications.first()
            .filter { it.packageName == packageName && !it.isGroupSummary }

        val candidates = settings.candidates.first()
        val isExplicitCandidate = candidates.contains(packageName)

        // Rule 2 & 4: skip if app has an ongoing notification or foreground service (unless explicitly added to candidates)
        if (!isExplicitCandidate && notifications.any { it.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_NO_CLEAR or Notification.FLAG_FOREGROUND_SERVICE) != 0 }) {
            return true
        }

        // Rule 3: active media session. Only strictness that's ever relaxed.
        val strictness = profileManager.resolvedSettings.first().exclusionStrictness
        if (strictness == FreezeExclusionStrictness.Strict &&
            notifications.any { it.mediaSessionToken != null }
        ) return true
        
        // Active Navigation Guard
        if (notifications.any { it.flags and android.app.Notification.FLAG_FOREGROUND_SERVICE != 0 && it.category == android.app.Notification.CATEGORY_NAVIGATION }) return true

        if (!confirmedTaskRemoval && settings.excludeForeground.first() && isForeground(packageName)) return true // optional rule 1
        // Screen-off clears usage "foreground"; only skip the pinned foreground app if screen is still interactive/on.
        val powerManager = context.getSystemService<android.os.PowerManager>()
        val screenOn = powerManager?.isInteractive != false
        if (!confirmedTaskRemoval && screenOn && pinnedScreenOffPackage == packageName) return true

        if (settings.excludeMusic.first() && isMusicActive()) return true
        // TrafficStats hides other apps' UID counters on newer Android versions. A visible
        // ongoing download/progress notification is still an independent signal when network
        // exclusion is enabled.
        if (settings.excludeNetwork.first() && notifications.any {
                it.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0 &&
                    (it.category == Notification.CATEGORY_PROGRESS || it.progress != null ||
                        it.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false))
            }) return true

        return false
    }

    private fun isMusicActive(): Boolean {
        return try {
            val audioManager = context.getSystemService<AudioManager>() ?: return false
            audioManager.isMusicActive
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun networkActivePackages(packages: Collection<String>): Set<String> {
        val threshold = settings.networkThresholdKb.first() * 1024L
        if (threshold <= 0) return emptySet()
        data class Sample(val uid: Int, val rx: Long, val tx: Long)
        val before = packages.mapNotNull { packageName ->
            val uid = runCatching { context.packageManager.getPackageUid(packageName, 0) }.getOrNull()
                ?: return@mapNotNull null
            val rx = TrafficStats.getUidRxBytes(uid)
            val tx = TrafficStats.getUidTxBytes(uid)
            if (rx < 0 || tx < 0) null else packageName to Sample(uid, rx, tx)
        }
        if (before.isEmpty()) return emptySet()
        delay(500)
        return before.mapNotNullTo(linkedSetOf()) { (packageName, sample) ->
            // UID can change if the package is replaced while sampling.
            val sameUid = runCatching { context.packageManager.getPackageUid(packageName, 0) == sample.uid }
                .getOrDefault(false)
            val rx = TrafficStats.getUidRxBytes(sample.uid)
            val tx = TrafficStats.getUidTxBytes(sample.uid)
            if (sameUid && rx >= sample.rx && tx >= sample.tx &&
                (rx - sample.rx) + (tx - sample.tx) > threshold / 2) packageName else null
        }
    }

    /**
     * Rule 1. Silently returns false (i.e. doesn't block freezing) if Usage Access hasn't been
     * granted, rather than treating "unknown" as "assume foreground" - otherwise auto-freeze
     * would silently do nothing at all for users who never grant that permission.
     */
    private fun isForeground(packageName: String): Boolean {
        val current = usageStatsProvider.currentForegroundPackage()
        if (current == packageName) return true
        return current == null && usageStatsProvider.lastForegroundPackage() == packageName
    }

    /** Rule 5 (partial): device-wide, not per-package. */
    private fun isAndroidAutoActive(): Boolean {
        val uiModeManager = context.getSystemService<UiModeManager>() ?: return false
        return uiModeManager.currentModeType == Configuration.UI_MODE_TYPE_CAR
    }
}

/** The dynamic critical-role guard is shared by the controller and the final background
 * freeze boundary, including configured companion restoration. Manual app management
 * keeps its existing separate policy. A visible VPN with an ambiguous owner is protected
 * conservatively without hidden APIs. */
internal class FreezeCriticalPackageGuard(
    private val context: Context,
    private val notificationRepository: NotificationRepository,
) {
    suspend fun excludedPackages(packages: Collection<String>): Set<String> {
        if (packages.isEmpty()) return emptySet()
        if (isCallActive()) return packages.toSet()
        val defaults = criticalPackages()
        // The owner of a currently ringing/in-progress alarm may no longer be the next
        // scheduled AlarmClockInfo owner. Preserve its ongoing notification independently.
        val activeCritical = notificationRepository.notifications.first().filter {
            !it.isGroupSummary &&
                it.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0 &&
                (it.category == Notification.CATEGORY_CALL || it.category == Notification.CATEGORY_ALARM ||
                    it.category == Notification.CATEGORY_NAVIGATION)
        }.mapTo(linkedSetOf()) { it.packageName }
        return packages.filterTo(linkedSetOf()) { it in defaults || it in activeCritical || isPotentialActiveVpn(it) }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun isCallActive(): Boolean {
        // A missing READ_PHONE_STATE permission must not suppress the independent audio-mode signal.
        if (runCatching { context.getSystemService<TelecomManager>()?.isInCall == true }.getOrDefault(false)) return true
        return runCatching {
            val am = context.getSystemService<AudioManager>()
            am?.mode == AudioManager.MODE_IN_CALL || am?.mode == AudioManager.MODE_IN_COMMUNICATION
        }.getOrDefault(false)
    }


    /**
     * Resolve current defaults using public SDK APIs. Do not cache role holders across an
     * automatic freeze: a newly selected dialer, keyboard or alarm owner must be protected.
     */
    private fun criticalPackages(): Set<String> {
        val critical = mutableSetOf(
            "android", "com.android.systemui", "com.android.settings", "com.android.keyguard",
            "com.android.server.telecom", "com.android.phone", "com.google.android.gms",
            "com.android.vending", "moe.shizuku.privileged.api", "io.github.muntashirakon.dhizuku",
            "com.android.packageinstaller", "com.google.android.packageinstaller",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            context.packageName,
        )
        runCatching {
            context.packageManager.resolveActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY,
            )?.activityInfo?.packageName?.let { critical += it }
        }
        runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.let { ComponentName.unflattenFromString(it)?.packageName }?.let { critical += it }
        }
        runCatching { context.getSystemService<TelecomManager>()?.defaultDialerPackage?.let { critical += it } }
        runCatching { Telephony.Sms.getDefaultSmsPackage(context)?.let { critical += it } }
        // Resolving a generic web intent identifies the selected default, not every browser.
        // RoleManager.getRoleHolders is a system API unavailable to an ordinary launcher.
        runCatching {
            val web = Uri.Builder().scheme("https").authority("example.invalid").build()
            context.packageManager.resolveActivity(
                Intent(Intent.ACTION_VIEW, web).addCategory(Intent.CATEGORY_BROWSABLE),
                PackageManager.MATCH_DEFAULT_ONLY,
            )?.activityInfo?.packageName?.let { critical += it }
        }
        runCatching {
            context.getSystemService<AlarmManager>()?.nextAlarmClock?.showIntent?.creatorPackage
                ?.let { critical += it }
        }
        return critical
    }

    /**
     * Android does not expose another app's active VPN owner to ordinary callers. While a
     * VPN is visible, conservatively exempt candidates declaring a VPN service rather than
     * guessing the owner or relying on a hidden transport-info API.
     */
    private fun isPotentialActiveVpn(packageName: String): Boolean {
        val declaresVpn = runCatching {
            context.packageManager.queryIntentServices(
                Intent(VpnService.SERVICE_INTERFACE).setPackage(packageName),
                PackageManager.MATCH_DISABLED_COMPONENTS,
            ).isNotEmpty()
        }.getOrElse { return true }
        if (!declaresVpn) return false
        return runCatching {
            val cm = context.getSystemService<ConnectivityManager>() ?: return true
            @Suppress("DEPRECATION")
            cm.allNetworks.any { network ->
                cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
        }.getOrDefault(true)
    }
}
