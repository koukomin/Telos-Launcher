package de.mm20.launcher2.appmanagement.cloner

import android.content.Context
import android.content.pm.LauncherApps
import kotlinx.coroutines.CancellationException
import de.mm20.launcher2.ktx.TelosShellEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MultiInstanceManager(context: Context) {
    private val context = context.applicationContext

    private fun isSameListedProfile(instance: CloneInstance): Boolean = runCatching {
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps ?: return false
        val profile = launcherApps.profileHandleForUserId(instance.userId) ?: return false
        CloneLogic.sameProfileSerial(instance.userSerial, context.profileSerial(profile))
    }.getOrDefault(false)

    // Shizuku first: it is the only engine that can create/remove clones, so
    // its rows win de-duplication over the read-only OEM listing of the
    // same profile. BlackBox stays last and unavailable until it is a real
    // engine; it must never be presented as working virtualization.
    private val engines = listOf(
        ShizukuCloneEngine(),
        OemCloneEngine(),
        BlackBoxCloneEngine()
    )

    init {
        TelosShellEngine.init(context)
    }

    suspend fun getClonedInstances(): List<CloneInstance> = withContext(Dispatchers.IO) {
        val allClones = mutableListOf<CloneInstance>()
        for (engine in engines) {
            if (engine.isAvailable) {
                // One failing engine (locked profile, OEM quirk, dead
                // Shizuku binder) must not hide every other clone or crash
                // the screen that launched this call without a try/catch.
                runCatching { engine.getClonedInstances(context) }
                    .getOrElse { if (it is CancellationException) throw it; emptyList() }
                    .let(allClones::addAll)
            }
        }
        CloneLogic.dedupe(allClones)
    }

    suspend fun createClone(packageName: String): Boolean = withContext(Dispatchers.IO) {
        if (!CloneLogic.isValidPackageName(packageName)) return@withContext false
        for (engine in engines) {
            if (engine.isAvailable) {
                val success = runCatching { engine.createClone(context, packageName) }
                    .getOrElse { if (it is CancellationException) throw it; false }
                if (success) return@withContext true
            }
        }
        false
    }

    suspend fun removeClone(instance: CloneInstance): Boolean = withContext(Dispatchers.IO) {
        if (!isSameListedProfile(instance)) return@withContext false
        for (engine in engines) {
            if (engine.engineName == instance.engineName) {
                return@withContext runCatching {
                    engine.removeClone(context, instance.packageName, instance.userId)
                }.getOrElse { if (it is CancellationException) throw it; false }
            }
        }
        false
    }

    fun launchClone(instance: CloneInstance) {
        if (!isSameListedProfile(instance)) return
        for (engine in engines) {
            if (engine.engineName == instance.engineName) {
                runCatching { engine.launchClone(context, instance.packageName, instance.userId) }
                return
            }
        }
    }
}
