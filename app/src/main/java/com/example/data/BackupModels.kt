package com.example.data

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ZenithBackupPayload(
    val schemaVersion: Int = 1,
    val exportedAtEpochMs: Long,
    val settings: BackupSettingsDto,
    val sessions: List<BackupSessionDto>,
    val segments: List<BackupSegmentDto>,
    val legacyRecords: List<BackupLegacyRecordDto>,
    val tasks: List<BackupTaskDto>,
    val moods: List<BackupMoodDto>,
    val blockedApps: List<BackupBlockedAppDto>
)

@JsonClass(generateAdapter = true)
data class BackupSettingsDto(
    val displayName: String,
    val themeMode: String,
    val calmModeEnabled: Boolean,
    val dailyGoalMinutes: Int,
    val timerNotificationsEnabled: Boolean,
    val completionAlertsEnabled: Boolean,
    val dailyReminderEnabled: Boolean,
    val appBlockingEnabled: Boolean,
    val historicalBestStreak: Int
)

@JsonClass(generateAdapter = true)
data class BackupSessionDto(
    val sessionId: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val activeDurationMs: Long,
    val pausedDurationMs: Long,
    val plannedDurationMs: Long,
    val completed: Boolean,
    val label: String,
    val timeZoneId: String
)

@JsonClass(generateAdapter = true)
data class BackupSegmentDto(
    val sessionId: String,
    val localDate: String,
    val hourOfDay: Int,
    val activeDurationMs: Long
)

@JsonClass(generateAdapter = true)
data class BackupLegacyRecordDto(
    val localDate: String,
    val durationMs: Long,
    val label: String,
    val createdAtEpochMs: Long
)

@JsonClass(generateAdapter = true)
data class BackupTaskDto(
    val title: String,
    val description: String,
    val priorityLevel: Int,
    val dueDateEpochMs: Long?,
    val category: String,
    val subject: String,
    val estimatedMinutes: Int,
    val progressPercent: Int,
    val isCompleted: Boolean,
    val completedAtEpochMs: Long?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@JsonClass(generateAdapter = true)
data class BackupMoodDto(
    val localDate: String,
    val timestampEpochMs: Long,
    val moodType: String,
    val note: String
)

@JsonClass(generateAdapter = true)
data class BackupBlockedAppDto(
    val packageName: String,
    val appLabel: String,
    val addedAtEpochMs: Long
)
