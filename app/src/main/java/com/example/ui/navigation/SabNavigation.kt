package com.example.ui.navigation

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.ui.components.BulkPhotoImportDialog
import com.example.ui.components.BulkPhotoSourceChooserDialog
import com.example.ui.components.CloudDirectorySyncDialog
import com.example.ui.components.EmployeeFormDialog
import com.example.ui.components.ExcelImportDialog
import com.example.ui.components.ImportPreviewDialog
import com.example.ui.components.OwnerSignInDialog
import com.example.ui.components.PasteRosterDialog
import com.example.ui.components.VerifiedRosterSyncDialog
import com.example.ui.components.liquidGlassSurface
import com.example.ui.screens.ActivityScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DirectoryScreen
import com.example.ui.screens.EmployeeProfileScreen
import com.example.ui.screens.FormerEmployeesScreen
import com.example.ui.screens.SectionManagementScreen
import com.example.ui.screens.SectionBScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.SabTheme
import com.example.ui.viewmodel.BulkPhotoImportUiState
import com.example.ui.viewmodel.DirectoryViewModel
import com.example.ui.viewmodel.ExcelImportUiState
import com.example.ui.viewmodel.ImportSourceFormat
import com.example.ui.viewmodel.UiFeedbackEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_DIRECTORY = "directory"
const val ROUTE_SECTIONS = "sections"
const val ROUTE_FORMER = "former"
const val ROUTE_ACTIVITY = "activity"
const val ROUTE_SECTION_MANAGEMENT = "section-management"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_PROFILE = "profile/{employeeId}?source={source}"

private fun buildProfileRoute(employeeId: String, source: String = "all"): String =
    "profile/${Uri.encode(employeeId)}?source=$source"

