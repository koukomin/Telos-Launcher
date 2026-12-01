package de.mm20.launcher2.freeze

import android.os.Process
import de.mm20.launcher2.ktx.TelosShellEngine
import de.mm20.launcher2.network.api.AppDirectory
import de.mm20.launcher2.network.api.FirewallController

/** Copy Personal freeze / firewall / AppOps / ART policy onto another profile that has the package. */
object ProfilePolicyCopy {
    data class Result(val freeze: Int, val appOps: Int, val art: Int)

    suspend fun copyToUser(
        freezeManager: FreezeManager,
        firewall: FirewallController,
        directory: AppDirectory,
        destUserId: Int,
        destInstalled: Set<String>,
        personalFrozen: Set<String>,
    ): Result {
        val frozen = freezeManager.copyFrozenList(
            Process.myUid() / 100000,
            destUserId,
            destInstalled,
            personalFrozen,
        ).size
        val personalUser = Process.myUid() / 100000
        if (destUserId == personalUser) return Result(frozen, 0, 0)
        var appOps = 0
        var art = 0
        val rules = firewall.appRules.value
        for (pkg in destInstalled) {
            val entry = directory.byPackage(pkg) ?: continue
            if (entry.appId in rules) {
                // Rules are stored per appId and already apply across users of the same package.
            }
            val ops = TelosShellEngine.execResult(
                "cmd appops get --user $personalUser $pkg",
                timeoutMs = 8_000L,
            )
            if (ops.isSuccess && ops.stdout.isNotBlank()) {
                val applied = applyAppOpsDump(ops.stdout, destUserId, pkg)
                if (applied) appOps++
            }
            val compile = TelosShellEngine.execResult(
                "cmd package compile -f -m speed-profile --user $destUserId $pkg",
                timeoutMs = 20_000L,
            )
            if (compile.isSuccess) art++
        }
        return Result(frozen, appOps, art)
    }

    private suspend fun applyAppOpsDump(dump: String, destUserId: Int, pkg: String): Boolean {
        var any = false
        val line = Regex("""(\S+):\s+(\S+)""")
        for (raw in dump.lineSequence()) {
            val match = line.find(raw.trim()) ?: continue
            val op = match.groupValues[1]
            val mode = match.groupValues[2].substringBefore(';').substringBefore('(')
            if (op.isBlank() || mode.isBlank() || op.equals("Uid", true)) continue
            val r = TelosShellEngine.execResult(
                "cmd appops set --user $destUserId $pkg $op $mode",
                timeoutMs = 5_000L,
            )
            if (r.isSuccess) any = true
        }
        return any
    }
}
