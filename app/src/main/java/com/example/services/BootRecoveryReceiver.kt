package com.example.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.SettingsDataStore
import com.example.data.TimerRunStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Safely recovers an active or paused focus session after device reboot or app update
 * without losing active focus time or creating duplicate session entries.
 */
class BootRecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dataStore = SettingsDataStore(context.applicationContext)
                val snapshot = dataStore.getActiveTimerSnapshot()
                if (snapshot != null && snapshot.status != TimerRunStatus.IDLE) {
                    FocusForegroundService.recoverTimerIfNeeded(context.applicationContext)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
