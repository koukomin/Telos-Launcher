package de.mm20.launcher2.appmanagement.cloner

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import de.mm20.launcher2.ktx.TelosShellEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    companion object { private val writes = Mutex() }
    // Before Android 35 the platform does not expose profile type to launchers.
    // Bind privileged evidence from listing to the never-reused user serial.
    @Volatile private var listedSerials: Map<Int, Long> = emptyMap()

    private suspend fun ownedIds(context: Context, allowRootPrompt: Boolean): List<Int>? {
        TelosShellEngine.init(context)
        val root = allowRootPrompt || TelosShellEngine.isRootAvailableCached()
        if (!TelosShellEngine.isShizukuAvailable(context) && !root) return null
        val result = TelosShellEngine.execArgsResult(
            arrayOf("cmd", "user", "list", "-v"),
            retryAfterFailure = false, allowRoot = root,
        )
        return if (result.isSuccess) CloneLogic.ownedCloneIds(result.stdout, Process.myUserHandle().hashCode()) else null
    }

    override val engineName = "Shizuku Engine"

    // Availability is probed per call: listing must not trigger a root
    // prompt, while an explicit create/remove tap may.
    override val isAvailable: Boolean = true

    override suspend fun getClonedInstances(context: Context): List<CloneInstance> =
        withContext(Dispatchers.IO) {
            listedSerials = emptyMap()
            val ids = ownedIds(context, allowRootPrompt = false) ?: return@withContext emptyList()
            val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                ?: return@withContext emptyList()
            val serials = mutableMapOf<Int, Long>()
            val clones = mutableListOf<CloneInstance>()
            for (userId in ids) {
                val profile = launcherApps.availableCloneHandle(context, userId, verifiedLegacyType = true) ?: continue
                val serial = context.profileSerial(profile)
                if (serial < 0) continue
                serials[userId] = serial
                val apps = runCatching { launcherApps.getActivityList(null, profile) }
                    .getOrDefault(emptyList())
                for (app in apps) {
                    clones.add(
                        CloneInstance(
                            packageName = app.applicationInfo.packageName,
                            userId = userId,
                            label = app.label,
                            engineName = engineName,
                            userSerial = serial
                        )
                    )
                }
            }
            listedSerials = serials.toMap()
            clones
        }

    override suspend fun createClone(context: Context, packageName: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!CloneLogic.isValidPackageName(packageName) ||
                !TelosShellEngine.isValidPackageName(packageName)
            ) {
                return@withContext false
            }
            writes.withLock {
                val ids = ownedIds(context, allowRootPrompt = true) ?: return@withLock false
                if (ids.size > 1) return@withLock false
                var cloneUserId = ids.singleOrNull() ?: -1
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
                    if (!createResult.isSuccess) return@withLock false
                    cloneUserId = CloneLogic.parseCreatedUserId(createResult.stdout) ?: -1
                    if (cloneUserId !in (ownedIds(context, allowRootPrompt = true) ?: return@withLock false)) return@withLock false
                    val start = TelosShellEngine.execArgsResult(
                        arrayOf("am", "start-user", cloneUserId.toString()),
                        retryAfterFailure = false,
                    )
                    if (!start.isSuccess) return@withLock false
                }
                val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                    ?: return@withLock false
                if (cloneUserId !in (ownedIds(context, allowRootPrompt = true) ?: return@withLock false)) return@withLock false
                val profile = launcherApps.availableCloneHandle(context, cloneUserId, verifiedLegacyType = true)
                    ?: return@withLock false
                val serial = context.profileSerial(profile)
                if (serial < 0) return@withLock false

                val installResult = TelosShellEngine.execArgsResult(
                    arrayOf(
                        "pm", "install-existing",
                        "--user", cloneUserId.toString(),
                        packageName,
                    ),
                    retryAfterFailure = false,
                )
                installResult.isSuccess &&
                    CloneLogic.installSucceeded(installResult.stdout, packageName, cloneUserId) &&
                    CloneLogic.sameProfileSerial(serial, context.profileSerial(profile)) &&
                    runCatching {
                        launcherApps.getActivityList(packageName, profile).any { it.applicationInfo.packageName == packageName }
                    }.getOrDefault(false)
            }
        }

    override suspend fun removeClone(context: Context, packageName: String, userId: Int): Boolean =
        withContext(Dispatchers.IO) {
            if (!CloneLogic.isValidCloneUserId(userId) ||
                !CloneLogic.isValidPackageName(packageName) ||
                !TelosShellEngine.isValidPackageName(packageName)
            ) {
                return@withContext false
            }
            writes.withLock {
                if (userId !in (ownedIds(context, allowRootPrompt = true) ?: return@withLock false)) return@withLock false
                val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                    ?: return@withLock false
                val profile = launcherApps.availableCloneHandle(context, userId, verifiedLegacyType = true)
                    ?: return@withLock false
                if (!CloneLogic.sameProfileSerial(listedSerials[userId], context.profileSerial(profile))) return@withLock false
                val apps = runCatching { launcherApps.getActivityList(packageName, profile) }.getOrNull()
                    ?: return@withLock false
                if (apps.none { it.applicationInfo.packageName == packageName }) return@withLock false
                val result = TelosShellEngine.execArgsResult(
                    arrayOf("pm", "uninstall", "--user", userId.toString(), packageName),
                    retryAfterFailure = false,
                )
                // `pm uninstall` has printed `Failure [...]` with a zero exit
                // code on some Android versions; require the success marker.
                result.isSuccess && CloneLogic.uninstallSucceeded(result.stdout)
            }
        }

    override fun launchClone(context: Context, packageName: String, userId: Int) {
        val launcherApps =
            context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps ?: return
        // No handle, no launch: never fall back to the personal instance.
        val profile = launcherApps.availableCloneHandle(context, userId, verifiedLegacyType = true) ?: return
        if (!CloneLogic.sameProfileSerial(listedSerials[userId], context.profileSerial(profile))) return
        val component = runCatching {
            launcherApps.getActivityList(packageName, profile).firstOrNull()?.componentName
        }.getOrNull() ?: return
        launcherApps.startMainActivity(component, profile, null, null)
    }
}
