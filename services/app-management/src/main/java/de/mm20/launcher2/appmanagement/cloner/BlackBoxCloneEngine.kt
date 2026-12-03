package de.mm20.launcher2.appmanagement.cloner

import android.content.Context

class BlackBoxCloneEngine : CloneEngine {
    override val engineName = "BlackBox Virtualization (Stub)"

    override val isAvailable: Boolean = false

    override suspend fun getClonedInstances(context: Context): List<CloneInstance> {
        return emptyList()
    }

    override suspend fun createClone(context: Context, packageName: String): Boolean {
        return false
    }

    override suspend fun removeClone(context: Context, packageName: String, userId: Int): Boolean {
        return false
    }

    override fun launchClone(context: Context, packageName: String, userId: Int) {
        // Stub
    }
}
