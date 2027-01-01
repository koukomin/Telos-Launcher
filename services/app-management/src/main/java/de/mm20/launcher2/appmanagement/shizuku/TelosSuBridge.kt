package de.mm20.launcher2.appmanagement.shizuku

import de.mm20.launcher2.ktx.TelosShellEngine

/**
 * Privileged-shell bridge for callers that used to shell out to `su`.
 *
 * This is not root by itself: [TelosShellEngine] runs as Shizuku's shell
 * uid (2000) when Shizuku is available and only falls back to a real `su`
 * process when one is granted. Callers must not assume uid 0.
 */
object TelosSuBridge {

    /**
     * Executes [command] via the privileged shell engine and returns stdout.
     *
     * INVARIANT: the command is never logged; it may contain tokens, paths
     * or other user data and logcat is readable by other privileged tools.
     */
    suspend fun execSuCommand(command: String, timeoutMs: Long = 30_000L): String {
        val result = TelosShellEngine.execResult(command, timeoutMs = timeoutMs)
        return result.stdout
    }
}
