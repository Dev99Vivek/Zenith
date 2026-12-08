package com.example

import com.example.analytics.FocusAnalyticsEngine
import com.example.analytics.ScreenTimeAnalyticsEngine
import com.example.analytics.UsageEventRecord
import com.example.data.ActiveTimerSnapshot
import com.example.data.TimerRunStatus
import com.example.database.FocusSessionEntity
import com.example.database.LegacyFocusRecordEntity
import com.example.database.TaskEntity
import com.example.domain.ActiveInterval
import com.example.domain.SessionTimeSplitter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class ZenithDomainAndAnalyticsTest {

    private val utcZone: ZoneId = ZoneId.of("UTC")

    @Test
    fun `focus timer tracks active time accurately and excludes paused intervals`() {
        val t0 = 1_700_000_000_000L
        val plannedMs = 25 * 60_000L

        // Run for 10 minutes -> Pause for 5 minutes -> Resume for 8 minutes
        val tPause = t0 + 10 * 60_000L
        val tResume = tPause + 5 * 60_000L
        val tCheck = tResume + 8 * 60_000L

        val initial = ActiveTimerSnapshot(
            sessionId = "sess-pause-test",
            status = TimerRunStatus.RUNNING,
            plannedDurationMs = plannedMs,
            sessionStartEpochMs = t0,
            accumulatedActiveMs = 0L,
            accumulatedPausedMs = 0L,
            lastStateChangeEpochMs = t0,
            label = "Writing",
            blockAppsForSession = false,
            timeZoneId = "UTC",
            activeIntervalsSerialized = ""
        )

        val metricsAtPause = SessionTimeSplitter.computeMetrics(initial, tPause)
        assertEquals(10 * 60_000L, metricsAtPause.activeElapsedMs)
        assertEquals(15 * 60_000L, metricsAtPause.remainingMs)
        assertFalse(metricsAtPause.isFinished)

        val pausedSnapshot = initial.copy(
            status = TimerRunStatus.PAUSED,
            accumulatedActiveMs = metricsAtPause.activeElapsedMs,
            lastStateChangeEpochMs = tPause,
            activeIntervalsSerialized = SessionTimeSplitter.serializeIntervals(
                listOf(ActiveInterval(t0, tPause))
            )
        )

        // During pause, active elapsed stays fixed at 10m while pausedDuration grows to 5m
        val metricsWhilePaused = SessionTimeSplitter.computeMetrics(pausedSnapshot, tResume)
        assertEquals(10 * 60_000L, metricsWhilePaused.activeElapsedMs)
        assertEquals(5 * 60_000L, metricsWhilePaused.pausedDurationMs)
        assertEquals(15 * 60_000L, metricsWhilePaused.remainingMs)

        val resumedSnapshot = pausedSnapshot.copy(
            status = TimerRunStatus.RUNNING,
            accumulatedPausedMs = metricsWhilePaused.pausedDurationMs,
            lastStateChangeEpochMs = tResume
        )

        val metricsAfterResume = SessionTimeSplitter.computeMetrics(resumedSnapshot, tCheck)
        assertEquals(18 * 60_000L, metricsAfterResume.activeElapsedMs)
        assertEquals(7 * 60_000L, metricsAfterResume.remainingMs)
        assertEquals(5 * 60_000L, metricsAfterResume.pausedDurationMs)

        val finalIntervals = SessionTimeSplitter.collectFinalActiveIntervals(resumedSnapshot, tCheck)
        assertEquals(2, finalIntervals.size)
        assertEquals(18 * 60_000L, finalIntervals.sumOf { it.durationMs })
    }

    @Test
    fun `process death recovery caps completed session cleanly at planned duration`() {
        val t0 = 1_700_000_000_000L
        val plannedMs = 30 * 60_000L
        val snapshot = ActiveTimerSnapshot(
            sessionId = "sess-recovery-cap",
            status = TimerRunStatus.RUNNING,
            plannedDurationMs = plannedMs,
            sessionStartEpochMs = t0,
            accumulatedActiveMs = 0L,
            accumulatedPausedMs = 0L,
            lastStateChangeEpochMs = t0,
            label = "Deep Work",
            blockAppsForSession = true,
            timeZoneId = "UTC",
            activeIntervalsSerialized = ""
        )

        // Process wakes up 2 hours later after phone reboot
        val wakeUpMs = t0 + 120 * 60_000L
        val metrics = SessionTimeSplitter.computeMetrics(snapshot, wakeUpMs)
        assertTrue(metrics.isFinished)
        assertEquals(plannedMs, metrics.activeElapsedMs)
        assertEquals(0L, metrics.remainingMs)
        assertEquals(t0 + plannedMs, metrics.effectiveEndEpochMs)

        val intervals = SessionTimeSplitter.collectFinalActiveIntervals(snapshot, wakeUpMs)
        assertEquals(plannedMs, intervals.sumOf { it.durationMs })
    }

    @Test
    fun `midnight crossing session splits into correct dates and hours with single sessionId`() {
        val start = ZonedDateTime.of(2026, 12, 8, 23, 30, 0, 0, utcZone).toInstant().toEpochMilli()
        val end = ZonedDateTime.of(2026, 12, 9, 1, 15, 0, 0, utcZone).toInstant().toEpochMilli()

        val segments = SessionTimeSplitter.splitIntervalsIntoSegments(
            sessionId = "sess-midnight-1",
            intervals = listOf(ActiveInterval(start, end)),
            zoneId = utcZone
        )

        assertEquals(3, segments.size)
        assertTrue(segments.all { it.sessionId == "sess-midnight-1" })

        val day1Hour23 = segments.first { it.localDate == "2026-12-08" && it.hourOfDay == 23 }
        val day2Hour0 = segments.first { it.localDate == "2026-12-09" && it.hourOfDay == 0 }
        val day2Hour1 = segments.first { it.localDate == "2026-12-09" && it.hourOfDay == 1 }

        assertEquals(30 * 60_000L, day1Hour23.activeDurationMs)
        assertEquals(60 * 60_000L, day2Hour0.activeDurationMs)
        assertEquals(15 * 60_000L, day2Hour1.activeDurationMs)
        assertEquals(105 * 60_000L, segments.sumOf { it.activeDurationMs })
    }

    @Test
    fun `daily and weekly analytics aggregate correctly including legacy time`() {
        val day1Start = ZonedDateTime.of(2026, 12, 7, 10, 0, 0, 0, utcZone).toInstant().toEpochMilli()
        val day1End = day1Start + 90 * 60_000L
        val day2Start = ZonedDateTime.of(2026, 12, 8, 14, 0, 0, 0, utcZone).toInstant().toEpochMilli()
        val day2End = day2Start + 45 * 60_000L

        val segs1 = SessionTimeSplitter.splitIntervalsIntoSegments("s1", listOf(ActiveInterval(day1Start, day1End)), utcZone)
        val segs2 = SessionTimeSplitter.splitIntervalsIntoSegments("s2", listOf(ActiveInterval(day2Start, day2End)), utcZone)
        val legacy = listOf(
            LegacyFocusRecordEntity(
                id = 1,
                localDate = "2026-12-08",
                durationMs = 15 * 60_000L,
                label = "Offline reading",
                createdAtEpochMs = day2End
            )
        )
        val sessions = listOf(
            FocusSessionEntity("s1", day1Start, day1End, 90 * 60_000L, 0L, 90 * 60_000L, true, "", "UTC"),
            FocusSessionEntity("s2", day2Start, day2End, 45 * 60_000L, 0L, 45 * 60_000L, true, "", "UTC")
        )

        val todaySummary = FocusAnalyticsEngine.computeDailySummary(
            date = LocalDate.of(2026, 12, 8),
            sessions = sessions,
            segments = segs1 + segs2,
            legacyRecords = legacy,
            goalMinutes = 60,
            zoneId = utcZone
        )
        assertEquals(60 * 60_000L, todaySummary.totalFocusMs)
        assertEquals(1, todaySummary.completedSessionsCount)
        assertEquals(1.0f, todaySummary.goalCompletionFraction, 0.001f)

        val weekly = FocusAnalyticsEngine.computeWeeklySummary(
            referenceDate = LocalDate.of(2026, 12, 8),
            segments = segs1 + segs2,
            legacyRecords = legacy,
            goalMinutes = 60
        )
        assertEquals(7, weekly.days.size)
        assertEquals(150 * 60_000L, weekly.totalWeeklyFocusMs)
        assertNotNull(weekly.mostProductiveDay)
        assertEquals("2026-12-07", weekly.mostProductiveDay?.isoDate)
        assertEquals(2, weekly.qualifiedDaysCount)
    }

    @Test
    fun `streak calculation handles consecutive qualifying days, missed days, and historical best`() {
        val today = LocalDate.of(2026, 12, 8)
        val totals = mapOf(
            "2026-11-01" to 70 * 60_000L,
            "2026-11-02" to 65 * 60_000L,
            "2026-11-03" to 60 * 60_000L,
            "2026-11-04" to 80 * 60_000L, // 4-day historical run
            // Missed days in between
            "2026-12-06" to 60 * 60_000L,
            "2026-12-07" to 65 * 60_000L,
            "2026-12-08" to 20 * 60_000L  // Today below 60m goal yet
        )

        val streak = FocusAnalyticsEngine.computeStreaks(
            today = today,
            dailyTotalsMs = totals,
            goalMinutes = 60,
            historicalBestStreak = 5
        )
        // Yesterday & day before qualified -> active 2-day streak while today is still in progress
        assertEquals(2, streak.currentStreak)
        assertFalse(streak.todayQualified)
        // Preserves higher historicalBestStreak (5 > 4)
        assertEquals(5, streak.bestStreak)

        // If yesterday was missed and today is unqualified -> streak drops to 0
        val brokenStreak = FocusAnalyticsEngine.computeStreaks(
            today = today,
            dailyTotalsMs = mapOf("2026-12-05" to 90 * 60_000L),
            goalMinutes = 60,
            historicalBestStreak = 5
        )
        assertEquals(0, brokenStreak.currentStreak)
        assertEquals(5, brokenStreak.bestStreak)
    }

    @Test
    fun `transparent daily productivity score applies 60-30-10 weighting`() {
        val today = LocalDate.of(2026, 12, 8)
        val noonToday = ZonedDateTime.of(2026, 12, 8, 12, 0, 0, 0, utcZone).toInstant().toEpochMilli()

        val tasks = listOf(
            TaskEntity(id = 1, title = "Done 1", isCompleted = true, progressPercent = 100, completedAtEpochMs = noonToday),
            TaskEntity(id = 2, title = "Pending 1", isCompleted = false, progressPercent = 40)
        )

        val breakdown = FocusAnalyticsEngine.computeDailyProductivityScore(
            todayFocusMs = 30 * 60_000L, // 50% of 60m goal -> 30 pts
            dailyGoalMinutes = 60,
            allTasks = tasks,            // 1 of 2 tasks -> 15 pts
            hasMoodCheckInToday = true,  // checked in -> 10 pts
            today = today,
            zoneId = utcZone
        )

        assertEquals(30, breakdown.focusPoints)
        assertEquals(15, breakdown.taskPoints)
        assertEquals(10, breakdown.moodPoints)
        assertEquals(55, breakdown.totalScore)
    }

    @Test
    fun `screen time aggregator clamps midnight boundaries and ranks apps accurately`() {
        val refDate = LocalDate.of(2026, 12, 8)
        val midnight = ZonedDateTime.of(2026, 12, 8, 0, 0, 0, 0, utcZone).toInstant().toEpochMilli()
        val windowEnd = ZonedDateTime.of(2026, 12, 8, 12, 0, 0, 0, utcZone).toInstant().toEpochMilli()

        val events = listOf(
            // App A started 15 min BEFORE midnight, closed 20 min AFTER midnight -> only 20m counts for Dec 8
            UsageEventRecord("com.test.alpha", midnight - 15 * 60_000L, isForegroundStart = true, isForegroundEnd = false),
            UsageEventRecord("com.test.alpha", midnight + 20 * 60_000L, isForegroundStart = false, isForegroundEnd = true),
            // App B used for 45 min at 09:00
            UsageEventRecord("com.test.beta", midnight + 9 * 3_600_000L, isForegroundStart = true, isForegroundEnd = false),
            UsageEventRecord("com.test.beta", midnight + 9 * 3_600_000L + 45 * 60_000L, isForegroundStart = false, isForegroundEnd = true)
        )

        val report = ScreenTimeAnalyticsEngine.aggregateUsageEvents(
            events = events,
            windowStartMs = midnight,
            windowEndMs = windowEnd,
            referenceDate = refDate,
            rangeDays = 1,
            zoneId = utcZone
        )

        assertEquals(65 * 60_000L, report.totalScreenTimeMs)
        assertEquals(2, report.apps.size)
        assertEquals("com.test.beta", report.apps[0].packageName)
        assertEquals(45 * 60_000L, report.apps[0].totalUsageMs)
        assertEquals("com.test.alpha", report.apps[1].packageName)
        assertEquals(20 * 60_000L, report.apps[1].totalUsageMs)
        assertEquals(20 * 60_000L, report.hourlyBuckets[0].usageMs)
        assertEquals(45 * 60_000L, report.hourlyBuckets[9].usageMs)
    }
}
