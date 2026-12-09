package com.example.ui.viewmodel

import android.app.Application
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.local.AppDatabase
import com.example.data.local.AppPreferences
import com.example.data.local.InitialEmployeeSeed
import com.example.data.local.SettingsDataStore
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.model.PendingEmployeeSyncEntity
import com.example.data.model.PendingPhotoSyncEntity
import com.example.data.model.PhotoSyncStatus
import com.example.data.model.SectionProfileEntity
import com.example.data.model.SectionSlot
import com.example.data.model.StatusHistoryEntity
import com.example.data.remote.OwnerAuthResult
import com.example.data.repository.AddEmployeeResult
import com.example.data.repository.BackupSerializer
import com.example.data.repository.BackupZipArchive
import com.example.data.repository.BulkPhotoImportResult
import com.example.data.repository.BulkPhotoItemStatus
import com.example.data.repository.BulkPhotoPreview
import com.example.data.repository.CloudDirectorySyncReport
import com.example.data.repository.CloudSyncProgress
import com.example.data.repository.EmployeeRepository
import com.example.data.repository.EmployeeValidator
import com.example.data.repository.ImportExecutionResult
import com.example.data.repository.PhotoSyncSummary
import com.example.data.repository.SearchMatcher
import com.example.data.repository.SelectedPhotoFile
import com.example.data.repository.StorageCacheStats
import com.example.data.repository.UpdateEmployeeResult
import com.example.data.repository.VerifiedRosterSyncReport
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class DesignationStat(
    val designation: String,
    val count: Int,
    val activeCount: Int
)

@Immutable
data class DepartmentStat(
    val department: String,
    val count: Int,
    val activeCount: Int
)

@Immutable
data class DirectoryUiState(
    val allEmployees: List<EmployeeEntity> = emptyList(),
    val filteredEmployees: List<EmployeeEntity> = emptyList(),
    val formerEmployees: List<EmployeeEntity> = emptyList(),
    val recentlyAddedEmployees: List<EmployeeEntity> = emptyList(),
    val recentStatusChanges: List<StatusHistoryEntity> = emptyList(),
    val verificationFlaggedEmployees: List<EmployeeEntity> = emptyList(),
    val sectionProfiles: List<SectionProfileEntity> = SectionSlot.defaultEmptyProfiles(),
    val totalCount: Int = 0,
    val activeCount: Int = 0,
    val resignedCount: Int = 0,
    val terminatedCount: Int = 0,
    val syncedPhotoCount: Int = 0,
    val designationStats: List<DesignationStat> = emptyList(),
    val departmentStats: List<DepartmentStat> = emptyList(),
    val availableDesignations: List<String> = emptyList(),
    val searchQuery: String = "",
    val searchResetVersion: Int = 0,
    val selectedStatusFilter: EmploymentStatus? = null,
    val selectedDesignationFilter: String? = null,
    val isManagementMode: Boolean = false,
    val lastBackupTimestamp: Long = 0L,
    val lastCloudSyncTimestamp: Long = 0L,
    val backupReminderDays: Int = 7,
    val isBackupOverdue: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val pendingPhotoSyncCount: Int = 0,
    val failedPhotoSyncCount: Int = 0,
    val pendingEmployeeSyncCount: Int = 0,
    val isPhotoSyncRunning: Boolean = false,
    val isDirectoryCloudSyncing: Boolean = false,
    val isSupabaseConfigured: Boolean = false,
    val isOwnerSignedIn: Boolean = false,
    val ownerEmail: String? = null,
    val autoCloudSyncEnabled: Boolean = true,
    val backgroundSyncProgress: CloudSyncProgress? = null,
    val storageStats: StorageCacheStats = StorageCacheStats(),
    val isLoading: Boolean = true
)

@Immutable
data class OwnerAuthUiState(
    val isSigningIn: Boolean = false,
    val errorMessage: String? = null
)

sealed class UiFeedbackEvent {
    data class ShowSnackbar(val message: String) : UiFeedbackEvent()
    data class AddFormError(val message: String) : UiFeedbackEvent()
    data class EmployeeSaved(val savedId: String, val renamedFromId: String? = null) : UiFeedbackEvent()
    data class RequestOwnerSignIn(val reason: String? = null) : UiFeedbackEvent()
    data class OwnerSignedIn(val email: String) : UiFeedbackEvent()
}

sealed interface BulkPhotoImportUiState {
    data object Idle : BulkPhotoImportUiState
    data class Scanning(val sourceLabel: String) : BulkPhotoImportUiState
    data class Preview(val preview: BulkPhotoPreview) : BulkPhotoImportUiState
    data class Importing(val processed: Int, val total: Int) : BulkPhotoImportUiState
    data class Completed(
        val importResult: BulkPhotoImportResult,
        val syncSummary: PhotoSyncSummary?,
        val allowOverwriteExisting: Boolean = false
    ) : BulkPhotoImportUiState
    data class Error(val message: String) : BulkPhotoImportUiState
}

enum class ImportSourceFormat { JSON, CSV, ZIP }

class DirectoryViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val settingsStore = SettingsDataStore(application)
    private val repository = EmployeeRepository(
        context = application,
        employeeDao = database.employeeDao(),
        settingsStore = settingsStore
    )

    private val _searchQuery = MutableStateFlow("")
    private val _searchResetVersion = MutableStateFlow(0)
    private val _selectedStatusFilter = MutableStateFlow<EmploymentStatus?>(null)
    private val _selectedDesignationFilter = MutableStateFlow<String?>(null)

    private val _events = MutableSharedFlow<UiFeedbackEvent>()
    val events: SharedFlow<UiFeedbackEvent> = _events.asSharedFlow()

    private var titleTapCount = 0
    private var lastTitleTapTime = 0L

    private val _ownerAuthUiState = MutableStateFlow(OwnerAuthUiState())
    val ownerAuthUiState: StateFlow<OwnerAuthUiState> = _ownerAuthUiState.asStateFlow()

    private val _importPreviewState = MutableStateFlow<ImportPreview?>(null)
    val importPreviewState: StateFlow<ImportPreview?> = _importPreviewState.asStateFlow()

    private val _bulkPhotoImportState = MutableStateFlow<BulkPhotoImportUiState>(BulkPhotoImportUiState.Idle)
    val bulkPhotoImportState: StateFlow<BulkPhotoImportUiState> = _bulkPhotoImportState.asStateFlow()

    private val _verifiedSyncReport = MutableStateFlow<VerifiedRosterSyncReport?>(null)
    val verifiedSyncReport: StateFlow<VerifiedRosterSyncReport?> = _verifiedSyncReport.asStateFlow()

    private val _cloudSyncReport = MutableStateFlow<CloudDirectorySyncReport?>(null)
    val cloudSyncReport: StateFlow<CloudDirectorySyncReport?> = _cloudSyncReport.asStateFlow()

    private val _cloudSyncProgress = MutableStateFlow<CloudSyncProgress?>(null)
    val cloudSyncProgress: StateFlow<CloudSyncProgress?> = _cloudSyncProgress.asStateFlow()

    private val _isPhotoSyncRunning = MutableStateFlow(false)
    private val _isDirectoryCloudSyncing = MutableStateFlow(false)
    private val _backgroundSyncProgress = MutableStateFlow<CloudSyncProgress?>(null)
    private val _storageStats = MutableStateFlow(StorageCacheStats())

    @Volatile
    private var pendingResyncRequested = false

    @Volatile
    private var pendingResyncFeedback = false

    @Volatile
    private var lastCloudSyncFinishedAt = 0L

    private var connectivityCallback: ConnectivityManager.NetworkCallback? = null

    data class ImportPreview(
        val formatLabel: String,
        val sourceFormat: ImportSourceFormat,
        val candidates: List<EmployeeEntity>,
        val historyEntries: List<StatusHistoryEntity> = emptyList(),
        val zipSourceUri: Uri? = null,
        val duplicateCount: Int,
        val invalidCount: Int,
        val photoCount: Int = 0
    )

    private data class SyncStatusSnapshot(
        val pendingPhotos: List<PendingPhotoSyncEntity>,
        val isPhotoSyncRunning: Boolean,
        val pendingEmployees: List<PendingEmployeeSyncEntity>,
        val isDirectorySyncing: Boolean,
        val backgroundSyncProgress: CloudSyncProgress?,
        val storageStats: StorageCacheStats
    )

    private val backgroundTelemetryFlow = combine(
        _backgroundSyncProgress,
        _storageStats
    ) { bgProgress, stats ->
        bgProgress to stats
    }

    private val syncStatusFlow = combine(
        repository.pendingPhotoSyncs,
        _isPhotoSyncRunning,
        repository.pendingEmployeeSyncs,
        _isDirectoryCloudSyncing,
        backgroundTelemetryFlow
    ) { pendingPhotos, photoRunning, pendingEmployees, dirSyncing, (bgProgress, stats) ->
        SyncStatusSnapshot(pendingPhotos, photoRunning, pendingEmployees, dirSyncing, bgProgress, stats)
    }

    private data class FilterCriteria(
        val query: String,
        val resetVersion: Int,
        val statusFilter: EmploymentStatus?,
        val designationFilter: String?
    )

    private val filterFlow = combine(
        _searchQuery,
        _searchResetVersion,
        _selectedStatusFilter,
        _selectedDesignationFilter
    ) { query, resetVersion, statusFilter, designationFilter ->
        FilterCriteria(query, resetVersion, statusFilter, designationFilter)
    }

    private val employeeFlowCache = ConcurrentHashMap<String, StateFlow<EmployeeEntity?>>()
    private val historyFlowCache = ConcurrentHashMap<String, StateFlow<List<StatusHistoryEntity>>>()

    private val sectionAndHistoryFlow = combine(
        repository.sectionProfiles,
        repository.recentStatusChanges
    ) { sections, recentHistory ->
        sections to recentHistory
    }

    val uiState: StateFlow<DirectoryUiState> = combine(
        repository.allEmployees,
        filterFlow,
        settingsStore.preferencesFlow,
        syncStatusFlow,
        sectionAndHistoryFlow
    ) { employees, filters, prefs, syncSnap, (sections, recentHistory) ->
        buildUiState(
            employees = employees,
            query = filters.query,
            searchResetVersion = filters.resetVersion,
            statusFilter = filters.statusFilter,
            designationFilter = filters.designationFilter,
            prefs = prefs,
            syncSnapshot = syncSnap,
            sectionProfiles = sections,
            recentStatusChanges = recentHistory
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DirectoryUiState(isSupabaseConfigured = repository.isSupabaseConfigured())
        )

    init {
        viewModelScope.launch {
            settingsStore.preferencesFlow.collect { prefs ->
                repository.updateOwnerSession(prefs.ownerSession)
            }
        }
        viewModelScope.launch {
            repository.ensureDefaultSectionSlots()
            val prefs = settingsStore.preferencesFlow.first()
            repository.updateOwnerSession(prefs.ownerSession)
            if (!prefs.hasSeededInitialRoster || !prefs.hasVerifiedExcelSyncV2) {
                val report = repository.syncVerifiedExcelRoster(overwriteConflicts = false)
                _verifiedSyncReport.value = report
                if (report.failedCount == 0) {
                    settingsStore.setInitialRosterSeeded(true)
                    settingsStore.setVerifiedExcelSyncV2Done(true)
                }
                if (report.conflictCount > 0 || report.failedCount > 0) {
                    _events.emit(
                        UiFeedbackEvent.ShowSnackbar(
                            "Roster sync: ${report.updatedCount} updated, ${report.newlyAddedCount} added, ${report.conflictCount} conflict(s) flagged"
                        )
                    )
                } else if (report.updatedCount > 0 || report.newlyAddedCount > 0) {
                    _events.emit(
                        UiFeedbackEvent.ShowSnackbar(
                            "Verified roster synced: ${report.updatedCount} updated, ${report.newlyAddedCount} added"
                        )
                    )
                }
            } else {
                _verifiedSyncReport.value = repository.loadLastVerifiedRosterReport()
            }

            if (repository.isSupabaseConfigured()) {
                if (!prefs.hasCompletedInitialCloudPull) {
                    launch { runFastFirstInstallSyncPipeline() }
                } else if (prefs.autoCloudSyncEnabled) {
                    launch { syncDirectoryWithCloudInternal(showFeedback = false) }
                }
            } else if (repository.pendingPhotoSyncs.first().isNotEmpty()) {
                launch { syncPendingPhotosInternal(showFeedback = false) }
            }

            launch(Dispatchers.IO) {
                repository.pruneOrphanPhotoFiles()
                _storageStats.value = repository.computeStorageStats()
            }
        }
        registerNetworkSyncObserver()
    }

    override fun onCleared() {
        super.onCleared()
        connectivityCallback?.let { cb ->
            runCatching {
                val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                cm?.unregisterNetworkCallback(cb)
            }
        }
        connectivityCallback = null
    }

    private fun registerNetworkSyncObserver() {
        runCatching {
            val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    viewModelScope.launch {
                        val prefs = settingsStore.preferencesFlow.first()
                        val hasPending = repository.pendingPhotoSyncs.first().isNotEmpty() ||
                            repository.pendingEmployeeSyncs.first().isNotEmpty() ||
                            !prefs.hasCompletedInitialCloudPull ||
                            uiState.value.failedPhotoSyncCount > 0
                        if (hasPending && prefs.autoCloudSyncEnabled && repository.isSupabaseConfigured()) {
                            if (!prefs.hasCompletedInitialCloudPull) {
                                runFastFirstInstallSyncPipeline()
                            } else {
                                syncDirectoryWithCloudInternal(showFeedback = false)
                            }
                        }
                    }
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                        viewModelScope.launch {
                            val prefs = settingsStore.preferencesFlow.first()
                            val hasPending = repository.pendingPhotoSyncs.first().isNotEmpty() ||
                                repository.pendingEmployeeSyncs.first().isNotEmpty() ||
                                !prefs.hasCompletedInitialCloudPull ||
                                uiState.value.failedPhotoSyncCount > 0
                            if (hasPending && prefs.autoCloudSyncEnabled && repository.isSupabaseConfigured()) {
                                if (!prefs.hasCompletedInitialCloudPull) {
                                    runFastFirstInstallSyncPipeline()
                                } else {
                                    syncDirectoryWithCloudInternal(showFeedback = false)
                                }
                            }
                        }
                    }
                }
            }
            cm.registerNetworkCallback(request, callback)
            connectivityCallback = callback
        }
    }

    fun observeEmployee(employeeId: String): StateFlow<EmployeeEntity?> {
        return employeeFlowCache.getOrPut(employeeId) {
            repository.observeEmployee(employeeId)
                .distinctUntilChanged()
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5_000),
                    initialValue = uiState.value.allEmployees.firstOrNull { it.employeeId == employeeId }
                )
        }
    }

    fun observeStatusHistory(employeeId: String): StateFlow<List<StatusHistoryEntity>> {
        return historyFlowCache.getOrPut(employeeId) {
            repository.observeStatusHistory(employeeId)
                .distinctUntilChanged()
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5_000),
                    initialValue = emptyList()
                )
        }
    }

    fun prefetchEmployeePhotos(context: Context, employees: List<EmployeeEntity>) {
        if (employees.isEmpty()) return
        val appContext = context.applicationContext
        val loader = appContext.imageLoader
        employees.forEach { emp ->
            val data: Any? = when {
                !emp.photoPath.isNullOrBlank() -> File(emp.photoPath)
                !emp.remotePhotoUrl.isNullOrBlank() -> emp.remotePhotoUrl
                else -> null
            }
            if (data != null) {
                loader.enqueue(
                    ImageRequest.Builder(appContext)
                        .data(data)
                        .size(256)
                        .precision(Precision.INEXACT)
                        .build()
                )
            }
        }
    }

    fun saveSectionProfile(
        slot: SectionSlot,
        fullName: String,
        designation: String,
        department: String,
        contactInfo: String,
        remarks: String,
        pendingPhotoUri: Uri?,
        removeExistingPhoto: Boolean
    ) {
        viewModelScope.launch {
            val result = repository.saveSectionProfile(
                slot = slot,
                fullName = fullName,
                designation = designation,
                department = department,
                contactInfo = contactInfo,
                remarks = remarks,
                pendingPhotoUri = pendingPhotoUri,
                removeExistingPhoto = removeExistingPhoto
            )
            result.onSuccess {
                _events.emit(UiFeedbackEvent.ShowSnackbar("Saved ${slot.slotTitle}"))
            }.onFailure { err ->
                _events.emit(UiFeedbackEvent.ShowSnackbar("Failed to save ${slot.slotTitle}: ${err.message}"))
            }
        }
    }

    private fun buildUiState(
        employees: List<EmployeeEntity>,
        query: String,
        searchResetVersion: Int,
        statusFilter: EmploymentStatus?,
        designationFilter: String?,
        prefs: AppPreferences,
        syncSnapshot: SyncStatusSnapshot,
        sectionProfiles: List<SectionProfileEntity>,
        recentStatusChanges: List<StatusHistoryEntity>
    ): DirectoryUiState {
        val pendingSyncs = syncSnapshot.pendingPhotos
        val filtered = SearchMatcher.filterAndSort(
            employees = employees,
            query = query,
            statusFilter = statusFilter,
            designationFilter = designationFilter
        )

        val former = employees
            .filter { it.status == EmploymentStatus.RESIGNED || it.status == EmploymentStatus.TERMINATED }
            .sortedByDescending { it.updatedAt }

        val recent = employees.sortedByDescending { it.createdAt }.take(6)
        val flagged = employees.filter { it.needsVerification }

        val activeCount = employees.count { it.status == EmploymentStatus.ACTIVE }
        val resignedCount = employees.count { it.status == EmploymentStatus.RESIGNED }
        val terminatedCount = employees.count { it.status == EmploymentStatus.TERMINATED }
        val syncedPhotoCount = employees.count {
            !it.photoPath.isNullOrBlank() || !it.remotePhotoUrl.isNullOrBlank()
        }

        val designationGroups = employees
            .groupBy { it.designation.ifBlank { "Unspecified" } }
            .map { (designation, list) ->
                DesignationStat(
                    designation = designation,
                    count = list.size,
                    activeCount = list.count { it.status == EmploymentStatus.ACTIVE }
                )
            }
            .sortedByDescending { it.count }

        val departmentGroups = employees
            .groupBy { it.department.ifBlank { "Electroplating" } }
            .map { (dept, list) ->
                DepartmentStat(
                    department = dept,
                    count = list.size,
                    activeCount = list.count { it.status == EmploymentStatus.ACTIVE }
                )
            }
            .sortedByDescending { it.count }

        val designations = designationGroups.map { it.designation }.sorted()

        val now = System.currentTimeMillis()
        val millisPerDay = 24L * 60L * 60L * 1000L
        val overdue = employees.isNotEmpty() && prefs.backupReminderDays > 0 && (
            prefs.lastBackupTimestamp == 0L ||
                (now - prefs.lastBackupTimestamp) > prefs.backupReminderDays * millisPerDay
            )

        val failedCount = pendingSyncs.count { it.attemptCount > 0 } +
            employees.count { it.photoSyncStatus == PhotoSyncStatus.FAILED && pendingSyncs.none { q -> q.employeeId == it.employeeId } }

        val resolvedSections = if (sectionProfiles.isEmpty()) {
            SectionSlot.defaultEmptyProfiles()
        } else {
            sectionProfiles.sortedBy { it.displayOrder }
        }

        return DirectoryUiState(
            allEmployees = employees,
            filteredEmployees = filtered,
            formerEmployees = former,
            recentlyAddedEmployees = recent,
            recentStatusChanges = recentStatusChanges,
            verificationFlaggedEmployees = flagged,
            sectionProfiles = resolvedSections,
            totalCount = employees.size,
            activeCount = activeCount,
            resignedCount = resignedCount,
            terminatedCount = terminatedCount,
            syncedPhotoCount = syncedPhotoCount,
            designationStats = designationGroups,
            departmentStats = departmentGroups,
            availableDesignations = designations,
            searchQuery = query,
            searchResetVersion = searchResetVersion,
            selectedStatusFilter = statusFilter,
            selectedDesignationFilter = designationFilter,
            isManagementMode = prefs.isManagementModeEnabled,
            lastBackupTimestamp = prefs.lastBackupTimestamp,
            lastCloudSyncTimestamp = prefs.lastCloudSyncTimestamp,
            backupReminderDays = prefs.backupReminderDays,
            isBackupOverdue = overdue,
            themeMode = prefs.themeMode,
            pendingPhotoSyncCount = pendingSyncs.size,
            failedPhotoSyncCount = failedCount,
            pendingEmployeeSyncCount = syncSnapshot.pendingEmployees.size,
            isPhotoSyncRunning = syncSnapshot.isPhotoSyncRunning,
            isDirectoryCloudSyncing = syncSnapshot.isDirectorySyncing,
            isSupabaseConfigured = repository.isSupabaseConfigured(),
            isOwnerSignedIn = prefs.ownerSession != null,
            ownerEmail = prefs.ownerSession?.email?.takeIf { it.isNotBlank() },
            autoCloudSyncEnabled = prefs.autoCloudSyncEnabled,
            backgroundSyncProgress = syncSnapshot.backgroundSyncProgress,
            storageStats = syncSnapshot.storageStats,
            isLoading = false
        )
    }

    fun updateSearchQuery(query: String) {
        if (_searchQuery.value != query) {
            _searchQuery.value = query
        }
    }

    fun setStatusFilter(status: EmploymentStatus?) {
        _selectedStatusFilter.value = status
    }

    fun setDesignationFilter(designation: String?) {
        _selectedDesignationFilter.value = designation
    }

    fun clearAllFilters() {
        _searchQuery.value = ""
        _searchResetVersion.value = _searchResetVersion.value + 1
        _selectedStatusFilter.value = null
        _selectedDesignationFilter.value = null
    }

    fun onAppTitleTapped() {
        val now = System.currentTimeMillis()
        if (now - lastTitleTapTime > 1_800L) {
            titleTapCount = 0
        }
        lastTitleTapTime = now
        titleTapCount++

        val currentMode = uiState.value.isManagementMode
        val signedIn = uiState.value.isOwnerSignedIn
        if (titleTapCount in 4..6) {
            val remaining = 7 - titleTapCount
            val action = when {
                currentMode -> "lock"
                signedIn -> "unlock"
                else -> "open Owner Sign In for"
            }
            viewModelScope.launch {
                _events.emit(UiFeedbackEvent.ShowSnackbar("$remaining more taps to $action Management Mode"))
            }
        } else if (titleTapCount >= 7) {
            titleTapCount = 0
            if (currentMode) {
                setManagementMode(false)
            } else if (signedIn) {
                setManagementMode(true)
            } else {
                requestOwnerSignIn("Sign in with your Supabase Owner account to unlock Management Mode.")
            }
        }
    }

    fun setManagementMode(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && !uiState.value.isOwnerSignedIn) {
                _events.emit(
                    UiFeedbackEvent.RequestOwnerSignIn(
                        "Owner authentication is required before unlocking Management Mode."
                    )
                )
                return@launch
            }
            settingsStore.setManagementMode(enabled)
            val msg = if (enabled) {
                "Management Mode enabled — editing controls unlocked"
            } else {
                "Management Mode locked — read-only browsing active"
            }
            _events.emit(UiFeedbackEvent.ShowSnackbar(msg))
        }
    }

    fun requestOwnerSignIn(reason: String? = null) {
        _ownerAuthUiState.value = OwnerAuthUiState(isSigningIn = false, errorMessage = null)
        viewModelScope.launch {
            _events.emit(UiFeedbackEvent.RequestOwnerSignIn(reason))
        }
    }

    fun clearOwnerAuthError() {
        _ownerAuthUiState.value = _ownerAuthUiState.value.copy(errorMessage = null)
    }

    fun signInOwner(email: String, password: String) {
        if (_ownerAuthUiState.value.isSigningIn) return
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || password.isEmpty()) {
            _ownerAuthUiState.value = OwnerAuthUiState(
                isSigningIn = false,
                errorMessage = "Enter both your owner email and password."
            )
            return
        }
        viewModelScope.launch {
            _ownerAuthUiState.value = OwnerAuthUiState(isSigningIn = true, errorMessage = null)
            when (val result = repository.signInOwner(cleanEmail, password)) {
                is OwnerAuthResult.Success -> {
                    _ownerAuthUiState.value = OwnerAuthUiState(isSigningIn = false, errorMessage = null)
                    val signedEmail = result.session.email.ifBlank { cleanEmail }
                    _events.emit(UiFeedbackEvent.OwnerSignedIn(signedEmail))
                    _events.emit(
                        UiFeedbackEvent.ShowSnackbar(
                            "Signed in as Owner ($signedEmail). Management Mode unlocked."
                        )
                    )
                    launch { syncDirectoryWithCloudInternal(showFeedback = false) }
                }
                is OwnerAuthResult.Error -> {
                    _ownerAuthUiState.value = OwnerAuthUiState(
                        isSigningIn = false,
                        errorMessage = result.message
                    )
                }
            }
        }
    }

    fun signOutOwner() {
        viewModelScope.launch {
            repository.signOutOwner()
            _ownerAuthUiState.value = OwnerAuthUiState()
            _events.emit(UiFeedbackEvent.ShowSnackbar("Signed out — read-only mode active"))
        }
    }

    fun setBackupReminderDays(days: Int) {
        viewModelScope.launch {
            settingsStore.setBackupReminderDays(days)
            val label = if (days <= 0) "disabled" else "every $days days"
            _events.emit(UiFeedbackEvent.ShowSnackbar("Backup reminder set to $label"))
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            settingsStore.setThemeMode(mode)
        }
    }

    fun setAutoCloudSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setAutoCloudSyncEnabled(enabled)
            _events.emit(
                UiFeedbackEvent.ShowSnackbar(
                    if (enabled) "Auto cloud sync enabled" else "Background auto-sync paused (manual sync remains active)"
                )
            )
            if (enabled && repository.isSupabaseConfigured()) {
                launch { syncDirectoryWithCloudInternal(showFeedback = false) }
            }
        }
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            _storageStats.value = repository.computeStorageStats()
        }
    }

    fun clearImageCache() {
        viewModelScope.launch {
            val cleared = repository.clearImageCache()
            _storageStats.value = repository.computeStorageStats()
            _events.emit(
                UiFeedbackEvent.ShowSnackbar(
                    if (cleared) {
                        "Image cache cleared cleanly (offline records & photos preserved)"
                    } else {
                        "Could not clear image cache"
                    }
                )
            )
        }
    }

    fun cleanOrphanPhotosNow() {
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                repository.pruneOrphanPhotoFiles()
            }
            _storageStats.value = repository.computeStorageStats()
            val msg = if (deleted > 0) {
                "Removed $deleted unused local photo file(s)"
            } else {
                "Photo storage is already clean — no unused files found"
            }
            _events.emit(UiFeedbackEvent.ShowSnackbar(msg))
        }
    }

    fun addEmployee(
        employeeId: String,
        fullName: String,
        designation: String,
        department: String,
        joiningDate: String,
        contactNumber: String,
        remarks: String,
        needsVerification: Boolean,
        pendingPhotoUri: Uri?
    ) {
        viewModelScope.launch {
            val entity = EmployeeEntity(
                employeeId = employeeId.trim(),
                fullName = fullName.trim(),
                designation = designation.trim(),
                department = department.trim(),
                photoPath = null,
                joiningDate = joiningDate.trim(),
                contactNumber = contactNumber.trim(),
                remarks = remarks.trim(),
                status = EmploymentStatus.ACTIVE,
                needsVerification = needsVerification
            )

            when (val result = repository.addEmployee(entity, pendingPhotoUri)) {
                is AddEmployeeResult.Success -> {
                    _events.emit(UiFeedbackEvent.EmployeeSaved(savedId = entity.employeeId))
                    _events.emit(UiFeedbackEvent.ShowSnackbar("Added ID ${entity.employeeId} (${entity.fullName})"))
                    launch { syncDirectoryWithCloudInternal(showFeedback = false) }
                }
                is AddEmployeeResult.DuplicateId -> {
                    _events.emit(UiFeedbackEvent.AddFormError("Duplicate ID: '${result.existingId}' already exists."))
                }
                is AddEmployeeResult.ValidationError -> {
                    _events.emit(UiFeedbackEvent.AddFormError(result.message))
                }
            }
        }
    }

    fun updateEmployee(
        existing: EmployeeEntity,
        employeeId: String,
        fullName: String,
        designation: String,
        department: String,
        joiningDate: String,
        contactNumber: String,
        remarks: String,
        status: EmploymentStatus,
        leavingDate: String?,
        departureRemarks: String?,
        needsVerification: Boolean,
        pendingPhotoUri: Uri?,
        removeExistingPhoto: Boolean
    ) {
        viewModelScope.launch {
            val result = repository.updateEmployee(
                original = existing,
                updated = existing.copy(
                    employeeId = employeeId.trim(),
                    fullName = fullName.trim(),
                    designation = designation.trim(),
                    department = department.trim(),
                    joiningDate = joiningDate.trim(),
                    contactNumber = contactNumber.trim(),
                    remarks = remarks.trim(),
                    status = status,
                    leavingDate = leavingDate?.trim(),
                    departureRemarks = departureRemarks?.trim(),
                    needsVerification = needsVerification
                ),
                pendingPhotoUri = pendingPhotoUri,
                removeExistingPhoto = removeExistingPhoto
            )
            when (result) {
                is UpdateEmployeeResult.Success -> {
                    val renamedFrom = existing.employeeId.takeIf { it != result.savedEmployeeId }
                    _events.emit(
                        UiFeedbackEvent.EmployeeSaved(
                            savedId = result.savedEmployeeId,
                            renamedFromId = renamedFrom
                        )
                    )
                    _events.emit(UiFeedbackEvent.ShowSnackbar("Updated ${fullName.trim()} (ID ${result.savedEmployeeId})"))
                    launch { syncDirectoryWithCloudInternal(showFeedback = false) }
                }
                is UpdateEmployeeResult.DuplicateId -> {
                    _events.emit(UiFeedbackEvent.AddFormError("Duplicate ID: '${result.existingId}' already exists."))
                }
                is UpdateEmployeeResult.ValidationError -> {
                    _events.emit(UiFeedbackEvent.AddFormError(result.message))
                }
            }
        }
    }

    fun updateEmployeePhoto(employee: EmployeeEntity, photoUri: Uri) {
        viewModelScope.launch {
            val savedPath = repository.updateEmployeePhoto(employee, photoUri)
            if (savedPath != null) {
                _events.emit(UiFeedbackEvent.ShowSnackbar("Photo updated for ${employee.fullName}"))
                launch { syncDirectoryWithCloudInternal(showFeedback = false) }
            } else {
                _events.emit(UiFeedbackEvent.ShowSnackbar("Could not load selected photo"))
            }
        }
    }

    fun removeEmployeePhoto(employee: EmployeeEntity) {
        viewModelScope.launch {
            repository.removeEmployeePhoto(employee)
            _events.emit(UiFeedbackEvent.ShowSnackbar("Photo removed"))
            launch { syncDirectoryWithCloudInternal(showFeedback = false) }
        }
    }

    fun changeEmployeeStatus(
        employee: EmployeeEntity,
        newStatus: EmploymentStatus,
        leavingDate: String?,
        departureRemarks: String?
    ) {
        viewModelScope.launch {
            when (val result = repository.updateStatus(employee, newStatus, leavingDate, departureRemarks)) {
                is UpdateEmployeeResult.Success -> {
                    val msg = when (newStatus) {
                        EmploymentStatus.ACTIVE -> "${employee.fullName} restored to Active"
                        EmploymentStatus.RESIGNED -> "${employee.fullName} moved to Former Employees (Resigned)"
                        EmploymentStatus.TERMINATED -> "${employee.fullName} moved to Former Employees (Terminated)"
                    }
                    _events.emit(UiFeedbackEvent.ShowSnackbar(msg))
                    launch { syncDirectoryWithCloudInternal(showFeedback = false) }
                }
                is UpdateEmployeeResult.DuplicateId -> {
                    _events.emit(UiFeedbackEvent.ShowSnackbar("Duplicate ID '${result.existingId}'"))
                }
                is UpdateEmployeeResult.ValidationError -> {
                    _events.emit(UiFeedbackEvent.ShowSnackbar(result.message))
                }
            }
        }
    }

    fun deleteEmployee(employee: EmployeeEntity) {
        viewModelScope.launch {
            repository.deleteEmployee(employee.employeeId)
            _events.emit(UiFeedbackEvent.ShowSnackbar("Deleted ${employee.fullName} (${employee.employeeId})"))
            launch { syncDirectoryWithCloudInternal(showFeedback = false) }
        }
    }

    fun deleteAllEmployees() {
        viewModelScope.launch {
            repository.deleteAllEmployees()
            _events.emit(UiFeedbackEvent.ShowSnackbar("All employee records cleared"))
        }
    }

    fun exportZipToUri(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                        repository.exportZipBackup(out)
                    } ?: error("Failed to open output stream")
                }
            }
            if (result.isSuccess) {
                settingsStore.setLastBackupTimestamp(System.currentTimeMillis())
                _events.emit(UiFeedbackEvent.ShowSnackbar("Complete ZIP backup (data + photos) exported"))
            } else {
                _events.emit(UiFeedbackEvent.ShowSnackbar("ZIP export failed: ${result.exceptionOrNull()?.message}"))
            }
        }
    }

    fun exportJsonToUri(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = repository.exportJsonString()
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Failed to open output stream")
                }
            }
            if (result.isSuccess) {
                settingsStore.setLastBackupTimestamp(System.currentTimeMillis())
                _events.emit(UiFeedbackEvent.ShowSnackbar("JSON database backup exported"))
            } else {
                _events.emit(UiFeedbackEvent.ShowSnackbar("Export failed: ${result.exceptionOrNull()?.message}"))
            }
        }
    }

    fun exportCsvToUri(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val csv = repository.exportCsvString()
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(csv.toByteArray(Charsets.UTF_8))
                    } ?: error("Failed to open output stream")
                }
            }
            if (result.isSuccess) {
                settingsStore.setLastBackupTimestamp(System.currentTimeMillis())
                _events.emit(UiFeedbackEvent.ShowSnackbar("CSV employee roster exported"))
            } else {
                _events.emit(UiFeedbackEvent.ShowSnackbar("CSV export failed: ${result.exceptionOrNull()?.message}"))
            }
        }
    }

    fun prepareImportFromUri(uri: Uri, format: ImportSourceFormat) {
        viewModelScope.launch {
            val parsedResult = withContext(Dispatchers.IO) {
                runCatching {
                    val cr = getApplication<Application>().contentResolver
                    when (format) {
                        ImportSourceFormat.ZIP -> {
                            val tempStaging = File(getApplication<Application>().cacheDir, "zip_preview_${System.currentTimeMillis()}")
                            try {
                                val extracted = cr.openInputStream(uri)?.use { input ->
                                    BackupZipArchive.readZipBackup(input, tempStaging)
                                } ?: error("Could not read selected ZIP file")
                                val validation = EmployeeValidator.validateImportBatch(extracted.payload.employees)
                                Triple(extracted.payload, validation, extracted.stagedPhotoFiles.size)
                            } finally {
                                runCatching { tempStaging.deleteRecursively() }
                            }
                        }
                        ImportSourceFormat.JSON -> {
                            val text = cr.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                                ?: error("Could not read selected file")
                            val payload = BackupSerializer.parseJsonBackup(text)
                            val validation = EmployeeValidator.validateImportBatch(payload.employees)
                            Triple(payload, validation, 0)
                        }
                        ImportSourceFormat.CSV -> {
                            val text = cr.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                                ?: error("Could not read selected file")
                            val employees = BackupSerializer.parseCsvEmployees(text)
                            val payload = com.example.data.repository.ParsedBackupPayload(employees, emptyList())
                            val validation = EmployeeValidator.validateImportBatch(employees)
                            Triple(payload, validation, 0)
                        }
                    }
                }
            }

            parsedResult.onSuccess { (payload, validation, photoCount) ->
                if (validation.validEmployees.isEmpty()) {
                    val reason = validation.errors.firstOrNull() ?: "No valid employee records found in file"
                    _events.emit(UiFeedbackEvent.ShowSnackbar(reason))
                } else {
                    val existingKeys = uiState.value.allEmployees.map { it.employeeId.lowercase(Locale.ROOT) }.toSet()
                    val existingMatchCount = validation.validEmployees.count {
                        existingKeys.contains(it.employeeId.lowercase(Locale.ROOT))
                    }
                    _importPreviewState.value = ImportPreview(
                        formatLabel = when (format) {
                            ImportSourceFormat.ZIP -> "ZIP Backup (Data + Photos)"
                            ImportSourceFormat.JSON -> "JSON Backup"
                            ImportSourceFormat.CSV -> "CSV Roster"
                        },
                        sourceFormat = format,
                        candidates = validation.validEmployees,
                        historyEntries = payload.statusHistory,
                        zipSourceUri = if (format == ImportSourceFormat.ZIP) uri else null,
                        duplicateCount = existingMatchCount + validation.batchDuplicateIds.size,
                        invalidCount = validation.invalidRowCount,
                        photoCount = photoCount
                    )
                }
            }.onFailure { err ->
                _events.emit(UiFeedbackEvent.ShowSnackbar("Invalid backup file: ${err.message}"))
            }
        }
    }

    fun prepareImportFromRawText(rawText: String) {
        viewModelScope.launch {
            val trimmed = rawText.trim()
            if (trimmed.isEmpty()) {
                _events.emit(UiFeedbackEvent.ShowSnackbar("Paste JSON or CSV data first"))
                return@launch
            }
            val parsed = withContext(Dispatchers.Default) {
                runCatching {
                    if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                        val payload = BackupSerializer.parseJsonBackup(trimmed)
                        Triple("JSON Paste", ImportSourceFormat.JSON, payload)
                    } else {
                        val employees = BackupSerializer.parseCsvEmployees(trimmed)
                        Triple(
                            "CSV Paste",
                            ImportSourceFormat.CSV,
                            com.example.data.repository.ParsedBackupPayload(employees, emptyList())
                        )
                    }
                }
            }
            parsed.onSuccess { (label, format, payload) ->
                val validation = EmployeeValidator.validateImportBatch(payload.employees)
                if (validation.validEmployees.isEmpty()) {
                    val reason = validation.errors.firstOrNull() ?: "Could not find valid ID + Name rows"
                    _events.emit(UiFeedbackEvent.ShowSnackbar(reason))
                } else {
                    val existingKeys = uiState.value.allEmployees.map { it.employeeId.lowercase(Locale.ROOT) }.toSet()
                    val existingMatchCount = validation.validEmployees.count {
                        existingKeys.contains(it.employeeId.lowercase(Locale.ROOT))
                    }
                    _importPreviewState.value = ImportPreview(
                        formatLabel = label,
                        sourceFormat = format,
                        candidates = validation.validEmployees,
                        historyEntries = payload.statusHistory,
                        duplicateCount = existingMatchCount + validation.batchDuplicateIds.size,
                        invalidCount = validation.invalidRowCount
                    )
                }
            }.onFailure { err ->
                _events.emit(UiFeedbackEvent.ShowSnackbar("Parse error: ${err.message}"))
            }
        }
    }

    fun dismissImportPreview() {
        _importPreviewState.value = null
    }

    fun confirmImport(replaceExistingDatabase: Boolean) {
        val preview = _importPreviewState.value ?: return
        _importPreviewState.value = null
        viewModelScope.launch {
            val executionResult = if (preview.sourceFormat == ImportSourceFormat.ZIP && preview.zipSourceUri != null) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        getApplication<Application>().contentResolver.openInputStream(preview.zipSourceUri)?.use { input ->
                            repository.importZipBackup(input, replaceExistingDatabase)
                        } ?: ImportExecutionResult.Failure("Could not reopen ZIP backup file.")
                    }.getOrElse { err ->
                        ImportExecutionResult.Failure(err.message ?: "ZIP restore failed.")
                    }
                }
            } else {
                repository.importEmployees(
                    candidates = preview.candidates,
                    historyCandidates = preview.historyEntries,
                    replaceExistingDatabase = replaceExistingDatabase
                )
            }

            when (executionResult) {
                is ImportExecutionResult.Success -> {
                    val summary = executionResult.summary
                    val msg = buildString {
                        append("Imported ${summary.importedCount} employees")
                        if (summary.restoredPhotosCount > 0) {
                            append(" • ${summary.restoredPhotosCount} photos")
                        }
                        if (summary.skippedDuplicateCount > 0) {
                            append(" • Skipped ${summary.skippedDuplicateCount} duplicates")
                        }
                    }
                    _events.emit(UiFeedbackEvent.ShowSnackbar(msg))
                    launch { syncDirectoryWithCloudInternal(showFeedback = false) }
                }
                is ImportExecutionResult.Failure -> {
                    _events.emit(UiFeedbackEvent.ShowSnackbar(executionResult.message))
                }
            }
        }
    }

    // ---- Bulk Employee Photo Import & Cloud Sync ----

    fun prepareBulkPhotoImportFromUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _bulkPhotoImportState.value = BulkPhotoImportUiState.Scanning("Inspecting ${uris.size} selected file(s)...")
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val cr = getApplication<Application>().contentResolver
                    uris.forEach { uri ->
                        runCatching {
                            cr.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    }
                    val files = uris.mapNotNull { uri -> queryUriDisplayMeta(cr, uri) }
                    repository.buildBulkPhotoImportPreview(files)
                }
            }
            result.onSuccess { preview ->
                if (preview.totalSelected == 0) {
                    _bulkPhotoImportState.value = BulkPhotoImportUiState.Error("No readable files were found in your selection.")
                } else {
                    _bulkPhotoImportState.value = BulkPhotoImportUiState.Preview(preview)
                }
            }.onFailure { err ->
                _bulkPhotoImportState.value = BulkPhotoImportUiState.Error(
                    err.message ?: "Failed to inspect selected image files."
                )
            }
        }
    }

    fun prepareBulkPhotoImportFromFolder(treeUri: Uri) {
        viewModelScope.launch {
            _bulkPhotoImportState.value = BulkPhotoImportUiState.Scanning("Scanning selected folder for employee photos...")
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val cr = getApplication<Application>().contentResolver
                    runCatching {
                        cr.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val files = collectFilesFromSafTree(cr, treeUri)
                    repository.buildBulkPhotoImportPreview(files)
                }
            }
            result.onSuccess { preview ->
                if (preview.totalSelected == 0) {
                    _bulkPhotoImportState.value = BulkPhotoImportUiState.Error("The selected folder does not contain any files.")
                } else {
                    _bulkPhotoImportState.value = BulkPhotoImportUiState.Preview(preview)
                }
            }.onFailure { err ->
                _bulkPhotoImportState.value = BulkPhotoImportUiState.Error(
                    err.message ?: "Failed to scan selected folder."
                )
            }
        }
    }

    fun confirmBulkPhotoImport(allowOverwriteExisting: Boolean) {
        val current = _bulkPhotoImportState.value as? BulkPhotoImportUiState.Preview ?: return
        val preview = current.preview
        val totalTargets = if (allowOverwriteExisting) preview.matched.size else preview.matchedNewCount
        if (totalTargets == 0) {
            _bulkPhotoImportState.value = BulkPhotoImportUiState.Error(
                "No photos to import. Confirm overwrite if you intend to replace existing employee photos."
            )
            return
        }

        viewModelScope.launch {
            _bulkPhotoImportState.value = BulkPhotoImportUiState.Importing(processed = 0, total = totalTargets)
            val result = runCatching {
                val rawSummary = repository.applyBulkPhotoImport(
                    preview = preview,
                    allowOverwriteExisting = allowOverwriteExisting
                ) { processed, total ->
                    _bulkPhotoImportState.value = BulkPhotoImportUiState.Importing(processed, total)
                }
                val syncSummary = if (rawSummary.queuedSyncCount > 0) {
                    syncPendingPhotosInternal(showFeedback = false)
                } else null
                val enrichedSummary = repository.enrichBulkImportWithSyncResults(rawSummary)
                enrichedSummary to syncSummary
            }
            result.onSuccess { (importSummary, syncSummary) ->
                _bulkPhotoImportState.value = BulkPhotoImportUiState.Completed(
                    importResult = importSummary,
                    syncSummary = syncSummary,
                    allowOverwriteExisting = allowOverwriteExisting
                )
                val toast = buildString {
                    append("Imported ${importSummary.importedCount} photo(s)")
                    if (importSummary.failedDecodeCount > 0) {
                        append(" • ${importSummary.failedDecodeCount} failed")
                    }
                    if (syncSummary != null && syncSummary.uploadedCount > 0) {
                        append(" • ${syncSummary.uploadedCount} synced")
                    }
                }
                _events.emit(UiFeedbackEvent.ShowSnackbar(toast))
                launch { syncDirectoryWithCloudInternal(showFeedback = false) }
            }.onFailure { err ->
                _bulkPhotoImportState.value = BulkPhotoImportUiState.Error(
                    err.message ?: "Bulk photo import failed safely without corrupting records."
                )
            }
        }
    }

    fun retryFailedBulkPhotoImport() {
        val current = _bulkPhotoImportState.value as? BulkPhotoImportUiState.Completed ?: return
        val prevResult = current.importResult
        val failedCandidates = prevResult.failedCandidates
        val hasPendingCloudSync = prevResult.itemResults.any {
            it.status == BulkPhotoItemStatus.IMPORTED_PENDING_SYNC
        }

        if (failedCandidates.isEmpty() && !hasPendingCloudSync) return

        viewModelScope.launch {
            if (failedCandidates.isNotEmpty()) {
                _bulkPhotoImportState.value = BulkPhotoImportUiState.Importing(
                    processed = 0,
                    total = failedCandidates.size
                )
                val retryRun = runCatching {
                    val retryPreview = BulkPhotoPreview(
                        matched = failedCandidates,
                        unmatched = emptyList(),
                        duplicates = emptyList(),
                        invalid = emptyList()
                    )
                    val retryResult = repository.applyBulkPhotoImport(
                        preview = retryPreview,
                        allowOverwriteExisting = true
                    ) { processed, total ->
                        _bulkPhotoImportState.value = BulkPhotoImportUiState.Importing(processed, total)
                    }
                    val syncSummary = syncPendingPhotosInternal(showFeedback = false)
                    val retriedByUri = retryResult.itemResults.associateBy { it.candidate.file.uriString }
                    val mergedItems = prevResult.itemResults.map { oldItem ->
                        retriedByUri[oldItem.candidate.file.uriString] ?: oldItem
                    }
                    val mergedRaw = BulkPhotoImportResult(
                        importedCount = prevResult.importedCount + retryResult.importedCount,
                        skippedExistingCount = prevResult.skippedExistingCount,
                        skippedIdenticalCount = prevResult.skippedIdenticalCount + retryResult.skippedIdenticalCount,
                        failedDecodeCount = retryResult.failedDecodeCount,
                        queuedSyncCount = prevResult.queuedSyncCount + retryResult.queuedSyncCount,
                        itemResults = mergedItems
                    )
                    val enrichedMerged = repository.enrichBulkImportWithSyncResults(mergedRaw)
                    enrichedMerged to syncSummary
                }
                retryRun.onSuccess { (mergedResult, syncSummary) ->
                    _bulkPhotoImportState.value = BulkPhotoImportUiState.Completed(
                        importResult = mergedResult,
                        syncSummary = syncSummary,
                        allowOverwriteExisting = current.allowOverwriteExisting
                    )
                    _events.emit(
                        UiFeedbackEvent.ShowSnackbar(
                            if (mergedResult.failedDecodeCount == 0) {
                                "Retry succeeded for remaining photo(s)"
                            } else {
                                "${mergedResult.failedDecodeCount} photo(s) still failed"
                            }
                        )
                    )
                }.onFailure { err ->
                    _bulkPhotoImportState.value = BulkPhotoImportUiState.Error(
                        err.message ?: "Retry failed."
                    )
                }
            } else {
                // Retry cloud sync only for locally imported pending items
                val syncSummary = syncPendingPhotosInternal(showFeedback = false)
                val enriched = repository.enrichBulkImportWithSyncResults(prevResult)
                _bulkPhotoImportState.value = current.copy(
                    importResult = enriched,
                    syncSummary = syncSummary
                )
                syncSummary?.let {
                    if (it.message.isNotBlank()) {
                        _events.emit(UiFeedbackEvent.ShowSnackbar(it.message))
                    }
                }
            }
        }
    }

    fun dismissBulkPhotoImport() {
        val state = _bulkPhotoImportState.value
        if (state is BulkPhotoImportUiState.Importing) return
        _bulkPhotoImportState.value = BulkPhotoImportUiState.Idle
    }

    fun syncPendingPhotosNow() {
        viewModelScope.launch {
            syncPendingPhotosInternal(showFeedback = true)
        }
    }

    fun recoverPhotosFromSupabase() {
        if (_isPhotoSyncRunning.value) return
        viewModelScope.launch {
            _isPhotoSyncRunning.value = true
            try {
                val summary = repository.recoverPhotosFromSupabase { done, total, detail ->
                    _backgroundSyncProgress.value = CloudSyncProgress(
                        stage = "Downloading Offline Photos",
                        detail = detail,
                        processed = done,
                        total = total
                    )
                }
                _storageStats.value = repository.computeStorageStats()
                _events.emit(UiFeedbackEvent.ShowSnackbar(summary.message))
            } catch (t: Throwable) {
                _events.emit(UiFeedbackEvent.ShowSnackbar("Recovery failed: ${t.message}"))
            } finally {
                _backgroundSyncProgress.value = null
                _isPhotoSyncRunning.value = false
            }
        }
    }

    fun reRunVerifiedExcelSync(overwriteConflicts: Boolean) {
        viewModelScope.launch {
            val report = repository.syncVerifiedExcelRoster(overwriteConflicts = overwriteConflicts)
            _verifiedSyncReport.value = report
            if (report.failedCount == 0) {
                settingsStore.setInitialRosterSeeded(true)
                settingsStore.setVerifiedExcelSyncV2Done(true)
            }
            val msg = if (report.failedCount > 0) {
                report.failed.first().reason
            } else {
                "Verified sync complete: ${report.updatedCount} updated, ${report.newlyAddedCount} added, ${report.conflictCount} conflicts"
            }
            _events.emit(UiFeedbackEvent.ShowSnackbar(msg))
            launch { syncDirectoryWithCloudInternal(showFeedback = false) }
        }
    }

    fun syncDirectoryOnForegroundIfStale(minIntervalMs: Long = 30_000L) {
        if (!repository.isSupabaseConfigured() || _isDirectoryCloudSyncing.value) return
        val now = System.currentTimeMillis()
        if (lastCloudSyncFinishedAt > 0L && (now - lastCloudSyncFinishedAt) < minIntervalMs) return
        viewModelScope.launch {
            val prefs = settingsStore.preferencesFlow.first()
            if (!prefs.hasCompletedInitialCloudPull) {
                runFastFirstInstallSyncPipeline()
            } else if (prefs.autoCloudSyncEnabled) {
                syncDirectoryWithCloudInternal(showFeedback = false)
            }
        }
    }

    fun syncDirectoryWithCloud(showFeedback: Boolean = true) {
        viewModelScope.launch {
            syncDirectoryWithCloudInternal(showFeedback = showFeedback)
        }
    }

    private suspend fun runFastFirstInstallSyncPipeline() {
        if (_isDirectoryCloudSyncing.value) return
        _backgroundSyncProgress.value = CloudSyncProgress(
            stage = "Fast Cloud Sync",
            detail = "Loading directory profiles...",
            processed = 0,
            total = 3
        )
        val outcome = try {
            repository.performFastFirstInstallSync { progress ->
                _backgroundSyncProgress.value = progress
            }
        } catch (_: Throwable) {
            _backgroundSyncProgress.value = null
            syncDirectoryWithCloudInternal(showFeedback = false)
            return
        }

        if (outcome.usedFastEssentialPull) {
            lastCloudSyncFinishedAt = System.currentTimeMillis()
            // Non-blocking background stage: cache missing offline photos progressively
            try {
                _backgroundSyncProgress.value = CloudSyncProgress(
                    stage = "Caching Offline Photos",
                    detail = "Downloading missing employee photos in background...",
                    processed = 0,
                    total = 0
                )
                repository.recoverMissingLocalPhotosFast { done, total, detail ->
                    _backgroundSyncProgress.value = CloudSyncProgress(
                        stage = "Caching Offline Photos",
                        detail = detail,
                        processed = done,
                        total = total
                    )
                }
                _storageStats.value = repository.computeStorageStats()
            } finally {
                _backgroundSyncProgress.value = null
            }
        } else {
            _backgroundSyncProgress.value = null
            if (outcome.needsFullMigrationOrAudit) {
                syncDirectoryWithCloudInternal(showFeedback = false)
            }
        }
    }

    private suspend fun syncDirectoryWithCloudInternal(showFeedback: Boolean): CloudDirectorySyncReport? {
        if (_isDirectoryCloudSyncing.value) {
            pendingResyncRequested = true
            if (showFeedback) pendingResyncFeedback = true
            return null
        }
        _isDirectoryCloudSyncing.value = true
        var lastReport: CloudDirectorySyncReport? = null
        var feedbackForRun = showFeedback
        return try {
            do {
                pendingResyncRequested = false
                pendingResyncFeedback = false
                val prefs = settingsStore.preferencesFlow.first()
                repository.updateOwnerSession(prefs.ownerSession)
                val report = repository.syncDirectoryWithSupabase(
                    isInitialInstallPull = !prefs.hasCompletedInitialCloudPull,
                    onProgress = { progress ->
                        _cloudSyncProgress.value = progress
                        _backgroundSyncProgress.value = progress
                    }
                )
                lastReport = report
                _cloudSyncReport.value = report
                lastCloudSyncFinishedAt = System.currentTimeMillis()
                if (report.schemaHealthy && !report.isOffline && !report.permissionDenied) {
                    settingsStore.setInitialCloudPullDone(true)
                }
                _storageStats.value = repository.computeStorageStats()
                if (feedbackForRun && report.summaryMessage.isNotBlank()) {
                    _events.emit(UiFeedbackEvent.ShowSnackbar(report.summaryMessage))
                }
                feedbackForRun = pendingResyncFeedback
            } while (pendingResyncRequested)
            lastReport
        } catch (t: Throwable) {
            if (feedbackForRun) {
                _events.emit(UiFeedbackEvent.ShowSnackbar("Supabase sync error: ${t.message}"))
            }
            lastReport
        } finally {
            pendingResyncRequested = false
            pendingResyncFeedback = false
            _cloudSyncProgress.value = null
            _backgroundSyncProgress.value = null
            _isDirectoryCloudSyncing.value = false
        }
    }

    fun exportPreSyncBackupToUri(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val file = repository.getLatestPreSyncBackupFile()
                        ?: error("No pre-update ZIP backup file found.")
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                        file.inputStream().use { input -> input.copyTo(out) }
                    } ?: error("Failed to open output stream")
                }
            }
            if (result.isSuccess) {
                _events.emit(UiFeedbackEvent.ShowSnackbar("Pre-update ZIP backup saved"))
            } else {
                _events.emit(UiFeedbackEvent.ShowSnackbar("Could not save backup: ${result.exceptionOrNull()?.message}"))
            }
        }
    }

    private suspend fun syncPendingPhotosInternal(showFeedback: Boolean): PhotoSyncSummary? {
        if (_isPhotoSyncRunning.value) return null
        _isPhotoSyncRunning.value = true
        return try {
            val summary = repository.syncPendingPhotos()
            if (showFeedback && summary.message.isNotBlank()) {
                _events.emit(UiFeedbackEvent.ShowSnackbar(summary.message))
            }
            summary
        } catch (t: Throwable) {
            if (showFeedback) {
                _events.emit(UiFeedbackEvent.ShowSnackbar("Photo sync failed: ${t.message}"))
            }
            null
        } finally {
            _isPhotoSyncRunning.value = false
        }
    }

    private fun queryUriDisplayMeta(cr: ContentResolver, uri: Uri): SelectedPhotoFile? {
        var displayName: String? = null
        var sizeBytes = -1L
        runCatching {
            cr.query(
                uri,
                arrayOf(
                    OpenableColumns.DISPLAY_NAME,
                    OpenableColumns.SIZE,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    if (displayName.isNullOrBlank()) {
                        val docNameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        if (docNameIdx >= 0 && !cursor.isNull(docNameIdx)) {
                            displayName = cursor.getString(docNameIdx)
                        }
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        val resolvedName = displayName?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: return null
        val mimeType = runCatching { cr.getType(uri) }.getOrNull()
        return SelectedPhotoFile(
            uriString = uri.toString(),
            displayName = resolvedName,
            mimeType = mimeType,
            sizeBytes = sizeBytes
        )
    }

    private fun collectFilesFromSafTree(
        cr: ContentResolver,
        treeUri: Uri,
        maxDepth: Int = 6,
        maxFiles: Int = 2000
    ): List<SelectedPhotoFile> {
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val queue = ArrayDeque<Pair<String, Int>>()
        val visitedDirs = HashSet<String>()
        val collected = mutableListOf<SelectedPhotoFile>()

        queue.addLast(rootDocId to 0)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )

        while (queue.isNotEmpty() && collected.size < maxFiles) {
            val (folderId, depth) = queue.removeFirst()
            if (!visitedDirs.add(folderId)) continue
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderId)
            runCatching {
                cr.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                    while (cursor.moveToNext() && collected.size < maxFiles) {
                        val docId = if (idCol >= 0) cursor.getString(idCol) else null
                        val name = if (nameCol >= 0) cursor.getString(nameCol) else null
                        val mime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                        val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else -1L
                        if (docId.isNullOrBlank() || name.isNullOrBlank()) continue
                        if (name.startsWith(".")) continue

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < maxDepth) {
                                queue.addLast(docId to (depth + 1))
                            }
                        } else {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            collected.add(
                                SelectedPhotoFile(
                                    uriString = docUri.toString(),
                                    displayName = name,
                                    mimeType = mime,
                                    sizeBytes = size
                                )
                            )
                        }
                    }
                }
            }
        }
        return collected
    }
}
