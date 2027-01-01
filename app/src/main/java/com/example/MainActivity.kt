package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.auth.signOut
import com.example.core.configureAppCheck
import com.example.data.PlannerTask
import com.example.data.SmartPasteParser
import com.example.data.TaskHorizon
import com.example.data.TaskRepository
import com.example.notifications.TaskReminderScheduler
import com.example.ui.components.TaskEditorSheet
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.SmartPasteScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.theme.HorizonTheme
import com.example.viewmodel.PlannerViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private const val ROUTE_DASHBOARD = "dashboard"
private const val ROUTE_TASKS = "tasks"
private const val ROUTE_SMART_PASTE = "smart_paste"
private const val ROUTE_ANALYTICS = "analytics"

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val NAV_DESTINATIONS = listOf(
    NavDestination(
        route = ROUTE_DASHBOARD,
        labelRes = R.string.nav_dashboard,
        selectedIcon = Icons.Filled.Today,
        unselectedIcon = Icons.Outlined.Today,
        testTag = "nav_dashboard"
    ),
    NavDestination(
        route = ROUTE_TASKS,
        labelRes = R.string.nav_tasks,
        selectedIcon = Icons.Filled.Checklist,
        unselectedIcon = Icons.Outlined.Checklist,
        testTag = "nav_tasks"
    ),
    NavDestination(
        route = ROUTE_SMART_PASTE,
        labelRes = R.string.nav_smart_paste,
        selectedIcon = Icons.Filled.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
        testTag = "nav_smart_paste"
    ),
    NavDestination(
        route = ROUTE_ANALYTICS,
        labelRes = R.string.nav_analytics,
        selectedIcon = Icons.Filled.Analytics,
        unselectedIcon = Icons.Outlined.Analytics,
        testTag = "nav_analytics"
    )
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or Firebase calls.
        configureAppCheck(this, intent)
        TaskReminderScheduler.ensureNotificationChannel(this)
        enableEdgeToEdge()

        setContent {
            HorizonTheme {
                HorizonRootApp()
            }
        }
    }
}

@Composable
private fun HorizonRootApp() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            MainPlannerApp(
                currentUserId = user.uid,
                userName = user.displayName ?: user.email?.substringBefore("@")
            )
        }
    }
}

