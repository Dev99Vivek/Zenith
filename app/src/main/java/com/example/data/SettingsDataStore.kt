package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.ZoneId

private val Context.zenithDataStore: DataStore<Preferences> by preferencesDataStore(name = "zenith_preferences")

data class UserSettings(
    val displayName: String = "Focused Creator",
    val themeMode: AppThemeMode = AppThemeMode.LIGHT,
    val calmModeEnabled: Boolean = false,
    val dailyGoalMinutes: Int = 60,
    val timerNotificationsEnabled: Boolean = true,
    val completionAlertsEnabled: Boolean = true,
    val dailyReminderEnabled: Boolean = true,
    val appBlockingEnabled: Boolean = false,
    val historicalBestStreak: Int = 0
)

/**
 * Persisted snapshot of an active or paused focus timer session.
 * Anchored to epoch timestamps + accumulated active intervals so process death,
 * Doze mode, or device reboots never lose progress or count paused time.
 */
data class ActiveTimerSnapshot(
    val sessionId: String,
    val status: TimerRunStatus,
    val plannedDurationMs: Long,
    val sessionStartEpochMs: Long,
    val accumulatedActiveMs: Long,
    val accumulatedPausedMs: Long,
    val lastStateChangeEpochMs: Long,
    val label: String,
    val blockAppsForSession: Boolean,
    val timeZoneId: String,
    val activeIntervalsSerialized: String // "startMs:endMs;startMs:endMs" for exact midnight splitting
)

enum class TimerRunStatus {
    IDLE,
    RUNNING,
    PAUSED
}

