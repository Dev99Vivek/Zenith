package com.example

import android.app.Application
import com.example.analytics.ScreenTimeAnalyticsEngine
import com.example.data.BackupManager
import com.example.data.SettingsDataStore
import com.example.data.TimerRunStatus
import com.example.database.ZenithDatabase
import com.example.notifications.NotificationHelper
import com.example.repositories.BlockedAppRepository
import com.example.repositories.FocusRepository
import com.example.repositories.MoodRepository
import com.example.repositories.TaskRepository
import com.example.services.DailyMaintenanceWorker
import com.example.services.FocusForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val database: ZenithDatabase = ZenithDatabase.getInstance(application)
    val settingsDataStore: SettingsDataStore = SettingsDataStore(application)
    val focusRepository: FocusRepository = FocusRepository(database.focusSessionDao())
    val taskRepository: TaskRepository = TaskRepository(database.taskDao())
    val moodRepository: MoodRepository = MoodRepository(database.moodDao())
    val blockedAppRepository: BlockedAppRepository = BlockedAppRepository(database.blockedAppDao())
    val screenTimeAnalyticsEngine: ScreenTimeAnalyticsEngine = ScreenTimeAnalyticsEngine(application)
    val backupManager: BackupManager = BackupManager(database, settingsDataStore)
}

class ZenithApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        NotificationHelper.createChannels(this)
        DailyMaintenanceWorker.schedule(this)

        // Recover any interrupted focus session immediately on app process start
        appScope.launch {
            val snapshot = container.settingsDataStore.getActiveTimerSnapshot()
            if (snapshot != null && snapshot.status != TimerRunStatus.IDLE) {
                FocusForegroundService.recoverTimerIfNeeded(this@ZenithApplication)
            }
        }
    }
}
