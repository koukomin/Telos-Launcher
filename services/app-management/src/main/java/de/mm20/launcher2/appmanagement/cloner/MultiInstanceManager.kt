package de.mm20.launcher2.appmanagement.cloner

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MultiInstanceManager(private val context: Context) {

    private val engines = listOf(
        OemCloneEngine(),
        ShizukuCloneEngine(),
        BlackBoxCloneEngine()
    )

    suspend fun getClonedInstances(): List<CloneInstance> = withContext(Dispatchers.IO) {
        val allClones = mutableListOf<CloneInstance>()
        for (engine in engines) {
            if (engine.isAvailable) {
                allClones.addAll(engine.getClonedInstances(context))
            }
        }
        allClones
    }

    suspend fun createClone(packageName: String): Boolean = withContext(Dispatchers.IO) {
        for (engine in engines) {
            if (engine.isAvailable) {
                val success = engine.createClone(context, packageName)
                if (success) return@withContext true
            }
        }
        false
    }

    suspend fun removeClone(instance: CloneInstance): Boolean = withContext(Dispatchers.IO) {
        for (engine in engines) {
            if (engine.engineName == instance.engineName) {
                return@withContext engine.removeClone(context, instance.packageName, instance.userId)
            }
        }
        false
    }

    fun launchClone(instance: CloneInstance) {
        for (engine in engines) {
            if (engine.engineName == instance.engineName) {
                engine.launchClone(context, instance.packageName, instance.userId)
                return
            }
        }
    }
}
