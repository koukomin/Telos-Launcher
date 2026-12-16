package de.mm20.launcher2.database.fit

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "fit_journal", primaryKeys = ["kind", "id"], indices = [Index(value = ["kind", "day"])])
data class FitJournalRow(
    val kind: String,
    val id: String,
    val day: String,
    val calories: Int,
    val payload: String,
)

data class FitJournalDay(val day: String, val calories: Int)

@Dao
interface FitJournalDao {
    @Query("SELECT * FROM fit_journal WHERE kind = :kind AND day = :day ORDER BY rowid")
    fun observeDay(kind: String, day: String): Flow<List<FitJournalRow>>

    @Query("SELECT day, SUM(calories) AS calories FROM fit_journal WHERE kind = 'meal' GROUP BY day ORDER BY day DESC")
    fun observeDays(): Flow<List<FitJournalDay>>

    @Query("SELECT * FROM fit_journal WHERE kind = :kind ORDER BY rowid DESC LIMIT :limit")
    fun observeRecent(kind: String, limit: Int): Flow<List<FitJournalRow>>

    @Query("SELECT * FROM fit_journal WHERE kind = :kind ORDER BY rowid DESC")
    suspend fun all(kind: String): List<FitJournalRow>

    @Query("SELECT * FROM fit_journal WHERE kind = 'meal' AND day = :day ORDER BY rowid")
    suspend fun day(day: String): List<FitJournalRow>

    @Query("SELECT * FROM fit_journal WHERE kind = :kind AND id = :id")
    suspend fun find(kind: String, id: String): FitJournalRow?

    @Query("SELECT * FROM fit_journal WHERE kind = 'meal' AND day BETWEEN :start AND :end ORDER BY day, rowid")
    fun observeMealRange(start: String, end: String): Flow<List<FitJournalRow>>

    @Query("SELECT id FROM fit_journal WHERE kind = :kind")
    suspend fun ids(kind: String): List<String>

    @Query("SELECT * FROM fit_journal WHERE kind = :kind AND id = :id")
    fun observeEntry(kind: String, id: String): Flow<FitJournalRow?>

    @Query("DELETE FROM fit_journal WHERE kind IN ('hc_water', 'hc_exercise')")
    suspend fun clearOutbound()

    @Query("SELECT * FROM fit_journal WHERE kind = :kind AND day BETWEEN :start AND :end ORDER BY day, rowid")
    fun observeKindRange(kind: String, start: String, end: String): Flow<List<FitJournalRow>>

    @Query("SELECT COUNT(*) FROM fit_journal WHERE kind IN ('hc_water', 'hc_exercise')")
    fun observePendingCount(): Flow<Int>

    @Upsert
    suspend fun put(vararg rows: FitJournalRow)

    @Query("DELETE FROM fit_journal WHERE kind = :kind AND id = :id")
    suspend fun remove(kind: String, id: String)
}

@Database(entities = [FitJournalRow::class], version = 1, exportSchema = true)
abstract class FitJournalDatabase : RoomDatabase() {
    abstract fun journal(): FitJournalDao

    companion object {
        @Volatile private var instance: FitJournalDatabase? = null

        fun get(context: Context): FitJournalDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, FitJournalDatabase::class.java, "telos_fit")
                .build().also { instance = it }
        }
    }
}
