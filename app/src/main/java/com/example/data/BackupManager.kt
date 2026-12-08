package com.example.data

import androidx.room.withTransaction
import com.example.database.BlockedAppEntity
import com.example.database.FocusSessionEntity
import com.example.database.FocusSessionSegmentEntity
import com.example.database.LegacyFocusRecordEntity
import com.example.database.MoodEntryEntity
import com.example.database.TaskEntity
import com.example.database.ZenithDatabase
import com.example.ui.theme.AppThemeMode
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

data class RestoreResult(
    val sessionsRestored: Int,
    val tasksRestored: Int,
    val moodsRestored: Int,
    val legacyRecordsRestored: Int
)

class BackupManager(
    private val database: ZenithDatabase,
    private val settingsDataStore: SettingsDataStore
) {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val adapter = moshi.adapter(ZenithBackupPayload::class.java).indent("  ")

    suspend fun createBackupJson(): String {
        val settings = settingsDataStore.getUserSettingsSnapshot()
        val sessions = database.focusSessionDao().getAllSessionsSnapshot()
        val segments = database.focusSessionDao().getAllSegmentsSnapshot()
        val legacy = database.focusSessionDao().getAllLegacyRecordsSnapshot()
        val tasks = database.taskDao().getAllTasksSnapshot()
        val moods = database.moodDao().getAllMoodsSnapshot()
        val blocked = database.blockedAppDao().getBlockedAppsSnapshot()

        val payload = ZenithBackupPayload(
            schemaVersion = 1,
            exportedAtEpochMs = System.currentTimeMillis(),
            settings = BackupSettingsDto(
                displayName = settings.displayName,
                themeMode = settings.themeMode.name,
                calmModeEnabled = settings.calmModeEnabled,
                dailyGoalMinutes = settings.dailyGoalMinutes,
                timerNotificationsEnabled = settings.timerNotificationsEnabled,
                completionAlertsEnabled = settings.completionAlertsEnabled,
                dailyReminderEnabled = settings.dailyReminderEnabled,
                appBlockingEnabled = settings.appBlockingEnabled,
                historicalBestStreak = settings.historicalBestStreak
            ),
            sessions = sessions.map {
                BackupSessionDto(
                    sessionId = it.sessionId,
                    startEpochMs = it.startEpochMs,
                    endEpochMs = it.endEpochMs,
                    activeDurationMs = it.activeDurationMs,
                    pausedDurationMs = it.pausedDurationMs,
                    plannedDurationMs = it.plannedDurationMs,
                    completed = it.completed,
                    label = it.label,
                    timeZoneId = it.timeZoneId
                )
            },
            segments = segments.map {
                BackupSegmentDto(
                    sessionId = it.sessionId,
                    localDate = it.localDate,
                    hourOfDay = it.hourOfDay,
                    activeDurationMs = it.activeDurationMs
                )
            },
            legacyRecords = legacy.map {
                BackupLegacyRecordDto(
                    localDate = it.localDate,
                    durationMs = it.durationMs,
                    label = it.label,
                    createdAtEpochMs = it.createdAtEpochMs
                )
            },
            tasks = tasks.map {
                BackupTaskDto(
                    title = it.title,
                    description = it.description,
                    priorityLevel = it.priorityLevel,
                    dueDateEpochMs = it.dueDateEpochMs,
                    category = it.category,
                    subject = it.subject,
                    estimatedMinutes = it.estimatedMinutes,
                    progressPercent = it.progressPercent,
                    isCompleted = it.isCompleted,
                    completedAtEpochMs = it.completedAtEpochMs,
                    createdAtEpochMs = it.createdAtEpochMs,
                    updatedAtEpochMs = it.updatedAtEpochMs
                )
            },
            moods = moods.map {
                BackupMoodDto(
                    localDate = it.localDate,
                    timestampEpochMs = it.timestampEpochMs,
                    moodType = it.moodType,
                    note = it.note
                )
            },
            blockedApps = blocked.map {
                BackupBlockedAppDto(
                    packageName = it.packageName,
                    appLabel = it.appLabel,
                    addedAtEpochMs = it.addedAtEpochMs
                )
            }
        )

        return adapter.toJson(payload)
    }

    /**
     * Restores data non-destructively (merges sessions idempotently by sessionId UUID,
     * preserving existing focus history while importing missing records).
     */
    suspend fun restoreFromBackupJson(json: String): Result<RestoreResult> = runCatching {
        val payload = adapter.fromJson(json)
            ?: throw IllegalArgumentException("Invalid Zenith backup file format.")

        var sessionsInserted = 0
        var tasksInserted = 0
        var moodsInserted = 0
        var legacyInserted = 0

        database.withTransaction {
            val segmentsBySession = payload.segments.groupBy { it.sessionId }
            val sessionDao = database.focusSessionDao()

            for (dto in payload.sessions) {
                val entity = FocusSessionEntity(
                    sessionId = dto.sessionId,
                    startEpochMs = dto.startEpochMs,
                    endEpochMs = dto.endEpochMs,
                    activeDurationMs = dto.activeDurationMs,
                    pausedDurationMs = dto.pausedDurationMs,
                    plannedDurationMs = dto.plannedDurationMs,
                    completed = dto.completed,
                    label = dto.label,
                    timeZoneId = dto.timeZoneId
                )
                val segEntities = segmentsBySession[dto.sessionId].orEmpty().map { seg ->
                    FocusSessionSegmentEntity(
                        sessionId = seg.sessionId,
                        localDate = seg.localDate,
                        hourOfDay = seg.hourOfDay,
                        activeDurationMs = seg.activeDurationMs
                    )
                }
                if (sessionDao.insertSessionWithSegmentsIdempotent(entity, segEntities)) {
                    sessionsInserted++
                }
            }

            val existingLegacy = sessionDao.getAllLegacyRecordsSnapshot()
                .map { "${it.localDate}|${it.durationMs}|${it.label}" }
                .toSet()
            for (dto in payload.legacyRecords) {
                val key = "${dto.localDate}|${dto.durationMs}|${dto.label}"
                if (key !in existingLegacy) {
                    sessionDao.insertLegacyRecord(
                        LegacyFocusRecordEntity(
                            localDate = dto.localDate,
                            durationMs = dto.durationMs,
                            label = dto.label,
                            createdAtEpochMs = dto.createdAtEpochMs
                        )
                    )
                    legacyInserted++
                }
            }

            val existingTasks = database.taskDao().getAllTasksSnapshot()
                .map { "${it.title}|${it.createdAtEpochMs}" }
                .toSet()
            for (dto in payload.tasks) {
                val key = "${dto.title}|${dto.createdAtEpochMs}"
                if (key !in existingTasks) {
                    database.taskDao().insertTask(
                        TaskEntity(
                            title = dto.title,
                            description = dto.description,
                            priorityLevel = dto.priorityLevel,
                            dueDateEpochMs = dto.dueDateEpochMs,
                            category = dto.category,
                            subject = dto.subject,
                            estimatedMinutes = dto.estimatedMinutes,
                            progressPercent = dto.progressPercent,
                            isCompleted = dto.isCompleted,
                            completedAtEpochMs = dto.completedAtEpochMs,
                            createdAtEpochMs = dto.createdAtEpochMs,
                            updatedAtEpochMs = dto.updatedAtEpochMs
                        )
                    )
                    tasksInserted++
                }
            }

            val existingMoods = database.moodDao().getAllMoodsSnapshot()
                .map { it.timestampEpochMs }
                .toSet()
            for (dto in payload.moods) {
                if (dto.timestampEpochMs !in existingMoods) {
                    database.moodDao().insertMood(
                        MoodEntryEntity(
                            localDate = dto.localDate,
                            timestampEpochMs = dto.timestampEpochMs,
                            moodType = dto.moodType,
                            note = dto.note
                        )
                    )
                    moodsInserted++
                }
            }

            for (dto in payload.blockedApps) {
                database.blockedAppDao().addBlockedApp(
                    BlockedAppEntity(
                        packageName = dto.packageName,
                        appLabel = dto.appLabel,
                        addedAtEpochMs = dto.addedAtEpochMs
                    )
                )
            }
        }

        val currentSettings = settingsDataStore.getUserSettingsSnapshot()
        val restoredTheme = runCatching { AppThemeMode.valueOf(payload.settings.themeMode) }
            .getOrDefault(AppThemeMode.LIGHT)
        settingsDataStore.applySettings(
            UserSettings(
                displayName = payload.settings.displayName,
                themeMode = restoredTheme,
                calmModeEnabled = payload.settings.calmModeEnabled,
                dailyGoalMinutes = payload.settings.dailyGoalMinutes,
                timerNotificationsEnabled = payload.settings.timerNotificationsEnabled,
                completionAlertsEnabled = payload.settings.completionAlertsEnabled,
                dailyReminderEnabled = payload.settings.dailyReminderEnabled,
                appBlockingEnabled = payload.settings.appBlockingEnabled,
                historicalBestStreak = maxOf(
                    currentSettings.historicalBestStreak,
                    payload.settings.historicalBestStreak
                )
            )
        )

        RestoreResult(
            sessionsRestored = sessionsInserted,
            tasksRestored = tasksInserted,
            moodsRestored = moodsInserted,
            legacyRecordsRestored = legacyInserted
        )
    }
}
