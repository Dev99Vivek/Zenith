package com.example.repositories

import com.example.database.BlockedAppDao
import com.example.database.BlockedAppEntity
import com.example.database.MoodDao
import com.example.database.MoodEntryEntity
import com.example.database.MoodType
import com.example.database.TaskDao
import com.example.database.TaskEntity
import com.example.utilities.TimeFormatters
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.ZoneId

class TaskRepository(private val taskDao: TaskDao) {
    val allTasks: Flow<List<TaskEntity>> = taskDao.observeAllTasks()

    suspend fun upsertTask(task: TaskEntity): Long {
        val now = System.currentTimeMillis()
        val normalizedProgress = if (task.isCompleted) 100 else task.progressPercent.coerceIn(0, 100)
        val normalizedCompleted = task.isCompleted || normalizedProgress >= 100
        val completedAt = when {
            normalizedCompleted -> task.completedAtEpochMs ?: now
            else -> null
        }
        val toSave = task.copy(
            title = task.title.trim(),
            description = task.description.trim(),
            category = task.category.trim().ifBlank { "General" },
            subject = task.subject.trim(),
            estimatedMinutes = task.estimatedMinutes.coerceIn(1, 1440),
            progressPercent = normalizedProgress,
            isCompleted = normalizedCompleted,
            completedAtEpochMs = completedAt,
            updatedAtEpochMs = now
        )
        return taskDao.insertTask(toSave)
    }

    suspend fun toggleCompletion(task: TaskEntity) {
        val now = System.currentTimeMillis()
        val nextCompleted = !task.isCompleted
        val nextProgress = if (nextCompleted) 100 else if (task.progressPercent >= 100) 0 else task.progressPercent
        taskDao.updateTaskProgress(
            id = task.id,
            progress = nextProgress,
            isCompleted = nextCompleted,
            completedAt = if (nextCompleted) now else null,
            updatedAt = now
        )
    }

    suspend fun updateProgress(task: TaskEntity, progressPercent: Int) {
        val clamped = progressPercent.coerceIn(0, 100)
        val now = System.currentTimeMillis()
        val completed = clamped >= 100
        taskDao.updateTaskProgress(
            id = task.id,
            progress = clamped,
            isCompleted = completed,
            completedAt = if (completed) (task.completedAtEpochMs ?: now) else null,
            updatedAt = now
        )
    }

    suspend fun deleteTask(id: Long) {
        taskDao.deleteTaskById(id)
    }
}

class MoodRepository(private val moodDao: MoodDao) {
    val allMoods: Flow<List<MoodEntryEntity>> = moodDao.observeAllMoods()

    fun observeTodayMood(todayIso: String = TimeFormatters.todayIso()): Flow<MoodEntryEntity?> =
        moodDao.observeLatestMoodForDate(todayIso)

    suspend fun logMood(
        moodType: MoodType,
        note: String = "",
        timestampEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val localDate = Instant.ofEpochMilli(timestampEpochMs).atZone(zoneId).toLocalDate().toString()
        return moodDao.insertMood(
            MoodEntryEntity(
                localDate = localDate,
                timestampEpochMs = timestampEpochMs,
                moodType = moodType.name,
                note = note.trim()
            )
        )
    }

    suspend fun deleteMood(id: Long) {
        moodDao.deleteMoodById(id)
    }

    suspend fun clearAllMoods() {
        moodDao.clearAllMoods()
    }

    suspend fun exportMoodHistoryCsv(): String {
        val moods = moodDao.getAllMoodsSnapshot()
        val sb = StringBuilder()
        sb.appendLine("id,date,time,mood,note")
        for (m in moods) {
            sb.appendLine(
                listOf(
                    m.id.toString(),
                    m.localDate,
                    TimeFormatters.formatEpochTime(m.timestampEpochMs),
                    TimeFormatters.escapeCsv(MoodType.fromName(m.moodType).label),
                    TimeFormatters.escapeCsv(m.note)
                ).joinToString(",")
            )
        }
        return sb.toString()
    }
}

class BlockedAppRepository(private val blockedAppDao: BlockedAppDao) {
    val blockedApps: Flow<List<BlockedAppEntity>> = blockedAppDao.observeBlockedApps()
    val blockedPackageNames: Flow<List<String>> = blockedAppDao.observeBlockedPackageNames()

    suspend fun toggleBlockedApp(packageName: String, appLabel: String, currentlyBlocked: Boolean) {
        if (currentlyBlocked) {
            blockedAppDao.removeBlockedApp(packageName)
        } else {
            blockedAppDao.addBlockedApp(
                BlockedAppEntity(
                    packageName = packageName,
                    appLabel = appLabel,
                    addedAtEpochMs = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun getBlockedPackageSet(): Set<String> =
        blockedAppDao.getBlockedAppsSnapshot().map { it.packageName }.toSet()
}
