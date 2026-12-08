package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.BackupManager
import com.example.data.SettingsDataStore
import com.example.database.MoodType
import com.example.database.TaskEntity
import com.example.database.TaskPriority
import com.example.database.ZenithDatabase
import com.example.domain.ActiveInterval
import com.example.repositories.FocusRepository
import com.example.repositories.MoodRepository
import com.example.repositories.TaskRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZenithPersistenceRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: ZenithDatabase
    private lateinit var focusRepo: FocusRepository
    private lateinit var taskRepo: TaskRepository
    private lateinit var moodRepo: MoodRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = ZenithDatabase.createInMemory(context)
        focusRepo = FocusRepository(db.focusSessionDao())
        taskRepo = TaskRepository(db.taskDao())
        moodRepo = MoodRepository(db.moodDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `duplicate session prevention ignores repeated inserts of same sessionId`() = runTest {
        val zone = ZoneId.of("UTC")
        val start = ZonedDateTime.of(2026, 12, 8, 23, 40, 0, 0, zone).toInstant().toEpochMilli()
        val end = ZonedDateTime.of(2026, 12, 9, 0, 20, 0, 0, zone).toInstant().toEpochMilli()
        val intervals = listOf(ActiveInterval(start, end))

        val firstInsert = focusRepo.saveSessionFromIntervals(
            sessionId = "unique-uuid-123",
            startEpochMs = start,
            endEpochMs = end,
            plannedDurationMs = 40 * 60_000L,
            pausedDurationMs = 0L,
            completed = true,
            label = "Night Study",
            timeZoneId = "UTC",
            activeIntervals = intervals
        )
        val duplicateInsert = focusRepo.saveSessionFromIntervals(
            sessionId = "unique-uuid-123",
            startEpochMs = start,
            endEpochMs = end,
            plannedDurationMs = 40 * 60_000L,
            pausedDurationMs = 0L,
            completed = true,
            label = "Night Study",
            timeZoneId = "UTC",
            activeIntervals = intervals
        )

        assertTrue(firstInsert)
        assertFalse(duplicateInsert)

        val sessions = focusRepo.allSessions.first()
        val segments = focusRepo.allSegments.first()
        assertEquals(1, sessions.size)
        assertEquals(2, segments.size) // Split across Dec 8 23:00 and Dec 9 00:00
        assertEquals(40 * 60_000L, segments.sumOf { it.activeDurationMs })
    }

    @Test
    fun `task persistence and progress updates survive queries and auto-complete at 100 percent`() = runTest {
        val insertedId = taskRepo.upsertTask(
            TaskEntity(
                title = "Finish Zenith Architecture",
                description = "Verify Room DAOs and foreground service",
                priorityLevel = TaskPriority.HIGH.level,
                category = "Engineering",
                subject = "Android",
                estimatedMinutes = 60,
                progressPercent = 25
            )
        )

        val saved = db.taskDao().getTaskById(insertedId)!!
        assertEquals(25, saved.progressPercent)
        assertFalse(saved.isCompleted)

        taskRepo.updateProgress(saved, 100)
        val completed = db.taskDao().getTaskById(insertedId)!!
        assertEquals(100, completed.progressPercent)
        assertTrue(completed.isCompleted)
        assertTrue(completed.completedAtEpochMs != null)

        taskRepo.toggleCompletion(completed)
        val reopened = db.taskDao().getTaskById(insertedId)!!
        assertFalse(reopened.isCompleted)
        assertEquals(0, reopened.progressPercent)
    }

    @Test
    fun `mood history persistence and csv export format correctly`() = runTest {
        moodRepo.logMood(MoodType.FOCUSED, note = "Clear morning momentum")
        val moods = moodRepo.allMoods.first()
        assertEquals(1, moods.size)
        assertEquals(MoodType.FOCUSED.name, moods.first().moodType)

        val csv = moodRepo.exportMoodHistoryCsv()
        assertTrue(csv.contains("id,date,time,mood,note"))
        assertTrue(csv.contains("Focused"))
        assertTrue(csv.contains("Clear morning momentum"))
    }

    @Test
    fun `backup and non-destructive restore preserves all records without duplicating sessions`() = runTest {
        val dataStore = SettingsDataStore(context)
        val backupManager = BackupManager(db, dataStore)

        val start = 1_733_650_000_000L
        val end = start + 25 * 60_000L
        focusRepo.saveSessionFromIntervals(
            sessionId = "backup-sess-1",
            startEpochMs = start,
            endEpochMs = end,
            plannedDurationMs = 25 * 60_000L,
            pausedDurationMs = 0L,
            completed = true,
            label = "Spec Review",
            timeZoneId = "UTC",
            activeIntervals = listOf(ActiveInterval(start, end))
        )
        taskRepo.upsertTask(TaskEntity(title = "Prepare release checklist"))
        moodRepo.logMood(MoodType.CALM, "Steady")

        val json = backupManager.createBackupJson()
        assertTrue(json.contains("backup-sess-1"))

        // Re-importing same backup should be idempotent (0 duplicate sessions inserted)
        val repeatResult = backupManager.restoreFromBackupJson(json).getOrThrow()
        assertEquals(0, repeatResult.sessionsRestored)
        assertEquals(1, focusRepo.allSessions.first().size)

        // Clearing DB then restoring should bring all records back cleanly
        db.focusSessionDao().clearAllSessions()
        db.taskDao().clearAllTasks()
        db.moodDao().clearAllMoods()

        val freshRestore = backupManager.restoreFromBackupJson(json).getOrThrow()
        assertEquals(1, freshRestore.sessionsRestored)
        assertEquals(1, freshRestore.tasksRestored)
        assertEquals(1, freshRestore.moodsRestored)
        assertEquals(1, focusRepo.allSessions.first().size)
    }
}
