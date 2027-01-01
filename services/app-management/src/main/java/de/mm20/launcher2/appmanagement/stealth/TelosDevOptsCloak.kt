package de.mm20.launcher2.appmanagement.stealth

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import android.util.Log
import de.mm20.launcher2.coroutines.TelosDispatchers
import de.mm20.launcher2.security.AppLaunchGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Device-wide debugging settings are changed only for an explicitly selected app or an
 * explicit permanent-mode action. No startup grant, shell fallback, background Shizuku
 * disable, or stale broad Developer Options snapshot is applied by this feature.
 */
object TelosDevOptsCloak {
    private const val TAG = "TelosDevOptsCloak"
    private const val PREFS = "telos_stealth_cloak"
    private const val KEY_PERMANENT = "permanent_stealth"
    private const val KEY_PERMANENT_EXPLICIT_SAFE = "permanent_explicit_safe"
    private const val KEY_SAVED_DEV = "saved_development_settings"
    private const val KEY_SAVED_ADB = "saved_adb_enabled"
    private const val KEY_SAVED_WIFI = "saved_adb_wifi_enabled"
    private const val KEY_CLOAKED = "currently_cloaked"
    private const val KEY_SNAPSHOT_VERSION = "owned_debug_flags_version"
    private const val KEY_VERIFIED = "owned_debug_flags_verified"
    private const val KEY_REVIEW = "debug_flags_manual_review"
    private const val SNAPSHOT_VERSION = 2
    private const val WIFI_ADB = "adb_wifi_enabled"

    private val lock = Any()
    // An automatic home-resume restore is allowed only for a transaction started in this
    // process. A process restart or interrupted write requires explicit review.
    private var liveOwner = false
    private val scope = CoroutineScope(SupervisorJob() + TelosDispatchers.Disk)

    private val _status = MutableStateFlow(CloakStatus())
    val status: StateFlow<CloakStatus> = _status.asStateFlow()

    data class CloakStatus(
        val writeSecureSettings: Boolean = false,
        val developmentEnabled: Int = -1,
        val adbEnabled: Int = -1,
        val adbWifiEnabled: Int = -1,
        val permanent: Boolean = false,
        val restorationPending: Boolean = false,
        val canRestoreRecordedValues: Boolean = false,
        val mode: TelosPrivilegedDaemon.Mode = TelosPrivilegedDaemon.Mode.None,
        val externalShizukuInstalled: Boolean = false,
    )

    fun start(context: Context) {
        val app = context.applicationContext
        TelosPrivilegedDaemon.warmup(app)
        TelosStealthBlacklist.start(app)
        AppLaunchGate.preLaunch = { ctx, pkg ->
            cloakIfNeeded(ctx, pkg)
            de.mm20.launcher2.appmanagement.clipboard.TelosClipboardShield.onPreLaunch(ctx, pkg)
            de.mm20.launcher2.appmanagement.hardware.TelosContextHardwareEngine.onPreLaunch(ctx, pkg)
        }
        AppLaunchGate.onHomeResumed = { ctx ->
            restoreIfNeeded(ctx)
            de.mm20.launcher2.appmanagement.clipboard.TelosClipboardShield.onHomeResumed(ctx)
            de.mm20.launcher2.appmanagement.hardware.TelosContextHardwareEngine.onHomeResumed(ctx)
        }
        de.mm20.launcher2.appmanagement.clipboard.TelosClipboardShield.start(app)
        de.mm20.launcher2.appmanagement.hardware.TelosContextHardwareEngine.start(app)
        scope.launch {
            synchronized(lock) {
                val p = prefs(app)
                // Old records used default-on/default-off fallbacks and an unrelated broad
                // snapshot. Do not treat them as known prior values or automatically replay them.
                if (p.getBoolean(KEY_CLOAKED, false) && savedFlags(p) == null) {
                    p.edit().putBoolean(KEY_CLOAKED, false)
                        .putBoolean(KEY_REVIEW, true).apply()
                }
                if (isPermanent(app) && !p.getBoolean(KEY_PERMANENT_EXPLICIT_SAFE, false) &&
                    !p.getBoolean(KEY_CLOAKED, false)
                ) {
                    p.edit().putBoolean(KEY_REVIEW, true).apply()
                }
                refreshStatusSync(app)
            }
        }
    }

    fun isPermanent(context: Context) = prefs(context).getBoolean(KEY_PERMANENT, false)

