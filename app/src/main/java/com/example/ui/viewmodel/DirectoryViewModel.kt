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
import com.example.data.model.CloudSyncStatus
import com.example.data.model.Department
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.model.PendingEmployeeSyncEntity
import com.example.data.model.PendingPhotoSyncEntity
import com.example.data.model.PhotoSyncStatus
import com.example.data.model.SectionProfileEntity
import com.example.data.model.SectionSlot
import com.example.data.model.StatusHistoryEntity
import com.example.data.remote.OwnerAuthResult
import com.example.data.remote.RealtimeConnectionState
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
import com.example.data.repository.ExcelImportPreviewData
import com.example.data.repository.ExcelImportReport
import com.example.data.repository.ExcelImportRowDraft
import com.example.data.repository.ExcelWorkbookCodec
import com.example.data.repository.ImportExecutionResult
import com.example.data.repository.PhotoSyncSummary
import com.example.data.repository.RealtimeApplyOutcome
import com.example.data.repository.SearchMatcher
import com.example.data.repository.SelectedPhotoFile
import com.example.data.repository.StorageCacheStats
import com.example.data.repository.UpdateEmployeeResult
import com.example.data.repository.VerifiedRosterSyncReport
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    val recentlyViewedEmployees: List<EmployeeEntity> = emptyList(),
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
    val selectedDepartmentFilter: String? = null,
    val isManagementMode: Boolean = false,
    val lastBackupTimestamp: Long = 0L,
    val lastCloudSyncTimestamp: Long = 0L,
    val backupReminderDays: Int = 7,
    val isBackupOverdue: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val pendingPhotoSyncCount: Int = 0,
    val failedPhotoSyncCount: Int = 0,
    val pendingEmployeeSyncCount: Int = 0,
    val failedEmployeeSyncCount: Int = 0,
    val cloudSyncStatus: CloudSyncStatus = CloudSyncStatus.SYNCED,
    val lastSyncErrorMessage: String? = null,
    val syncPendingEmployeeIds: Set<String> = emptySet(),
    val syncFailedEmployeeIds: Set<String> = emptySet(),
    val realtimeConnectionState: RealtimeConnectionState = RealtimeConnectionState.DISCONNECTED,
    val isPhotoSyncRunning: Boolean = false,
    val isDirectoryCloudSyncing: Boolean = false,
    val isSupabaseConfigured: Boolean = false,
    val isOwnerSignedIn: Boolean = false,
    val isAdminLoginRevealed: Boolean = false,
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
    data class EmployeeSaved(
        val savedId: String,
        val renamedFromId: String? = null,
        val isNewEmployee: Boolean = false,
        val department: String = ""
    ) : UiFeedbackEvent()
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

sealed interface ExcelImportUiState {
    data object Idle : ExcelImportUiState
    data class Parsing(val fileName: String) : ExcelImportUiState
    data class Preview(val data: ExcelImportPreviewData) : ExcelImportUiState
    data class Importing(val fileName: String, val validCount: Int) : ExcelImportUiState
    data class Completed(val report: ExcelImportReport) : ExcelImportUiState
    data class Error(val message: String) : ExcelImportUiState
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

    private val recentViewedPrefs = application.getSharedPreferences("sab_recent_views", Context.MODE_PRIVATE)
    private val _recentViewedIds = MutableStateFlow(
        recentViewedPrefs.getString("employee_ids", "").orEmpty().split("|").filter { it.isNotBlank() }
    )

    private val _searchQuery = MutableStateFlow("")
    private val _searchResetVersion = MutableStateFlow(0)
    private val _selectedStatusFilter = MutableStateFlow<EmploymentStatus?>(null)
    private val _selectedDesignationFilter = MutableStateFlow<String?>(null)
    private val _selectedDepartmentFilter = MutableStateFlow<String?>(null)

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

    private val _excelImportState = MutableStateFlow<ExcelImportUiState>(ExcelImportUiState.Idle)
    val excelImportState: StateFlow<ExcelImportUiState> = _excelImportState.asStateFlow()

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
    private val _lastSyncErrorMessage = MutableStateFlow<String?>(null)
    private val _isAdminLoginRevealed = MutableStateFlow(false)

    @Volatile
    private var pendingResyncRequested = false

    @Volatile
    private var pendingResyncFeedback = false

    @Volatile
    private var lastCloudSyncFinishedAt = 0L

