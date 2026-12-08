package com.example.services

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.example.ZenithApplication
import com.example.ui.blocker.BlockingOverlayActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Optional AccessibilityService for focus-time app blocking.
 *
 * Transparency & Safety Guarantees:
 * - Only intervenes when an active focus session is actively RUNNING and blocking is enabled.
 * - Automatically stops blocking when the focus timer pauses, completes, or is stopped.
 * - Tracks live connection status so the UI never claims blocking is active if disconnected.
 * - Voluntary tool: users can disable Accessibility permission or force-stop Zenith at any time.
 */
class ZenithAccessibilityService : AccessibilityService() {

    private var serviceScope: CoroutineScope? = null
    @Volatile
    private var blockedPackagesCache: Set<String> = emptySet()
    @Volatile
    private var lastInterventionElapsedMs: Long = 0L
    @Volatile
    private var lastBlockedPackage: String = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        _isConnected.value = true

        serviceScope?.cancel()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        serviceScope = scope

        val app = application as? ZenithApplication ?: return
        scope.launch {
            app.container.blockedAppRepository.blockedPackageNames.collect { list ->
                blockedPackagesCache = list.toSet()
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return
        }

        val timerState = FocusTimerStateHolder.state.value
        if (!timerState.isBlockingEnforcedNow) {
            return
        }

        val packageName = event.packageName?.toString() ?: return
        if (packageName == this.packageName || packageName.startsWith("com.android.systemui")) {
            return
        }

        if (packageName !in blockedPackagesCache) {
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        if (packageName == lastBlockedPackage && (nowElapsed - lastInterventionElapsedMs) < 1_200L) {
            return
        }
        lastBlockedPackage = packageName
        lastInterventionElapsedMs = nowElapsed

        val appLabel = runCatching {
            val info = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)

        val overlayIntent = Intent(this, BlockingOverlayActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(BlockingOverlayActivity.EXTRA_BLOCKED_APP_NAME, appLabel)
            putExtra(BlockingOverlayActivity.EXTRA_BLOCKED_PACKAGE, packageName)
        }
        runCatching { startActivity(overlayIntent) }
    }

    override fun onInterrupt() {
        // Gracefully tolerate interruption without crashing
    }

    override fun onUnbind(intent: Intent?): Boolean {
        _isConnected.value = false
        serviceScope?.cancel()
        serviceScope = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        _isConnected.value = false
        serviceScope?.cancel()
        serviceScope = null
        super.onDestroy()
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnectedFlow: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun isServiceConnected(): Boolean = _isConnected.value
    }
}
