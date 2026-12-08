package com.example.analytics

import com.example.database.FocusSessionEntity
import com.example.database.FocusSessionSegmentEntity
import com.example.database.LegacyFocusRecordEntity
import com.example.database.TaskEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

data class HourlyFocusBucket(
    val hour: Int, // 0..23
    val durationMs: Long
)

data class DailyFocusBucket(
    val date: LocalDate,
    val isoDate: String,
    val durationMs: Long,
    val metGoal: Boolean
)

data class DailyFocusSummary(
    val date: LocalDate,
    val totalFocusMs: Long,
    val completedSessionsCount: Int,
    val goalMinutes: Int,
    val goalCompletionFraction: Float,
    val hourlyBuckets: List<HourlyFocusBucket>
)

data class WeeklyFocusSummary(
    val days: List<DailyFocusBucket>, // 7 days ascending ending on referenceDate
    val totalWeeklyFocusMs: Long,
    val averageDailyFocusMs: Long,
    val mostProductiveDay: DailyFocusBucket?,
    val qualifiedDaysCount: Int,
    val weeklyGoalFraction: Float
)

data class StreakSummary(
    val currentStreak: Int,
    val bestStreak: Int,
    val todayQualified: Boolean,
    val totalQualifyingDays: Int
)

/**
 * Transparent Daily Productivity Score (0..100) weighted per confirmed user rules:
 * - Focus Goal: 60 points (proportional up to 100% of daily goal)
 * - Tasks Completed: 30 points (ratio of tasks completed today / active+completed today, or 100% if no tasks due/pending and at least one completed today)
 * - Daily Mood Check-in: 10 points (awarded once a mood check-in is logged today)
 */
data class ProductivityScoreBreakdown(
    val totalScore: Int,
    val focusPoints: Int,
    val focusMaxPoints: Int = 60,
    val focusDetail: String,
    val taskPoints: Int,
    val taskMaxPoints: Int = 30,
    val taskDetail: String,
    val moodPoints: Int,
    val moodMaxPoints: Int = 10,
    val moodDetail: String
)

object FocusAnalyticsEngine {

    /**
     * Aggregates daily totals (in milliseconds) combining midnight-split focus segments
     * and earlier/legacy focus records, keyed by ISO-8601 date string.
     */
    fun combineDailyTotalsMs(
        segments: List<FocusSessionSegmentEntity>,
        legacyRecords: List<LegacyFocusRecordEntity>
    ): Map<String, Long> {
        val map = mutableMapOf<String, Long>()
        for (segment in segments) {
            if (segment.activeDurationMs > 0L) {
                map[segment.localDate] = (map[segment.localDate] ?: 0L) + segment.activeDurationMs
            }
        }
        for (legacy in legacyRecords) {
            if (legacy.durationMs > 0L) {
                map[legacy.localDate] = (map[legacy.localDate] ?: 0L) + legacy.durationMs
            }
        }
        return map
    }

    fun computeDailySummary(
        date: LocalDate,
        sessions: List<FocusSessionEntity>,
        segments: List<FocusSessionSegmentEntity>,
        legacyRecords: List<LegacyFocusRecordEntity>,
        goalMinutes: Int,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): DailyFocusSummary {
        val isoDate = date.toString()
        val hourlyMap = LongArray(24)
        var segmentTotalMs = 0L

        for (seg in segments) {
            if (seg.localDate == isoDate && seg.hourOfDay in 0..23) {
                hourlyMap[seg.hourOfDay] += seg.activeDurationMs.coerceAtLeast(0L)
                segmentTotalMs += seg.activeDurationMs.coerceAtLeast(0L)
            }
        }

        val legacyTotalMs = legacyRecords
            .filter { it.localDate == isoDate }
            .sumOf { it.durationMs.coerceAtLeast(0L) }

        val totalMs = segmentTotalMs + legacyTotalMs

        val completedCount = sessions.count { session ->
            val sZone = runCatching { ZoneId.of(session.timeZoneId) }.getOrDefault(zoneId)
            val startDate = Instant.ofEpochMilli(session.startEpochMs).atZone(sZone).toLocalDate()
            val endDate = Instant.ofEpochMilli(session.endEpochMs).atZone(sZone).toLocalDate()
            session.completed && (startDate == date || endDate == date)
        }

        val goalMs = (goalMinutes.coerceAtLeast(1)) * 60_000L
        val completionFraction = (totalMs.toFloat() / goalMs.toFloat()).coerceIn(0f, 1f)

        return DailyFocusSummary(
            date = date,
            totalFocusMs = totalMs,
            completedSessionsCount = completedCount,
            goalMinutes = goalMinutes,
            goalCompletionFraction = completionFraction,
            hourlyBuckets = (0..23).map { hour -> HourlyFocusBucket(hour, hourlyMap[hour]) }
        )
    }

