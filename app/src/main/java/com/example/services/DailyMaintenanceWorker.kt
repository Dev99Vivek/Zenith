package com.example.services

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.analytics.FocusAnalyticsEngine
import com.example.data.SettingsDataStore
import com.example.database.ZenithDatabase
import com.example.notifications.NotificationHelper
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Scheduled WorkManager worker that maintains historical streak preservation
 * and delivers optional gentle daily goal reminders without unnecessary wakeups.
 */
class DailyMaintenanceWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val db = ZenithDatabase.getInstance(applicationContext)
            val dataStore = SettingsDataStore(applicationContext)
            val settings = dataStore.getUserSettingsSnapshot()

            val segments = db.focusSessionDao().getAllSegmentsSnapshot()
            val legacy = db.focusSessionDao().getAllLegacyRecordsSnapshot()
            val dailyTotals = FocusAnalyticsEngine.combineDailyTotalsMs(segments, legacy)
            val today = LocalDate.now()

            val streaks = FocusAnalyticsEngine.computeStreaks(
                today = today,
                dailyTotalsMs = dailyTotals,
                goalMinutes = settings.dailyGoalMinutes,
                historicalBestStreak = settings.historicalBestStreak
            )
            dataStore.updateHistoricalBestStreakIfHigher(streaks.bestStreak)

            // Gentle evening nudge if user enabled daily reminders and hasn't met today's goal
            val currentHour = LocalTime.now().hour
            val todayMs = dailyTotals[today.toString()] ?: 0L
            val todayMinutes = (todayMs / 60_000L).toInt()
            if (settings.dailyReminderEnabled &&
                currentHour in 18..21 &&
                todayMinutes < settings.dailyGoalMinutes
            ) {
                NotificationHelper.showDailyGoalReminderNotification(
                    context = applicationContext,
                    completedMinutesToday = todayMinutes,
                    goalMinutes = settings.dailyGoalMinutes
                )
            }

            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "zenith_daily_maintenance"

        fun schedule(context: Context) {
            runCatching {
                val request = PeriodicWorkRequestBuilder<DailyMaintenanceWorker>(
                    6,
                    TimeUnit.HOURS
                ).build()

                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        }
    }
}
