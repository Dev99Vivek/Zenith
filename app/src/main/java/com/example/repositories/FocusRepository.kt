package com.example.repositories

import com.example.database.DailyFocusTotalRow
import com.example.database.FocusSessionDao
import com.example.database.FocusSessionEntity
import com.example.database.FocusSessionSegmentEntity
import com.example.database.HourlyFocusRow
import com.example.database.LegacyFocusRecordEntity
import com.example.domain.ActiveInterval
import com.example.domain.SessionTimeSplitter
import com.example.utilities.TimeFormatters
import kotlinx.coroutines.flow.Flow
import java.time.ZoneId

class FocusRepository(
    private val focusSessionDao: FocusSessionDao
) {
    val allSessions: Flow<List<FocusSessionEntity>> = focusSessionDao.observeAllSessions()
    val allSegments: Flow<List<FocusSessionSegmentEntity>> = focusSessionDao.observeAllSegments()
    val dailyFocusTotals: Flow<List<DailyFocusTotalRow>> = focusSessionDao.observeDailyFocusTotals()
    val legacyRecords: Flow<List<LegacyFocusRecordEntity>> = focusSessionDao.observeLegacyRecords()

    fun observeHourlyFocusForDate(localDate: String): Flow<List<HourlyFocusRow>> =
        focusSessionDao.observeHourlyFocusForDate(localDate)

    fun observeSegmentsForDate(localDate: String): Flow<List<FocusSessionSegmentEntity>> =
        focusSessionDao.observeSegmentsForDate(localDate)

    /**
     * Saves a focus session and its midnight-split segments idempotently.
     * Uses the canonical UUID [sessionId] to guarantee duplicate sessions are never persisted
     * even across retries, process death recovery, or reboot recovery.
     */
    suspend fun saveSessionFromIntervals(
        sessionId: String,
        startEpochMs: Long,
        endEpochMs: Long,
        plannedDurationMs: Long,
        pausedDurationMs: Long,
        completed: Boolean,
        label: String,
        timeZoneId: String,
        activeIntervals: List<ActiveInterval>
    ): Boolean {
        val effectiveZone = runCatching { ZoneId.of(timeZoneId) }.getOrDefault(ZoneId.systemDefault())
        val activeDurationMs = activeIntervals.sumOf { it.durationMs }
        if (activeDurationMs < 1_000L) {
            return false // Ignore accidental sub-second taps
        }

        val segments = SessionTimeSplitter.splitIntervalsIntoSegments(
            sessionId = sessionId,
            intervals = activeIntervals,
            zoneId = effectiveZone
        )

        val session = FocusSessionEntity(
            sessionId = sessionId,
            startEpochMs = startEpochMs,
            endEpochMs = endEpochMs.coerceAtLeast(startEpochMs),
            activeDurationMs = activeDurationMs,
            pausedDurationMs = pausedDurationMs.coerceAtLeast(0L),
            plannedDurationMs = plannedDurationMs,
            completed = completed,
            label = label.trim(),
            timeZoneId = effectiveZone.id
        )

        return focusSessionDao.insertSessionWithSegmentsIdempotent(session, segments)
    }

    suspend fun insertLegacyFocusRecord(
        localDate: String,
        durationMinutes: Int,
        label: String
    ): Long {
        val safeMinutes = durationMinutes.coerceIn(1, 24 * 60)
        return focusSessionDao.insertLegacyRecord(
            LegacyFocusRecordEntity(
                localDate = localDate,
                durationMs = safeMinutes * 60_000L,
                label = label.trim().ifBlank { "Earlier focus time" },
                createdAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteSession(sessionId: String) {
        focusSessionDao.deleteSessionById(sessionId)
    }

    suspend fun deleteLegacyRecord(id: Long) {
        focusSessionDao.deleteLegacyRecord(id)
    }

    suspend fun clearAllFocusHistory() {
        focusSessionDao.clearAllSessions()
        focusSessionDao.clearLegacyRecords()
    }

    suspend fun exportFocusHistoryCsv(): String {
        val sessions = focusSessionDao.getAllSessionsSnapshot()
        val legacy = focusSessionDao.getAllLegacyRecordsSnapshot()
        val sb = StringBuilder()
        sb.appendLine("type,id,start_date,start_time,end_time,active_minutes,paused_minutes,planned_minutes,completed,label,timezone")
        for (s in sessions) {
            val zone = runCatching { ZoneId.of(s.timeZoneId) }.getOrDefault(ZoneId.systemDefault())
            val startDate = java.time.Instant.ofEpochMilli(s.startEpochMs).atZone(zone).toLocalDate().toString()
            val startTime = TimeFormatters.formatEpochTime(s.startEpochMs, zone)
            val endTime = TimeFormatters.formatEpochTime(s.endEpochMs, zone)
            val activeMin = String.format(java.util.Locale.US, "%.2f", s.activeDurationMs / 60_000.0)
            val pausedMin = String.format(java.util.Locale.US, "%.2f", s.pausedDurationMs / 60_000.0)
            val plannedMin = String.format(java.util.Locale.US, "%.2f", s.plannedDurationMs / 60_000.0)
            sb.appendLine(
                listOf(
                    "SESSION",
                    TimeFormatters.escapeCsv(s.sessionId),
                    startDate,
                    startTime,
                    endTime,
                    activeMin,
                    pausedMin,
                    plannedMin,
                    s.completed.toString(),
                    TimeFormatters.escapeCsv(s.label),
                    TimeFormatters.escapeCsv(s.timeZoneId)
                ).joinToString(",")
            )
        }
        for (l in legacy) {
            val mins = String.format(java.util.Locale.US, "%.2f", l.durationMs / 60_000.0)
            sb.appendLine(
                listOf(
                    "LEGACY",
                    "legacy-${l.id}",
                    l.localDate,
                    "",
                    "",
                    mins,
                    "0.00",
                    mins,
                    "true",
                    TimeFormatters.escapeCsv(l.label),
                    ZoneId.systemDefault().id
                ).joinToString(",")
            )
        }
        return sb.toString()
    }
}
