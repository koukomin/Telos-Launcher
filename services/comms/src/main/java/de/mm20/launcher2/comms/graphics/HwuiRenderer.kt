package de.mm20.launcher2.comms.graphics

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import de.mm20.launcher2.ktx.PrivilegedShell
import de.mm20.launcher2.ktx.ShizukuProcesses
import de.mm20.launcher2.ktx.TelosShellEngine
import de.mm20.launcher2.preferences.comms.CommsSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/** Writes the system HWUI override. A running process keeps the renderer it initialized with. */
object HwuiRenderer {
    const val MODE_DEFAULT = HwuiOverride.DEFAULT
    const val MODE_VULKAN = HwuiOverride.VULKAN
    const val MODE_OPENGL = HwuiOverride.OPENGL
    const val PROPERTY = HwuiOverride.PROPERTY

    enum class Result { Applied, Unsupported, NoAccess, Unverified }

    data class State(val overrideValue: String?, val supportsVulkan: Boolean, val privileged: Boolean)

    private val changes = Mutex()

    fun adbCommand(mode: String): String = requireNotNull(HwuiOverride.adbCommand(mode))

    suspend fun state(context: Context): State = withContext(Dispatchers.IO) {
        changes.withLock {
            val available = PrivilegedShell.available()
            State(
                overrideValue = if (available) read(HwuiOverride.PROPERTY) else null,
                supportsVulkan = supportsVulkan(context, available),
                privileged = available,
            )
        }
    }

    suspend fun applyAndSave(context: Context, settings: CommsSettings, mode: String): Result = withContext(Dispatchers.IO) {
        changes.withLock {
            applyVerifiedHwuiChange(
                apply = { applyLocked(context, mode) },
                save = { settings.setHwuiRendererAndWait(mode) },
            )
        }
    }

    suspend fun restoreSaved(context: Context, settings: CommsSettings): Unit = withContext(Dispatchers.IO) {
        changes.withLock {
            val saved = settings.snapshot.first()
            if (saved.hwuiRestoreOnBoot && saved.hwuiRenderer != MODE_DEFAULT) {
                applyLocked(context, saved.hwuiRenderer)
            }
        }
    }

    /** Process lifetime retry when the ColorOS boot sequence delivers Shizuku later than the app. */
    suspend fun restoreWhenAvailable(context: Context, settings: CommsSettings) {
        callbackFlow<Unit> {
            val binder = Shizuku.OnBinderReceivedListener { trySend(Unit) }
            val permission = Shizuku.OnRequestPermissionResultListener { _, result ->
                if (result == PackageManager.PERMISSION_GRANTED) trySend(Unit)
            }
            Shizuku.addBinderReceivedListenerSticky(binder)
            Shizuku.addRequestPermissionResultListener(permission)
            trySend(Unit)
            awaitClose {
                Shizuku.removeBinderReceivedListener(binder)
                Shizuku.removeRequestPermissionResultListener(permission)
            }
        }.conflate().collect {
            try {
                restoreSaved(context, settings)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Log.w("HwuiRenderer", "Could not restore the saved override")
            }
        }
    }

    private suspend fun supportsVulkan(context: Context, canReadPlatform: Boolean): Boolean {
        val pm = context.packageManager
        val advertised = runCatching {
            pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION) ||
                pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
        }.getOrDefault(false)
        return advertised || canReadPlatform && HwuiOverride.supportsVulkan(false, read(HwuiOverride.PLATFORM_DEFAULT))
    }

    private suspend fun applyLocked(context: Context, mode: String): Result {
        val value = HwuiOverride.propertyValue(mode) ?: return Result.Unsupported
        if (!PrivilegedShell.available()) return Result.NoAccess
        if (mode == MODE_VULKAN && !supportsVulkan(context, canReadPlatform = true)) return Result.Unsupported

        var verifyWithRoot = false
        val verified = writeVerifiedHwuiOverride(
            value = value,
            read = {
                if (verifyWithRoot) {
                    TelosShellEngine.execRootResult("getprop ${HwuiOverride.PROPERTY}", timeoutMs = 5_000)
                        .takeIf { it.isSuccess }?.stdout?.trim()
                } else read(HwuiOverride.PROPERTY)
            },
            writers = listOf(
                { ShizukuProcesses.setSystemProperty(HwuiOverride.PROPERTY, it) },
                { PrivilegedShell.run("setprop ${HwuiOverride.PROPERTY} ${shellArg(it)}")?.exitCode == 0 },
                { desired ->
                    if (!PrivilegedShell.rootAvailable()) false
                    else {
                        val command = if (desired.isEmpty()) "resetprop --delete ${HwuiOverride.PROPERTY}"
                        else "resetprop -n ${HwuiOverride.PROPERTY} ${shellArg(desired)}"
                        TelosShellEngine.execRootResult(command, timeoutMs = 5_000).isSuccess.also {
                            verifyWithRoot = it
                        }
                    }
                },
            ),
        )
        if (!verified) Log.w("HwuiRenderer", "Could not verify the Android HWUI override")
        return if (verified) Result.Applied else Result.Unverified
    }

    private suspend fun read(property: String): String? =
        // A successful shell read may be empty. A failed read is unknown, never "System default".
        ShizukuProcesses.getSystemProperty(property)?.trim()
            ?: PrivilegedShell.run("getprop $property")?.takeIf { it.exitCode == 0 }?.output?.trim()

    private fun shellArg(value: String): String = if (value.isEmpty()) "\"\"" else value
}
