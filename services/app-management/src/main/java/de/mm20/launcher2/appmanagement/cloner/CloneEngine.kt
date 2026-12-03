package de.mm20.launcher2.appmanagement.cloner

import android.content.Context

interface CloneEngine {
    val engineName: String
    val isAvailable: Boolean

    suspend fun getClonedInstances(context: Context): List<CloneInstance>

    suspend fun createClone(context: Context, packageName: String): Boolean

    suspend fun removeClone(context: Context, packageName: String, userId: Int): Boolean

    fun launchClone(context: Context, packageName: String, userId: Int)
}
