package com.example.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.UserSettings
import com.example.permissions.AccessibilityStatus
import com.example.permissions.PermissionHealthSnapshot
import com.example.ui.components.GlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LocalZenithColors
import com.example.ui.theme.MonoFontFamily
import com.example.utilities.TimeFormatters
import kotlin.math.roundToInt

@Composable
fun ProfileScreen(
    settings: UserSettings,
    permissionHealth: PermissionHealthSnapshot,
    blockedAppsCount: Int,
    onUpdateDisplayName: (String) -> Unit,
    onUpdateThemeMode: (AppThemeMode) -> Unit,
    onUpdateCalmMode: (Boolean) -> Unit,
    onUpdateDailyGoalMinutes: (Int) -> Unit,
    onUpdateTimerNotifications: (Boolean) -> Unit,
    onUpdateCompletionAlerts: (Boolean) -> Unit,
    onUpdateDailyReminder: (Boolean) -> Unit,
    onOpenAppBlocker: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onExportFocusCsv: () -> Unit,
    onExportMoodCsv: () -> Unit,
    onBackupJson: () -> Unit,
    onRestoreJson: () -> Unit,
    onResetAnalytics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalZenithColors.current
    var nameDraft by remember(settings.displayName) { mutableStateOf(settings.displayName) }
    var goalSlider by remember(settings.dailyGoalMinutes) { mutableIntStateOf(settings.dailyGoalMinutes) }
    var showResetDialog by remember { mutableStateOf(false) }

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
                    title = "Profile & Settings",
                    subtitle = "Local-first workspace — no account required"
                )
            }

            // Display Name
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Display Name", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = nameDraft,
                            onValueChange = { nameDraft = it },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("profile_name_input")
                        )
                        Button(
                            onClick = { onUpdateDisplayName(nameDraft) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("profile_save_name_button")
                        ) {
                            Text("Save")
                        }
                    }
                }
            }

            // Appearance: Theme & Calm Mode
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(10.dp))

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        AppThemeMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = settings.themeMode == mode,
                                onClick = { onUpdateThemeMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(idx, AppThemeMode.entries.size),
                                modifier = Modifier.testTag("profile_theme_${mode.name.lowercase()}")
                            ) {
                                Text(
                                    when (mode) {
                                        AppThemeMode.LIGHT -> "Light"
                                        AppThemeMode.DARK -> "Dark"
                                        AppThemeMode.SYSTEM -> "System"
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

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
                                imageVector = Icons.Outlined.SelfImprovement,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text("Calm Mode", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Muted neutral tones and hidden streak & score metrics.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = settings.calmModeEnabled,
                            onCheckedChange = onUpdateCalmMode,
                            modifier = Modifier.testTag("profile_calm_mode_switch")
                        )
                    }
                }
            }

            // Daily Focus Goal
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Daily Focus Goal", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = TimeFormatters.formatMinutesHuman(goalSlider),
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = "Qualifying daily target used for goal ring, 60% productivity score, and streaks.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Slider(
                        value = goalSlider.toFloat(),
                        onValueChange = { goalSlider = (it / 5f).roundToInt() * 5 },
                        onValueChangeFinished = { onUpdateDailyGoalMinutes(goalSlider.coerceIn(15, 360)) },
                        valueRange = 15f..360f,
                        modifier = Modifier.testTag("profile_daily_goal_slider")
                    )
                }
            }

            // Notifications Preferences
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Notifications", style = MaterialTheme.typography.titleMedium)
                        }
                        StatusPill(
                            label = if (permissionHealth.notificationsGranted) "Allowed" else "Blocked",
                            containerColor = if (permissionHealth.notificationsGranted) extendedColors.successContainer else extendedColors.warningContainer,
                            contentColor = if (permissionHealth.notificationsGranted) extendedColors.success else extendedColors.warning
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    SettingToggleRow(
                        title = "Active timer status notification",
                        subtitle = "Keep timer visible with pause/resume controls",
                        checked = settings.timerNotificationsEnabled,
                        onCheckedChange = onUpdateTimerNotifications
                    )
                    SettingToggleRow(
                        title = "Session completion alerts",
                        subtitle = "Notify when a focus block finishes",
                        checked = settings.completionAlertsEnabled,
                        onCheckedChange = onUpdateCompletionAlerts
                    )
                    SettingToggleRow(
                        title = "Evening daily goal reminder",
                        subtitle = "Gentle nudge if daily goal is still in progress",
                        checked = settings.dailyReminderEnabled,
                        onCheckedChange = onUpdateDailyReminder
                    )

                    if (!permissionHealth.notificationsGranted) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onOpenNotificationSettings,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Open Notification Settings")
                        }
                    }
                }
            }

            // App Blocking & System Permissions
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Permissions & App Blocking", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    // Accessibility Status
                    PermissionRow(
                        title = "Accessibility (App Blocker)",
                        statusLabel = when (permissionHealth.accessibilityStatus) {
                            AccessibilityStatus.ENABLED_AND_CONNECTED -> "Connected"
                            AccessibilityStatus.ENABLED_DISCONNECTED -> "Disconnected"
                            AccessibilityStatus.DISABLED -> "Disabled"
                        },
                        isHealthy = permissionHealth.accessibilityStatus == AccessibilityStatus.ENABLED_AND_CONNECTED,
                        onConfigure = onOpenAccessibilitySettings
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // Usage Access Status
                    PermissionRow(
                        title = "Usage Access (Screen Time)",
                        statusLabel = if (permissionHealth.usageAccessGranted) "Granted" else "Disabled",
                        isHealthy = permissionHealth.usageAccessGranted,
                        onConfigure = onOpenUsageAccessSettings
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    FilledTonalButton(
                        onClick = onOpenAppBlocker,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_manage_blocker_button")
                    ) {
                        Text("Configure App Blocker ($blockedAppsCount apps selected)")
                    }
                }
            }

            // Data Export, Backup & Restore
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Data Export & Backup", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Export standard CSV reports or save/restore a complete portable JSON archive.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onExportFocusCsv,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("profile_export_focus_csv")
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Focus CSV")
                        }
                        OutlinedButton(
                            onClick = onExportMoodCsv,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("profile_export_mood_csv")
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Mood CSV")
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onBackupJson,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("profile_backup_json")
                        ) {
                            Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Backup JSON")
                        }
                        FilledTonalButton(
                            onClick = onRestoreJson,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("profile_restore_json")
                        ) {
                            Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restore")
                        }
                    }
                }
            }

            // Privacy Information
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Privacy & Local Ownership", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Zenith stores all focus sessions, tasks, moods, and settings exclusively in your device's local Room database and DataStore. No accounts, analytics trackers, or third-party servers ever receive your personal history. Usage Access and Accessibility permissions are optional and processed solely on-device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Reset Analytics (with confirmation)
            item {
                OutlinedButton(
                    onClick = { showResetDialog = true },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_reset_analytics_button")
                ) {
                    Icon(Icons.Outlined.DeleteForever, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Reset Focus & Mood Analytics")
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset analytics history?") },
            text = {
                Text(
                    "This permanently deletes all saved focus sessions, legacy focus records, mood check-ins, and streak peaks on this device. Your tasks and blocked app preferences will remain intact. Consider creating a JSON backup first."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onResetAnalytics()
                        showResetDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("profile_confirm_reset_button")
                ) {
                    Text("Reset Everything")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PermissionRow(
    title: String,
    statusLabel: String,
    isHealthy: Boolean,
    onConfigure: () -> Unit
) {
    val extendedColors = LocalZenithColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Spacer(modifier = Modifier.height(4.dp))
            StatusPill(
                label = statusLabel,
                containerColor = if (isHealthy) extendedColors.successContainer else extendedColors.warningContainer,
                contentColor = if (isHealthy) extendedColors.success else extendedColors.warning
            )
        }
        TextButton(onClick = onConfigure) {
            Text(if (isHealthy) "Settings" else "Enable")
        }
    }
}
