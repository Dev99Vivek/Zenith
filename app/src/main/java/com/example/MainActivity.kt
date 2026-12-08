package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddTask
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.database.TaskEntity
import com.example.permissions.PermissionManager
import com.example.ui.ZenithViewModel
import com.example.ui.blocker.AppBlockerScreen
import com.example.ui.components.GlassCard
import com.example.ui.home.HomeScreen
import com.example.ui.insights.InsightsScreen
import com.example.ui.profile.ProfileScreen
import com.example.ui.tasks.TaskEditorBottomSheet
import com.example.ui.tasks.TasksScreen
import com.example.ui.theme.LocalZenithColors
import com.example.ui.theme.ZenithTheme
import com.example.ui.timer.FocusTimerScreen

object ZenithRoutes {
    const val ROUTE_HOME = "home"
    const val ROUTE_TASKS = "tasks"
    const val ROUTE_INSIGHTS = "insights"
    const val ROUTE_PROFILE = "profile"
    const val ROUTE_TIMER = "focus_timer"
    const val ROUTE_APP_BLOCKER = "app_blocker"
}

class MainActivity : ComponentActivity() {
    private val openTimerTrigger = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.getBooleanExtra(EXTRA_OPEN_TIMER, false) == true) {
            openTimerTrigger.value = true
        }

        setContent {
            val viewModel: ZenithViewModel = viewModel(
                factory = ZenithViewModel.factory(application)
            )
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            ZenithTheme(
                themeMode = settings.themeMode,
                calmMode = settings.calmModeEnabled
            ) {
                ZenithRootApp(
                    viewModel = viewModel,
                    shouldOpenTimer = openTimerTrigger.value,
                    onConsumedOpenTimer = { openTimerTrigger.value = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_TIMER, false)) {
            openTimerTrigger.value = true
        }
    }

    companion object {
        const val EXTRA_OPEN_TIMER = "extra_open_timer"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ZenithRootApp(
    viewModel: ZenithViewModel,
    shouldOpenTimer: Boolean,
    onConsumedOpenTimer: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val homeState by viewModel.homeUiState.collectAsStateWithLifecycle()
    val insightsState by viewModel.insightsUiState.collectAsStateWithLifecycle()
    val timerState by viewModel.timerState.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val blockedApps by viewModel.blockedApps.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
    val permissionHealth by viewModel.permissionHealth.collectAsStateWithLifecycle()
    val accessibilityConnected by viewModel.accessibilityConnected.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var showQuickAddSheet by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<TaskEntity?>(null) }
    var showTaskEditor by remember { mutableStateOf(false) }

    // Runtime notification permission request for API 33+
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { viewModel.refreshPermissions() }
    )

    // SAF Launchers (Zero broad storage permissions required)
    val exportFocusCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
        onResult = { uri -> uri?.let { viewModel.exportFocusCsvToUri(context, it) } }
    )
    val exportMoodCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
        onResult = { uri -> uri?.let { viewModel.exportMoodCsvToUri(context, it) } }
    )
    val backupJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
        onResult = { uri -> uri?.let { viewModel.exportFullBackupToUri(context, it) } }
    )
    val restoreJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> uri?.let { viewModel.restoreFullBackupFromUri(context, it) } }
    )

    // Refresh permissions whenever returning from Android System Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
                if (insightsState.mode == com.example.ui.InsightsMode.SCREEN_TIME) {
                    viewModel.refreshScreenTime()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(accessibilityConnected) {
        viewModel.refreshPermissions()
    }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeStatusMessage()
        }
    }

    LaunchedEffect(shouldOpenTimer) {
        if (shouldOpenTimer) {
            navController.navigate(ZenithRoutes.ROUTE_TIMER) {
                launchSingleTop = true
            }
            onConsumedOpenTimer()
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ZenithRoutes.ROUTE_HOME
    val showBottomBar = currentRoute in setOf(
        ZenithRoutes.ROUTE_HOME,
        ZenithRoutes.ROUTE_TASKS,
        ZenithRoutes.ROUTE_INSIGHTS,
        ZenithRoutes.ROUTE_PROFILE
    )

    fun ensureNotificationPermissionAndStart(minutes: Int, label: String, blockApps: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !PermissionManager.hasNotificationsEnabled(context)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.startFocusTimer(minutes, label, blockApps)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                ZenithBottomBar(
                    currentRoute = currentRoute,
                    onSelectTab = { route ->
                        navController.navigate(route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onCenterAddClick = { showQuickAddSheet = true }
                )
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = ZenithRoutes.ROUTE_HOME,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
        ) {
            composable(ZenithRoutes.ROUTE_HOME) {
                HomeScreen(
                    uiState = homeState,
                    timerState = timerState,
                    onOpenTimer = { navController.navigate(ZenithRoutes.ROUTE_TIMER) { launchSingleTop = true } },
                    onQuickStartFocus = { mins ->
                        ensureNotificationPermissionAndStart(
                            minutes = mins,
                            label = "Quick Focus",
                            blockApps = settings.appBlockingEnabled
                        )
                        navController.navigate(ZenithRoutes.ROUTE_TIMER) { launchSingleTop = true }
                    },
                    onOpenTasks = {
                        navController.navigate(ZenithRoutes.ROUTE_TASKS) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenInsights = {
                        navController.navigate(ZenithRoutes.ROUTE_INSIGHTS) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onToggleTask = viewModel::toggleTaskCompletion,
                    onLogMood = { mood -> viewModel.logMood(mood) }
                )
            }

            composable(ZenithRoutes.ROUTE_TASKS) {
                TasksScreen(
                    tasks = tasks,
                    onCreateTask = {
                        editingTask = null
                        showTaskEditor = true
                    },
                    onEditTask = { task ->
                        editingTask = task
                        showTaskEditor = true
                    },
                    onDeleteTask = viewModel::deleteTask,
                    onToggleComplete = viewModel::toggleTaskCompletion,
                    onUpdateProgress = viewModel::updateTaskProgress
                )
            }

            composable(ZenithRoutes.ROUTE_INSIGHTS) {
                InsightsScreen(
                    uiState = insightsState,
                    dailyGoalMinutes = settings.dailyGoalMinutes,
                    onModeChange = viewModel::setInsightsMode,
                    onRangeChange = viewModel::setInsightsRange,
                    onToggleShowAllApps = viewModel::toggleShowAllScreenTimeApps,
                    onRefreshScreenTime = viewModel::refreshScreenTime,
                    onOpenUsageAccessSettings = {
                        runCatching { context.startActivity(PermissionManager.createUsageAccessSettingsIntent()) }
                    },
                    onExportFocusCsv = { exportFocusCsvLauncher.launch("zenith_focus_history.csv") },
                    onExportMoodCsv = { exportMoodCsvLauncher.launch("zenith_mood_history.csv") },
                    onAddLegacyFocus = viewModel::addLegacyFocusTime,
                    onDeleteSession = viewModel::deleteFocusSession,
                    onDeleteLegacyRecord = viewModel::deleteLegacyRecord,
                    onDeleteMood = viewModel::deleteMood
                )
            }

            composable(ZenithRoutes.ROUTE_PROFILE) {
                ProfileScreen(
                    settings = settings,
                    permissionHealth = permissionHealth,
                    blockedAppsCount = blockedApps.size,
                    onUpdateDisplayName = viewModel::updateDisplayName,
                    onUpdateThemeMode = viewModel::updateThemeMode,
                    onUpdateCalmMode = viewModel::updateCalmMode,
                    onUpdateDailyGoalMinutes = viewModel::updateDailyGoalMinutes,
                    onUpdateTimerNotifications = viewModel::updateTimerNotifications,
                    onUpdateCompletionAlerts = viewModel::updateCompletionAlerts,
                    onUpdateDailyReminder = viewModel::updateDailyReminder,
                    onOpenAppBlocker = {
                        navController.navigate(ZenithRoutes.ROUTE_APP_BLOCKER) { launchSingleTop = true }
                    },
                    onOpenAccessibilitySettings = {
                        runCatching { context.startActivity(PermissionManager.createAccessibilitySettingsIntent()) }
                    },
                    onOpenUsageAccessSettings = {
                        runCatching { context.startActivity(PermissionManager.createUsageAccessSettingsIntent()) }
                    },
                    onOpenNotificationSettings = {
                        runCatching { context.startActivity(PermissionManager.createNotificationSettingsIntent(context)) }
                    },
                    onExportFocusCsv = { exportFocusCsvLauncher.launch("zenith_focus_history.csv") },
                    onExportMoodCsv = { exportMoodCsvLauncher.launch("zenith_mood_history.csv") },
                    onBackupJson = { backupJsonLauncher.launch("zenith_backup.json") },
                    onRestoreJson = { restoreJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                    onResetAnalytics = viewModel::resetAnalyticsConfirmed
                )
            }

            composable(ZenithRoutes.ROUTE_TIMER) {
                FocusTimerScreen(
                    timerState = timerState,
                    defaultBlockingEnabled = settings.appBlockingEnabled,
                    blockedAppsCount = blockedApps.size,
                    accessibilityStatus = permissionHealth.accessibilityStatus,
                    onStartTimer = ::ensureNotificationPermissionAndStart,
                    onPauseTimer = viewModel::pauseFocusTimer,
                    onResumeTimer = viewModel::resumeFocusTimer,
                    onStopTimer = viewModel::stopFocusTimer,
                    onClearCompletionBanner = viewModel::clearTimerCompletionBanner,
                    onOpenAppBlockerSettings = {
                        navController.navigate(ZenithRoutes.ROUTE_APP_BLOCKER) { launchSingleTop = true }
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(ZenithRoutes.ROUTE_APP_BLOCKER) {
                AppBlockerScreen(
                    installedApps = installedApps,
                    isLoadingApps = isLoadingApps,
                    blockedApps = blockedApps,
                    appBlockingEnabled = settings.appBlockingEnabled,
                    accessibilityStatus = permissionHealth.accessibilityStatus,
                    onLoadInstalledApps = viewModel::loadInstalledApps,
                    onRefreshStatus = viewModel::refreshPermissions,
                    onToggleBlockingDefault = viewModel::updateAppBlockingEnabled,
                    onToggleBlockedApp = viewModel::toggleBlockedApp,
                    onOpenAccessibilitySettings = {
                        runCatching { context.startActivity(PermissionManager.createAccessibilitySettingsIntent()) }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }

    // Central "+" Quick-Action Sheet
    if (showQuickAddSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQuickAddSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Quick Action",
                    style = MaterialTheme.typography.headlineMedium
                )
                GlassCard(
                    onClick = {
                        showQuickAddSheet = false
                        navController.navigate(ZenithRoutes.ROUTE_TIMER) { launchSingleTop = true }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_action_start_focus")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Column {
                            Text("Start Focus Session", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Launch circular timer with background protection",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                GlassCard(
                    onClick = {
                        showQuickAddSheet = false
                        editingTask = null
                        showTaskEditor = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_action_create_task")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddTask,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Column {
                            Text("Create Task", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Add priority, due date, category, and progress goal",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showTaskEditor) {
        TaskEditorBottomSheet(
            existingTask = editingTask,
            onDismiss = {
                showTaskEditor = false
                editingTask = null
            },
            onSave = { id, title, desc, priority, due, cat, subj, est, prog, completed ->
                viewModel.saveTask(
                    existingId = id,
                    title = title,
                    description = desc,
                    priority = priority,
                    dueDateEpochMs = due,
                    category = cat,
                    subject = subj,
                    estimatedMinutes = est,
                    progressPercent = prog,
                    isCompleted = completed
                )
            }
        )
    }
}

@Composable
private fun ZenithBottomBar(
    currentRoute: String,
    onSelectTab: (String) -> Unit,
    onCenterAddClick: () -> Unit
) {
    val extendedColors = LocalZenithColors.current
    Surface(
        color = extendedColors.glassSurface,
        shadowElevation = if (extendedColors.isDark) 0.dp else 8.dp,
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomTabItem(
                label = stringResource(R.string.nav_home),
                selected = currentRoute == ZenithRoutes.ROUTE_HOME,
                selectedIcon = Icons.Filled.Home,
                unselectedIcon = Icons.Outlined.Home,
                testTagName = "nav_home_tab",
                onClick = { onSelectTab(ZenithRoutes.ROUTE_HOME) }
            )
            BottomTabItem(
                label = stringResource(R.string.nav_tasks),
                selected = currentRoute == ZenithRoutes.ROUTE_TASKS,
                selectedIcon = Icons.Filled.TaskAlt,
                unselectedIcon = Icons.Outlined.TaskAlt,
                testTagName = "nav_tasks_tab",
                onClick = { onSelectTab(ZenithRoutes.ROUTE_TASKS) }
            )

            // Elevated Central "+" Quick Action Button
            Surface(
                onClick = onCenterAddClick,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .size(54.dp)
                    .testTag("nav_center_add_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.nav_add),
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            BottomTabItem(
                label = stringResource(R.string.nav_insights),
                selected = currentRoute == ZenithRoutes.ROUTE_INSIGHTS,
                selectedIcon = Icons.Filled.BarChart,
                unselectedIcon = Icons.Outlined.BarChart,
                testTagName = "nav_insights_tab",
                onClick = { onSelectTab(ZenithRoutes.ROUTE_INSIGHTS) }
            )
            BottomTabItem(
                label = stringResource(R.string.nav_profile),
                selected = currentRoute == ZenithRoutes.ROUTE_PROFILE,
                selectedIcon = Icons.Filled.Person,
                unselectedIcon = Icons.Outlined.Person,
                testTagName = "nav_profile_tab",
                onClick = { onSelectTab(ZenithRoutes.ROUTE_PROFILE) }
            )
        }
    }
}

@Composable
private fun BottomTabItem(
    label: String,
    selected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    testTagName: String,
    onClick: () -> Unit
) {
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTagName),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = if (selected) selectedIcon else unselectedIcon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = contentColor
        )
    }
}
