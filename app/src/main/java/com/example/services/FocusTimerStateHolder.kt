package com.example.services

import com.example.data.TimerRunStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FocusTimerUiState(
    val sessionId: String? = null,
    val status: TimerRunStatus = TimerRunStatus.IDLE,
    val plannedDurationMs: Long = 25 * 60_000L,
    val activeElapsedMs: Long = 0L,
    val remainingMs: Long = 25 * 60_000L,
    val pausedDurationMs: Long = 0L,
    val progressFraction: Float = 0f,
    val label: String = "",
    val blockAppsForSession: Boolean = false,
    val lastCompletedSessionId: String? = null,
    val lastCompletedDurationMs: Long = 0L
) {
    val isActiveOrPaused: Boolean
        get() = status == TimerRunStatus.RUNNING || status == TimerRunStatus.PAUSED

    val isBlockingEnforcedNow: Boolean
        get() = status == TimerRunStatus.RUNNING && blockAppsForSession
}

/**
 * Shared reactive state holder synchronized by [FocusForegroundService] and observed by
 * Compose UI, ViewModels, and [ZenithAccessibilityService].
 */
object FocusTimerStateHolder {
    private val _state = MutableStateFlow(FocusTimerUiState())
    val state: StateFlow<FocusTimerUiState> = _state.asStateFlow()

    fun update(newState: FocusTimerUiState) {
        _state.value = newState
    }

    fun updateIdleSelection(plannedMinutes: Int, label: String, blockApps: Boolean) {
        val current = _state.value
        if (current.status == TimerRunStatus.IDLE) {
            val plannedMs = plannedMinutes.coerceIn(1, 240) * 60_000L
            _state.value = current.copy(
                plannedDurationMs = plannedMs,
                remainingMs = plannedMs,
                activeElapsedMs = 0L,
                pausedDurationMs = 0L,
                progressFraction = 0f,
                label = label,
                blockAppsForSession = blockApps
            )
        }
    }

    fun clearCompletionBanner() {
        _state.value = _state.value.copy(
            lastCompletedSessionId = null,
            lastCompletedDurationMs = 0L
        )
    }
}
