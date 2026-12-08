package com.example.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "focus_sessions")
data class FocusSessionEntity(
    @PrimaryKey
    val sessionId: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val activeDurationMs: Long,
    val pausedDurationMs: Long,
    val plannedDurationMs: Long,
    val completed: Boolean,
    val label: String = "",
    val timeZoneId: String
)

@Entity(
    tableName = "focus_session_segments",
    foreignKeys = [
        ForeignKey(
            entity = FocusSessionEntity::class,
            parentColumns = ["sessionId"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["localDate"]),
        Index(value = ["localDate", "hourOfDay"])
    ]
)
data class FocusSessionSegmentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val sessionId: String,
    val localDate: String, // ISO-8601 YYYY-MM-DD in session timezone
    val hourOfDay: Int,    // 0..23
    val activeDurationMs: Long
)

@Entity(
    tableName = "legacy_focus_records",
    indices = [Index(value = ["localDate"])]
)
data class LegacyFocusRecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val localDate: String, // ISO-8601 YYYY-MM-DD
    val durationMs: Long,
    val label: String,
    val createdAtEpochMs: Long
)

enum class TaskPriority(val level: Int, val displayName: String) {
    LOW(0, "Low"),
    MEDIUM(1, "Medium"),
    HIGH(2, "High"),
    URGENT(3, "Urgent");

    companion object {
        fun fromLevel(level: Int): TaskPriority = entries.firstOrNull { it.level == level } ?: MEDIUM
    }
}

@Entity(
    tableName = "tasks",
    indices = [Index(value = ["isCompleted"]), Index(value = ["dueDateEpochMs"])]
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val description: String = "",
    val priorityLevel: Int = TaskPriority.MEDIUM.level,
    val dueDateEpochMs: Long? = null,
    val category: String = "General",
    val subject: String = "",
    val estimatedMinutes: Int = 30,
    val progressPercent: Int = 0,
    val isCompleted: Boolean = false,
    val completedAtEpochMs: Long? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

enum class MoodType(val label: String, val scoreWeight: Int, val tagline: String) {
    ENERGIZED("Energized", 5, "High drive & clarity"),
    FOCUSED("Focused", 4, "Steady flow state"),
    CALM("Calm", 4, "Grounded & peaceful"),
    TIRED("Tired", 2, "Low battery, pace gently"),
    OVERWHELMED("Overwhelmed", 1, "Take one small step");

    companion object {
        fun fromName(name: String): MoodType = entries.firstOrNull { it.name == name } ?: CALM
    }
}

@Entity(
    tableName = "mood_entries",
    indices = [Index(value = ["localDate"]), Index(value = ["timestampEpochMs"])]
)
data class MoodEntryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val localDate: String, // ISO-8601 YYYY-MM-DD
    val timestampEpochMs: Long,
    val moodType: String,
    val note: String = ""
)

@Entity(tableName = "blocked_apps")
data class BlockedAppEntity(
    @PrimaryKey
    val packageName: String,
    val appLabel: String,
    val addedAtEpochMs: Long = System.currentTimeMillis()
)
