package com.example.ui.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.database.MoodType
import com.example.ui.InsightsMode
import com.example.ui.InsightsRange
import com.example.ui.InsightsUiState
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.ChartBarItem
import com.example.ui.components.GlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.ZenithBarChart
import com.example.ui.components.ZenithEmptyState
import com.example.ui.theme.LocalZenithColors
import com.example.ui.theme.MonoFontFamily
import com.example.utilities.TimeFormatters
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun InsightsScreen(
    uiState: InsightsUiState,
    dailyGoalMinutes: Int,
    onModeChange: (InsightsMode) -> Unit,
    onRangeChange: (InsightsRange) -> Unit,
    onToggleShowAllApps: () -> Unit,
    onRefreshScreenTime: () -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onExportFocusCsv: () -> Unit,
    onExportMoodCsv: () -> Unit,
    onAddLegacyFocus: (String, Int, String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onDeleteLegacyRecord: (Long) -> Unit,
    onDeleteMood: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalZenithColors.current
    var showLegacyDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                SectionHeader(
                    title = "Insights",
                    subtitle = "100% real local database & Android UsageStats analytics"
                )
            }

            // Focus vs Screen Time toggle + Today vs 7 Days toggle
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = uiState.mode == InsightsMode.FOCUS,
                            onClick = { onModeChange(InsightsMode.FOCUS) },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            modifier = Modifier.testTag("insights_mode_focus")
                        ) {
                            Text("Focus")
                        }
                        SegmentedButton(
                            selected = uiState.mode == InsightsMode.SCREEN_TIME,
                            onClick = { onModeChange(InsightsMode.SCREEN_TIME) },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            modifier = Modifier.testTag("insights_mode_screen_time")
                        ) {
                            Text("Screen Time")
                        }
                    }

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = uiState.range == InsightsRange.TODAY,
                            onClick = { onRangeChange(InsightsRange.TODAY) },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            modifier = Modifier.testTag("insights_range_today")
                        ) {
                            Text("Today")
                        }
                        SegmentedButton(
                            selected = uiState.range == InsightsRange.SEVEN_DAYS,
                            onClick = { onRangeChange(InsightsRange.SEVEN_DAYS) },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            modifier = Modifier.testTag("insights_range_7days")
                        ) {
                            Text("7 Days")
                        }
                    }
                }
            }

            if (uiState.mode == InsightsMode.FOCUS) {
                // FOCUS ANALYTICS
                item {
                    if (uiState.range == InsightsRange.TODAY) {
                        val daily = uiState.dailyFocus
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                MetricStat(
                                    label = "Today's Focus",
                                    value = TimeFormatters.formatDurationHuman(daily?.totalFocusMs ?: 0L)
                                )
                                MetricStat(
                                    label = "Sessions",
                                    value = "${daily?.completedSessionsCount ?: 0}"
                                )
                                MetricStat(
                                    label = "Goal",
                                    value = "${((daily?.goalCompletionFraction ?: 0f) * 100).toInt()}%"
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "Hourly Focus Distribution",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            val bars = (daily?.hourlyBuckets ?: emptyList()).map { b ->
                                ChartBarItem(
                                    xLabel = "${b.hour}",
                                    fullLabel = String.format("%02d:00 – %02d:59", b.hour, b.hour),
                                    valueMinutes = b.durationMs / 60_000f
                                )
                            }
                            ZenithBarChart(
                                items = bars,
                                showEveryNthXLabel = 4
                            )
                        }
                    } else {
                        val weekly = uiState.weeklyFocus
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                MetricStat(
                                    label = "7-Day Total",
                                    value = TimeFormatters.formatDurationHuman(weekly?.totalWeeklyFocusMs ?: 0L)
                                )
                                MetricStat(
                                    label = "Daily Avg",
                                    value = TimeFormatters.formatDurationHuman(weekly?.averageDailyFocusMs ?: 0L)
                                )
                                MetricStat(
                                    label = "Best Day",
                                    value = weekly?.mostProductiveDay?.let {
                                        TimeFormatters.formatDayOfWeekShort(it.date)
                                    } ?: "—"
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "7-Day Focus Trend",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            val bars = (weekly?.days ?: emptyList()).map { d ->
                                ChartBarItem(
                                    xLabel = TimeFormatters.formatDayOfWeekShort(d.date),
                                    fullLabel = TimeFormatters.formatLocalDateFull(d.isoDate),
                                    valueMinutes = d.durationMs / 60_000f,
                                    isHighlighted = d.metGoal
                                )
                            }
                            ZenithBarChart(
                                items = bars,
                                goalLineMinutes = dailyGoalMinutes.toFloat()
                            )

                            Spacer(modifier = Modifier.height(14.dp))
                            val weeklyQualified = weekly?.qualifiedDaysCount ?: 0
                            val weeklyPct = ((weekly?.weeklyGoalFraction ?: 0f) * 100).toInt()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Weekly Goal Progress ($weeklyQualified/7 days qualified)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "$weeklyPct%",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { weekly?.weeklyGoalFraction ?: 0f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        }
                    }
                }

                // Export CSV & Add Earlier/Legacy Focus Time
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { showLegacyDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("insights_add_legacy_button")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Earlier Focus")
                        }

                        OutlinedButton(
                            onClick = onExportFocusCsv,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("insights_export_focus_csv")
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export CSV")
                        }
                    }
                }

                // Individual Session History + Date-wise breakdown
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        SectionHeader(
                            title = "Session History",
                            subtitle = "${uiState.sessions.size} recorded session" + if (uiState.sessions.size == 1) "" else "s"
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        if (uiState.sessions.isEmpty() && uiState.legacyRecords.isEmpty()) {
                            ZenithEmptyState(
                                icon = Icons.Outlined.History,
                                title = "No focus history yet",
                                subtitle = "Completed focus blocks and legacy records will appear here with exact timestamps."
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                uiState.sessions.take(25).forEach { s ->
                                    val zone = runCatching { ZoneId.of(s.timeZoneId) }.getOrDefault(ZoneId.systemDefault())
                                    val startDate = Instant.ofEpochMilli(s.startEpochMs).atZone(zone).toLocalDate().toString()
                                    val endDate = Instant.ofEpochMilli(s.endEpochMs).atZone(zone).toLocalDate().toString()
                                    val crossesMidnight = startDate != endDate
                                    val timeWindow = "${TimeFormatters.formatEpochTime(s.startEpochMs, zone)} – ${TimeFormatters.formatEpochTime(s.endEpochMs, zone)}"

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = s.label.ifBlank { "Focus Session" },
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${TimeFormatters.formatLocalDateShort(startDate)} • $timeWindow" +
                                                    if (crossesMidnight) " (+1d split)" else "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (s.pausedDurationMs >= 1_000L) {
                                                Text(
                                                    text = "Paused excluded: ${TimeFormatters.formatDurationHuman(s.pausedDurationMs)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Text(
                                            text = TimeFormatters.formatDurationHuman(s.activeDurationMs),
                                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        IconButton(onClick = { onDeleteSession(s.sessionId) }) {
                                            Icon(
                                                imageVector = Icons.Outlined.Delete,
                                                contentDescription = "Delete session",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                if (uiState.legacyRecords.isNotEmpty()) {
                                    Text(
                                        text = "Earlier / Legacy Focus Records",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 6.dp)
                                    )
                                    uiState.legacyRecords.forEach { rec ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(rec.label, style = MaterialTheme.typography.titleMedium)
                                                Text(
                                                    TimeFormatters.formatLocalDateFull(rec.localDate),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                TimeFormatters.formatDurationHuman(rec.durationMs),
                                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                            IconButton(onClick = { onDeleteLegacyRecord(rec.id) }) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Delete,
                                                    contentDescription = "Delete legacy record",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Mood Analytics & History Card
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        SectionHeader(
                            title = "Mood Insights",
                            subtitle = "${uiState.moods.size} check-in" + if (uiState.moods.size == 1) "" else "s",
                            trailing = {
                                TextButton(
                                    onClick = onExportMoodCsv,
                                    modifier = Modifier.testTag("insights_export_mood_csv")
                                ) {
                                    Text("Export CSV")
                                }
                            }
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        if (uiState.moods.isEmpty()) {
                            ZenithEmptyState(
                                icon = Icons.Outlined.Mood,
                                title = "No mood check-ins yet",
                                subtitle = "Log your mood on the Home dashboard to track emotional patterns alongside focus."
                            )
                        } else {
                            val total = uiState.moods.size.toFloat()
                            val grouped = uiState.moods.groupingBy { MoodType.fromName(it.moodType) }.eachCount()
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                MoodType.entries.forEach { mood ->
                                    val count = grouped[mood] ?: 0
                                    if (count > 0) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = mood.label,
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.width(92.dp)
                                            )
                                            LinearProgressIndicator(
                                                progress = { count / total },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(8.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                            )
                                            Text(
                                                text = "$count",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Recent Mood History",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                uiState.moods.take(10).forEach { entry ->
                                    val moodObj = MoodType.fromName(entry.moodType)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = moodObj.label,
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                            Text(
                                                text = "${TimeFormatters.formatLocalDateShort(entry.localDate)} • ${TimeFormatters.formatEpochTime(entry.timestampEpochMs)}" +
                                                    if (entry.note.isNotBlank()) " — ${entry.note}" else "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { onDeleteMood(entry.id) }) {
                                            Icon(
                                                imageVector = Icons.Outlined.Delete,
                                                contentDescription = "Delete mood entry",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // SCREEN-TIME ANALYTICS (Android UsageStatsManager)
                val report = uiState.screenTimeReport
                val hasPerm = report?.hasPermission == true

                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(
                                label = if (hasPerm) "Usage Access Granted" else "Usage Access Required",
                                containerColor = if (hasPerm) extendedColors.successContainer else extendedColors.warningContainer,
                                contentColor = if (hasPerm) extendedColors.success else extendedColors.warning,
                                icon = if (hasPerm) Icons.Outlined.BarChart else Icons.Outlined.LockOpen
                            )
                            IconButton(
                                onClick = onRefreshScreenTime,
                                modifier = Modifier.testTag("insights_refresh_screentime")
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh screen time")
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        if (uiState.isLoadingScreenTime) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        } else if (!hasPerm) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Enable Usage Access for real screen-time analytics",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Zenith never fabricates screen-time statistics. Grant Android Usage Access so Zenith can read accurate foreground usage events locally on your device.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Steps: Tap button below → Select Zenith → Toggle 'Permit usage access' → Return here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Button(
                                    onClick = onOpenUsageAccessSettings,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("insights_grant_usage_access_button")
                                ) {
                                    Text("Open Usage Access Settings")
                                }
                            }
                        } else if (report != null) {
                            MetricStat(
                                label = if (uiState.range == InsightsRange.TODAY) "Total Screen Time Today" else "7-Day Screen Time",
                                value = TimeFormatters.formatDurationHuman(report.totalScreenTimeMs)
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            if (uiState.range == InsightsRange.TODAY) {
                                val bars = report.hourlyBuckets.map { b ->
                                    ChartBarItem(
                                        xLabel = "${b.hour}",
                                        fullLabel = String.format("%02d:00 – %02d:59", b.hour, b.hour),
                                        valueMinutes = b.usageMs / 60_000f
                                    )
                                }
                                ZenithBarChart(items = bars, showEveryNthXLabel = 4)
                            } else {
                                val bars = report.dailyBuckets.map { d ->
                                    ChartBarItem(
                                        xLabel = TimeFormatters.formatDayOfWeekShort(d.date),
                                        fullLabel = TimeFormatters.formatLocalDateFull(d.isoDate),
                                        valueMinutes = d.usageMs / 60_000f
                                    )
                                }
                                ZenithBarChart(items = bars)
                            }
                        }
                    }
                }

                // App-wise Usage Breakdown (Top 5 vs Show All)
                if (hasPerm && report != null) {
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            SectionHeader(
                                title = "App Breakdown",
                                subtitle = "${report.apps.size} apps with recorded foreground time",
                                trailing = if (report.apps.size > 5) {
                                    {
                                        TextButton(
                                            onClick = onToggleShowAllApps,
                                            modifier = Modifier.testTag("insights_toggle_all_apps")
                                        ) {
                                            Text(if (uiState.showAllScreenTimeApps) "Top 5" else "Show All")
                                        }
                                    }
                                } else null
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            if (report.apps.isEmpty()) {
                                ZenithEmptyState(
                                    icon = Icons.Outlined.PhoneAndroid,
                                    title = "No usage events available yet",
                                    subtitle = "Android UsageStatsManager returned no foreground intervals for this period."
                                )
                            } else {
                                val visibleApps = if (uiState.showAllScreenTimeApps) report.apps else report.apps.take(5)
                                val maxAppMs = report.apps.firstOrNull()?.totalUsageMs?.coerceAtLeast(1L) ?: 1L
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    visibleApps.forEach { app ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            AppIconThumbnail(
                                                drawable = app.icon,
                                                contentDescription = app.appName,
                                                size = 40.dp
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = app.appName,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = TimeFormatters.formatDurationHuman(app.totalUsageMs),
                                                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(4.dp))
                                                LinearProgressIndicator(
                                                    progress = { (app.totalUsageMs.toFloat() / maxAppMs.toFloat()).coerceIn(0.03f, 1f) },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(6.dp)
                                                        .clip(RoundedCornerShape(3.dp))
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showLegacyDialog) {
        LegacyFocusDialog(
            onDismiss = { showLegacyDialog = false },
            onSave = { dateIso, mins, label ->
                onAddLegacyFocus(dateIso, mins, label)
                showLegacyDialog = false
            }
        )
    }
}

@Composable
private fun MetricStat(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = MonoFontFamily),
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun LegacyFocusDialog(
    onDismiss: () -> Unit,
    onSave: (String, Int, String) -> Unit
) {
    var dateText by remember { mutableStateOf(LocalDate.now().toString()) }
    var minutesText by remember { mutableStateOf("45") }
    var labelText by remember { mutableStateOf("Earlier focus session") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Earlier / Legacy Focus Time") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Record offline or prior focus time so your historical totals and streaks stay accurate.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = dateText,
                    onValueChange = { dateText = it; errorMsg = null },
                    label = { Text("Date (YYYY-MM-DD)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = minutesText,
                    onValueChange = { minutesText = it.filter { ch -> ch.isDigit() }; errorMsg = null },
                    label = { Text("Duration (minutes)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = labelText,
                    onValueChange = { labelText = it },
                    label = { Text("Label") },
                    singleLine = true
                )
                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val validDate = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()
                    val mins = minutesText.toIntOrNull()
                    when {
                        validDate == null -> errorMsg = "Use YYYY-MM-DD format (e.g. 2026-12-08)."
                        mins == null || mins !in 1..1440 -> errorMsg = "Enter between 1 and 1440 minutes."
                        else -> onSave(validDate.toString(), mins, labelText)
                    }
                }
            ) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
