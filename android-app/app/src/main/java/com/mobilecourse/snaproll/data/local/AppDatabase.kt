package com.mobilecourse.snaproll.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "mazes")
data class MazeEntity(
    @PrimaryKey val id: String,
    val creatorId: String,
    val creatorName: String,
    val title: String,
    val difficulty: String,
    val gridRows: Int,
    val gridCols: Int,
    val gridJson: String,
    val startR: Int,
    val startC: Int,
    val goalR: Int,
    val goalC: Int,
    val latitude: Double?,
    val longitude: Double?,
    val weatherCondition: String,
    val sourceMode: String,
    val rawBytes: Int,
    val forwardedBytes: Int,
    val isSynced: Boolean,
    val updatedAtMs: Long
)

@Entity(tableName = "pending_runs")
data class PendingRunEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0,
    val mazeId: String,
    val durationMs: Int,
    val collisions: Int,
    val weatherCondition: String,
    val ghostFramesJson: String,
    val createdAtMs: Long
)

@Dao
interface MazeDao {
    @Query("SELECT * FROM mazes ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<MazeEntity>>

    @Query("SELECT * FROM mazes WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MazeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(mazes: List<MazeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(maze: MazeEntity)

    @Query("DELETE FROM mazes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Insert
    suspend fun insertPendingRun(run: PendingRunEntity)

    @Query("SELECT * FROM pending_runs ORDER BY createdAtMs ASC")
    suspend fun getPendingRuns(): List<PendingRunEntity>

    @Query("DELETE FROM pending_runs WHERE localId = :localId")
    suspend fun deletePendingRun(localId: Long)
}

@Database(entities = [MazeEntity::class, PendingRunEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun mazeDao(): MazeDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "snaproll_offline.db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
