package de.mm20.launcher2.database

/** Publish one process-local database instance, including when several DAOs initialize together. */
internal class DatabaseInstanceHolder<T : Any> {
    @Volatile private var instance: T? = null

    fun get(create: () -> T): T = instance ?: synchronized(this) {
        instance ?: create().also { instance = it }
    }
}
