package de.mm20.launcher2.database.daos

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import de.mm20.launcher2.database.entities.StoreItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface StoreItemDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: StoreItemEntity)

    @Query("SELECT * FROM StoreItem WHERE id = :id")
    suspend fun get(id: String): StoreItemEntity?

    /** Reactive variant of [get], for the Store UI (`:app:ui`) to observe a single item by id. */
    @Query("SELECT * FROM StoreItem WHERE id = :id")
    fun observe(id: String): Flow<StoreItemEntity?>

    @Query("SELECT * FROM StoreItem WHERE packageName = :packageName")
    suspend fun getByPackageName(packageName: String): StoreItemEntity?

    @Query("SELECT * FROM StoreItem")
    suspend fun getAll(): List<StoreItemEntity>

    /** Reactive variant of [getAll], for the Store UI (`:app:ui`) to observe the full list. */
    @Query("SELECT * FROM StoreItem")
    fun observeAll(): Flow<List<StoreItemEntity>>

    @Query("UPDATE StoreItem SET installedVersionCode = :versionCode WHERE packageName = :packageName")
    suspend fun updateInstalledVersion(packageName: String, versionCode: Long?)

    @Query(
        """
        UPDATE StoreItem SET
            latestVersionCode = :versionCode,
            latestVersion = :version,
            latestDownloadUrl = :downloadUrl,
            latestChangelog = :changelog,
            latestSize = :size,
            latestPublishedAt = :publishedAt,
            lastCheckedAt = :checkedAt
        WHERE id = :id
        """
    )
    suspend fun updateLatestRelease(
        id: String,
        versionCode: Long?,
        version: String?,
        downloadUrl: String?,
        changelog: String?,
        size: Long?,
        publishedAt: Long?,
        checkedAt: Long,
    )

    @Query("DELETE FROM StoreItem")
    suspend fun deleteAll()

    @Query("DELETE FROM StoreItem WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE StoreItem SET packageName = :packageName WHERE id = :id")
    suspend fun updatePackageName(id: String, packageName: String)

    @Delete
    suspend fun delete(item: StoreItemEntity)
}
