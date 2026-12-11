package de.mm20.launcher2.appmanagement.tweaks

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.Display
import de.mm20.launcher2.ktx.PrivilegedShell

object DeviceTweaks {
    suspend fun probe(context: Context, canReadPrivileged: Boolean): DeviceTweakSnapshot {
        val pm = context.packageManager
        fun hasFeature(feature: String) = runCatching { pm.hasSystemFeature(feature) }.getOrDefault(false)
        // These granular feature flags are available from Android 14. Older devices advertise telephony as a unit.
        val hasData = hasFeature(
            if (Build.VERSION.SDK_INT >= 34) PackageManager.FEATURE_TELEPHONY_DATA else PackageManager.FEATURE_TELEPHONY
        )
        val hasCalling = hasFeature(
            if (Build.VERSION.SDK_INT >= 34) PackageManager.FEATURE_TELEPHONY_CALLING else PackageManager.FEATURE_TELEPHONY
        )
        val hardware = DeviceTweakHardware(
            refreshRates = runCatching {
                context.getSystemService(DisplayManager::class.java)
                    ?.getDisplay(Display.DEFAULT_DISPLAY)?.supportedModes.orEmpty().map { it.refreshRate }
            }.getOrDefault(emptyList()),
            alwaysOnDisplay = frameworkBoolean(context, "config_dozeAlwaysOnDisplayAvailable") &&
                !frameworkString(context, "config_dozeComponent").isNullOrBlank(),
            legacySafeVolume = Build.VERSION.SDK_INT < 34 && frameworkBoolean(context, "config_safe_media_volume_enabled"),
            callVibration = hasCalling && runCatching {
                val vibrator = if (Build.VERSION.SDK_INT >= 31) {
                    context.getSystemService(VibratorManager::class.java)?.defaultVibrator
                } else {
                    context.getSystemService(Vibrator::class.java)
                }
                vibrator?.hasVibrator() == true
            }.getOrDefault(false),
            mobileData = hasData,
        )
        return probeTweaks(hardware) { tweak ->
            val resolver = context.contentResolver
            val value = runCatching {
                when (tweak.table) {
                    "global" -> Settings.Global.getString(resolver, tweak.key)
                    "secure" -> Settings.Secure.getString(resolver, tweak.key)
                    else -> Settings.System.getString(resolver, tweak.key)
                }
            }.getOrNull()
            value ?: if (canReadPrivileged) {
                PrivilegedShell.run(tweak.readCommand)?.takeIf { it.exitCode == 0 }?.output
            } else null
        }
    }

    suspend fun set(tweak: DeviceTweak, enabled: Boolean): Boolean =
        PrivilegedShell.run(tweak.writeCommand(enabled))?.exitCode == 0

    @Suppress("DiscouragedApi")
    private fun frameworkBoolean(context: Context, name: String): Boolean = runCatching {
        val res = context.resources
        val id = res.getIdentifier(name, "bool", "android")
        id != 0 && res.getBoolean(id)
    }.getOrDefault(false)

    @Suppress("DiscouragedApi")
    private fun frameworkString(context: Context, name: String): String? = runCatching {
        val res = context.resources
        val id = res.getIdentifier(name, "string", "android")
        if (id != 0) res.getString(id) else null
    }.getOrNull()
}