class SettingsDataStore(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.applicationContext.zenithDataStore)

    private object Keys {
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val CALM_MODE = booleanPreferencesKey("calm_mode_enabled")
        val DAILY_GOAL_MINUTES = intPreferencesKey("daily_goal_minutes")
        val TIMER_NOTIFICATIONS = booleanPreferencesKey("timer_notifications_enabled")
        val COMPLETION_ALERTS = booleanPreferencesKey("completion_alerts_enabled")
        val DAILY_REMINDER = booleanPreferencesKey("daily_reminder_enabled")
        val APP_BLOCKING_ENABLED = booleanPreferencesKey("app_blocking_enabled")
        val HISTORICAL_BEST_STREAK = intPreferencesKey("historical_best_streak")

        // Active Timer Process-Death Recovery Keys
        val TIMER_SESSION_ID = stringPreferencesKey("timer_session_id")
        val TIMER_STATUS = stringPreferencesKey("timer_status")
        val TIMER_PLANNED_MS = longPreferencesKey("timer_planned_ms")
        val TIMER_START_EPOCH_MS = longPreferencesKey("timer_start_epoch_ms")
        val TIMER_ACCUMULATED_ACTIVE_MS = longPreferencesKey("timer_accumulated_active_ms")
        val TIMER_ACCUMULATED_PAUSED_MS = longPreferencesKey("timer_accumulated_paused_ms")
        val TIMER_LAST_CHANGE_EPOCH_MS = longPreferencesKey("timer_last_change_epoch_ms")
        val TIMER_LABEL = stringPreferencesKey("timer_label")
        val TIMER_BLOCK_APPS = booleanPreferencesKey("timer_block_apps")
        val TIMER_TIMEZONE_ID = stringPreferencesKey("timer_timezone_id")
        val TIMER_ACTIVE_INTERVALS = stringPreferencesKey("timer_active_intervals")
    }

    val userSettingsFlow: Flow<UserSettings> = dataStore.data.map { prefs ->
        UserSettings(
            displayName = prefs[Keys.DISPLAY_NAME] ?: "Focused Creator",
            themeMode = runCatching {
                AppThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: AppThemeMode.LIGHT.name)
            }.getOrDefault(AppThemeMode.LIGHT),
            calmModeEnabled = prefs[Keys.CALM_MODE] ?: false,
            dailyGoalMinutes = (prefs[Keys.DAILY_GOAL_MINUTES] ?: 60).coerceIn(10, 480),
            timerNotificationsEnabled = prefs[Keys.TIMER_NOTIFICATIONS] ?: true,
            completionAlertsEnabled = prefs[Keys.COMPLETION_ALERTS] ?: true,
            dailyReminderEnabled = prefs[Keys.DAILY_REMINDER] ?: true,
            appBlockingEnabled = prefs[Keys.APP_BLOCKING_ENABLED] ?: false,
            historicalBestStreak = prefs[Keys.HISTORICAL_BEST_STREAK] ?: 0
        )
    }

    val activeTimerSnapshotFlow: Flow<ActiveTimerSnapshot?> = dataStore.data.map { prefs ->
        parseTimerSnapshot(prefs)
    }

    suspend fun getActiveTimerSnapshot(): ActiveTimerSnapshot? {
        return parseTimerSnapshot(dataStore.data.first())
    }

    suspend fun getUserSettingsSnapshot(): UserSettings {
        return userSettingsFlow.first()
    }

    private fun parseTimerSnapshot(prefs: Preferences): ActiveTimerSnapshot? {
        val statusName = prefs[Keys.TIMER_STATUS] ?: return null
        val status = runCatching { TimerRunStatus.valueOf(statusName) }.getOrDefault(TimerRunStatus.IDLE)
        val sessionId = prefs[Keys.TIMER_SESSION_ID] ?: return null
        if (status == TimerRunStatus.IDLE || sessionId.isBlank()) return null

        return ActiveTimerSnapshot(
            sessionId = sessionId,
            status = status,
            plannedDurationMs = prefs[Keys.TIMER_PLANNED_MS] ?: (25 * 60_000L),
            sessionStartEpochMs = prefs[Keys.TIMER_START_EPOCH_MS] ?: System.currentTimeMillis(),
            accumulatedActiveMs = prefs[Keys.TIMER_ACCUMULATED_ACTIVE_MS] ?: 0L,
            accumulatedPausedMs = prefs[Keys.TIMER_ACCUMULATED_PAUSED_MS] ?: 0L,
            lastStateChangeEpochMs = prefs[Keys.TIMER_LAST_CHANGE_EPOCH_MS] ?: System.currentTimeMillis(),
            label = prefs[Keys.TIMER_LABEL] ?: "",
            blockAppsForSession = prefs[Keys.TIMER_BLOCK_APPS] ?: false,
            timeZoneId = prefs[Keys.TIMER_TIMEZONE_ID] ?: ZoneId.systemDefault().id,
            activeIntervalsSerialized = prefs[Keys.TIMER_ACTIVE_INTERVALS] ?: ""
        )
    }

    suspend fun saveActiveTimerSnapshot(snapshot: ActiveTimerSnapshot) {
        dataStore.edit { prefs ->
            prefs[Keys.TIMER_SESSION_ID] = snapshot.sessionId
            prefs[Keys.TIMER_STATUS] = snapshot.status.name
            prefs[Keys.TIMER_PLANNED_MS] = snapshot.plannedDurationMs
            prefs[Keys.TIMER_START_EPOCH_MS] = snapshot.sessionStartEpochMs
            prefs[Keys.TIMER_ACCUMULATED_ACTIVE_MS] = snapshot.accumulatedActiveMs
            prefs[Keys.TIMER_ACCUMULATED_PAUSED_MS] = snapshot.accumulatedPausedMs
            prefs[Keys.TIMER_LAST_CHANGE_EPOCH_MS] = snapshot.lastStateChangeEpochMs
            prefs[Keys.TIMER_LABEL] = snapshot.label
            prefs[Keys.TIMER_BLOCK_APPS] = snapshot.blockAppsForSession
            prefs[Keys.TIMER_TIMEZONE_ID] = snapshot.timeZoneId
            prefs[Keys.TIMER_ACTIVE_INTERVALS] = snapshot.activeIntervalsSerialized
        }
    }

    suspend fun clearActiveTimerSnapshot() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.TIMER_SESSION_ID)
            prefs[Keys.TIMER_STATUS] = TimerRunStatus.IDLE.name
            prefs.remove(Keys.TIMER_PLANNED_MS)
            prefs.remove(Keys.TIMER_START_EPOCH_MS)
            prefs.remove(Keys.TIMER_ACCUMULATED_ACTIVE_MS)
            prefs.remove(Keys.TIMER_ACCUMULATED_PAUSED_MS)
            prefs.remove(Keys.TIMER_LAST_CHANGE_EPOCH_MS)
            prefs.remove(Keys.TIMER_LABEL)
            prefs.remove(Keys.TIMER_BLOCK_APPS)
            prefs.remove(Keys.TIMER_TIMEZONE_ID)
            prefs.remove(Keys.TIMER_ACTIVE_INTERVALS)
        }
    }

    suspend fun updateDisplayName(name: String) {
        dataStore.edit { it[Keys.DISPLAY_NAME] = name.trim().ifBlank { "Focused Creator" } }
    }

    suspend fun updateThemeMode(mode: AppThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updateCalmMode(enabled: Boolean) {
        dataStore.edit { it[Keys.CALM_MODE] = enabled }
    }

    suspend fun updateDailyGoalMinutes(minutes: Int) {
        dataStore.edit { it[Keys.DAILY_GOAL_MINUTES] = minutes.coerceIn(10, 480) }
    }

    suspend fun updateTimerNotifications(enabled: Boolean) {
        dataStore.edit { it[Keys.TIMER_NOTIFICATIONS] = enabled }
    }

    suspend fun updateCompletionAlerts(enabled: Boolean) {
        dataStore.edit { it[Keys.COMPLETION_ALERTS] = enabled }
    }

    suspend fun updateDailyReminder(enabled: Boolean) {
        dataStore.edit { it[Keys.DAILY_REMINDER] = enabled }
    }

    suspend fun updateAppBlockingEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.APP_BLOCKING_ENABLED] = enabled }
    }

    suspend fun updateHistoricalBestStreakIfHigher(streak: Int) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.HISTORICAL_BEST_STREAK] ?: 0
            if (streak > current) {
                prefs[Keys.HISTORICAL_BEST_STREAK] = streak
            }
        }
    }

    suspend fun resetHistoricalBestStreak() {
        dataStore.edit { it[Keys.HISTORICAL_BEST_STREAK] = 0 }
    }

    suspend fun applySettings(settings: UserSettings) {
        dataStore.edit { prefs ->
            prefs[Keys.DISPLAY_NAME] = settings.displayName
            prefs[Keys.THEME_MODE] = settings.themeMode.name
            prefs[Keys.CALM_MODE] = settings.calmModeEnabled
            prefs[Keys.DAILY_GOAL_MINUTES] = settings.dailyGoalMinutes.coerceIn(10, 480)
            prefs[Keys.TIMER_NOTIFICATIONS] = settings.timerNotificationsEnabled
            prefs[Keys.COMPLETION_ALERTS] = settings.completionAlertsEnabled
            prefs[Keys.DAILY_REMINDER] = settings.dailyReminderEnabled
            prefs[Keys.APP_BLOCKING_ENABLED] = settings.appBlockingEnabled
            prefs[Keys.HISTORICAL_BEST_STREAK] = settings.historicalBestStreak
        }
    }
}
