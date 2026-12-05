package com.infooo.liveupdater.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import com.infooo.liveupdater.core.RETENTION_MS
import kotlinx.coroutines.flow.Flow

internal fun historyCutoff(wallMs: Long) = wallMs - RETENTION_MS

@Entity(tableName = "history")
data class HistoryEntry(
    @PrimaryKey val generation: String,
    val packageName: String,
    val appLabel: String,
    val kind: String,
    val outcome: String,
    val durationMs: Long,
    val endedAtMs: Long,
    val averageWatts: Double?,
    val peakWatts: Double?,
)

@Dao
interface HistoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entry: HistoryEntry)

    @Query("SELECT * FROM history ORDER BY endedAtMs DESC")
    fun observe(): Flow<List<HistoryEntry>>

    @Query("DELETE FROM history WHERE endedAtMs <= :cutoff")
    suspend fun expire(cutoff: Long)

    @Query("DELETE FROM history")
    suspend fun clear()
}

@Database(entities = [HistoryEntry::class], version = 1)
abstract class HistoryDatabase : RoomDatabase() {
    abstract fun history(): HistoryDao
}
