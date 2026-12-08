package com.example.analytics

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import com.example.permissions.PermissionManager
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class UsageEventRecord(
    val packageName: String,
    val timestampMs: Long,
    val isForegroundStart: Boolean,
    val isForegroundEnd: Boolean
)

data class AppUsageEntry(
    val packageName: String,
    val appName: String,
    val totalUsageMs: Long,
    val icon: Drawable? = null
)

data class HourlyUsageBucket(
    val hour: Int,
    val usageMs: Long
)

data class DailyUsageBucket(
    val date: LocalDate,
    val isoDate: String,
    val usageMs: Long
)

data class ScreenTimeReport(
    val hasPermission: Boolean,
    val totalScreenTimeMs: Long,
    val hourlyBuckets: List<HourlyUsageBucket>,
    val dailyBuckets: List<DailyUsageBucket>,
    val apps: List<AppUsageEntry>,
    val isDataUnavailable: Boolean = false
)

/**
 * Real Android UsageStatsManager analytics engine.
 * Never fabricates usage statistics; gracefully handles revoked permissions,
 * timezone changes, midnight boundaries, and unavailable UsageEvents.
 */
class ScreenTimeAnalyticsEngine(private val context: Context) {

    fun loadReport(
        rangeDays: Int, // 1 for Today, 7 for 7 Days
        zoneId: ZoneId = ZoneId.systemDefault(),
        nowEpochMs: Long = System.currentTimeMillis()
    ): ScreenTimeReport {
        val hasPerm = PermissionManager.hasUsageStatsPermission(context)
        val today = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
        val safeRange = rangeDays.coerceIn(1, 7)
        val startDate = today.minusDays((safeRange - 1).toLong())

        if (!hasPerm) {
            return emptyReport(
                hasPermission = false,
                startDate = startDate,
                rangeDays = safeRange
            )
        }

        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyReport(hasPermission = true, startDate = startDate, rangeDays = safeRange, unavailable = true)

        val windowStartMs = startDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val windowEndMs = nowEpochMs.coerceAtLeast(windowStartMs)

        // Query a 2-hour lookback before windowStart so apps already open at midnight are accounted for
        val queryStartMs = (windowStartMs - 2 * 3_600_000L).coerceAtLeast(0L)
        val rawEvents = mutableListOf<UsageEventRecord>()

        val events = runCatching {
            usageStatsManager.queryEvents(queryStartMs, windowEndMs)
        }.getOrNull()

        if (events != null) {
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val pkg = event.packageName ?: continue
                val isStart = isResumeEvent(event.eventType)
                val isEnd = isPauseEvent(event.eventType)
                if (isStart || isEnd) {
                    rawEvents.add(
                        UsageEventRecord(
                            packageName = pkg,
                            timestampMs = event.timeStamp,
                            isForegroundStart = isStart,
                            isForegroundEnd = isEnd
                        )
                    )
                }
            }
        }

        val computed = aggregateUsageEvents(
            events = rawEvents,
            windowStartMs = windowStartMs,
            windowEndMs = windowEndMs,
            referenceDate = today,
            rangeDays = safeRange,
            zoneId = zoneId
        )

        // Attach real app names and icons via PackageManager
        val pm = context.packageManager
        val resolvedApps = computed.apps.map { entry ->
            val resolvedName = resolveAppLabel(pm, entry.packageName)
            val resolvedIcon = resolveAppIcon(pm, entry.packageName)
            entry.copy(appName = resolvedName, icon = resolvedIcon)
        }

