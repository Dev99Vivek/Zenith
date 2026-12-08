package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ZenithApplication
import com.example.analytics.DailyFocusSummary
import com.example.analytics.FocusAnalyticsEngine
import com.example.analytics.ProductivityScoreBreakdown
import com.example.analytics.ScreenTimeReport
import com.example.analytics.StreakSummary
import com.example.analytics.WeeklyFocusSummary
import com.example.data.UserSettings
import com.example.database.BlockedAppEntity
import com.example.database.FocusSessionEntity
import com.example.database.LegacyFocusRecordEntity
import com.example.database.MoodEntryEntity
import com.example.database.MoodType
import com.example.database.TaskEntity
import com.example.database.TaskPriority
import com.example.permissions.InstalledAppInfo
import com.example.permissions.PermissionHealthSnapshot
import com.example.permissions.PermissionManager
import com.example.services.FocusForegroundService
import com.example.services.FocusTimerStateHolder
import com.example.services.FocusTimerUiState
import com.example.services.ZenithAccessibilityService
import com.example.ui.theme.AppThemeMode
import com.example.utilities.TimeFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

enum class InsightsMode { FOCUS, SCREEN_TIME }
enum class InsightsRange { TODAY, SEVEN_DAYS }
enum class TaskSortMode { PRIORITY, DUE_DATE }

data class HomeUiState(
    val settings: UserSettings = UserSettings(),
    val todayFocusSummary: DailyFocusSummary = DailyFocusSummary(
        date = LocalDate.now(),
        totalFocusMs = 0L,
        completedSessionsCount = 0,
        goalMinutes = 60,
        goalCompletionFraction = 0f,
        hourlyBuckets = emptyList()
    ),
    val weeklySummary: WeeklyFocusSummary = WeeklyFocusSummary(
        days = emptyList(),
        totalWeeklyFocusMs = 0L,
        averageDailyFocusMs = 0L,
        mostProductiveDay = null,
        qualifiedDaysCount = 0,
        weeklyGoalFraction = 0f
    ),
    val streakSummary: StreakSummary = StreakSummary(0, 0, false, 0),
    val productivityScore: ProductivityScoreBreakdown = ProductivityScoreBreakdown(
        totalScore = 0,
        focusPoints = 0,
        focusDetail = "0m / 60m goal",
        taskPoints = 0,
        taskDetail = "No tasks tracked yet",
        moodPoints = 0,
        moodDetail = "Pending daily check-in"
    ),
    val pendingTasksCount: Int = 0,
    val completedTasksCount: Int = 0,
    val urgentTasks: List<TaskEntity> = emptyList(),
    val todayMood: MoodEntryEntity? = null,
    val recentSessions: List<FocusSessionEntity> = emptyList()
)

data class InsightsUiState(
    val mode: InsightsMode = InsightsMode.FOCUS,
    val range: InsightsRange = InsightsRange.TODAY,
    val dailyFocus: DailyFocusSummary? = null,
    val weeklyFocus: WeeklyFocusSummary? = null,
    val streakSummary: StreakSummary = StreakSummary(0, 0, false, 0),
    val sessions: List<FocusSessionEntity> = emptyList(),
    val legacyRecords: List<LegacyFocusRecordEntity> = emptyList(),
    val moods: List<MoodEntryEntity> = emptyList(),
    val screenTimeReport: ScreenTimeReport? = null,
    val isLoadingScreenTime: Boolean = false,
    val showAllScreenTimeApps: Boolean = false
)

class ZenithViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as ZenithApplication).container
    private val settingsStore = container.settingsDataStore
    private val focusRepo = container.focusRepository
    private val taskRepo = container.taskRepository
    private val moodRepo = container.moodRepository
    private val blockedAppRepo = container.blockedAppRepository
    private val screenTimeEngine = container.screenTimeAnalyticsEngine
    private val backupManager = container.backupManager

    val settings: StateFlow<UserSettings> = settingsStore.userSettingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UserSettings()
    )

    val timerState: StateFlow<FocusTimerUiState> = FocusTimerStateHolder.state

    val tasks: StateFlow<List<TaskEntity>> = taskRepo.allTasks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val moods: StateFlow<List<MoodEntryEntity>> = moodRepo.allMoods.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val blockedApps: StateFlow<List<BlockedAppEntity>> = blockedAppRepo.blockedApps.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val accessibilityConnected: StateFlow<Boolean> = ZenithAccessibilityService.isConnectedFlow

    private val _permissionHealth = MutableStateFlow(PermissionManager.checkPermissionHealth(application))
    val permissionHealth: StateFlow<PermissionHealthSnapshot> = _permissionHealth.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _insightsMode = MutableStateFlow(InsightsMode.FOCUS)
    private val _insightsRange = MutableStateFlow(InsightsRange.TODAY)
    private val _showAllScreenTimeApps = MutableStateFlow(false)
    private val _screenTimeReport = MutableStateFlow<ScreenTimeReport?>(null)
    private val _isLoadingScreenTime = MutableStateFlow(false)

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    // Core Home Dashboard state strictly derived from real Room + DataStore flows
    private val coreDataFlow = combine(
        settingsStore.userSettingsFlow,
        focusRepo.allSessions,
        focusRepo.allSegments,
        focusRepo.legacyRecords,
        taskRepo.allTasks
    ) { settings, sessions, segments, legacy, allTasks ->
        CoreBundle(settings, sessions, segments, legacy, allTasks)
    }

    val homeUiState: StateFlow<HomeUiState> = combine(
        coreDataFlow,
        moodRepo.allMoods
    ) { bundle, allMoods ->
        val today = LocalDate.now()
        val todayIso = today.toString()

        val dailySummary = FocusAnalyticsEngine.computeDailySummary(
            date = today,
            sessions = bundle.sessions,
            segments = bundle.segments,
            legacyRecords = bundle.legacy,
            goalMinutes = bundle.settings.dailyGoalMinutes
        )
        val weeklySummary = FocusAnalyticsEngine.computeWeeklySummary(
            referenceDate = today,
            segments = bundle.segments,
            legacyRecords = bundle.legacy,
            goalMinutes = bundle.settings.dailyGoalMinutes
        )
        val dailyTotals = FocusAnalyticsEngine.combineDailyTotalsMs(bundle.segments, bundle.legacy)
        val streakSummary = FocusAnalyticsEngine.computeStreaks(
            today = today,
            dailyTotalsMs = dailyTotals,
            goalMinutes = bundle.settings.dailyGoalMinutes,
            historicalBestStreak = bundle.settings.historicalBestStreak
        )
        if (streakSummary.bestStreak > bundle.settings.historicalBestStreak) {
            viewModelScope.launch(Dispatchers.IO) {
                settingsStore.updateHistoricalBestStreakIfHigher(streakSummary.bestStreak)
            }
        }

        val todayMood = allMoods.firstOrNull { it.localDate == todayIso }
        val score = FocusAnalyticsEngine.computeDailyProductivityScore(
            todayFocusMs = dailySummary.totalFocusMs,
            dailyGoalMinutes = bundle.settings.dailyGoalMinutes,
            allTasks = bundle.tasks,
            hasMoodCheckInToday = todayMood != null,
            today = today
        )

        val pending = bundle.tasks.filter { !it.isCompleted }
        val completedCount = bundle.tasks.size - pending.size

        HomeUiState(
            settings = bundle.settings,
            todayFocusSummary = dailySummary,
            weeklySummary = weeklySummary,
            streakSummary = streakSummary,
            productivityScore = score,
            pendingTasksCount = pending.size,
            completedTasksCount = completedCount,
            urgentTasks = pending.sortedWith(
                compareByDescending<TaskEntity> { it.priorityLevel }
                    .thenBy { it.dueDateEpochMs ?: Long.MAX_VALUE }
            ).take(3),
            todayMood = todayMood,
            recentSessions = bundle.sessions.take(5)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )

    private val insightsFilterFlow = combine(
        _insightsMode,
        _insightsRange,
        _showAllScreenTimeApps,
        _screenTimeReport,
        _isLoadingScreenTime
    ) { mode, range, showAll, report, loading ->
        InsightsFilterBundle(mode, range, showAll, report, loading)
    }

    val insightsUiState: StateFlow<InsightsUiState> = combine(
        homeUiState,
        focusRepo.allSessions,
        focusRepo.legacyRecords,
        moodRepo.allMoods,
        insightsFilterFlow
    ) { home, sessions, legacy, allMoods, filter ->
        InsightsUiState(
            mode = filter.mode,
            range = filter.range,
            dailyFocus = home.todayFocusSummary,
            weeklyFocus = home.weeklySummary,
            streakSummary = home.streakSummary,
            sessions = sessions,
            legacyRecords = legacy,
            moods = allMoods,
            screenTimeReport = filter.report,
            isLoadingScreenTime = filter.loading,
            showAllScreenTimeApps = filter.showAll
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = InsightsUiState()
    )

    init {
        refreshPermissions()
    }

    fun consumeStatusMessage() {
        _statusMessage.value = null
    }

    fun showMessage(msg: String) {
        _statusMessage.value = msg
    }

    fun refreshPermissions() {
        val ctx = getApplication<Application>()
        _permissionHealth.value = PermissionManager.checkPermissionHealth(ctx)
    }

    fun refreshScreenTime() {
        viewModelScope.launch {
            _isLoadingScreenTime.value = true
            val days = if (_insightsRange.value == InsightsRange.TODAY) 1 else 7
            val report = withContext(Dispatchers.IO) {
                screenTimeEngine.loadReport(rangeDays = days)
            }
            _screenTimeReport.value = report
            _isLoadingScreenTime.value = false
            refreshPermissions()
        }
    }

    fun setInsightsMode(mode: InsightsMode) {
        _insightsMode.value = mode
        if (mode == InsightsMode.SCREEN_TIME) {
            refreshScreenTime()
        }
    }

    fun setInsightsRange(range: InsightsRange) {
        _insightsRange.value = range
        if (_insightsMode.value == InsightsMode.SCREEN_TIME) {
            refreshScreenTime()
        }
    }

    fun toggleShowAllScreenTimeApps() {
        _showAllScreenTimeApps.value = !_showAllScreenTimeApps.value
    }

    fun loadInstalledApps() {
        if (_isLoadingApps.value) return
        viewModelScope.launch {
            _isLoadingApps.value = true
            val apps = withContext(Dispatchers.IO) {
                PermissionManager.getLaunchableInstalledApps(getApplication())
            }
            _installedApps.value = apps
            _isLoadingApps.value = false
        }
    }

    fun toggleBlockedApp(app: InstalledAppInfo, isCurrentlyBlocked: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            blockedAppRepo.toggleBlockedApp(app.packageName, app.label, isCurrentlyBlocked)
        }
    }

    fun removeBlockedApp(packageName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            blockedAppRepo.toggleBlockedApp(packageName, "", currentlyBlocked = true)
        }
    }

    // Focus Timer controls -> FocusForegroundService
    fun updateTimerIdleConfig(minutes: Int, label: String, blockApps: Boolean) {
        FocusTimerStateHolder.updateIdleSelection(minutes, label, blockApps)
    }

    fun startFocusTimer(durationMinutes: Int, label: String, blockApps: Boolean) {
        val ctx = getApplication<Application>()
        FocusTimerStateHolder.clearCompletionBanner()
        FocusForegroundService.startTimer(ctx, durationMinutes, label, blockApps)
    }

    fun pauseFocusTimer() {
        FocusForegroundService.pauseTimer(getApplication())
    }

    fun resumeFocusTimer() {
        FocusForegroundService.resumeTimer(getApplication())
    }

    fun stopFocusTimer() {
        FocusForegroundService.stopTimer(getApplication())
    }

    fun clearTimerCompletionBanner() {
        FocusTimerStateHolder.clearCompletionBanner()
    }

    // Legacy Focus Time & Sessions
    fun addLegacyFocusTime(isoDate: String, durationMinutes: Int, label: String) {
        viewModelScope.launch(Dispatchers.IO) {
            focusRepo.insertLegacyFocusRecord(isoDate, durationMinutes, label)
            _statusMessage.value = "Added ${TimeFormatters.formatMinutesHuman(durationMinutes)} earlier focus time."
        }
    }

    fun deleteFocusSession(sessionId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            focusRepo.deleteSession(sessionId)
            _statusMessage.value = "Session deleted."
        }
    }

    fun deleteLegacyRecord(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            focusRepo.deleteLegacyRecord(id)
        }
    }

    // Task CRUD
    fun saveTask(
        existingId: Long = 0L,
        title: String,
        description: String,
        priority: TaskPriority,
        dueDateEpochMs: Long?,
        category: String,
        subject: String,
        estimatedMinutes: Int,
        progressPercent: Int,
        isCompleted: Boolean = false
    ) {
        if (title.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val entity = TaskEntity(
                id = existingId,
                title = title,
                description = description,
                priorityLevel = priority.level,
                dueDateEpochMs = dueDateEpochMs,
                category = category,
                subject = subject,
                estimatedMinutes = estimatedMinutes,
                progressPercent = progressPercent,
                isCompleted = isCompleted
            )
            taskRepo.upsertTask(entity)
            _statusMessage.value = if (existingId == 0L) "Task created." else "Task updated."
        }
    }

    fun toggleTaskCompletion(task: TaskEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            taskRepo.toggleCompletion(task)
        }
    }

    fun updateTaskProgress(task: TaskEntity, progress: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            taskRepo.updateProgress(task, progress)
        }
    }

    fun deleteTask(taskId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            taskRepo.deleteTask(taskId)
            _statusMessage.value = "Task deleted."
        }
    }

    // Mood Check-in
    fun logMood(moodType: MoodType, note: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            moodRepo.logMood(moodType, note)
            _statusMessage.value = "Mood check-in saved: ${moodType.label}"
        }
    }

    fun deleteMood(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            moodRepo.deleteMood(id)
        }
    }

    // Settings & Preferences
    fun updateDisplayName(name: String) {
        viewModelScope.launch(Dispatchers.IO) { settingsStore.updateDisplayName(name) }
    }

    fun updateThemeMode(mode: AppThemeMode) {
        viewModelScope.launch(Dispatchers.IO) { settingsStore.updateThemeMode(mode) }
    }

    fun updateCalmMode(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsStore.updateCalmMode(enabled) }
    }

    fun updateDailyGoalMinutes(minutes: Int) {
        viewModelScope.launch(Dispatchers.IO) { settingsStore.updateDailyGoalMinutes(minutes) }
    }

    fun updateTimerNotifications(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsStore.updateTimerNotifications(enabled) }
    }

    fun updateCompletionAlerts(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsStore.updateCompletionAlerts(enabled) }
    }

    fun updateDailyReminder(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsStore.updateDailyReminder(enabled) }
    }

    fun updateAppBlockingEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsStore.updateAppBlockingEnabled(enabled) }
    }

    // SAF Exports & Backup / Restore
    fun exportFocusCsvToUri(context: Context, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val csv = focusRepo.exportFocusHistoryCsv()
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(csv.toByteArray(Charsets.UTF_8))
                } ?: error("Unable to open destination file.")
            }.onSuccess {
                _statusMessage.value = "Focus history CSV exported."
            }.onFailure { err ->
                _statusMessage.value = "Export failed: ${err.localizedMessage ?: "Unknown error"}"
            }
        }
    }

    fun exportMoodCsvToUri(context: Context, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val csv = moodRepo.exportMoodHistoryCsv()
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(csv.toByteArray(Charsets.UTF_8))
                } ?: error("Unable to open destination file.")
            }.onSuccess {
                _statusMessage.value = "Mood history CSV exported."
            }.onFailure { err ->
                _statusMessage.value = "Export failed: ${err.localizedMessage ?: "Unknown error"}"
            }
        }
    }

    fun exportFullBackupToUri(context: Context, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val json = backupManager.createBackupJson()
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(json.toByteArray(Charsets.UTF_8))
                } ?: error("Unable to open backup file.")
            }.onSuccess {
                _statusMessage.value = "Full Zenith backup saved."
            }.onFailure { err ->
                _statusMessage.value = "Backup failed: ${err.localizedMessage ?: "Unknown error"}"
            }
        }
    }

    fun restoreFullBackupFromUri(context: Context, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val json = context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.readBytes().toString(Charsets.UTF_8)
                } ?: error("Unable to read backup file.")
                backupManager.restoreFromBackupJson(json).getOrThrow()
            }.onSuccess { res ->
                _statusMessage.value =
                    "Restored ${res.sessionsRestored} sessions, ${res.tasksRestored} tasks, ${res.moodsRestored} moods."
            }.onFailure { err ->
                _statusMessage.value = "Restore failed: ${err.localizedMessage ?: "Invalid file"}"
            }
        }
    }

    fun resetAnalyticsConfirmed() {
        viewModelScope.launch(Dispatchers.IO) {
            focusRepo.clearAllFocusHistory()
            moodRepo.clearAllMoods()
            settingsStore.resetHistoricalBestStreak()
            _statusMessage.value = "Analytics and mood history cleared."
        }
    }

    private data class CoreBundle(
        val settings: UserSettings,
        val sessions: List<FocusSessionEntity>,
        val segments: List<com.example.database.FocusSessionSegmentEntity>,
        val legacy: List<LegacyFocusRecordEntity>,
        val tasks: List<TaskEntity>
    )

    private data class InsightsFilterBundle(
        val mode: InsightsMode,
        val range: InsightsRange,
        val showAll: Boolean,
        val report: ScreenTimeReport?,
        val loading: Boolean
    )

    companion object {
        fun factory(application: Application): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ZenithViewModel(application) as T
                }
            }
    }
}
