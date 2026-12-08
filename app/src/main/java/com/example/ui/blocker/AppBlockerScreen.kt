package com.example.ui.blocker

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.database.BlockedAppEntity
import com.example.permissions.AccessibilityStatus
import com.example.permissions.InstalledAppInfo
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.GlassCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalZenithColors

@Composable
fun AppBlockerScreen(
    installedApps: List<InstalledAppInfo>,
    isLoadingApps: Boolean,
    blockedApps: List<BlockedAppEntity>,
    appBlockingEnabled: Boolean,
    accessibilityStatus: AccessibilityStatus,
    onLoadInstalledApps: () -> Unit,
    onRefreshStatus: () -> Unit,
    onToggleBlockingDefault: (Boolean) -> Unit,
    onToggleBlockedApp: (InstalledAppInfo, Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalZenithColors.current
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        onLoadInstalledApps()
        onRefreshStatus()
    }

    val blockedPackages = remember(blockedApps) { blockedApps.map { it.packageName }.toSet() }

    val filteredApps = remember(installedApps, searchQuery, blockedPackages) {
        val q = searchQuery.trim().lowercase()
        installedApps.filter { app ->
            q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
        }.sortedWith(
            compareByDescending<InstalledAppInfo> { it.packageName in blockedPackages }
                .thenBy { it.label.lowercase() }
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("blocker_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                        Text(
                            text = "App Blocker",
                            style = MaterialTheme.typography.headlineMedium
                        )
                    }
                    IconButton(onClick = {
                        onRefreshStatus()
                        onLoadInstalledApps()
                    }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh status")
                    }
                }
            }

            // Live Accessibility Service Status Card
            item {
                val (pillText, pillBg, pillFg) = when (accessibilityStatus) {
                    AccessibilityStatus.ENABLED_AND_CONNECTED -> Triple(
                        "Accessibility Active",
                        extendedColors.successContainer,
                        extendedColors.success
                    )
                    AccessibilityStatus.ENABLED_DISCONNECTED -> Triple(
                        "Service Disconnected",
                        extendedColors.warningContainer,
                        extendedColors.warning
                    )
                    AccessibilityStatus.DISABLED -> Triple(
                        "Service Disabled",
                        MaterialTheme.colorScheme.errorContainer,
                        MaterialTheme.colorScheme.error
                    )
                }

                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            label = pillText,
                            containerColor = pillBg,
                            contentColor = pillFg,
                            icon = Icons.Outlined.Shield
                        )
                        Text(
                            text = "${blockedApps.size} selected",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = when (accessibilityStatus) {
                            AccessibilityStatus.ENABLED_AND_CONNECTED ->
                                "Zenith Focus Blocker is connected. Selected apps will be paused only while a focus session is actively running, and automatically unlocked when focus ends."
                            AccessibilityStatus.ENABLED_DISCONNECTED ->
                                "Accessibility is toggled on in Android settings, but the service is disconnected. Toggle it off and back on in Accessibility settings to reconnect. Blocking is NOT active right now."
                            AccessibilityStatus.DISABLED ->
                                "App blocking is currently OFF. To enable optional blocking during focus sessions:\n1. Tap 'Open Accessibility Settings'\n2. Find 'Installed apps' → 'Zenith Focus Blocker'\n3. Enable the service and return to Zenith."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (accessibilityStatus != AccessibilityStatus.ENABLED_AND_CONNECTED) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onOpenAccessibilitySettings,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("blocker_open_accessibility_settings")
                        ) {
                            Text("Open Accessibility Settings")
                        }
                    }
                }
            }

            // Explicit Honest Disclosure Card
            item {
                GlassCard(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Honest limitation notice",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Accessibility-based app blocking is a mindful, voluntary friction tool—not a tamper-proof lock. It can be bypassed at any time by disabling Accessibility permission in Android Settings or force-stopping Zenith.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Enable Blocking by default during focus
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-enable during focus",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (accessibilityStatus == AccessibilityStatus.ENABLED_AND_CONNECTED) {
                                    "Block selected apps whenever you start a focus timer."
                                } else {
                                    "Preference is saved, but will only activate once Accessibility is enabled."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = appBlockingEnabled,
                            onCheckedChange = onToggleBlockingDefault,
                            modifier = Modifier.testTag("blocker_default_toggle")
                        )
                    }
                }
            }

            // Search installed apps
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search installed launchable apps...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("blocker_search_apps_input")
                )
            }

            if (isLoadingApps) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            } else if (filteredApps.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = null)
                            Text(
                                text = "No matching launchable apps found.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            } else {
                items(filteredApps, key = { it.packageName }) { app ->
                    val isBlocked = app.packageName in blockedPackages
                    GlassCard(
                        contentPadding = 12.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AppIconThumbnail(
                                drawable = app.icon,
                                contentDescription = app.label,
                                size = 40.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = isBlocked,
                                onCheckedChange = { onToggleBlockedApp(app, isBlocked) },
                                modifier = Modifier.testTag("blocker_app_switch_${app.packageName}")
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}
