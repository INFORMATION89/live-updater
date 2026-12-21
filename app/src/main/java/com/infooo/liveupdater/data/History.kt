package com.infooo.liveupdater.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.infooo.liveupdater.core.RETENTION_MS
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.transformLatest

internal fun historyCutoff(wallMs: Long) = wallMs - RETENTION_MS

/** Re-emits at each expiry boundary, only while collected, so an open screen never shows expired rows. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<List<HistoryEntry>>.retained(wall: () -> Long): Flow<List<HistoryEntry>> = transformLatest { entries ->
    while (true) {
        val now = wall()
        val live = entries.filter { it.endedAtMs > historyCutoff(now) }
        emit(live)
        val oldest = live.minOfOrNull { it.endedAtMs } ?: break
        delay(oldest - historyCutoff(now))
    }
}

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
    /** Name of the activity [com.infooo.liveupdater.core.Variant]; never notification content. */
    val variant: String? = null,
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

internal val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE history ADD COLUMN variant TEXT")
    }
}

@Database(entities = [HistoryEntry::class], version = 2)
abstract class HistoryDatabase : RoomDatabase() {
    abstract fun history(): HistoryDao
}