private data class TopLevelDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val topLevelDestinations = listOf(
    TopLevelDestination(ROUTE_DASHBOARD, "Dashboard", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    TopLevelDestination(ROUTE_SECTIONS, "Departments", Icons.Filled.ManageAccounts, Icons.Outlined.ManageAccounts),
    TopLevelDestination(ROUTE_DIRECTORY, "People", Icons.Filled.Search, Icons.Outlined.Search),
    TopLevelDestination(ROUTE_ACTIVITY, "Insights", Icons.Filled.History, Icons.Outlined.History),
    TopLevelDestination(ROUTE_FORMER, "Former", Icons.Filled.History, Icons.Outlined.History),
    TopLevelDestination(ROUTE_SETTINGS, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
)

private fun tabIndexOf(route: String?): Int =
    topLevelDestinations.indexOfFirst { it.route == route }

private val SabPremiumEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Composable
fun SabAppRoot(
    viewModel: DirectoryViewModel
) {
    val sabColors = SabTheme.colors
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val importPreview by viewModel.importPreviewState.collectAsStateWithLifecycle()
    val bulkPhotoState by viewModel.bulkPhotoImportState.collectAsStateWithLifecycle()
    val excelImportState by viewModel.excelImportState.collectAsStateWithLifecycle()
    val verifiedSyncReport by viewModel.verifiedSyncReport.collectAsStateWithLifecycle()
    val cloudSyncReport by viewModel.cloudSyncReport.collectAsStateWithLifecycle()
    val cloudSyncProgress by viewModel.cloudSyncProgress.collectAsStateWithLifecycle()
    val ownerAuthState by viewModel.ownerAuthUiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showEmployeeForm by remember { mutableStateOf(false) }
    var editingEmployee by remember { mutableStateOf<EmployeeEntity?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var showPasteRosterDialog by remember { mutableStateOf(false) }
    var showBulkPhotoSourceChooser by remember { mutableStateOf(false) }
    var showVerifiedSyncReportDialog by remember { mutableStateOf(false) }
    var showCloudDirectorySyncDialog by remember { mutableStateOf(false) }
    var showOwnerSignInDialog by remember { mutableStateOf(false) }
    var ownerSignInPromptReason by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                viewModel.syncDirectoryOnForegroundIfStale()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val dateStamp = remember {
        SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
    }

    val zipExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> uri?.let { viewModel.exportZipToUri(it) } }

    val preSyncBackupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> uri?.let { viewModel.exportPreSyncBackupToUri(it) } }

    val zipImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.prepareImportFromUri(it, ImportSourceFormat.ZIP) } }

    val jsonExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { viewModel.exportJsonToUri(it) } }

    val csvExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> uri?.let { viewModel.exportCsvToUri(it) } }

    val jsonImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.prepareImportFromUri(it, ImportSourceFormat.JSON) } }

    val csvImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.prepareImportFromUri(it, ImportSourceFormat.CSV) } }

    val excelImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.prepareExcelImportFromUri(it) } }

    val excelTemplateExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri -> uri?.let { viewModel.exportExcelTemplateToUri(it) } }

    val bulkMultiPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            viewModel.prepareBulkPhotoImportFromUris(uris)
        }
    }

    val bulkFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        treeUri?.let { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.prepareBulkPhotoImportFromFolder(uri)
        }
    }

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiFeedbackEvent.ShowSnackbar -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(event.message)
                }
                is UiFeedbackEvent.AddFormError -> {
                    formError = event.message
                }
                is UiFeedbackEvent.EmployeeSaved -> {
                    formError = null
                    showEmployeeForm = false
                    editingEmployee = null
                    if (event.isNewEmployee && event.department.isNotBlank()) {
                        viewModel.clearAllFilters()
                        viewModel.setDepartmentFilter(event.department)
                        navigateTopLevel(ROUTE_DIRECTORY)
                    } else if (event.renamedFromId != null &&
                        navController.currentBackStackEntry?.destination?.route == ROUTE_PROFILE
                    ) {
                        // If an employee ID was renamed while viewing their profile, switch route seamlessly
                        val currentSource = navController.currentBackStackEntry?.arguments?.getString("source") ?: "all"
                        navController.popBackStack()
                        navController.navigate(buildProfileRoute(event.savedId, currentSource)) {
                            launchSingleTop = true
                        }
                    }
                }
                is UiFeedbackEvent.RequestOwnerSignIn -> {
                    ownerSignInPromptReason = event.reason
                    showOwnerSignInDialog = true
                }
                is UiFeedbackEvent.OwnerSignedIn -> {
                    showOwnerSignInDialog = false
                    ownerSignInPromptReason = null
                }
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val visibleTopLevelDestinations = remember(uiState.isOwnerSignedIn) {
        if (uiState.isOwnerSignedIn) topLevelDestinations
        else topLevelDestinations.filterNot { it.route == ROUTE_ACTIVITY }
    }
    val isTopLevelRoute = visibleTopLevelDestinations.any { dest ->
        currentDestination?.hierarchy?.any { it.route == dest.route } == true
    }

    LaunchedEffect(uiState.isManagementMode) {
        if (!uiState.isManagementMode) {
            showEmployeeForm = false
            editingEmployee = null
            formError = null
            showPasteRosterDialog = false
            showBulkPhotoSourceChooser = false
            showVerifiedSyncReportDialog = false
        }
    }

    fun openEditDialog(employee: EmployeeEntity) {
        if (!uiState.isOwnerSignedIn || !uiState.isManagementMode) return
        editingEmployee = employee
        formError = null
        showEmployeeForm = true
    }

    fun openAddDialog() {
        if (!uiState.isOwnerSignedIn || !uiState.isManagementMode) return
        editingEmployee = null
        formError = null
        showEmployeeForm = true
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (isTopLevelRoute && !useNavRail) {
                    val dockFadeBackdrop = remember(MaterialTheme.colorScheme.background) {
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.08f)
                            )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(dockFadeBackdrop)
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        SabLiquidGlassBottomDock(
                            destinations = visibleTopLevelDestinations,
                            currentDestination = currentDestination,
                            onNavigate = ::navigateTopLevel
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isTopLevelRoute && useNavRail) {
                    val railBrush = remember(sabColors.glassElevatedTop, sabColors.glassElevatedBottom) {
                        Brush.verticalGradient(
                            colors = listOf(sabColors.glassElevatedTop, sabColors.glassElevatedBottom)
                        )
                    }
                    Row(modifier = Modifier.fillMaxHeight()) {
                        NavigationRail(
                            containerColor = Color.Transparent,
                            modifier = Modifier
                                .fillMaxHeight()
                                .background(railBrush)
                        ) {
                            visibleTopLevelDestinations.forEach { dest ->
                                val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = dest.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = sabColors.accent,
                                        selectedTextColor = sabColors.accent,
                                        indicatorColor = sabColors.accentContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag("rail_tab_${dest.route}")
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(0.75.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_DASHBOARD,
                        enterTransition = {
                            val fromIdx = tabIndexOf(initialState.destination.route)
                            val toIdx = tabIndexOf(targetState.destination.route)
                            if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                                val dir = if (toIdx > fromIdx) 1 else -1
                                slideInHorizontally(
                                    animationSpec = tween(260, easing = SabPremiumEasing),
                                    initialOffsetX = { fullWidth -> dir * (fullWidth / 12) }
                                ) + fadeIn(animationSpec = tween(230, easing = FastOutSlowInEasing)) +
                                    scaleIn(initialScale = 0.985f, animationSpec = tween(260, easing = SabPremiumEasing))
                            } else {
                                fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                                    scaleIn(initialScale = 0.99f, animationSpec = tween(240, easing = SabPremiumEasing))
                            }
                        },
                        exitTransition = {
                            val fromIdx = tabIndexOf(initialState.destination.route)
                            val toIdx = tabIndexOf(targetState.destination.route)
                            if (targetState.destination.route == ROUTE_PROFILE) {
                                slideOutHorizontally(
                                    animationSpec = tween(240, easing = SabPremiumEasing),
                                    targetOffsetX = { fullWidth -> -fullWidth / 6 }
                                ) + fadeOut(animationSpec = tween(210)) + scaleOut(targetScale = 0.985f, animationSpec = tween(230, easing = SabPremiumEasing))
                            } else if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                                val dir = if (toIdx > fromIdx) -1 else 1
                                slideOutHorizontally(
                                    animationSpec = tween(200, easing = SabPremiumEasing),
                                    targetOffsetX = { fullWidth -> dir * (fullWidth / 12) }
                                ) + fadeOut(animationSpec = tween(190)) + scaleOut(targetScale = 0.99f, animationSpec = tween(210, easing = SabPremiumEasing))
                            } else {
                                fadeOut(animationSpec = tween(180)) + scaleOut(targetScale = 0.99f, animationSpec = tween(190, easing = SabPremiumEasing))
                            }
                        },
                        popEnterTransition = {
                            if (initialState.destination.route == ROUTE_PROFILE) {
                                slideInHorizontally(
                                    animationSpec = tween(230, easing = SabPremiumEasing),
                                    initialOffsetX = { fullWidth -> -fullWidth / 6 }
                                ) + fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) + scaleIn(initialScale = 0.985f, animationSpec = tween(240, easing = SabPremiumEasing))
                            } else {
                                fadeIn(animationSpec = tween(200)) + scaleIn(initialScale = 0.99f, animationSpec = tween(220, easing = SabPremiumEasing))
                            }
                        },
                        popExitTransition = {
                            fadeOut(animationSpec = tween(190)) + scaleOut(targetScale = 0.99f, animationSpec = tween(210, easing = SabPremiumEasing))
                        }
                    ) {
                        composable(ROUTE_DIRECTORY) {
                            DirectoryScreen(
                                uiState = uiState,
                                onTitleTap = viewModel::onAppTitleTapped,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onStatusFilterChange = viewModel::setStatusFilter,
                                onDesignationFilterChange = viewModel::setDesignationFilter,
                                onDepartmentFilterChange = viewModel::setDepartmentFilter,
                                onClearFilters = viewModel::clearAllFilters,
                                onEmployeeClick = { empId ->
                                    viewModel.recordEmployeeViewed(empId)
                                    navController.navigate(buildProfileRoute(empId, "directory"))
                                },
                                onQuickEditEmployee = ::openEditDialog,
                                onAddEmployeeClick = ::openAddDialog
                            )
                        }

                        composable(ROUTE_DASHBOARD) {
                            DashboardScreen(
                                uiState = uiState,
                                onTitleTap = viewModel::onAppTitleTapped,
                                onNavigateToDirectoryWithStatus = { status ->
                                    viewModel.clearAllFilters()
                                    viewModel.setStatusFilter(status)
                                    navigateTopLevel(ROUTE_DIRECTORY)
                                },
                                onNavigateToDirectoryWithDesignation = { designation ->
                                    viewModel.clearAllFilters()
                                    viewModel.setDesignationFilter(designation)
                                    navigateTopLevel(ROUTE_DIRECTORY)
                                },
                                onNavigateToDirectoryWithDepartment = { department ->
                                    viewModel.clearAllFilters()
                                    viewModel.setDepartmentFilter(department)
                                    navigateTopLevel(ROUTE_DIRECTORY)
                                },
                                onNavigateToSections = { navigateTopLevel(ROUTE_SECTIONS) },
                                onOpenCloudSync = {
                                    showCloudDirectorySyncDialog = true
                                    viewModel.syncDirectoryWithCloud(showFeedback = false)
                                },
                                onEmployeeClick = { empId ->
                                    viewModel.recordEmployeeViewed(empId)
                                    navController.navigate(buildProfileRoute(empId, "all"))
                                },
                                onQuickEditEmployee = ::openEditDialog,
                                onBackupNowClick = {
                                    zipExportLauncher.launch("electroplating_sab_backup_$dateStamp.zip")
                                },
                                onAddEmployeeClick = ::openAddDialog
                            )
                        }

                        composable(ROUTE_ACTIVITY) {
                            if (uiState.isOwnerSignedIn) {
                                ActivityScreen(
                                    uiState = uiState,
                                    onEmployeeClick = { empId ->
                                        navController.navigate(buildProfileRoute(empId, "all"))
                                    }
                                )
                            } else {
                                LaunchedEffect(Unit) { navigateTopLevel(ROUTE_DASHBOARD) }
                            }
                        }

                        composable(ROUTE_SECTIONS) {
                            SectionBScreen(
                                uiState = uiState,
                                onTitleTap = viewModel::onAppTitleTapped,
                                onSelectDepartment = { department ->
                                    viewModel.clearAllFilters()
                                    viewModel.setDepartmentFilter(department)
                                    navigateTopLevel(ROUTE_DIRECTORY)
                                },
                                onOpenSearch = { navigateTopLevel(ROUTE_DIRECTORY) },
                                onOpenLeadership = { navigateTopLevel(ROUTE_SECTION_MANAGEMENT) }
                            )
                        }

                        composable(ROUTE_SECTION_MANAGEMENT) {
                            SectionManagementScreen(
                                uiState = uiState,
                                onTitleTap = viewModel::onAppTitleTapped,
                                onOpenOwnerSignIn = {
                                    viewModel.requestOwnerSignIn("Sign in as Owner to edit Section Leadership profiles.")
                                },
                                onUnlockManagementMode = { viewModel.setManagementMode(true) },
                                onSaveSectionProfile = viewModel::saveSectionProfile
                            )
                        }

                        composable(ROUTE_FORMER) {
                            FormerEmployeesScreen(
                                uiState = uiState,
                                onTitleTap = viewModel::onAppTitleTapped,
                                onEmployeeClick = { empId ->
                                    viewModel.recordEmployeeViewed(empId)
                                    navController.navigate(buildProfileRoute(empId, "former"))
                                },
                                onQuickEditEmployee = ::openEditDialog,
                                onRestoreEmployee = { employee ->
                                    viewModel.changeEmployeeStatus(
                                        employee = employee,
                                        newStatus = EmploymentStatus.ACTIVE,
                                        leavingDate = null,
                                        departureRemarks = null
                                    )
                                }
                            )
                        }

                        composable(ROUTE_SETTINGS) {
                            SettingsScreen(
                                uiState = uiState,
                                onTitleTap = viewModel::onAppTitleTapped,
                                onThemeModeChange = viewModel::setThemeMode,
                                onAutoSyncChange = viewModel::setAutoCloudSyncEnabled,
                                onClearImageCache = viewModel::clearImageCache,
                                onCleanOrphanPhotos = viewModel::cleanOrphanPhotosNow,
                                onOpenOwnerSignInClick = { viewModel.requestOwnerSignIn() },
                                onOwnerSignOutClick = viewModel::signOutOwner,
                                onUnlockManagementMode = { viewModel.setManagementMode(true) },
                                onLockManagementMode = { viewModel.setManagementMode(false) },
                                onBackupReminderDaysChange = viewModel::setBackupReminderDays,
                                onAddEmployeeClick = ::openAddDialog,
                                onBulkImportPhotosClick = { showBulkPhotoSourceChooser = true },
                                onImportExcelClick = {
                                    excelImportLauncher.launch(
                                        arrayOf(
                                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                            "application/vnd.ms-excel",
                                            "text/csv",
                                            "application/octet-stream",
                                            "*/*"
                                        )
                                    )
                                },
                                onDownloadExcelTemplateClick = {
                                    excelTemplateExportLauncher.launch("sab_employee_template.xlsx")
                                },
                                onOpenVerifiedSyncReportClick = { showVerifiedSyncReportDialog = true },
                                onOpenCloudDirectorySyncClick = {
                                    showCloudDirectorySyncDialog = true
                                    viewModel.syncDirectoryWithCloud(showFeedback = false)
                                },
                                onSyncPhotosClick = viewModel::syncPendingPhotosNow,
                                onRecoverPhotosClick = viewModel::recoverPhotosFromSupabase,
                                onExportZipClick = {
                                    zipExportLauncher.launch("electroplating_sab_backup_$dateStamp.zip")
                                },
                                onImportZipClick = {
                                    zipImportLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*"))
                                },
                                onExportJsonClick = {
                                    jsonExportLauncher.launch("electroplating_sab_backup_$dateStamp.json")
                                },
                                onImportJsonClick = {
                                    jsonImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                                onExportCsvClick = {
                                    csvExportLauncher.launch("electroplating_sab_roster_$dateStamp.csv")
                                },
                                onImportCsvClick = {
                                    csvImportLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
                                },
                                onPasteRosterClick = {
                                    showPasteRosterDialog = true
                                },
                                onClearAllRecords = viewModel::deleteAllEmployees
                            )
                        }

                        composable(
                            route = ROUTE_PROFILE,
                            arguments = listOf(
                                navArgument("employeeId") { type = NavType.StringType },
                                navArgument("source") {
                                    type = NavType.StringType
                                    defaultValue = "all"
                                }
                            ),
                            enterTransition = {
                                slideIntoContainer(
                                    towards = AnimatedContentTransitionScope.SlideDirection.Start,
                                    animationSpec = tween(250, easing = SabPremiumEasing)
                                ) + fadeIn(animationSpec = tween(200, easing = FastOutSlowInEasing))
                            },
                            popExitTransition = {
                                slideOutOfContainer(
                                    towards = AnimatedContentTransitionScope.SlideDirection.End,
                                    animationSpec = tween(230, easing = SabPremiumEasing)
                                ) + fadeOut(animationSpec = tween(180))
                            }
                        ) { backStackEntry ->
                            val rawId = backStackEntry.arguments?.getString("employeeId").orEmpty()
                            val decodedId = Uri.decode(rawId)
                            val source = backStackEntry.arguments?.getString("source") ?: "all"
                            val fallbackEmployee by viewModel.observeEmployee(decodedId).collectAsStateWithLifecycle()

                            val employeesInOrder = remember(
                                source,
                                uiState.filteredEmployees,
                                uiState.formerEmployees,
                                uiState.allEmployees
                            ) {
                                when (source) {
                                    "directory" -> uiState.filteredEmployees
                                    "former" -> uiState.formerEmployees
                                    else -> uiState.allEmployees
                                }
                            }

                            EmployeeProfileScreen(
                                employeesInOrder = employeesInOrder,
                                initialEmployeeId = decodedId,
                                fallbackEmployee = fallbackEmployee,
                                statusHistoryProvider = viewModel::observeStatusHistory,
                                isManagementMode = uiState.isManagementMode,
                                syncPendingEmployeeIds = uiState.syncPendingEmployeeIds,
                                syncFailedEmployeeIds = uiState.syncFailedEmployeeIds,
                                onBack = { navController.popBackStack() },
                                onPrefetchAdjacent = { list ->
                                    viewModel.prefetchEmployeePhotos(context, list)
                                },
                                onEditClick = ::openEditDialog,
                                onPhotoSelected = viewModel::updateEmployeePhoto,
                                onRemovePhoto = viewModel::removeEmployeePhoto,
                                onStatusChange = viewModel::changeEmployeeStatus,
                                onDeleteEmployee = viewModel::deleteEmployee
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEmployeeForm) {
        EmployeeFormDialog(
            initialEmployee = editingEmployee,
            formError = formError,
            onDismiss = {
                showEmployeeForm = false
                editingEmployee = null
                formError = null
            },
            onSave = { id, name, desig, dept, team, reportingPerson, joinDate, contact, remarks, status, leavingDate, departureRemarks, verify, photoUri, removePhoto, customFieldsJson ->
                val target = editingEmployee
                if (target == null) {
                    viewModel.addEmployee(
                        employeeId = id,
                        fullName = name,
                        designation = desig,
                        department = dept,
                        teamName = team,
                        reportingPersonName = reportingPerson,
                        joiningDate = joinDate,
                        contactNumber = contact,
                        remarks = remarks,
                        needsVerification = verify,
                        pendingPhotoUri = photoUri,
                        customFieldsJson = customFieldsJson
                    )
                } else {
                    viewModel.updateEmployee(
                        existing = target,
                        employeeId = id,
                        fullName = name,
                        designation = desig,
                        department = dept,
                        teamName = team,
                        reportingPersonName = reportingPerson,
                        joiningDate = joinDate,
                        contactNumber = contact,
                        remarks = remarks,
                        status = status,
                        leavingDate = leavingDate,
                        departureRemarks = departureRemarks,
                        needsVerification = verify,
                        pendingPhotoUri = photoUri,
                        removeExistingPhoto = removePhoto,
                        customFieldsJson = customFieldsJson
                    )
                }
            }
        )
    }

    if (showPasteRosterDialog) {
        PasteRosterDialog(
            onImportText = { text ->
                showPasteRosterDialog = false
                viewModel.prepareImportFromRawText(text)
            },
            onDismiss = { showPasteRosterDialog = false }
        )
    }

    importPreview?.let { preview ->
        ImportPreviewDialog(
            preview = preview,
            onMergeSkipDuplicates = { viewModel.confirmImport(replaceExistingDatabase = false) },
            onReplaceAll = { viewModel.confirmImport(replaceExistingDatabase = true) },
            onDismiss = viewModel::dismissImportPreview
        )
    }

    if (showBulkPhotoSourceChooser) {
        BulkPhotoSourceChooserDialog(
            onPickMultipleImages = {
                showBulkPhotoSourceChooser = false
                bulkMultiPhotoLauncher.launch(arrayOf("image/*"))
            },
            onPickFolder = {
                showBulkPhotoSourceChooser = false
                bulkFolderLauncher.launch(null)
            },
            onDismiss = { showBulkPhotoSourceChooser = false }
        )
    }

    if (bulkPhotoState !is BulkPhotoImportUiState.Idle) {
        BulkPhotoImportDialog(
            state = bulkPhotoState,
            onConfirmImport = viewModel::confirmBulkPhotoImport,
            onRetryFailed = viewModel::retryFailedBulkPhotoImport,
            onDismiss = viewModel::dismissBulkPhotoImport
        )
    }

    if (excelImportState !is ExcelImportUiState.Idle) {
        ExcelImportDialog(
            state = excelImportState,
            onUpdateRow = viewModel::updateExcelImportRow,
            onRemoveRow = viewModel::removeExcelImportRow,
            onConfirmImport = viewModel::confirmExcelImport,
            onDismiss = viewModel::dismissExcelImport
        )
    }

    if (showVerifiedSyncReportDialog) {
        VerifiedRosterSyncDialog(
            report = verifiedSyncReport,
            onReRunSync = { overwrite -> viewModel.reRunVerifiedExcelSync(overwrite) },
            onExportPreSyncBackup = {
                val suggestedName = verifiedSyncReport?.backupFileName
                    ?: "sab_pre_excel_update_$dateStamp.zip"
                preSyncBackupExportLauncher.launch(suggestedName)
            },
            onDismiss = { showVerifiedSyncReportDialog = false }
        )
    }

    if (showCloudDirectorySyncDialog) {
        CloudDirectorySyncDialog(
            report = cloudSyncReport,
            progress = cloudSyncProgress,
            isSyncing = uiState.isDirectoryCloudSyncing,
            pendingEmployeeCount = uiState.pendingEmployeeSyncCount,
            pendingPhotoCount = uiState.pendingPhotoSyncCount,
            isOwnerSignedIn = uiState.isOwnerSignedIn,
            isAdminLoginRevealed = uiState.isAdminLoginRevealed,
            onOpenOwnerSignIn = {
                showCloudDirectorySyncDialog = false
                viewModel.requestOwnerSignIn("Sign in as the Supabase Owner to upload queued local records and photos.")
            },
            onSyncNow = { viewModel.syncDirectoryWithCloud(showFeedback = true) },
            onDismiss = { showCloudDirectorySyncDialog = false }
        )
    }

    if (showOwnerSignInDialog) {
        OwnerSignInDialog(
            authState = ownerAuthState,
            promptReason = ownerSignInPromptReason,
            onSignIn = viewModel::signInOwner,
            onDismiss = {
                showOwnerSignInDialog = false
                ownerSignInPromptReason = null
                viewModel.clearOwnerAuthError()
            }
        )
    }
}

@Composable
private fun SabLiquidGlassBottomDock(
    destinations: List<TopLevelDestination>,
    currentDestination: androidx.navigation.NavDestination?,
    onNavigate: (String) -> Unit
) {
    val sabColors = SabTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .liquidGlassSurface(
                cornerRadius = 30.dp,
                elevated = true
            )
            .padding(horizontal = 7.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        destinations.forEach { dest ->
            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
            val pillColor by animateColorAsState(
                targetValue = if (selected) sabColors.accentContainer else Color.Transparent,
                animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing),
                label = "nav_pill_color_${dest.route}"
            )
            val pillBorderAlpha by animateFloatAsState(
                targetValue = if (selected) 0.55f else 0f,
                animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing),
                label = "nav_pill_border_${dest.route}"
            )
            val contentTint by animateColorAsState(
                targetValue = if (selected) sabColors.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
                label = "nav_content_tint_${dest.route}"
            )
            val iconScale by animateFloatAsState(
                targetValue = if (selected) 1.08f else 0.98f,
                animationSpec = tween(durationMillis = 220, easing = SabPremiumEasing),
                label = "nav_icon_scale_${dest.route}"
            )
            val interactionSource = remember { MutableInteractionSource() }
            val itemShape = remember { RoundedCornerShape(20.dp) }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 56.dp)
                    .clip(itemShape)
                    .background(pillColor)
                    .then(
                        if (pillBorderAlpha > 0.01f) {
                            Modifier.border(
                                width = 0.75.dp,
                                color = sabColors.silver.copy(alpha = pillBorderAlpha * 0.65f),
                                shape = itemShape
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable(
                        interactionSource = interactionSource,
                        indication = ripple(bounded = true, color = sabColors.accent),
                        onClick = { onNavigate(dest.route) }
                    )
                    .padding(horizontal = 4.dp, vertical = 6.dp)
                    .testTag("nav_tab_${dest.route}"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                        contentDescription = dest.label,
                        tint = contentTint,
                        modifier = Modifier
                            .size(21.dp)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            }
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = dest.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = contentTint,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