@Composable
private fun MainPlannerApp(
    currentUserId: String,
    userName: String?
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: PlannerViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val db = FirebaseFirestore.getInstance(
                    appContext.getString(R.string.firestore_database_id)
                )
                PlannerViewModel(
                    repository = TaskRepository(db),
                    parser = SmartPasteParser(),
                    appContext = appContext
                )
            }
        }
    )

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {}
    )

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val tasksState by viewModel.tasksState.collectAsStateWithLifecycle()
    val taskLogs by viewModel.taskLogsState.collectAsStateWithLifecycle()
    val smartPasteState by viewModel.smartPasteState.collectAsStateWithLifecycle()
    val isSavingTask by viewModel.isSavingTask.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_DASHBOARD

    var selectedHorizonFilter by remember { mutableStateOf<TaskHorizon?>(null) }
    var showEditorSheet by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<PlannerTask?>(null) }
    var editorDefaultHorizon by remember { mutableStateOf(TaskHorizon.DAILY) }

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            floatingActionButton = {
                if (currentRoute == ROUTE_DASHBOARD || currentRoute == ROUTE_TASKS) {
                    FloatingActionButton(
                        onClick = {
                            editingTask = null
                            editorDefaultHorizon = selectedHorizonFilter ?: TaskHorizon.DAILY
                            showEditorSheet = true
                        },
                        shape = RoundedCornerShape(18.dp),
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.testTag("add_task_fab")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add new task"
                        )
                    }
                }
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        NAV_DESTINATIONS.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        NAV_DESTINATIONS.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_DASHBOARD,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_DASHBOARD) {
                        DashboardScreen(
                            userName = userName,
                            tasksState = tasksState,
                            onOpenHorizon = { horizon ->
                                selectedHorizonFilter = horizon
                                navigateTo(ROUTE_TASKS)
                            },
                            onOpenSmartPaste = {
                                navigateTo(ROUTE_SMART_PASTE)
                            },
                            onAddTask = { defaultHorizon ->
                                editingTask = null
                                editorDefaultHorizon = defaultHorizon
                                showEditorSheet = true
                            },
                            onEditTask = { task ->
                                editingTask = task
                                showEditorSheet = true
                            },
                            onStatusChange = { task, status ->
                                viewModel.updateTaskStatus(task, status)
                            },
                            onDeleteTask = { task ->
                                viewModel.deleteTask(task)
                            },
                            onTestNotification = {
                                requestNotificationPermissionIfNeeded()
                                viewModel.sendTestNotification()
                            },
                            onSignOut = {
                                signOut(credentialManager = credentialManager, scope = scope)
                            }
                        )
                    }

                    composable(ROUTE_TASKS) {
                        TasksScreen(
                            tasksState = tasksState,
                            taskLogs = taskLogs,
                            selectedHorizon = selectedHorizonFilter,
                            onSelectHorizon = { selectedHorizonFilter = it },
                            onEditTask = { task ->
                                editingTask = task
                                showEditorSheet = true
                            },
                            onStatusChange = { task, status ->
                                viewModel.updateTaskStatus(task, status)
                            },
                            onHistoricalStatusChange = { task, dateKey, status ->
                                viewModel.updateHistoricalTaskStatus(task, dateKey, status)
                            },
                            onDeleteTask = { task ->
                                viewModel.deleteTask(task)
                            }
                        )
                    }

                    composable(ROUTE_SMART_PASTE) {
                        SmartPasteScreen(
                            uiState = smartPasteState,
                            onParse = { text -> viewModel.parsePastedText(text) },
                            onUpdateDraft = { id, transform -> viewModel.updateDraft(id, transform) },
                            onRemoveDraft = { id -> viewModel.removeDraft(id) },
                            onSaveSelected = {
                                requestNotificationPermissionIfNeeded()
                                viewModel.saveReviewedDrafts(
                                    onSaved = { navigateTo(ROUTE_TASKS) }
                                )
                            },
                            onReset = { viewModel.resetSmartPaste() }
                        )
                    }

                    composable(ROUTE_ANALYTICS) {
                        AnalyticsScreen(
                            tasksState = tasksState,
                            taskLogs = taskLogs
                        )
                    }
                }
            }
        }
    }

    if (showEditorSheet) {
        TaskEditorSheet(
            editingTask = editingTask,
            defaultHorizon = editorDefaultHorizon,
            isSaving = isSavingTask,
            onDismiss = {
                showEditorSheet = false
                editingTask = null
            },
            onSave = { title, notes, horizon, priority, status, scheduledAtMillis, reminderEnabled, repeatEnabled, repeatStartDateKey, repeatEndDateKey, repeatDaysCsv ->
                if (reminderEnabled && scheduledAtMillis != null) {
                    requestNotificationPermissionIfNeeded()
                }
                viewModel.saveTask(
                    editingTask = editingTask,
                    title = title,
                    notes = notes,
                    horizon = horizon,
                    priority = priority,
                    status = status,
                    scheduledAtMillis = scheduledAtMillis,
                    reminderEnabled = reminderEnabled,
                    repeatEnabled = repeatEnabled,
                    repeatStartDateKey = repeatStartDateKey,
                    repeatEndDateKey = repeatEndDateKey,
                    repeatDaysCsv = repeatDaysCsv,
                    onComplete = {
                        showEditorSheet = false
                        editingTask = null
                    }
                )
            },
            onDelete = editingTask?.let { task ->
                {
                    viewModel.deleteTask(task)
                    showEditorSheet = false
                    editingTask = null
                }
            }
        )
    }
}
