package de.mm20.launcher2.appmanagement.cloner

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import de.mm20.launcher2.ktx.TelosShellEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Clone profile engine backed by a privileged shell (Shizuku uid 2000 or
 * root fallback inside [TelosShellEngine]).
 *
 * INVARIANT: every privileged call is an argument vector, never a shell
 * string built from a package name, and writes are never replayed after a
 * failed/missing Shizuku response (`retryAfterFailure = false`, same
 * contract as WorkProfileInstall).
 */
class ShizukuCloneEngine : CloneEngine {
    override val engineName = "Shizuku Engine"

    // Availability is probed per call: listing must not trigger a root
    // prompt, while an explicit create/remove tap may.
    override val isAvailable: Boolean = true

    override suspend fun getClonedInstances(context: Context): List<CloneInstance> =
        withContext(Dispatchers.IO) {
            TelosShellEngine.init(context)
            if (!TelosShellEngine.isShizukuAvailable(context) &&
                !TelosShellEngine.isRootAvailableCached()
            ) {
                return@withContext emptyList()
            }
            val launcherApps =
                context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                    ?: return@withContext emptyList()
            val result = TelosShellEngine.execArgsResult(
                arrayOf("pm", "list", "users"),
                retryAfterFailure = false,
            )
            if (!result.isSuccess) return@withContext emptyList()

            val clones = mutableListOf<CloneInstance>()
            for (userId in CloneLogic.parseCloneUserIds(result.stdout)) {
                val profile = launcherApps.profileHandleForUserId(userId) ?: continue
                val apps = runCatching { launcherApps.getActivityList(null, profile) }
                    .getOrDefault(emptyList())
                for (app in apps) {
                    clones.add(
                        CloneInstance(
                            packageName = app.applicationInfo.packageName,
                            userId = userId,
                            label = app.label,
                            engineName = engineName
                        )
                    )
                }
            }
            clones
        }

    override suspend fun createClone(context: Context, packageName: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!CloneLogic.isValidPackageName(packageName) ||
                !TelosShellEngine.isValidPackageName(packageName)
            ) {
                return@withContext false
            }
            TelosShellEngine.init(context)

            val listResult = TelosShellEngine.execArgsResult(
                arrayOf("pm", "list", "users"),
                retryAfterFailure = false,
            )
            var cloneUserId = if (listResult.isSuccess) {
                CloneLogic.parseCloneUserIds(listResult.stdout).firstOrNull() ?: -1
            } else {
                -1
            }

            if (cloneUserId == -1) {
                // No `--managed` fallback: that silently creates a work
                // profile with different isolation/policy semantics. If the
                // CLONE profile type is unsupported, fail truthfully.
                val createResult = TelosShellEngine.execArgsResult(
                    arrayOf(
                        "pm", "create-user",
                        "--profileOf", Process.myUserHandle().hashCode().toString(),
                        "--user-type", "android.os.usertype.profile.CLONE",
                        CloneLogic.CLONE_PROFILE_NAME,
                    ),
                    retryAfterFailure = false,
                )
                if (!createResult.isSuccess) return@withContext false
                cloneUserId = CloneLogic.parseCreatedUserId(createResult.stdout) ?: -1
            }
            if (!CloneLogic.isValidCloneUserId(cloneUserId)) return@withContext false

            TelosShellEngine.execArgsResult(
                arrayOf("am", "start-user", cloneUserId.toString()),
                retryAfterFailure = false,
            )

            val installResult = TelosShellEngine.execArgsResult(
                arrayOf(
                    "pm", "install-existing",
                    "--user", cloneUserId.toString(),
                    packageName,
                ),
                retryAfterFailure = false,
            )
            installResult.isSuccess &&
                installResult.stdout.contains("installed for user", ignoreCase = true)
        }

    override suspend fun removeClone(context: Context, packageName: String, userId: Int): Boolean =
        withContext(Dispatchers.IO) {
            if (!CloneLogic.isValidCloneUserId(userId) ||
                !CloneLogic.isValidPackageName(packageName) ||
                !TelosShellEngine.isValidPackageName(packageName)
            ) {
                return@withContext false
            }
            TelosShellEngine.init(context)
            val result = TelosShellEngine.execArgsResult(
                arrayOf("pm", "uninstall", "--user", userId.toString(), packageName),
                retryAfterFailure = false,
            )
            // `pm uninstall` has printed `Failure [...]` with a zero exit
            // code on some Android versions; require the success marker.
            result.isSuccess && result.stdout.contains("Success", ignoreCase = true)
        }

    override fun launchClone(context: Context, packageName: String, userId: Int) {
        val launcherApps =
            context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps ?: return
        // No handle, no launch: never fall back to the personal instance.
        val profile = launcherApps.profileHandleForUserId(userId) ?: return
        val component = runCatching {
            launcherApps.getActivityList(packageName, profile).firstOrNull()?.componentName
        }.getOrNull() ?: return
        launcherApps.startMainActivity(component, profile, null, null)
    }
}
