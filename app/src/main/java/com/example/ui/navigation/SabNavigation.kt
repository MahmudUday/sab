package com.example.ui.navigation

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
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
import com.example.ui.components.EmployeeFormDialog
import com.example.ui.components.ImportPreviewDialog
import com.example.ui.components.PasteRosterDialog
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DirectoryScreen
import com.example.ui.screens.EmployeeProfileScreen
import com.example.ui.screens.FormerEmployeesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.SabTheme
import com.example.ui.viewmodel.DirectoryViewModel
import com.example.ui.viewmodel.ImportSourceFormat
import com.example.ui.viewmodel.UiFeedbackEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_DIRECTORY = "directory"
const val ROUTE_FORMER = "former"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_PROFILE = "profile/{employeeId}"

private data class TopLevelDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val topLevelDestinations = listOf(
    TopLevelDestination(ROUTE_DASHBOARD, "Dashboard", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    TopLevelDestination(ROUTE_DIRECTORY, "Directory", Icons.Filled.Badge, Icons.Outlined.Badge),
    TopLevelDestination(ROUTE_FORMER, "Former", Icons.Filled.History, Icons.Outlined.History),
    TopLevelDestination(ROUTE_SETTINGS, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
)

@Composable
fun SabAppRoot(
    viewModel: DirectoryViewModel
) {
    val sabColors = SabTheme.colors
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val importPreview by viewModel.importPreviewState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showEmployeeForm by remember { mutableStateOf(false) }
    var editingEmployee by remember { mutableStateOf<EmployeeEntity?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var showPasteRosterDialog by remember { mutableStateOf(false) }

    val dateStamp = remember {
        SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
    }

    val zipExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> uri?.let { viewModel.exportZipToUri(it) } }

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
                UiFeedbackEvent.EmployeeSaved -> {
                    formError = null
                    showEmployeeForm = false
                    editingEmployee = null
                }
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isTopLevelRoute = topLevelDestinations.any { dest ->
        currentDestination?.hierarchy?.any { it.route == dest.route } == true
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
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 0.dp
                    ) {
                        topLevelDestinations.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = sabColors.accentSoft,
                                    selectedTextColor = sabColors.accentSoft,
                                    indicatorColor = sabColors.accentContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag("nav_tab_${dest.route}")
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
                if (isTopLevelRoute && useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        topLevelDestinations.forEach { dest ->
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
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = sabColors.accentSoft,
                                    selectedTextColor = sabColors.accentSoft,
                                    indicatorColor = sabColors.accentContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag("rail_tab_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_DASHBOARD,
                        enterTransition = { fadeIn(animationSpec = tween(180)) },
                        exitTransition = { fadeOut(animationSpec = tween(150)) },
                        popEnterTransition = { fadeIn(animationSpec = tween(180)) },
                        popExitTransition = { fadeOut(animationSpec = tween(150)) }
                    ) {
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
                                onEmployeeClick = { empId ->
                                    navController.navigate("profile/${Uri.encode(empId)}")
                                },
                                onBackupNowClick = {
                                    zipExportLauncher.launch("sab_electroplaters_backup_$dateStamp.zip")
                                },
                                onAddEmployeeClick = {
                                    editingEmployee = null
                                    formError = null
                                    showEmployeeForm = true
                                },
                                onOpenSettingsClick = {
                                    navigateTopLevel(ROUTE_SETTINGS)
                                }
                            )
                        }

                        composable(ROUTE_DIRECTORY) {
                            DirectoryScreen(
                                uiState = uiState,
                                onTitleTap = viewModel::onAppTitleTapped,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onStatusFilterChange = viewModel::setStatusFilter,
                                onDesignationFilterChange = viewModel::setDesignationFilter,
                                onClearFilters = viewModel::clearAllFilters,
                                onEmployeeClick = { empId ->
                                    navController.navigate("profile/${Uri.encode(empId)}")
                                },
                                onAddEmployeeClick = {
                                    editingEmployee = null
                                    formError = null
                                    showEmployeeForm = true
                                }
                            )
                        }

                        composable(ROUTE_FORMER) {
                            FormerEmployeesScreen(
                                uiState = uiState,
                                onTitleTap = viewModel::onAppTitleTapped,
                                onEmployeeClick = { empId ->
                                    navController.navigate("profile/${Uri.encode(empId)}")
                                },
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
                                onLockManagementMode = { viewModel.setManagementMode(false) },
                                onBackupReminderDaysChange = viewModel::setBackupReminderDays,
                                onAddEmployeeClick = {
                                    editingEmployee = null
                                    formError = null
                                    showEmployeeForm = true
                                },
                                onExportZipClick = {
                                    zipExportLauncher.launch("sab_electroplaters_backup_$dateStamp.zip")
                                },
                                onImportZipClick = {
                                    zipImportLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*"))
                                },
                                onExportJsonClick = {
                                    jsonExportLauncher.launch("sab_electroplaters_backup_$dateStamp.json")
                                },
                                onImportJsonClick = {
                                    jsonImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                                onExportCsvClick = {
                                    csvExportLauncher.launch("sab_electroplaters_roster_$dateStamp.csv")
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
                            arguments = listOf(navArgument("employeeId") { type = NavType.StringType }),
                            enterTransition = {
                                slideIntoContainer(
                                    towards = AnimatedContentTransitionScope.SlideDirection.Start,
                                    animationSpec = tween(220)
                                ) + fadeIn(animationSpec = tween(180))
                            },
                            popExitTransition = {
                                slideOutOfContainer(
                                    towards = AnimatedContentTransitionScope.SlideDirection.End,
                                    animationSpec = tween(200)
                                ) + fadeOut(animationSpec = tween(160))
                            }
                        ) { backStackEntry ->
                            val rawId = backStackEntry.arguments?.getString("employeeId").orEmpty()
                            val decodedId = Uri.decode(rawId)
                            val employee by viewModel.observeEmployee(decodedId).collectAsStateWithLifecycle()
                            val statusHistory by viewModel.observeStatusHistory(decodedId).collectAsStateWithLifecycle()

                            EmployeeProfileScreen(
                                employee = employee,
                                statusHistory = statusHistory,
                                isManagementMode = uiState.isManagementMode,
                                onBack = { navController.popBackStack() },
                                onEditClick = { target ->
                                    editingEmployee = target
                                    formError = null
                                    showEmployeeForm = true
                                },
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
            onSave = { id, name, desig, dept, joinDate, contact, remarks, verify, photoUri ->
                val target = editingEmployee
                if (target == null) {
                    viewModel.addEmployee(
                        employeeId = id,
                        fullName = name,
                        designation = desig,
                        department = dept,
                        joiningDate = joinDate,
                        contactNumber = contact,
                        remarks = remarks,
                        needsVerification = verify,
                        pendingPhotoUri = photoUri
                    )
                } else {
                    viewModel.updateEmployee(
                        existing = target,
                        fullName = name,
                        designation = desig,
                        department = dept,
                        joiningDate = joinDate,
                        contactNumber = contact,
                        remarks = remarks,
                        needsVerification = verify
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
}
