package com.example.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class DailyFocusTotalRow(
    val localDate: String,
    val totalActiveMs: Long
)

data class HourlyFocusRow(
    val hourOfDay: Int,
    val totalActiveMs: Long
)

@Dao
interface FocusSessionDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSessionIgnoreDuplicate(session: FocusSessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegments(segments: List<FocusSessionSegmentEntity>)

    /**
     * Atomically inserts a session and its midnight-split segments only if the sessionId
     * does not already exist. Returns true if newly inserted, false if duplicate was prevented.
     */
    @Transaction
    suspend fun insertSessionWithSegmentsIdempotent(
        session: FocusSessionEntity,
        segments: List<FocusSessionSegmentEntity>
    ): Boolean {
        val insertedRowId = insertSessionIgnoreDuplicate(session)
        if (insertedRowId == -1L) {
            return false
        }
        if (segments.isNotEmpty()) {
            insertSegments(segments)
        }
        return true
    }

    @Query("SELECT * FROM focus_sessions ORDER BY startEpochMs DESC")
    fun observeAllSessions(): Flow<List<FocusSessionEntity>>

    @Query("SELECT * FROM focus_sessions ORDER BY startEpochMs DESC")
    suspend fun getAllSessionsSnapshot(): List<FocusSessionEntity>

    @Query("SELECT * FROM focus_session_segments ORDER BY localDate DESC, hourOfDay ASC")
    fun observeAllSegments(): Flow<List<FocusSessionSegmentEntity>>

    @Query("SELECT * FROM focus_session_segments ORDER BY localDate ASC, hourOfDay ASC")
    suspend fun getAllSegmentsSnapshot(): List<FocusSessionSegmentEntity>

    @Query("SELECT * FROM focus_sessions WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: String): FocusSessionEntity?

    @Query("SELECT * FROM focus_session_segments WHERE localDate = :localDate")
    fun observeSegmentsForDate(localDate: String): Flow<List<FocusSessionSegmentEntity>>

    @Query(
        """
        SELECT hourOfDay, SUM(activeDurationMs) AS totalActiveMs
        FROM focus_session_segments
        WHERE localDate = :localDate
        GROUP BY hourOfDay
        ORDER BY hourOfDay ASC
        """
    )
    fun observeHourlyFocusForDate(localDate: String): Flow<List<HourlyFocusRow>>

    @Query(
        """
        SELECT localDate, SUM(activeDurationMs) AS totalActiveMs
        FROM focus_session_segments
        GROUP BY localDate
        ORDER BY localDate ASC
        """
    )
    fun observeDailyFocusTotals(): Flow<List<DailyFocusTotalRow>>

    @Query("DELETE FROM focus_sessions WHERE sessionId = :sessionId")
    suspend fun deleteSessionById(sessionId: String)

    @Query("DELETE FROM focus_sessions")
    suspend fun clearAllSessions()

    // Legacy focus time support
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLegacyRecord(record: LegacyFocusRecordEntity): Long

    @Query("SELECT * FROM legacy_focus_records ORDER BY localDate DESC, createdAtEpochMs DESC")
    fun observeLegacyRecords(): Flow<List<LegacyFocusRecordEntity>>

    @Query("SELECT * FROM legacy_focus_records ORDER BY localDate ASC")
    suspend fun getAllLegacyRecordsSnapshot(): List<LegacyFocusRecordEntity>

    @Query("DELETE FROM legacy_focus_records WHERE id = :id")
    suspend fun deleteLegacyRecord(id: Long)

    @Query("DELETE FROM legacy_focus_records")
    suspend fun clearLegacyRecords()
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY isCompleted ASC, priorityLevel DESC, dueDateEpochMs ASC, createdAtEpochMs DESC")
    fun observeAllTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY createdAtEpochMs DESC")
    suspend fun getAllTasksSnapshot(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getTaskById(id: Long): TaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskEntity): Long

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Delete
    suspend fun deleteTask(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteTaskById(id: Long)

    @Query("UPDATE tasks SET progressPercent = :progress, isCompleted = :isCompleted, completedAtEpochMs = :completedAt, updatedAtEpochMs = :updatedAt WHERE id = :id")
    suspend fun updateTaskProgress(
        id: Long,
        progress: Int,
        isCompleted: Boolean,
        completedAt: Long?,
        updatedAt: Long
    )

    @Query("DELETE FROM tasks")
    suspend fun clearAllTasks()
}

@Dao
interface MoodDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMood(entry: MoodEntryEntity): Long

    @Query("SELECT * FROM mood_entries ORDER BY timestampEpochMs DESC")
    fun observeAllMoods(): Flow<List<MoodEntryEntity>>

    @Query("SELECT * FROM mood_entries ORDER BY timestampEpochMs DESC")
    suspend fun getAllMoodsSnapshot(): List<MoodEntryEntity>

    @Query("SELECT * FROM mood_entries WHERE localDate = :localDate ORDER BY timestampEpochMs DESC LIMIT 1")
    fun observeLatestMoodForDate(localDate: String): Flow<MoodEntryEntity?>

    @Query("DELETE FROM mood_entries WHERE id = :id")
    suspend fun deleteMoodById(id: Long)

    @Query("DELETE FROM mood_entries")
    suspend fun clearAllMoods()
}

@Dao
interface BlockedAppDao {
    @Query("SELECT * FROM blocked_apps ORDER BY appLabel ASC")
    fun observeBlockedApps(): Flow<List<BlockedAppEntity>>

    @Query("SELECT * FROM blocked_apps ORDER BY appLabel ASC")
    suspend fun getBlockedAppsSnapshot(): List<BlockedAppEntity>

    @Query("SELECT packageName FROM blocked_apps")
    fun observeBlockedPackageNames(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addBlockedApp(app: BlockedAppEntity)

    @Query("DELETE FROM blocked_apps WHERE packageName = :packageName")
    suspend fun removeBlockedApp(packageName: String)

    @Query("DELETE FROM blocked_apps")
    suspend fun clearBlockedApps()
}