    fun computeWeeklySummary(
        referenceDate: LocalDate,
        segments: List<FocusSessionSegmentEntity>,
        legacyRecords: List<LegacyFocusRecordEntity>,
        goalMinutes: Int
    ): WeeklyFocusSummary {
        val dailyTotals = combineDailyTotalsMs(segments, legacyRecords)
        val goalMs = goalMinutes.coerceAtLeast(1) * 60_000L

        val days = (6 downTo 0).map { daysAgo ->
            val d = referenceDate.minusDays(daysAgo.toLong())
            val iso = d.toString()
            val total = dailyTotals[iso] ?: 0L
            DailyFocusBucket(
                date = d,
                isoDate = iso,
                durationMs = total,
                metGoal = total >= goalMs
            )
        }

        val totalWeeklyMs = days.sumOf { it.durationMs }
        val avgDailyMs = totalWeeklyMs / 7L
        val mostProductive = days.filter { it.durationMs > 0L }.maxByOrNull { it.durationMs }
        val qualifiedCount = days.count { it.metGoal }
        val weeklyGoalTargetMs = goalMs * 7L
        val weeklyFraction = if (weeklyGoalTargetMs > 0L) {
            (totalWeeklyMs.toFloat() / weeklyGoalTargetMs.toFloat()).coerceIn(0f, 1f)
        } else 0f

        return WeeklyFocusSummary(
            days = days,
            totalWeeklyFocusMs = totalWeeklyMs,
            averageDailyFocusMs = avgDailyMs,
            mostProductiveDay = mostProductive,
            qualifiedDaysCount = qualifiedCount,
            weeklyGoalFraction = weeklyFraction
        )
    }

    /**
     * Calculates current & best streak strictly from actual saved daily focus totals
     * (never from app opens).
     *
     * Rules:
     * - A day qualifies if combined active focus (segments + legacy) >= dailyGoalMinutes.
     * - Current streak counts consecutive qualifying days ending today, OR ending yesterday
     *   if today has not yet reached the goal (giving the user the full day before breaking).
     * - If yesterday was missed and today is not yet qualified, currentStreak = 0.
     * - Best streak preserves historical peak via [historicalBestStreak].
     */
    fun computeStreaks(
        today: LocalDate,
        dailyTotalsMs: Map<String, Long>,
        goalMinutes: Int,
        historicalBestStreak: Int = 0
    ): StreakSummary {
        val thresholdMs = goalMinutes.coerceAtLeast(1) * 60_000L
        val qualifyingDates = dailyTotalsMs
            .filterValues { it >= thresholdMs }
            .keys
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .sorted()

        val qualifyingSet = qualifyingDates.toSet()
        val todayQualified = today in qualifyingSet

        // Current streak
        var currentStreak = 0
        var cursor = if (todayQualified) today else today.minusDays(1)
        while (cursor in qualifyingSet) {
            currentStreak++
            cursor = cursor.minusDays(1)
        }

        // Longest historical run from stored totals
        var longestCalculated = 0
        var running = 0
        var prevDate: LocalDate? = null
        for (date in qualifyingDates) {
            if (prevDate != null && prevDate.plusDays(1) == date) {
                running++
            } else {
                running = 1
            }
            if (running > longestCalculated) {
                longestCalculated = running
            }
            prevDate = date
        }

        val bestStreak = maxOf(longestCalculated, currentStreak, historicalBestStreak)

        return StreakSummary(
            currentStreak = currentStreak,
            bestStreak = bestStreak,
            todayQualified = todayQualified,
            totalQualifyingDays = qualifyingSet.size
        )
    }

    /**
     * Transparent 60 / 30 / 10 Daily Productivity Score.
     */
    fun computeDailyProductivityScore(
        todayFocusMs: Long,
        dailyGoalMinutes: Int,
        allTasks: List<TaskEntity>,
        hasMoodCheckInToday: Boolean,
        today: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ProductivityScoreBreakdown {
        // 1. Focus Goal (60 points)
        val goalMs = dailyGoalMinutes.coerceAtLeast(1) * 60_000L
        val focusRatio = (todayFocusMs.toDouble() / goalMs.toDouble()).coerceIn(0.0, 1.0)
        val focusPoints = (focusRatio * 60.0).roundToInt().coerceIn(0, 60)
        val focusMinutesDone = (todayFocusMs / 60_000L).toInt()
        val focusDetail = "${focusMinutesDone}m / ${dailyGoalMinutes}m goal (${(focusRatio * 100).roundToInt()}%)"

        // 2. Tasks Completed (30 points)
        val completedToday = allTasks.count { task ->
            task.isCompleted && task.completedAtEpochMs?.let { ts ->
                Instant.ofEpochMilli(ts).atZone(zoneId).toLocalDate() == today
            } == true
        }
        val pendingCount = allTasks.count { !it.isCompleted }
        val denominator = completedToday + pendingCount
        val taskRatio = when {
            denominator == 0 -> 0.0
            else -> (completedToday.toDouble() / denominator.toDouble()).coerceIn(0.0, 1.0)
        }
        val taskPoints = (taskRatio * 30.0).roundToInt().coerceIn(0, 30)
        val taskDetail = when {
            denominator == 0 -> "No tasks tracked yet"
            else -> "$completedToday completed today of $denominator active tasks"
        }

        // 3. Mood Check-in (10 points)
        val moodPoints = if (hasMoodCheckInToday) 10 else 0
        val moodDetail = if (hasMoodCheckInToday) "Daily mood logged" else "Pending daily check-in"

        return ProductivityScoreBreakdown(
            totalScore = (focusPoints + taskPoints + moodPoints).coerceIn(0, 100),
            focusPoints = focusPoints,
            focusDetail = focusDetail,
            taskPoints = taskPoints,
            taskDetail = taskDetail,
            moodPoints = moodPoints,
            moodDetail = moodDetail
        )
    }
}
