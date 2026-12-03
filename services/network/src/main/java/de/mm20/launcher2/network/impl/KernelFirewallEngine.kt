package de.mm20.launcher2.network.impl

import android.util.Log
import de.mm20.launcher2.ktx.TelosShellEngine

/**
 * ShizuWall-style Zero-VPN OS Kernel Firewall Engine:
 * Uses Android 11+ `cmd connectivity set-package-networking-enabled` (chain3) via Shizuku or Root.
 * Blocks package network access at the OS Kernel level with 0% battery drain and zero VPN overhead!
 */
object KernelFirewallEngine {
    private const val TAG = "KernelFirewallEngine"

    suspend fun setChainEnabled(enabled: Boolean): Boolean {
        return runCatching {
            val cmd = "cmd connectivity set-chain3-enabled $enabled"
            val res = TelosShellEngine.execResult(cmd, timeoutMs = 5000L)
            Log.i(TAG, "Chain3 enabled=$enabled: ${res.stdout}")
            res.isSuccess
        }.getOrDefault(false)
    }

    suspend fun blockPackage(packageName: String): Boolean {
        if (packageName == "") return false
        setChainEnabled(true)
        return runCatching {
            val cmd = "cmd connectivity set-package-networking-enabled false $packageName"
            val res = TelosShellEngine.execResult(cmd, timeoutMs = 5000L)
            Log.i(TAG, "Blocked package networking $packageName: ${res.stdout}")
            res.isSuccess
        }.getOrDefault(false)
    }

    suspend fun unblockPackage(packageName: String): Boolean {
        if (packageName == "") return false
        return runCatching {
            val cmd = "cmd connectivity set-package-networking-enabled true $packageName"
            val res = TelosShellEngine.execResult(cmd, timeoutMs = 5000L)
            Log.i(TAG, "Unblocked package networking $packageName: ${res.stdout}")
            res.isSuccess
        }.getOrDefault(false)
    }

    suspend fun blockApp(uid: Int, packageName: String = ""): Boolean {
        if (packageName != "") return blockPackage(packageName)
        if (uid <= 0) return false
        return runCatching {
            TelosShellEngine.execResult("iptables -A OUTPUT -m owner --uid-owner $uid -j DROP", timeoutMs = 5000L)
            TelosShellEngine.execResult("ip6tables -A OUTPUT -m owner --uid-owner $uid -j DROP", timeoutMs = 5000L)
            Log.i(TAG, "Blocked app UID $uid in iptables")
            true
        }.getOrDefault(false)
    }

    suspend fun unblockApp(uid: Int, packageName: String = ""): Boolean {
        if (packageName != "") return unblockPackage(packageName)
        if (uid <= 0) return false
        return runCatching {
            TelosShellEngine.execResult("iptables -D OUTPUT -m owner --uid-owner $uid -j DROP", timeoutMs = 5000L)
            TelosShellEngine.execResult("ip6tables -D OUTPUT -m owner --uid-owner $uid -j DROP", timeoutMs = 5000L)
            Log.i(TAG, "Unblocked app UID $uid in iptables")
            true
        }.getOrDefault(false)
    }

    suspend fun flush(): Boolean {
        return runCatching {
            setChainEnabled(false)
            TelosShellEngine.execResult("iptables -F OUTPUT", timeoutMs = 5000L)
            TelosShellEngine.execResult("ip6tables -F OUTPUT", timeoutMs = 5000L)
            true
        }.getOrDefault(false)
    }
}