        return computed.copy(
            hasPermission = true,
            apps = resolvedApps
        )
    }

    private fun isResumeEvent(eventType: Int): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                @Suppress("DEPRECATION")
                eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
        } else {
            @Suppress("DEPRECATION")
            eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
        }
    }

    private fun isPauseEvent(eventType: Int): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            eventType == UsageEvents.Event.ACTIVITY_PAUSED ||
                eventType == UsageEvents.Event.ACTIVITY_STOPPED ||
                eventType == UsageEvents.Event.SCREEN_NON_INTERACTIVE ||
                @Suppress("DEPRECATION")
                eventType == UsageEvents.Event.MOVE_TO_BACKGROUND
        } else {
            @Suppress("DEPRECATION")
            eventType == UsageEvents.Event.MOVE_TO_BACKGROUND ||
                eventType == UsageEvents.Event.SCREEN_NON_INTERACTIVE
        }
    }

    private fun resolveAppLabel(pm: PackageManager, packageName: String): String {
        return runCatching {
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString()
        }.getOrElse { packageName.substringAfterLast('.') }
    }

    private fun resolveAppIcon(pm: PackageManager, packageName: String): Drawable? {
        return runCatching { pm.getApplicationIcon(packageName) }.getOrNull()
    }

    companion object {
        private const val MAX_SINGLE_UNCLOSED_INTERVAL_MS = 3 * 3_600_000L

        fun emptyReport(
            hasPermission: Boolean,
            startDate: LocalDate,
            rangeDays: Int,
            unavailable: Boolean = false
        ): ScreenTimeReport {
            return ScreenTimeReport(
                hasPermission = hasPermission,
                totalScreenTimeMs = 0L,
                hourlyBuckets = (0..23).map { HourlyUsageBucket(it, 0L) },
                dailyBuckets = (0 until rangeDays).map { offset ->
                    val d = startDate.plusDays(offset.toLong())
                    DailyUsageBucket(d, d.toString(), 0L)
                },
                apps = emptyList(),
                isDataUnavailable = unavailable
            )
        }

        /**
         * Pure, timezone- and midnight-aware UsageEvents aggregator.
         * Pairs foreground start/end events per package, clamps intervals strictly to
         * [windowStartMs, windowEndMs], splits across calendar date and hour boundaries,
         * and returns exact app totals, hourly buckets (for referenceDate), and daily buckets.
         */
        fun aggregateUsageEvents(
            events: List<UsageEventRecord>,
            windowStartMs: Long,
            windowEndMs: Long,
            referenceDate: LocalDate,
            rangeDays: Int,
            zoneId: ZoneId
        ): ScreenTimeReport {
            val safeRange = rangeDays.coerceIn(1, 7)
            val startDate = referenceDate.minusDays((safeRange - 1).toLong())
            if (events.isEmpty() || windowEndMs <= windowStartMs) {
                return emptyReport(hasPermission = true, startDate = startDate, rangeDays = safeRange)
            }

            val sorted = events.sortedBy { it.timestampMs }
            val activeStarts = mutableMapOf<String, Long>()
            val appTotals = mutableMapOf<String, Long>()
            val hourlyTotalsForToday = LongArray(24)
            val dailyTotals = mutableMapOf<LocalDate, Long>()

            val refIso = referenceDate.toString()

            fun recordClampedInterval(pkg: String, rawStart: Long, rawEnd: Long) {
                if (rawEnd <= rawStart) return
                // Guard against stale unclosed background events
                val boundedEnd = minOf(rawEnd, rawStart + MAX_SINGLE_UNCLOSED_INTERVAL_MS)
                val clampedStart = maxOf(rawStart, windowStartMs)
                val clampedEnd = minOf(boundedEnd, windowEndMs)
                if (clampedEnd <= clampedStart) return

                val duration = clampedEnd - clampedStart
                appTotals[pkg] = (appTotals[pkg] ?: 0L) + duration

                var cursor = clampedStart
                while (cursor < clampedEnd) {
                    val zdt = Instant.ofEpochMilli(cursor).atZone(zoneId)
                    val nextHour = zdt.truncatedTo(ChronoUnit.HOURS).plusHours(1)
                    val nextHourMs = nextHour.toInstant().toEpochMilli().coerceAtLeast(cursor + 1L)
                    val sliceEnd = minOf(clampedEnd, nextHourMs)
                    val sliceDuration = (sliceEnd - cursor).coerceAtLeast(0L)

                    val sliceDate = zdt.toLocalDate()
                    dailyTotals[sliceDate] = (dailyTotals[sliceDate] ?: 0L) + sliceDuration
                    if (sliceDate.toString() == refIso && zdt.hour in 0..23) {
                        hourlyTotalsForToday[zdt.hour] += sliceDuration
                    }
                    cursor = sliceEnd
                }
            }

            for (ev in sorted) {
                if (ev.isForegroundStart) {
                    // Close any previously open package if OS missed its pause event
                    activeStarts[ev.packageName] = ev.timestampMs
                } else if (ev.isForegroundEnd) {
                    val startedAt = activeStarts.remove(ev.packageName)
                    if (startedAt != null) {
                        recordClampedInterval(ev.packageName, startedAt, ev.timestampMs)
                    } else if (ev.timestampMs > windowStartMs && ev.packageName.isNotBlank()) {
                        // Screen-non-interactive closes all active foreground apps
                        val openPackages = activeStarts.keys.toList()
                        for (openPkg in openPackages) {
                            val openStart = activeStarts.remove(openPkg)
                            if (openStart != null) {
                                recordClampedInterval(openPkg, openStart, ev.timestampMs)
                            }
                        }
                    }
                }
            }

            // Close any app still actively in foreground at windowEndMs
            for ((pkg, startTs) in activeStarts) {
                if (startTs <= windowEndMs) {
                    recordClampedInterval(pkg, startTs, windowEndMs)
                }
            }

            val sortedApps = appTotals.entries
                .filter { it.value >= 1_000L }
                .sortedByDescending { it.value }
                .map { (pkg, ms) ->
                    AppUsageEntry(
                        packageName = pkg,
                        appName = pkg.substringAfterLast('.'),
                        totalUsageMs = ms
                    )
                }

            val dailyBuckets = (0 until safeRange).map { offset ->
                val d = startDate.plusDays(offset.toLong())
                DailyUsageBucket(
                    date = d,
                    isoDate = d.toString(),
                    usageMs = dailyTotals[d] ?: 0L
                )
            }

            val totalMs = sortedApps.sumOf { it.totalUsageMs }
            val hourlyBuckets = (0..23).map { h -> HourlyUsageBucket(h, hourlyTotalsForToday[h]) }

            return ScreenTimeReport(
                hasPermission = true,
                totalScreenTimeMs = totalMs,
                hourlyBuckets = hourlyBuckets,
                dailyBuckets = dailyBuckets,
                apps = sortedApps
            )
        }
    }
}
