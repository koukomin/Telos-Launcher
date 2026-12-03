package de.mm20.launcher2.appmanagement.shizuku

import android.util.Log
import de.mm20.launcher2.ktx.TelosShellEngine

/**
 * Shizuku+ SU Bridge (Root Compatibility Hub):
 * Allows non-rooted apps that rely on root access (`su` subshell calls)
 * to execute shell commands via Telos Shizuku+.
 */
object TelosSuBridge {
    private const val TAG = "TelosSuBridge"

    /** Executes a `su` command via Shizuku shell engine */
    suspend fun execSuCommand(command: String, timeoutMs: Long = 30_000L): String {
        Log.i(TAG, "Executing SU bridge command via Shizuku: $command")
        val result = TelosShellEngine.execResult(command, timeoutMs = timeoutMs)
        return result.stdout
    }
}
