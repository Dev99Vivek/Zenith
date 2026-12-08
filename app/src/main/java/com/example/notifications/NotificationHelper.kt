package com.example.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.services.FocusForegroundService
import com.example.utilities.TimeFormatters

object NotificationHelper {
    const val CHANNEL_TIMER_ONGOING = "zenith_focus_timer_ongoing"
    const val CHANNEL_SESSION_ALERTS = "zenith_focus_session_alerts"

    const val TIMER_NOTIFICATION_ID = 4101
    const val COMPLETION_NOTIFICATION_ID = 4102
    const val REMINDER_NOTIFICATION_ID = 4103

    fun createChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val timerChannel = NotificationChannel(
            CHANNEL_TIMER_ONGOING,
            context.getString(R.string.notif_channel_timer_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_channel_timer_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }

        val alertsChannel = NotificationChannel(
            CHANNEL_SESSION_ALERTS,
            context.getString(R.string.notif_channel_completion_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notif_channel_completion_desc)
            enableVibration(true)
        }

        manager.createNotificationChannel(timerChannel)
        manager.createNotificationChannel(alertsChannel)
    }

    fun buildTimerForegroundNotification(
        context: Context,
        remainingMs: Long,
        activeElapsedMs: Long,
        plannedMs: Long,
        isPaused: Boolean,
        label: String,
        blockingActive: Boolean
    ): Notification {
        createChannels(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TIMER, true)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleActionIntent = Intent(context, FocusForegroundService::class.java).apply {
            action = if (isPaused) FocusForegroundService.ACTION_RESUME else FocusForegroundService.ACTION_PAUSE
        }
        val togglePendingIntent = PendingIntent.getService(
            context,
            101,
            toggleActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, FocusForegroundService::class.java).apply {
            action = FocusForegroundService.ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            context,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when {
            isPaused -> context.getString(R.string.notif_timer_paused)
            label.isNotBlank() -> "Focus: $label"
            else -> context.getString(R.string.notif_timer_running)
        }

        val countdown = TimeFormatters.formatCountdown(remainingMs)
        val activeFormatted = TimeFormatters.formatDurationHuman(activeElapsedMs)
        val blockerSuffix = if (blockingActive && !isPaused) " • Blocker active" else ""
        val contentText = "$countdown left • $activeFormatted active$blockerSuffix"

        val maxProgress = (plannedMs / 1000L).toInt().coerceAtLeast(1)
        val currentProgress = (activeElapsedMs / 1000L).toInt().coerceIn(0, maxProgress)

        return NotificationCompat.Builder(context, CHANNEL_TIMER_ONGOING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPendingIntent)
            .setProgress(maxProgress, currentProgress, false)
            .addAction(
                0,
                if (isPaused) context.getString(R.string.notif_action_resume)
                else context.getString(R.string.notif_action_pause),
                togglePendingIntent
            )
            .addAction(
                0,
                context.getString(R.string.notif_action_stop),
                stopPendingIntent
            )
            .build()
    }

    fun showSessionCompletedNotification(
        context: Context,
        activeDurationMs: Long,
        label: String
    ) {
        if (!hasNotificationPermission(context)) return
        createChannels(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            103,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val durationText = TimeFormatters.formatDurationHuman(activeDurationMs)
        val body = if (label.isNotBlank()) {
            "Completed $durationText of \"$label\". Session saved to your focus log."
        } else {
            "You completed $durationText of uninterrupted focus. Great discipline."
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_SESSION_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.notif_timer_complete_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(COMPLETION_NOTIFICATION_ID, notification)
        }
    }

    fun showDailyGoalReminderNotification(
        context: Context,
        completedMinutesToday: Int,
        goalMinutes: Int
    ) {
        if (!hasNotificationPermission(context)) return
        createChannels(context)

        val remaining = (goalMinutes - completedMinutesToday).coerceAtLeast(1)
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            104,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_SESSION_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Protect your daily focus rhythm")
            .setContentText("$remaining min remaining to reach today's $goalMinutes min Zenith goal.")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(contentIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(REMINDER_NOTIFICATION_ID, notification)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}