    fun setPermanent(context: Context, enabled: Boolean) = synchronized(lock) {
        val app = context.applicationContext
        val p = prefs(app)
        if (enabled) {
            // Do not claim permanent mode is active if we couldn't verify the action.
            val applied = applyHidden(app)
            p.edit().putBoolean(KEY_PERMANENT, applied)
                .putBoolean(KEY_PERMANENT_EXPLICIT_SAFE, applied).apply()
        } else {
            p.edit().putBoolean(KEY_PERMANENT, false)
                .putBoolean(KEY_PERMANENT_EXPLICIT_SAFE, false).apply()
            restoreOwned(app, explicit = true)
        }
        refreshStatusSync(app)
    }

    private fun cloakIfNeeded(context: Context, packageName: String) = synchronized(lock) {
        val app = context.applicationContext
        if (!TelosStealthBlacklist.isProtected(app, packageName)) return@synchronized
        // A permanent choice is made in Settings; don't re-apply it at every app launch.
        if (isPermanent(app)) return@synchronized
        applyHidden(app)
        refreshStatusSync(app)
    }

    fun restoreIfNeeded(context: Context) = synchronized(lock) {
        val app = context.applicationContext
        if (!isPermanent(app)) restoreOwned(app, explicit = false)
        refreshStatusSync(app)
    }

    /** Explicit recovery action from settings. Never restore an unverified legacy record. */
    fun restoreRecordedValues(context: Context) = synchronized(lock) {
        val app = context.applicationContext
        prefs(app).edit().putBoolean(KEY_PERMANENT, false)
            .putBoolean(KEY_PERMANENT_EXPLICIT_SAFE, false).apply()
        restoreOwned(app, explicit = true)
        refreshStatusSync(app)
    }

    /** Explicitly discard an unresolved record without enabling or disabling any Android setting. */
    fun forgetUnresolvedState(context: Context) = synchronized(lock) {
        val app = context.applicationContext
        val p = prefs(app)
        if (!p.getBoolean(KEY_REVIEW, false) && liveOwner) return@synchronized
        liveOwner = false
        p.edit()
            .putBoolean(KEY_PERMANENT, false)
            .putBoolean(KEY_PERMANENT_EXPLICIT_SAFE, false)
            .putBoolean(KEY_CLOAKED, false)
            .putBoolean(KEY_VERIFIED, false)
            .putBoolean(KEY_REVIEW, false)
            .remove(KEY_SAVED_DEV)
            .remove(KEY_SAVED_ADB)
            .remove(KEY_SAVED_WIFI)
            .remove(KEY_SNAPSHOT_VERSION)
            .apply()
        refreshStatusSync(app)
    }

    fun refreshStatus(context: Context) = synchronized(lock) {
        refreshStatusSync(context.applicationContext)
    }

    private fun applyHidden(context: Context): Boolean {
        val p = prefs(context)
        val current = readFlags(context)
        if (p.getBoolean(KEY_CLOAKED, false)) {
            // Never capture over an unresolved prior operation or re-apply after a manual change.
            return liveOwner && p.getBoolean(KEY_VERIFIED, false) && current.allOff
        }
        if (!current.known || !TelosPrivilegedDaemon.hasWriteSecureSettings(context)) {
            p.edit().putBoolean(KEY_REVIEW, true).apply()
            return false
        }
        // Already off: no owned changes and no reason to invent a restore record.
        if (current.allOff) return true
        // Synchronously persist the actual observed state BEFORE any write.
        if (!p.edit()
                .putInt(KEY_SNAPSHOT_VERSION, SNAPSHOT_VERSION)
                .putInt(KEY_SAVED_DEV, current.development)
                .putInt(KEY_SAVED_ADB, current.usb)
                .putInt(KEY_SAVED_WIFI, current.wireless)
                .putBoolean(KEY_CLOAKED, true)
                .putBoolean(KEY_VERIFIED, false)
                .putBoolean(KEY_REVIEW, true)
                .commit()
        ) return false

        val applied = writeFlags(context, DebugFlagState(0, 0, 0))
        liveOwner = applied && p.edit()
            .putBoolean(KEY_VERIFIED, true)
            .putBoolean(KEY_REVIEW, false)
            .commit()
        return liveOwner
    }

