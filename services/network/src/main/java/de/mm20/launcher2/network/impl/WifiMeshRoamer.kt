package de.mm20.launcher2.network.impl

import android.util.Log
import de.mm20.launcher2.ktx.TelosShellEngine

/**
 * Quintz-style Wi-Fi Band Steering, BSSID Pinning, & Mesh Roaming Controller:
 * Enables forcing 5 GHz / 6 GHz band preference, pinning specific BSSIDs,
 * and triggering instant fast-roam transitions via Shizuku/Root!
 */
object WifiMeshRoamer {
    private const val TAG = "WifiMeshRoamer"

    enum class BandPreference { Auto, Prefer5GHz, Prefer6GHz, Prefer2GHz }

    suspend fun setBandPreference(preference: BandPreference): Boolean {
        val bandArg = when (preference) {
            BandPreference.Prefer5GHz -> "5ghz"
            BandPreference.Prefer6GHz -> "6ghz"
            BandPreference.Prefer2GHz -> "2ghz"
            BandPreference.Auto -> "auto"
        }
        return runCatching {
            val cmd = "cmd wifi set-band-preference $bandArg"
            val res = TelosShellEngine.execResult(cmd, timeoutMs = 5000L)
            Log.i(TAG, "Set Wi-Fi band preference to $bandArg: ${res.stdout}")
            res.isSuccess
        }.getOrDefault(false)
    }

    suspend fun pinBssid(ssid: String, bssid: String): Boolean {
        if (ssid == "" || bssid == "") return false
        return runCatching {
            val cmd = "cmd wifi connect-network \"$ssid\" -b $bssid"
            val res = TelosShellEngine.execResult(cmd, timeoutMs = 5000L)
            Log.i(TAG, "Pinned BSSID $bssid for SSID $ssid: ${res.stdout}")
            res.isSuccess
        }.getOrDefault(false)
    }

    suspend fun triggerRoam(targetBssid: String): Boolean {
        if (targetBssid == "") return false
        return runCatching {
            val res1 = TelosShellEngine.execResult("wpa_cli -i wlan0 roam $targetBssid", timeoutMs = 5000L)
            val res2 = TelosShellEngine.execResult("cmd wifi connect-network -b $targetBssid", timeoutMs = 5000L)
            Log.i(TAG, "Triggered fast Wi-Fi roam to BSSID $targetBssid")
            res1.isSuccess || res2.isSuccess
        }.getOrDefault(false)
    }
}