    private var connectivityCallback: ConnectivityManager.NetworkCallback? = null
    private var realtimeFollowUpJob: Job? = null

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
        val storageStats: StorageCacheStats,
        val realtimeConnectionState: RealtimeConnectionState,
        val lastSyncErrorMessage: String?,
        val isAdminLoginRevealed: Boolean
    )

    private val realtimeAndErrorFlow = combine(
        repository.realtimeConnectionState,
        _lastSyncErrorMessage,
        _isAdminLoginRevealed
    ) { rtState, lastErr, revealed ->
        Triple(rtState, lastErr, revealed)
    }

    private val backgroundTelemetryFlow = combine(
        _backgroundSyncProgress,
        _storageStats,
        realtimeAndErrorFlow
    ) { bgProgress, stats, rtTriple ->
        Triple(bgProgress, stats, rtTriple)
    }

    private val syncStatusFlow = combine(
        repository.pendingPhotoSyncs,
        _isPhotoSyncRunning,
        repository.pendingEmployeeSyncs,
        _isDirectoryCloudSyncing,
        backgroundTelemetryFlow
    ) { pendingPhotos, photoRunning, pendingEmployees, dirSyncing, (bgProgress, stats, rtTriple) ->
        SyncStatusSnapshot(
            pendingPhotos = pendingPhotos,
            isPhotoSyncRunning = photoRunning,
            pendingEmployees = pendingEmployees,
            isDirectorySyncing = dirSyncing,
            backgroundSyncProgress = bgProgress,
            storageStats = stats,
            realtimeConnectionState = rtTriple.first,
            lastSyncErrorMessage = rtTriple.second,
            isAdminLoginRevealed = rtTriple.third
        )
    }

    private data class FilterCriteria(
        val query: String,
        val resetVersion: Int,
        val statusFilter: EmploymentStatus?,
        val designationFilter: String?,
        val departmentFilter: String?
    )

    private val filterFlow = combine(
        _searchQuery,
        _searchResetVersion,
        _selectedStatusFilter,
        _selectedDesignationFilter,
        _selectedDepartmentFilter
    ) { query, resetVersion, statusFilter, designationFilter, departmentFilter ->
        FilterCriteria(query, resetVersion, statusFilter, designationFilter, departmentFilter)
    }

    private val employeeFlowCache = ConcurrentHashMap<String, StateFlow<EmployeeEntity?>>()
    private val historyFlowCache = ConcurrentHashMap<String, StateFlow<List<StatusHistoryEntity>>>()

    private val sectionAndHistoryFlow = combine(
        repository.sectionProfiles,
        repository.recentStatusChanges,
        _recentViewedIds
    ) { sections, recentHistory, recentViewedIds ->
        Triple(sections, recentHistory, recentViewedIds)
    }

    val uiState: StateFlow<DirectoryUiState> = combine(
        repository.allEmployees,
        filterFlow,
        settingsStore.preferencesFlow,
        syncStatusFlow,
        sectionAndHistoryFlow
    ) { employees, filters, prefs, syncSnap, (sections, recentHistory, recentViewedIds) ->
        buildUiState(
            employees = employees,
            query = filters.query,
            searchResetVersion = filters.resetVersion,
            statusFilter = filters.statusFilter,
            designationFilter = filters.designationFilter,
            departmentFilter = filters.departmentFilter,
            prefs = prefs,
            syncSnapshot = syncSnap,
            sectionProfiles = sections,
            recentStatusChanges = recentHistory,
            recentViewedIds = recentViewedIds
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
            settingsStore.preferencesFlow
                .distinctUntilChanged { a, b -> a.autoCloudSyncEnabled == b.autoCloudSyncEnabled }
                .collect { prefs ->
                    if (repository.isSupabaseConfigured() && prefs.autoCloudSyncEnabled) {
                        repository.startRealtime()
                    } else {
                        repository.stopRealtime()
                    }
                }
        }
        viewModelScope.launch {
            repository.realtimeEvents.collect { event ->
                val prefs = settingsStore.preferencesFlow.first()
                if (!prefs.autoCloudSyncEnabled) return@collect
                when (repository.applyRealtimeEvent(event)) {
                    RealtimeApplyOutcome.APPLIED_UPSERT -> {
                        val remoteUrl = (event.record["photo_url"] as? String)
                            ?: (event.record["remote_photo_url"] as? String)
                        if (!remoteUrl.isNullOrBlank()) {
                            scheduleRealtimeFollowUpSync(pullFull = false)
                        }
                    }
                    RealtimeApplyOutcome.NEEDS_FULL_SYNC -> {
                        scheduleRealtimeFollowUpSync(pullFull = true)
                    }
                    RealtimeApplyOutcome.APPLIED_DELETE,
                    RealtimeApplyOutcome.IGNORED_ECHO,
                    RealtimeApplyOutcome.IGNORED_PENDING_LOCAL,
                    RealtimeApplyOutcome.NO_OP -> Unit
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(30_000L)
                if (!repository.isSupabaseConfigured() || _isDirectoryCloudSyncing.value || _isPhotoSyncRunning.value) {
                    continue
                }
                val prefs = settingsStore.preferencesFlow.first()
                if (!prefs.autoCloudSyncEnabled) continue
                val hasEmployeeQueue = repository.pendingEmployeeSyncs.first().isNotEmpty()
                val hasPhotoQueue = repository.pendingPhotoSyncs.first().isNotEmpty()
                if ((hasEmployeeQueue || hasPhotoQueue) && prefs.ownerSession != null) {
                    syncDirectoryWithCloudInternal(showFeedback = false)
                }
            }
        }
        viewModelScope.launch {
            repository.ensureDefaultSectionSlots()
            val prefs = settingsStore.preferencesFlow.first()
            repository.updateOwnerSession(prefs.ownerSession)

            // Pull the cloud roster before the optional local seed reconciliation so
            // a fresh install can display the remote directory as soon as it arrives.
            val performedInitialCloudPull = repository.isSupabaseConfigured() &&
                !prefs.hasCompletedInitialCloudPull
            if (performedInitialCloudPull) {
                runFastFirstInstallSyncPipeline()
                // Cloud leadership profiles are now local; materialize them in Management.
                repository.ensureDefaultSectionSlots()
            }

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
                if (!performedInitialCloudPull && prefs.autoCloudSyncEnabled) {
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

    private fun scheduleRealtimeFollowUpSync(pullFull: Boolean) {
        realtimeFollowUpJob?.cancel()
        realtimeFollowUpJob = viewModelScope.launch {
            delay(700L)
            if (!repository.isSupabaseConfigured()) return@launch
            if (pullFull) {
                syncDirectoryWithCloudInternal(showFeedback = false)
            } else {
                runCatching {
                    repository.recoverMissingLocalPhotosFast()
                    _storageStats.value = repository.computeStorageStats()
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        realtimeFollowUpJob?.cancel()
        repository.stopRealtime()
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

    fun recordEmployeeViewed(employeeId: String) {
        val normalized = employeeId.trim()
        if (normalized.isBlank()) return
        val updated = (listOf(normalized) + _recentViewedIds.value.filterNot { it == normalized }).take(8)
        _recentViewedIds.value = updated
        recentViewedPrefs.edit().putString("employee_ids", updated.joinToString("|")).apply()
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
            if (!requireAdminAuthorized()) return@launch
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
                launch { syncDirectoryWithCloudInternal(showFeedback = false) }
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
        departmentFilter: String?,
        prefs: AppPreferences,
        syncSnapshot: SyncStatusSnapshot,
        sectionProfiles: List<SectionProfileEntity>,
        recentStatusChanges: List<StatusHistoryEntity>,
        recentViewedIds: List<String>
    ): DirectoryUiState {
        val pendingSyncs = syncSnapshot.pendingPhotos
        val filtered = SearchMatcher.filterAndSort(
            employees = employees,
            query = query,
            statusFilter = statusFilter,
            designationFilter = designationFilter,
            departmentFilter = departmentFilter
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

        val byCanonicalDept = employees.groupBy { Department.fromStorageOrAlias(it.department) }
        val departmentGroups = Department.entries.map { dept ->
            val list = byCanonicalDept[dept].orEmpty()
            DepartmentStat(
                department = dept.displayName,
                count = list.size,
                activeCount = list.count { it.status == EmploymentStatus.ACTIVE }
            )
        }

        val designations = designationGroups.map { it.designation }.sorted()

        val now = System.currentTimeMillis()
        val millisPerDay = 24L * 60L * 60L * 1000L
        val overdue = employees.isNotEmpty() && prefs.backupReminderDays > 0 && (
            prefs.lastBackupTimestamp == 0L ||
                (now - prefs.lastBackupTimestamp) > prefs.backupReminderDays * millisPerDay
            )

        val failedPhotoCount = pendingSyncs.count { it.attemptCount > 0 || !it.lastError.isNullOrBlank() } +
            employees.count { it.photoSyncStatus == PhotoSyncStatus.FAILED && pendingSyncs.none { q -> q.employeeId == it.employeeId } }

        val failedEmpSyncCount = syncSnapshot.pendingEmployees.count {
            it.attemptCount > 0 || !it.lastError.isNullOrBlank()
        }

        val pendingEmpIds = (
            syncSnapshot.pendingEmployees.map { it.employeeId } +
                pendingSyncs.map { it.employeeId }
            ).toSet()

        val failedEmpIds = (
            syncSnapshot.pendingEmployees
                .filter { it.attemptCount > 0 || !it.lastError.isNullOrBlank() }
                .map { it.employeeId } +
                pendingSyncs
                    .filter { it.attemptCount > 0 || !it.lastError.isNullOrBlank() }
                    .map { it.employeeId } +
                employees.filter { it.photoSyncStatus == PhotoSyncStatus.FAILED }.map { it.employeeId }
            ).toSet()

        val hasSectionPending = sectionProfiles.any { it.pendingSync }
        val isSyncingNow = syncSnapshot.isDirectorySyncing ||
            syncSnapshot.isPhotoSyncRunning ||
            syncSnapshot.backgroundSyncProgress != null

        val computedCloudStatus = when {
            isSyncingNow -> CloudSyncStatus.SYNCING
            failedEmpSyncCount > 0 || failedPhotoCount > 0 || !syncSnapshot.lastSyncErrorMessage.isNullOrBlank() ->
                CloudSyncStatus.FAILED
            syncSnapshot.pendingEmployees.isNotEmpty() || pendingSyncs.isNotEmpty() || hasSectionPending ->
                CloudSyncStatus.PENDING
            else -> CloudSyncStatus.SYNCED
        }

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
            recentlyViewedEmployees = recentViewedIds.mapNotNull { id -> employees.firstOrNull { it.employeeId == id } },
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
            selectedDepartmentFilter = departmentFilter,
            isManagementMode = prefs.isManagementModeEnabled && prefs.ownerSession != null,
            lastBackupTimestamp = prefs.lastBackupTimestamp,
            lastCloudSyncTimestamp = prefs.lastCloudSyncTimestamp,
            backupReminderDays = prefs.backupReminderDays,
            isBackupOverdue = overdue,
            themeMode = prefs.themeMode,
            pendingPhotoSyncCount = pendingSyncs.size,
            failedPhotoSyncCount = failedPhotoCount,
            pendingEmployeeSyncCount = syncSnapshot.pendingEmployees.size,
            failedEmployeeSyncCount = failedEmpSyncCount,
            cloudSyncStatus = computedCloudStatus,
            lastSyncErrorMessage = syncSnapshot.lastSyncErrorMessage,
            syncPendingEmployeeIds = pendingEmpIds,
            syncFailedEmployeeIds = failedEmpIds,
            realtimeConnectionState = syncSnapshot.realtimeConnectionState,
            isPhotoSyncRunning = syncSnapshot.isPhotoSyncRunning,
            isDirectoryCloudSyncing = syncSnapshot.isDirectorySyncing,
            isSupabaseConfigured = repository.isSupabaseConfigured(),
            isOwnerSignedIn = prefs.ownerSession != null,
            isAdminLoginRevealed = syncSnapshot.isAdminLoginRevealed,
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

    fun setDepartmentFilter(department: String?) {
        _selectedDepartmentFilter.value = department?.takeIf { it.isNotBlank() }?.let {
            Department.fromStorageOrAlias(it).displayName
        }
    }

    fun clearAllFilters() {
        _searchQuery.value = ""
        _searchResetVersion.value = _searchResetVersion.value + 1
        _selectedStatusFilter.value = null
        _selectedDesignationFilter.value = null
        _selectedDepartmentFilter.value = null
    }

    private suspend fun requireAdminAuthorized(): Boolean {
        val state = uiState.value
        val authorized = state.isOwnerSignedIn && state.isManagementMode
        if (!authorized) {
            _events.emit(UiFeedbackEvent.ShowSnackbar("Owner sign-in required for editing and admin tools."))
        }
        return authorized
    }

    fun onAppTitleTapped() {
        val now = System.currentTimeMillis()
        if (now - lastTitleTapTime > 2_500L) {
            titleTapCount = 0
        }
        lastTitleTapTime = now
        titleTapCount++

        val currentMode = uiState.value.isManagementMode
        val signedIn = uiState.value.isOwnerSignedIn
        val alreadyRevealed = uiState.value.isAdminLoginRevealed
        if (titleTapCount in 4..6) {
            val remaining = 7 - titleTapCount
            val action = when {
                currentMode -> "lock editing"
                signedIn -> "unlock editing"
                alreadyRevealed -> "open Admin Login"
                else -> "enable Admin Login"
            }
            viewModelScope.launch {
                _events.emit(UiFeedbackEvent.ShowSnackbar("$remaining more tap(s) to $action"))
            }
        } else if (titleTapCount >= 7) {
            titleTapCount = 0
            if (currentMode) {
                setManagementMode(false)
            } else if (signedIn) {
                setManagementMode(true)
            } else {
                _isAdminLoginRevealed.value = true
                viewModelScope.launch {
                    _events.emit(UiFeedbackEvent.ShowSnackbar("Admin Login enabled"))
                }
                requestOwnerSignIn("Sign in with your Supabase Owner account to unlock Management Mode.")
            }
        }
    }

    fun setManagementMode(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && !uiState.value.isOwnerSignedIn) {
                _isAdminLoginRevealed.value = true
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
        _isAdminLoginRevealed.value = true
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
                    _isAdminLoginRevealed.value = true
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
            _isAdminLoginRevealed.value = false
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
            if (!requireAdminAuthorized()) return@launch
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
        teamName: String,
        reportingPersonName: String,
        joiningDate: String,
        contactNumber: String,
        remarks: String,
        needsVerification: Boolean,
        pendingPhotoUri: Uri?,
        customFieldsJson: String = "{}"
    ) {
        viewModelScope.launch {
            if (!requireAdminAuthorized()) return@launch
            val normalizedDepartment = Department.fromStorageOrAlias(department).displayName
            val entity = EmployeeEntity(
                employeeId = employeeId.trim(),
                fullName = fullName.trim(),
                designation = designation.trim(),
                department = normalizedDepartment,
                teamName = teamName.trim(),
                reportingPersonName = reportingPersonName.trim(),
                customFieldsJson = customFieldsJson,
                photoPath = null,
                joiningDate = joiningDate.trim(),
                contactNumber = contactNumber.trim(),
                remarks = remarks.trim(),
                status = EmploymentStatus.ACTIVE,
                needsVerification = needsVerification
            )

            when (val result = repository.addEmployee(entity, pendingPhotoUri)) {
                is AddEmployeeResult.Success -> {
                    _events.emit(
                        UiFeedbackEvent.EmployeeSaved(
                            savedId = entity.employeeId,
                            isNewEmployee = true,
                            department = normalizedDepartment
                        )
                    )
                    _events.emit(
                        UiFeedbackEvent.ShowSnackbar(
                            "Added ID ${entity.employeeId} (${entity.fullName}) to $normalizedDepartment"
                        )
                    )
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
        teamName: String,
        reportingPersonName: String,
        joiningDate: String,
        contactNumber: String,
        remarks: String,
        status: EmploymentStatus,
        leavingDate: String?,
        departureRemarks: String?,
        needsVerification: Boolean,
        pendingPhotoUri: Uri?,
        removeExistingPhoto: Boolean,
        customFieldsJson: String = existing.customFieldsJson
    ) {
        viewModelScope.launch {
            if (!requireAdminAuthorized()) return@launch
            val normalizedDepartment = Department.fromStorageOrAlias(department).displayName
            val result = repository.updateEmployee(
                original = existing,
                updated = existing.copy(
                    employeeId = employeeId.trim(),
                    fullName = fullName.trim(),
                    designation = designation.trim(),
                    department = normalizedDepartment,
                    teamName = teamName.trim(),
                    reportingPersonName = reportingPersonName.trim(),
                    customFieldsJson = customFieldsJson,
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
                            renamedFromId = renamedFrom,
                            isNewEmployee = false,
                            department = normalizedDepartment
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
            if (!requireAdminAuthorized()) return@launch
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
            if (!requireAdminAuthorized()) return@launch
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
            if (!requireAdminAuthorized()) return@launch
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
            if (!requireAdminAuthorized()) return@launch
            repository.deleteEmployee(employee.employeeId)
            _events.emit(UiFeedbackEvent.ShowSnackbar("Deleted ${employee.fullName} (${employee.employeeId})"))
            launch { syncDirectoryWithCloudInternal(showFeedback = false) }
        }
    }

    fun deleteAllEmployees() {
        viewModelScope.launch {
            if (!requireAdminAuthorized()) return@launch
            repository.deleteAllEmployees()
            _events.emit(UiFeedbackEvent.ShowSnackbar("All employee records cleared"))
        }
    }

    fun exportZipToUri(uri: Uri) {
        viewModelScope.launch {
            if (!requireAdminAuthorized()) return@launch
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
            if (!requireAdminAuthorized()) return@launch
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
            if (!requireAdminAuthorized()) return@launch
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
            if (!requireAdminAuthorized()) return@launch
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
            if (!requireAdminAuthorized()) return@launch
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
            if (!requireAdminAuthorized()) return@launch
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

    // ---- Excel (.xlsx / .xls) Bulk Employee Import & Template ----

    fun exportExcelTemplateToUri(uri: Uri) {
        viewModelScope.launch {
            if (!requireAdminAuthorized()) return@launch
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = ExcelWorkbookCodec.generateSampleTemplateXlsxBytes()
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                    } ?: error("Could not open destination file")
                }
            }
            if (result.isSuccess) {
                _events.emit(UiFeedbackEvent.ShowSnackbar("Sample Excel template (.xlsx) saved"))
            } else {
                _events.emit(UiFeedbackEvent.ShowSnackbar("Template export failed: ${result.exceptionOrNull()?.message}"))
            }
        }
    }

    fun prepareExcelImportFromUri(uri: Uri) {
        viewModelScope.launch {
            if (!requireAdminAuthorized()) return@launch
            val fileName = withContext(Dispatchers.IO) {
                queryUriDisplayMeta(getApplication<Application>().contentResolver, uri)?.displayName
                    ?: uri.lastPathSegment?.substringAfterLast('/')
                    ?: "employees.xlsx"
            }
            _excelImportState.value = ExcelImportUiState.Parsing(fileName)

            val parsedResult = withContext(Dispatchers.IO) {
                runCatching {
                    val existingIds = uiState.value.allEmployees.map { it.employeeId }.toSet()
                    val cr = getApplication<Application>().contentResolver
                    val raw = cr.openInputStream(uri)?.use { input ->
                        ExcelWorkbookCodec.parseExcelInputStream(input, fileName)
                    } ?: error("Could not read selected Excel file.")
                    ExcelWorkbookCodec.buildPreviewFromRaw(
                        raw = raw,
                        fileName = fileName,
                        existingEmployeeIds = existingIds,
                        forcedDepartment = ExcelWorkbookCodec.suggestedDepartmentForFileName(fileName)
                    )
                }
            }

            parsedResult.onSuccess { preview ->
                if (preview.rows.isEmpty()) {
                    _excelImportState.value = ExcelImportUiState.Error(
                        "No employee rows were found inside '$fileName'. Ensure columns are: Employee ID, Name, Phone Number, Designation, Joining Date, Department."
                    )
                } else {
                    _excelImportState.value = ExcelImportUiState.Preview(preview)
                }
            }.onFailure { err ->
                _excelImportState.value = ExcelImportUiState.Error(
                    err.message ?: "Could not read Excel file '$fileName'. Ensure it is a valid .xlsx or .xls file."
                )
            }
        }
    }

    fun updateExcelImportRow(rowNumber: Int, updated: ExcelImportRowDraft) {
        val current = _excelImportState.value as? ExcelImportUiState.Preview ?: return
        val existingIds = uiState.value.allEmployees.map { it.employeeId }.toSet()
        val updatedRows = current.data.rows.map { row ->
            if (row.rowNumber == rowNumber) updated else row
        }
        val revalidated = ExcelWorkbookCodec.revalidateDrafts(updatedRows, existingIds)
        _excelImportState.value = ExcelImportUiState.Preview(
            current.data.copy(rows = revalidated)
        )
    }

    fun removeExcelImportRow(rowNumber: Int) {
        val current = _excelImportState.value as? ExcelImportUiState.Preview ?: return
        val existingIds = uiState.value.allEmployees.map { it.employeeId }.toSet()
        val remaining = current.data.rows.filterNot { it.rowNumber == rowNumber }
        val revalidated = ExcelWorkbookCodec.revalidateDrafts(remaining, existingIds)
        _excelImportState.value = ExcelImportUiState.Preview(
            current.data.copy(rows = revalidated)
        )
    }

    fun confirmExcelImport() {
        val current = _excelImportState.value as? ExcelImportUiState.Preview ?: return
        val preview = current.data
        val validRows = preview.validRows
        if (validRows.isEmpty()) {
            _excelImportState.value = ExcelImportUiState.Error("No valid employee rows are ready to import. Fix highlighted errors first.")
            return
        }

        viewModelScope.launch {
            if (!requireAdminAuthorized()) return@launch
            _excelImportState.value = ExcelImportUiState.Importing(
                fileName = preview.fileName,
                validCount = validRows.size
            )
            val entities = withContext(Dispatchers.Default) {
                ExcelWorkbookCodec.toEmployeeEntities(validRows)
            }
            when (val exec = repository.importExcelEmployees(entities)) {
                is ImportExecutionResult.Success -> {
                    val deptCounts = validRows
                        .mapNotNull { it.resolvedDepartment }
                        .groupingBy { it }
                        .eachCount()
                    val summary = exec.summary
                    val report = ExcelImportReport(
                        fileName = preview.fileName,
                        totalFileRows = preview.totalCount,
                        importedCount = summary.importedCount,
                        skippedDuplicateCount = preview.duplicateCount + summary.skippedDuplicateCount,
                        skippedErrorCount = preview.errorCount,
                        departmentCounts = deptCounts,
                        importedIds = entities.map { it.employeeId },
                        message = "Imported ${summary.importedCount} employee(s) cleanly and queued for Supabase cloud sync."
                    )
                    _excelImportState.value = ExcelImportUiState.Completed(report)
                    _events.emit(UiFeedbackEvent.ShowSnackbar("Excel import complete: ${summary.importedCount} added"))
                    launch { syncDirectoryWithCloudInternal(showFeedback = false) }
                }
                is ImportExecutionResult.Failure -> {
                    _excelImportState.value = ExcelImportUiState.Error(exec.message)
                }
            }
        }
    }

    fun dismissExcelImport() {
        val state = _excelImportState.value
        if (state is ExcelImportUiState.Parsing || state is ExcelImportUiState.Importing) return
        _excelImportState.value = ExcelImportUiState.Idle
    }

    // ---- Bulk Employee Photo Import & Cloud Sync ----

    fun prepareBulkPhotoImportFromUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            if (!requireAdminAuthorized()) return@launch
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
            if (!requireAdminAuthorized()) return@launch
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
            if (!requireAdminAuthorized()) return@launch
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
            if (!requireAdminAuthorized()) return@launch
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
            if (!requireAdminAuthorized()) return@launch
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
            // Do not hold up first-launch UI for photo downloads. Employee records are
            // already in Room; cache photos independently while the user can browse.
            viewModelScope.launch(Dispatchers.IO) {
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
                _lastSyncErrorMessage.value = when {
                    report.errorMessage != null -> report.errorMessage
                    report.failedDetails.isNotEmpty() -> report.failedDetails.first()
                    report.isFullySynced -> null
                    else -> null
                }
                _storageStats.value = repository.computeStorageStats()
                if (feedbackForRun && report.summaryMessage.isNotBlank()) {
                    _events.emit(UiFeedbackEvent.ShowSnackbar(report.summaryMessage))
                }
                feedbackForRun = pendingResyncFeedback
            } while (pendingResyncRequested)
            lastReport
        } catch (t: Throwable) {
            _lastSyncErrorMessage.value = t.message ?: "Supabase sync error"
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
            _lastSyncErrorMessage.value = if (summary.failedCount > 0) summary.message else null
            if (showFeedback && summary.message.isNotBlank()) {
                _events.emit(UiFeedbackEvent.ShowSnackbar(summary.message))
            }
            summary
        } catch (t: Throwable) {
            _lastSyncErrorMessage.value = t.message ?: "Photo sync failed"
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