    private fun restoreOwned(context: Context, explicit: Boolean) {
        val p = prefs(context)
        if (!p.getBoolean(KEY_CLOAKED, false)) return
        val current = readFlags(context)
        val saved = savedFlags(p)
        if (!canRestoreOwnedFlags(saved, current, p.getBoolean(KEY_VERIFIED, false), liveOwner, explicit) ||
            !TelosPrivilegedDaemon.hasWriteSecureSettings(context)
        ) {
            liveOwner = false
            val edit = p.edit().putBoolean(KEY_REVIEW, true)
            // Once a different or unknown state was observed, don't later mistake a
            // manually returned zero for a zero we still own.
            if (!current.allOff) edit.putBoolean(KEY_VERIFIED, false)
            edit.apply()
            return
        }

        // If a write is interrupted, no later automatic retry may enable a flag. Keep the
        // recorded values and report the incomplete operation rather than guessing.
        if (!p.edit().putBoolean(KEY_VERIFIED, false).putBoolean(KEY_REVIEW, true).commit()) return
        liveOwner = false
        if (saved != null && writeFlags(context, saved)) {
            p.edit()
                .putBoolean(KEY_CLOAKED, false)
                .putBoolean(KEY_REVIEW, false)
                .remove(KEY_SAVED_DEV)
                .remove(KEY_SAVED_ADB)
                .remove(KEY_SAVED_WIFI)
                .remove(KEY_SNAPSHOT_VERSION)
                .apply()
        }
    }

    private fun savedFlags(p: SharedPreferences): DebugFlagState? {
        if (p.getInt(KEY_SNAPSHOT_VERSION, -1) != SNAPSHOT_VERSION) return null
        return DebugFlagState(
            p.getInt(KEY_SAVED_DEV, -1),
            p.getInt(KEY_SAVED_ADB, -1),
            p.getInt(KEY_SAVED_WIFI, -1),
        ).takeIf { it.known }
    }

    /**
     * Only use an already granted Settings API. No asynchronous privileged commands,
     * permission grants or retries. Setting one flag may affect another on OEM devices,
     * so read back the complete state before recording any success.
     */
    private fun writeFlags(context: Context, desired: DebugFlagState): Boolean {
        if (!desired.known || !TelosPrivilegedDaemon.hasWriteSecureSettings(context)) return false
        val values = listOf(
            Settings.Global.DEVELOPMENT_SETTINGS_ENABLED to desired.development,
            Settings.Global.ADB_ENABLED to desired.usb,
            WIFI_ADB to desired.wireless,
        )
        for ((key, value) in values) {
            val current = readGlobal(context, key)
            if (current != 0 && current != 1) return false
            if (current == value) continue
            val written = runCatching { Settings.Global.putInt(context.contentResolver, key, value) }
                .onFailure { Log.w(TAG, "Settings write failed for $key", it) }
                .getOrDefault(false)
            if (!written) return false
        }
        return readFlags(context) == desired
    }

    private fun refreshStatusSync(context: Context) {
        val p = prefs(context)
        val current = readFlags(context)
        val owned = p.getBoolean(KEY_CLOAKED, false)
        var verified = p.getBoolean(KEY_VERIFIED, false)
        if (owned && verified && !current.allOff) {
            // Any observed external change relinquishes ownership permanently.
            verified = false
            liveOwner = false
            p.edit().putBoolean(KEY_VERIFIED, false).putBoolean(KEY_REVIEW, true).apply()
        }
        val hasGrant = TelosPrivilegedDaemon.hasWriteSecureSettings(context)
        _status.value = CloakStatus(
            writeSecureSettings = hasGrant,
            developmentEnabled = current.development,
            adbEnabled = current.usb,
            adbWifiEnabled = current.wireless,
            permanent = isPermanent(context),
            restorationPending = p.getBoolean(KEY_REVIEW, false) ||
                (owned && (!liveOwner || !verified || !current.allOff)),
            canRestoreRecordedValues = owned && hasGrant &&
                canRestoreOwnedFlags(savedFlags(p), current, verified, liveOwner, explicitRestore = true),
            mode = TelosPrivilegedDaemon.currentMode(context),
            externalShizukuInstalled = TelosPrivilegedDaemon.isExternalShizukuInstalled(context),
        )
    }

    private fun readFlags(context: Context) = DebugFlagState(
        readGlobal(context, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED),
        readGlobal(context, Settings.Global.ADB_ENABLED),
        readGlobal(context, WIFI_ADB),
    )

    private fun readGlobal(context: Context, name: String): Int =
        runCatching { Settings.Global.getInt(context.contentResolver, name) }
            .getOrDefault(-1).takeIf { it == 0 || it == 1 } ?: -1

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
