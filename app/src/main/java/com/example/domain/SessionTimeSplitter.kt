package com.example.domain

import com.example.data.ActiveTimerSnapshot
import com.example.data.TimerRunStatus
import com.example.database.FocusSessionSegmentEntity
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class ActiveInterval(
    val startEpochMs: Long,
    val endEpochMs: Long
) {
    val durationMs: Long get() = (endEpochMs - startEpochMs).coerceAtLeast(0L)
}

data class ComputedTimerMetrics(
    val activeElapsedMs: Long,
    val remainingMs: Long,
    val pausedDurationMs: Long,
    val isFinished: Boolean,
    val progressFraction: Float,
    val effectiveEndEpochMs: Long
)

object SessionTimeSplitter {

    fun serializeIntervals(intervals: List<ActiveInterval>): String {
        return intervals
            .filter { it.endEpochMs > it.startEpochMs }
            .joinToString(";") { "${it.startEpochMs}:${it.endEpochMs}" }
    }

    fun deserializeIntervals(serialized: String): List<ActiveInterval> {
        if (serialized.isBlank()) return emptyList()
        return serialized.split(";").mapNotNull { token ->
            val parts = token.split(":")
            if (parts.size != 2) return@mapNotNull null
            val start = parts[0].toLongOrNull() ?: return@mapNotNull null
            val end = parts[1].toLongOrNull() ?: return@mapNotNull null
            if (end > start) ActiveInterval(start, end) else null
        }
    }

    /**
     * Computes drift-free active elapsed time, remaining time, and paused time from
     * a persisted ActiveTimerSnapshot at any instant [nowEpochMs].
     * Strictly excludes paused intervals and caps active time at plannedDurationMs.
     */
    fun computeMetrics(snapshot: ActiveTimerSnapshot, nowEpochMs: Long): ComputedTimerMetrics {
        val safeNow = nowEpochMs.coerceAtLeast(snapshot.lastStateChangeEpochMs)
        return when (snapshot.status) {
            TimerRunStatus.RUNNING -> {
                val liveSegmentDelta = (safeNow - snapshot.lastStateChangeEpochMs).coerceAtLeast(0L)
                val uncappedActive = snapshot.accumulatedActiveMs + liveSegmentDelta
                val activeMs = uncappedActive.coerceAtMost(snapshot.plannedDurationMs)
                val remainingMs = (snapshot.plannedDurationMs - activeMs).coerceAtLeast(0L)
                val isFinished = uncappedActive >= snapshot.plannedDurationMs
                val overflowMs = (uncappedActive - snapshot.plannedDurationMs).coerceAtLeast(0L)
                val effectiveEnd = (safeNow - overflowMs).coerceAtLeast(snapshot.lastStateChangeEpochMs)
                val progress = if (snapshot.plannedDurationMs > 0L) {
                    (activeMs.toFloat() / snapshot.plannedDurationMs.toFloat()).coerceIn(0f, 1f)
                } else 1f
                ComputedTimerMetrics(
                    activeElapsedMs = activeMs,
                    remainingMs = remainingMs,
                    pausedDurationMs = snapshot.accumulatedPausedMs,
                    isFinished = isFinished,
                    progressFraction = progress,
                    effectiveEndEpochMs = effectiveEnd
                )
            }

            TimerRunStatus.PAUSED -> {
                val activeMs = snapshot.accumulatedActiveMs.coerceAtMost(snapshot.plannedDurationMs)
                val remainingMs = (snapshot.plannedDurationMs - activeMs).coerceAtLeast(0L)
                val livePauseDelta = (safeNow - snapshot.lastStateChangeEpochMs).coerceAtLeast(0L)
                val progress = if (snapshot.plannedDurationMs > 0L) {
                    (activeMs.toFloat() / snapshot.plannedDurationMs.toFloat()).coerceIn(0f, 1f)
                } else 1f
                ComputedTimerMetrics(
                    activeElapsedMs = activeMs,
                    remainingMs = remainingMs,
                    pausedDurationMs = snapshot.accumulatedPausedMs + livePauseDelta,
                    isFinished = false,
                    progressFraction = progress,
                    effectiveEndEpochMs = safeNow
                )
            }

            TimerRunStatus.IDLE -> ComputedTimerMetrics(
                activeElapsedMs = 0L,
                remainingMs = snapshot.plannedDurationMs,
                pausedDurationMs = 0L,
                isFinished = false,
                progressFraction = 0f,
                effectiveEndEpochMs = safeNow
            )
        }
    }

    /**
     * Builds the complete list of active intervals up to [endEpochMs], excluding any paused intervals.
     */
    fun collectFinalActiveIntervals(
        snapshot: ActiveTimerSnapshot,
        endEpochMs: Long
    ): List<ActiveInterval> {
        val completed = deserializeIntervals(snapshot.activeIntervalsSerialized).toMutableList()
        if (snapshot.status == TimerRunStatus.RUNNING) {
            val metrics = computeMetrics(snapshot, endEpochMs)
            val segmentEnd = metrics.effectiveEndEpochMs
            if (segmentEnd > snapshot.lastStateChangeEpochMs) {
                completed.add(ActiveInterval(snapshot.lastStateChangeEpochMs, segmentEnd))
            }
        }
        return completed
    }

    /**
     * Splits a list of active intervals across exact calendar date (midnight) and hour boundaries
     * in [zoneId], preserving the canonical [sessionId] on every resulting segment.
     * Handles DST transitions safely by advancing via ZonedDateTime.
     */
    fun splitIntervalsIntoSegments(
        sessionId: String,
        intervals: List<ActiveInterval>,
        zoneId: ZoneId
    ): List<FocusSessionSegmentEntity> {
        val bucketAccumulator = linkedMapOf<Pair<String, Int>, Long>()

        for (interval in intervals) {
            if (interval.endEpochMs <= interval.startEpochMs) continue
            var cursorMs = interval.startEpochMs
            val targetEndMs = interval.endEpochMs

            while (cursorMs < targetEndMs) {
                val zdt = Instant.ofEpochMilli(cursorMs).atZone(zoneId)
                val nextHourZdt = zdt.truncatedTo(ChronoUnit.HOURS).plusHours(1)
                val nextHourEpochMs = nextHourZdt.toInstant().toEpochMilli()
                    .coerceAtLeast(cursorMs + 1L) // guard against exotic TZ anomaly
                val sliceEndMs = minOf(targetEndMs, nextHourEpochMs)
                val sliceDurationMs = (sliceEndMs - cursorMs).coerceAtLeast(0L)

                if (sliceDurationMs > 0L) {
                    val dateKey = zdt.toLocalDate().toString()
                    val hourKey = zdt.hour
                    val key = dateKey to hourKey
                    bucketAccumulator[key] = (bucketAccumulator[key] ?: 0L) + sliceDurationMs
                }
                cursorMs = sliceEndMs
            }
        }

        return bucketAccumulator.entries.map { (key, durationMs) ->
            FocusSessionSegmentEntity(
                sessionId = sessionId,
                localDate = key.first,
                hourOfDay = key.second,
                activeDurationMs = durationMs
            )
        }
    }
}
