package com.example.services

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.ZenithApplication
import com.example.data.ActiveTimerSnapshot
import com.example.data.SettingsDataStore
import com.example.data.TimerRunStatus
import com.example.domain.ActiveInterval
import com.example.domain.SessionTimeSplitter
import com.example.notifications.NotificationHelper
import com.example.repositories.FocusRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import java.util.UUID

/**
 * Production Kotlin Coroutine-based Foreground Service for the ZENITH Focus Timer.
 *
 * Reliability guarantees:
 * 1. Drift-free timekeeping: Elapsed active time is computed from persisted epoch timestamps
 *    and recorded active intervals rather than incrementing a counter on each coroutine delay,
 *    keeping timing accurate across screen lock, Doze mode, and CPU throttling.
 * 2. Pause/Resume exclusion: Paused intervals are excluded from active focus intervals and
 *    tracked separately as pausedDurationMs.
 * 3. Process-death & reboot survival: Every transition (start, pause, resume, periodic checkpoint,
 *    stop, complete) is persisted atomically to Preferences DataStore via [ActiveTimerSnapshot].
 *    START_STICKY restarts, app relaunches, and [BootRecoveryReceiver] call [ACTION_RECOVER]
 *    to either resume live countdown or finalize & save an already-elapsed session idempotently.
 * 4. Duplicate prevention: Every session carries a unique UUID primary key inserted via
 *    OnConflictStrategy.IGNORE inside a Room transaction.
 */
class FocusForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stateMutex = Mutex()
    private var tickerJob: Job? = null

    private lateinit var settingsDataStore: SettingsDataStore
    private lateinit var focusRepository: FocusRepository

    private var currentSnapshot: ActiveTimerSnapshot? = null
    private var isForegroundStarted: Boolean = false

    override fun onCreate() {
        super.onCreate()
        val app = application as ZenithApplication
        settingsDataStore = app.container.settingsDataStore
        focusRepository = app.container.focusRepository
        NotificationHelper.createChannels(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_RECOVER

        // Android 8+ requires startForeground() promptly after startForegroundService(),
        // even if recovery immediately finalizes and stops an already-elapsed session.
        if (!isForegroundStarted && (action == ACTION_START || action == ACTION_RESUME || action == ACTION_RECOVER)) {
            promoteImmediateForegroundPlaceholder()
        }

        serviceScope.launch {
            stateMutex.withLock {
                when (action) {
                    ACTION_START -> {
                        val minutes = intent?.getIntExtra(EXTRA_DURATION_MINUTES, 25)?.coerceIn(1, 240) ?: 25
                        val label = intent?.getStringExtra(EXTRA_LABEL).orEmpty()
                        val blockApps = intent?.getBooleanExtra(EXTRA_BLOCK_APPS, false) ?: false
                        handleStartLocked(minutes, label, blockApps)
                    }

                    ACTION_PAUSE -> handlePauseLocked()
                    ACTION_RESUME -> handleResumeLocked()
                    ACTION_STOP -> handleStopLocked()
                    ACTION_RECOVER -> handleRecoverLocked()
                }
            }
        }

        // START_STICKY instructs Android to recreate the service if killed under memory pressure;
        // null intent triggers ACTION_RECOVER from DataStore snapshot.
        return START_STICKY
    }

    private fun promoteImmediateForegroundPlaceholder() {
        val ui = FocusTimerStateHolder.state.value
        val notification = NotificationHelper.buildTimerForegroundNotification(
            context = this,
            remainingMs = ui.remainingMs,
            activeElapsedMs = ui.activeElapsedMs,
            plannedMs = ui.plannedDurationMs,
            isPaused = ui.status == TimerRunStatus.PAUSED,
            label = ui.label,
            blockingActive = false
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NotificationHelper.TIMER_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NotificationHelper.TIMER_NOTIFICATION_ID, notification)
        }
        isForegroundStarted = true
    }

    private suspend fun handleStartLocked(
        durationMinutes: Int,
        label: String,
        blockApps: Boolean
    ) {
        // If an earlier session was somehow lingering, finalize it cleanly first
        val existing = currentSnapshot ?: settingsDataStore.getActiveTimerSnapshot()
        if (existing != null && existing.status != TimerRunStatus.IDLE) {
            finalizeAndClearLocked(existing, completed = false, nowMs = System.currentTimeMillis())
        }

        val nowMs = System.currentTimeMillis()
        val plannedMs = durationMinutes.coerceIn(1, 240) * 60_000L
        val snapshot = ActiveTimerSnapshot(
            sessionId = UUID.randomUUID().toString(),
            status = TimerRunStatus.RUNNING,
            plannedDurationMs = plannedMs,
            sessionStartEpochMs = nowMs,
            accumulatedActiveMs = 0L,
            accumulatedPausedMs = 0L,
            lastStateChangeEpochMs = nowMs,
            label = label.trim(),
            blockAppsForSession = blockApps,
            timeZoneId = ZoneId.systemDefault().id,
            activeIntervalsSerialized = ""
        )

        currentSnapshot = snapshot
        settingsDataStore.saveActiveTimerSnapshot(snapshot)
        promoteOrUpdateNotification(snapshot, nowMs)
        publishUiState(snapshot, nowMs)
        startCoroutineTickerLocked()
    }

    private suspend fun handlePauseLocked() {
        val snapshot = currentSnapshot ?: settingsDataStore.getActiveTimerSnapshot() ?: run {
            stopServiceCleanly()
            return
        }
        if (snapshot.status != TimerRunStatus.RUNNING) {
            promoteOrUpdateNotification(snapshot, System.currentTimeMillis())
            return
        }

        val nowMs = System.currentTimeMillis()
        val metrics = SessionTimeSplitter.computeMetrics(snapshot, nowMs)
        if (metrics.isFinished) {
            finalizeAndClearLocked(snapshot, completed = true, nowMs = nowMs)
            stopServiceCleanly()
            return
        }

        val intervals = SessionTimeSplitter.deserializeIntervals(snapshot.activeIntervalsSerialized).toMutableList()
        if (nowMs > snapshot.lastStateChangeEpochMs) {
            intervals.add(ActiveInterval(snapshot.lastStateChangeEpochMs, nowMs))
        }

        val pausedSnapshot = snapshot.copy(
            status = TimerRunStatus.PAUSED,
            accumulatedActiveMs = metrics.activeElapsedMs,
            lastStateChangeEpochMs = nowMs,
            activeIntervalsSerialized = SessionTimeSplitter.serializeIntervals(intervals)
        )

        tickerJob?.cancel()
        tickerJob = null
        currentSnapshot = pausedSnapshot
        settingsDataStore.saveActiveTimerSnapshot(pausedSnapshot)
        promoteOrUpdateNotification(pausedSnapshot, nowMs)
        publishUiState(pausedSnapshot, nowMs)
    }

    private suspend fun handleResumeLocked() {
        val snapshot = currentSnapshot ?: settingsDataStore.getActiveTimerSnapshot() ?: run {
            stopServiceCleanly()
            return
        }
        if (snapshot.status != TimerRunStatus.PAUSED) {
            if (snapshot.status == TimerRunStatus.RUNNING) {
                promoteOrUpdateNotification(snapshot, System.currentTimeMillis())
                startCoroutineTickerLocked()
            }
            return
        }

        val nowMs = System.currentTimeMillis()
        val pauseDelta = (nowMs - snapshot.lastStateChangeEpochMs).coerceAtLeast(0L)
        val resumedSnapshot = snapshot.copy(
            status = TimerRunStatus.RUNNING,
            accumulatedPausedMs = snapshot.accumulatedPausedMs + pauseDelta,
            lastStateChangeEpochMs = nowMs
        )

        currentSnapshot = resumedSnapshot
        settingsDataStore.saveActiveTimerSnapshot(resumedSnapshot)
        promoteOrUpdateNotification(resumedSnapshot, nowMs)
        publishUiState(resumedSnapshot, nowMs)
        startCoroutineTickerLocked()
    }

    private suspend fun handleStopLocked() {
        val snapshot = currentSnapshot ?: settingsDataStore.getActiveTimerSnapshot()
        if (snapshot != null && snapshot.status != TimerRunStatus.IDLE) {
            val nowMs = System.currentTimeMillis()
            val metrics = SessionTimeSplitter.computeMetrics(snapshot, nowMs)
            finalizeAndClearLocked(snapshot, completed = metrics.isFinished, nowMs = nowMs)
        } else {
            settingsDataStore.clearActiveTimerSnapshot()
            resetUiToIdle(completedSessionId = null, completedDurationMs = 0L)
        }
        stopServiceCleanly()
    }

    private suspend fun handleRecoverLocked() {
        val persisted = settingsDataStore.getActiveTimerSnapshot()
        if (persisted == null || persisted.status == TimerRunStatus.IDLE) {
            resetUiToIdle(completedSessionId = null, completedDurationMs = 0L)
            stopServiceCleanly()
            return
        }

        val nowMs = System.currentTimeMillis()
        val metrics = SessionTimeSplitter.computeMetrics(persisted, nowMs)
        if (persisted.status == TimerRunStatus.RUNNING && metrics.isFinished) {
            // Session reached its planned duration while process was dead or device was off
            finalizeAndClearLocked(persisted, completed = true, nowMs = nowMs)
            stopServiceCleanly()
            return
        }

        currentSnapshot = persisted
        promoteOrUpdateNotification(persisted, nowMs)
        publishUiState(persisted, nowMs)
        if (persisted.status == TimerRunStatus.RUNNING) {
            startCoroutineTickerLocked()
        }
    }

    private fun startCoroutineTickerLocked() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            var tickCount = 0
            while (isActive) {
                val nowMs = System.currentTimeMillis()
                var shouldStop = false

                stateMutex.withLock {
                    val snapshot = currentSnapshot
                    if (snapshot == null || snapshot.status != TimerRunStatus.RUNNING) {
                        shouldStop = true
                    } else {
                        val metrics = SessionTimeSplitter.computeMetrics(snapshot, nowMs)
                        if (metrics.isFinished) {
                            finalizeAndClearLocked(snapshot, completed = true, nowMs = nowMs)
                            shouldStop = true
                        } else {
                            publishUiState(snapshot, nowMs)
                            promoteOrUpdateNotification(snapshot, nowMs)
                            // Periodic checkpoint every 15 seconds to minimize any state drift on sudden power loss
                            tickCount++
                            if (tickCount % 15 == 0) {
                                checkpointRunningSnapshotLocked(snapshot, nowMs)
                            }
                        }
                    }
                }

                if (shouldStop) {
                    stopServiceCleanly()
                    break
                }

                // Align next tick neatly to ~1 second boundary
                delay(1000L)
            }
        }
    }

    private suspend fun checkpointRunningSnapshotLocked(snapshot: ActiveTimerSnapshot, nowMs: Long) {
        if (nowMs <= snapshot.lastStateChangeEpochMs) return
        val delta = nowMs - snapshot.lastStateChangeEpochMs
        val intervals = SessionTimeSplitter.deserializeIntervals(snapshot.activeIntervalsSerialized).toMutableList()
        intervals.add(ActiveInterval(snapshot.lastStateChangeEpochMs, nowMs))
        val checkpointed = snapshot.copy(
            accumulatedActiveMs = (snapshot.accumulatedActiveMs + delta).coerceAtMost(snapshot.plannedDurationMs),
            lastStateChangeEpochMs = nowMs,
            activeIntervalsSerialized = SessionTimeSplitter.serializeIntervals(intervals)
        )
        currentSnapshot = checkpointed
        settingsDataStore.saveActiveTimerSnapshot(checkpointed)
    }

    private suspend fun finalizeAndClearLocked(
        snapshot: ActiveTimerSnapshot,
        completed: Boolean,
        nowMs: Long
    ) {
        tickerJob?.cancel()
        tickerJob = null

        val metrics = SessionTimeSplitter.computeMetrics(snapshot, nowMs)
        val intervals = SessionTimeSplitter.collectFinalActiveIntervals(snapshot, nowMs)
        val totalActiveMs = intervals.sumOf { it.durationMs }

        val saved = focusRepository.saveSessionFromIntervals(
            sessionId = snapshot.sessionId,
            startEpochMs = snapshot.sessionStartEpochMs,
            endEpochMs = metrics.effectiveEndEpochMs,
            plannedDurationMs = snapshot.plannedDurationMs,
            pausedDurationMs = metrics.pausedDurationMs,
            completed = completed,
            label = snapshot.label,
            timeZoneId = snapshot.timeZoneId,
            activeIntervals = intervals
        )

        currentSnapshot = null
        settingsDataStore.clearActiveTimerSnapshot()

        val settings = settingsDataStore.getUserSettingsSnapshot()
        if (completed && saved && settings.completionAlertsEnabled) {
            NotificationHelper.showSessionCompletedNotification(
                context = this,
                activeDurationMs = totalActiveMs,
                label = snapshot.label
            )
        }

        resetUiToIdle(
            completedSessionId = if (saved) snapshot.sessionId else null,
            completedDurationMs = if (saved) totalActiveMs else 0L
        )
    }

    private fun promoteOrUpdateNotification(snapshot: ActiveTimerSnapshot, nowMs: Long) {
        val metrics = SessionTimeSplitter.computeMetrics(snapshot, nowMs)
        val notification = NotificationHelper.buildTimerForegroundNotification(
            context = this,
            remainingMs = metrics.remainingMs,
            activeElapsedMs = metrics.activeElapsedMs,
            plannedMs = snapshot.plannedDurationMs,
            isPaused = snapshot.status == TimerRunStatus.PAUSED,
            label = snapshot.label,
            blockingActive = snapshot.blockAppsForSession && ZenithAccessibilityService.isServiceConnected()
        )

        if (!isForegroundStarted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NotificationHelper.TIMER_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NotificationHelper.TIMER_NOTIFICATION_ID, notification)
            }
            isForegroundStarted = true
        } else if (NotificationHelper.hasNotificationPermission(this)) {
            runCatching {
                NotificationManagerCompat.from(this)
                    .notify(NotificationHelper.TIMER_NOTIFICATION_ID, notification)
            }
        }
    }

    private fun publishUiState(snapshot: ActiveTimerSnapshot, nowMs: Long) {
        val metrics = SessionTimeSplitter.computeMetrics(snapshot, nowMs)
        FocusTimerStateHolder.update(
            FocusTimerUiState(
                sessionId = snapshot.sessionId,
                status = snapshot.status,
                plannedDurationMs = snapshot.plannedDurationMs,
                activeElapsedMs = metrics.activeElapsedMs,
                remainingMs = metrics.remainingMs,
                pausedDurationMs = metrics.pausedDurationMs,
                progressFraction = metrics.progressFraction,
                label = snapshot.label,
                blockAppsForSession = snapshot.blockAppsForSession
            )
        )
    }

    private fun resetUiToIdle(completedSessionId: String?, completedDurationMs: Long) {
        val current = FocusTimerStateHolder.state.value
        FocusTimerStateHolder.update(
            FocusTimerUiState(
                sessionId = null,
                status = TimerRunStatus.IDLE,
                plannedDurationMs = current.plannedDurationMs,
                activeElapsedMs = 0L,
                remainingMs = current.plannedDurationMs,
                pausedDurationMs = 0L,
                progressFraction = 0f,
                label = current.label,
                blockAppsForSession = current.blockAppsForSession,
                lastCompletedSessionId = completedSessionId,
                lastCompletedDurationMs = completedDurationMs
            )
        )
    }

    private fun stopServiceCleanly() {
        tickerJob?.cancel()
        tickerJob = null
        if (isForegroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForegroundStarted = false
        }
        stopSelf()
    }

    override fun onDestroy() {
        tickerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.zenith.focus.action.TIMER_START"
        const val ACTION_PAUSE = "com.zenith.focus.action.TIMER_PAUSE"
        const val ACTION_RESUME = "com.zenith.focus.action.TIMER_RESUME"
        const val ACTION_STOP = "com.zenith.focus.action.TIMER_STOP"
        const val ACTION_RECOVER = "com.zenith.focus.action.TIMER_RECOVER"

        const val EXTRA_DURATION_MINUTES = "extra_duration_minutes"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_BLOCK_APPS = "extra_block_apps"

        fun startTimer(context: Context, durationMinutes: Int, label: String, blockApps: Boolean) {
            val intent = Intent(context, FocusForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_DURATION_MINUTES, durationMinutes.coerceIn(1, 240))
                putExtra(EXTRA_LABEL, label)
                putExtra(EXTRA_BLOCK_APPS, blockApps)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun pauseTimer(context: Context) {
            val intent = Intent(context, FocusForegroundService::class.java).apply {
                action = ACTION_PAUSE
            }
            context.startService(intent)
        }

        fun resumeTimer(context: Context) {
            val intent = Intent(context, FocusForegroundService::class.java).apply {
                action = ACTION_RESUME
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopTimer(context: Context) {
            val intent = Intent(context, FocusForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun recoverTimerIfNeeded(context: Context) {
            val intent = Intent(context, FocusForegroundService::class.java).apply {
                action = ACTION_RECOVER
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }
}
