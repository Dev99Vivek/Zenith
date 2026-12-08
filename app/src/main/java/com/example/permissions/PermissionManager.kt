package com.example.permissions

import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.example.notifications.NotificationHelper
import com.example.services.ZenithAccessibilityService

enum class AccessibilityStatus {
    ENABLED_AND_CONNECTED,
    ENABLED_DISCONNECTED,
    DISABLED
}

data class PermissionHealthSnapshot(
    val usageAccessGranted: Boolean,
    val accessibilityStatus: AccessibilityStatus,
    val notificationsGranted: Boolean
)

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?
)

object PermissionManager {

    fun checkPermissionHealth(context: Context): PermissionHealthSnapshot {
        return PermissionHealthSnapshot(
            usageAccessGranted = hasUsageStatsPermission(context),
            accessibilityStatus = getAccessibilityStatus(context),
            notificationsGranted = hasNotificationsEnabled(context)
        )
    }

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isAccessibilityEnabledInSettings(context: Context): Boolean {
        val expectedComponent = ComponentName(context, ZenithAccessibilityService::class.java)
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        if (enabledServices.isBlank()) return false

        val flattened = expectedComponent.flattenToString()
        val shortFlattened = expectedComponent.flattenToShortString()
        return enabledServices.split(':').any { entry ->
            entry.equals(flattened, ignoreCase = true) ||
                entry.equals(shortFlattened, ignoreCase = true)
        }
    }

    fun getAccessibilityStatus(context: Context): AccessibilityStatus {
        val enabledInSettings = isAccessibilityEnabledInSettings(context)
        val connected = ZenithAccessibilityService.isServiceConnected()
        return when {
            enabledInSettings && connected -> AccessibilityStatus.ENABLED_AND_CONNECTED
            enabledInSettings && !connected -> AccessibilityStatus.ENABLED_DISCONNECTED
            connected -> AccessibilityStatus.ENABLED_AND_CONNECTED
            else -> AccessibilityStatus.DISABLED
        }
    }

    fun hasNotificationsEnabled(context: Context): Boolean {
        return NotificationHelper.hasNotificationPermission(context) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun createUsageAccessSettingsIntent(): Intent {
        return Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createAccessibilitySettingsIntent(): Intent {
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createNotificationSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Queries installed launchable apps using Play-policy compliant MAIN/LAUNCHER intent filter
     * declared in AndroidManifest <queries>. Excludes Zenith itself.
     */
    fun getLaunchableInstalledApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val seenPackages = mutableSetOf<String>()
        return resolveInfos.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName || !seenPackages.add(pkg)) return@mapNotNull null
            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
            val icon = runCatching { info.loadIcon(pm) }.getOrNull()
            InstalledAppInfo(
                packageName = pkg,
                label = label,
                icon = icon
            )
        }.sortedBy { it.label.lowercase() }
    }
}
