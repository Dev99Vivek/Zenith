package com.example.ui.timer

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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.TimerRunStatus
import com.example.permissions.AccessibilityStatus
import com.example.services.FocusTimerUiState
import com.example.ui.components.AnimatedCircularRing
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalZenithColors
import com.example.ui.theme.MonoFontFamily
import com.example.utilities.TimeFormatters
import kotlin.math.roundToInt

private val PRESET_MINUTES = listOf(25, 45, 60, 90)

@Composable
fun FocusTimerScreen(
    timerState: FocusTimerUiState,
    defaultBlockingEnabled: Boolean,
    blockedAppsCount: Int,
    accessibilityStatus: AccessibilityStatus,
    onStartTimer: (Int, String, Boolean) -> Unit,
    onPauseTimer: () -> Unit,
    onResumeTimer: () -> Unit,
    onStopTimer: () -> Unit,
    onClearCompletionBanner: () -> Unit,
    onOpenAppBlockerSettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val extendedColors = LocalZenithColors.current

    var selectedMinutes by remember(timerState.status) {
        mutableIntStateOf((timerState.plannedDurationMs / 60_000L).toInt().coerceIn(1, 240))
    }
    var sessionLabel by remember(timerState.status) {
        mutableStateOf(timerState.label)
    }
    var blockForThisSession by remember(defaultBlockingEnabled, timerState.status, accessibilityStatus) {
        mutableStateOf(
            if (timerState.isActiveOrPaused) timerState.blockAppsForSession
            else defaultBlockingEnabled && accessibilityStatus == AccessibilityStatus.ENABLED_AND_CONNECTED
        )
    }

    val isIdle = timerState.status == TimerRunStatus.IDLE
    val isRunning = timerState.status == TimerRunStatus.RUNNING
    val isPaused = timerState.status == TimerRunStatus.PAUSED

    val displayedRemainingMs = if (isIdle) selectedMinutes * 60_000L else timerState.remainingMs
    val displayedProgress = if (isIdle) 0f else timerState.progressFraction

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("timer_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to dashboard"
                            )
                        }
                        Text(
                            text = "Focus Timer",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    StatusPill(
                        label = when (timerState.status) {
                            TimerRunStatus.RUNNING -> "Active"
                            TimerRunStatus.PAUSED -> "Paused"
                            TimerRunStatus.IDLE -> "Ready"
                        },
                        containerColor = when (timerState.status) {
                            TimerRunStatus.RUNNING -> MaterialTheme.colorScheme.primaryContainer
                            TimerRunStatus.PAUSED -> extendedColors.warningContainer
                            TimerRunStatus.IDLE -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = when (timerState.status) {
                            TimerRunStatus.RUNNING -> MaterialTheme.colorScheme.onPrimaryContainer
                            TimerRunStatus.PAUSED -> extendedColors.warning
                            TimerRunStatus.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            // Completion celebration banner
            if (timerState.lastCompletedSessionId != null && isIdle) {
                item {
                    GlassCard(
                        containerColor = extendedColors.successContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = extendedColors.success
                                )
                                Column {
                                    Text(
                                        text = "Session saved",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Recorded ${TimeFormatters.formatDurationHuman(timerState.lastCompletedDurationMs)} of active focus.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            TextButton(onClick = onClearCompletionBanner) {
                                Text("Dismiss")
                            }
                        }
                    }
                }
            }

            // Main Circular Animated Timer Card
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        AnimatedCircularRing(
                            progress = displayedProgress,
                            modifier = Modifier.size(244.dp),
                            strokeWidth = 14.dp
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = TimeFormatters.formatCountdown(displayedRemainingMs),
                                    style = MaterialTheme.typography.displayLarge.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.testTag("timer_countdown_display")
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = when {
                                        isRunning -> "Active • ${TimeFormatters.formatDurationHuman(timerState.activeElapsedMs)}"
                                        isPaused -> "Paused • ${TimeFormatters.formatDurationHuman(timerState.activeElapsedMs)} logged"
                                        else -> "${selectedMinutes}m planned block"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (timerState.pausedDurationMs > 1_000L) {
                                    Text(
                                        text = "Paused excl.: ${TimeFormatters.formatDurationHuman(timerState.pausedDurationMs)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        // Primary Controls
                        if (isIdle) {
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onStartTimer(selectedMinutes, sessionLabel, blockForThisSession)
                                },
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("timer_start_button")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Start Focus Session",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Button(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (isRunning) onPauseTimer() else onResumeTimer()
                                    },
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(54.dp)
                                        .testTag("timer_pause_resume_button")
                                ) {
                                    Icon(
                                        imageVector = if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isRunning) "Pause" else "Resume")
                                }

                                OutlinedButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onStopTimer()
                                    },
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(54.dp)
                                        .testTag("timer_stop_button")
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Finish & Save")
                                }
                            }
                        }
                    }
                }
            }

            // Duration Presets & Custom 1–240m Slider (editable when IDLE)
            if (isIdle) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Duration",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PRESET_MINUTES.forEach { preset ->
                                FilterChip(
                                    selected = selectedMinutes == preset,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedMinutes = preset
                                    },
                                    label = { Text("${preset}m") },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("timer_preset_${preset}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Custom (1 – 240 min)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = TimeFormatters.formatMinutesHuman(selectedMinutes),
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Slider(
                            value = selectedMinutes.toFloat(),
                            onValueChange = { selectedMinutes = it.roundToInt().coerceIn(1, 240) },
                            valueRange = 1f..240f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("timer_custom_slider")
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        OutlinedTextField(
                            value = sessionLabel,
                            onValueChange = { sessionLabel = it },
                            label = { Text("Focus intention (optional)") },
                            placeholder = { Text("e.g., Architecture spec, Calculus chapter 4") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("timer_label_input")
                        )
                    }
                }
            }

            // App Blocking Integration Card (Honest live status)
            item {
                val serviceReady = accessibilityStatus == AccessibilityStatus.ENABLED_AND_CONNECTED
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = if (serviceReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column {
                                Text(
                                    text = "App Blocking during focus",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = when {
                                        !serviceReady -> "Accessibility service is off — blocking is currently inactive."
                                        blockedAppsCount == 0 -> "Service connected, but no apps selected yet."
                                        else -> "Ready to pause $blockedAppsCount selected app" + if (blockedAppsCount == 1) "" else "s"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = blockForThisSession && serviceReady,
                            enabled = isIdle && serviceReady,
                            onCheckedChange = { blockForThisSession = it },
                            modifier = Modifier.testTag("timer_block_apps_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    FilledTonalButton(
                        onClick = onOpenAppBlockerSettings,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("timer_configure_blocker_button")
                    ) {
                        Text(if (serviceReady) "Manage Blocked Apps ($blockedAppsCount)" else "Set Up Optional App Blocker")
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}
