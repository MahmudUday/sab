package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.AppPreferences
import com.example.data.local.InitialEmployeeSeed
import com.example.data.local.SettingsDataStore
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.repository.AddEmployeeResult
import com.example.data.repository.BackupSerializer
import com.example.data.repository.EmployeeRepository
import com.example.data.repository.ImportSummary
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DesignationStat(
    val designation: String,
    val count: Int,
    val activeCount: Int
)

data class DirectoryUiState(
    val allEmployees: List<EmployeeEntity> = emptyList(),
    val filteredEmployees: List<EmployeeEntity> = emptyList(),
    val formerEmployees: List<EmployeeEntity> = emptyList(),
    val recentlyAddedEmployees: List<EmployeeEntity> = emptyList(),
    val verificationFlaggedEmployees: List<EmployeeEntity> = emptyList(),
    val totalCount: Int = 0,
    val activeCount: Int = 0,
    val resignedCount: Int = 0,
    val terminatedCount: Int = 0,
    val designationStats: List<DesignationStat> = emptyList(),
    val availableDesignations: List<String> = emptyList(),
    val searchQuery: String = "",
    val selectedStatusFilter: EmploymentStatus? = null,
    val selectedDesignationFilter: String? = null,
    val isManagementMode: Boolean = false,
    val lastBackupTimestamp: Long = 0L,
    val backupReminderDays: Int = 7,
    val isBackupOverdue: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val isLoading: Boolean = true
)

sealed class UiFeedbackEvent {
    data class ShowSnackbar(val message: String) : UiFeedbackEvent()
    data class AddFormError(val message: String) : UiFeedbackEvent()
    data object EmployeeSaved : UiFeedbackEvent()
}

class DirectoryViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val repository = EmployeeRepository(application, database.employeeDao())
    private val settingsStore = SettingsDataStore(application)

    private val _searchQuery = MutableStateFlow("")
    private val _selectedStatusFilter = MutableStateFlow<EmploymentStatus?>(null)
    private val _selectedDesignationFilter = MutableStateFlow<String?>(null)

    private val _events = MutableSharedFlow<UiFeedbackEvent>()
    val events: SharedFlow<UiFeedbackEvent> = _events.asSharedFlow()

    // 7-tap hidden gesture tracker on app title
    private var titleTapCount = 0
    private var lastTitleTapTime = 0L

    private val _importPreviewState = MutableStateFlow<ImportPreview?>(null)
    val importPreviewState: StateFlow<ImportPreview?> = _importPreviewState.asStateFlow()

    data class ImportPreview(
        val formatLabel: String,
        val candidates: List<EmployeeEntity>,
        val duplicateCount: Int
    )

    val uiState: StateFlow<DirectoryUiState> = combine(
        repository.allEmployees,
        _searchQuery,
        _selectedStatusFilter,
        _selectedDesignationFilter,
        settingsStore.preferencesFlow
    ) { employees, query, statusFilter, designationFilter, prefs ->
        buildUiState(employees, query, statusFilter, designationFilter, prefs)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DirectoryUiState()
    )

    init {
        viewModelScope.launch {
            val prefs = settingsStore.preferencesFlow.first()
            if (!prefs.hasSeededInitialRoster) {
                repository.importEmployees(
                    candidates = InitialEmployeeSeed.createInitialEntities(),
                    replaceExistingDatabase = false
                )
                settingsStore.setInitialRosterSeeded(true)
            }
        }
    }

    fun observeEmployee(employeeId: String): StateFlow<EmployeeEntity?> {
        return repository.observeEmployee(employeeId).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = uiState.value.allEmployees.firstOrNull { it.employeeId == employeeId }
        )
    }

    private fun buildUiState(
        employees: List<EmployeeEntity>,
        query: String,
        statusFilter: EmploymentStatus?,
        designationFilter: String?,
        prefs: AppPreferences
    ): DirectoryUiState {
        val trimmedQuery = query.trim().lowercase()
        val filtered = employees.filter { emp ->
            val matchesQuery = if (trimmedQuery.isEmpty()) {
                true
            } else {
                emp.employeeId.lowercase().contains(trimmedQuery) ||
                    emp.fullName.lowercase().contains(trimmedQuery) ||
                    emp.designation.lowercase().contains(trimmedQuery) ||
                    emp.department.lowercase().contains(trimmedQuery)
            }
            val matchesStatus = statusFilter == null || emp.status == statusFilter
            val matchesDesignation = designationFilter == null ||
                emp.designation.equals(designationFilter, ignoreCase = true)
            matchesQuery && matchesStatus && matchesDesignation
        }.sortedWith(
            compareBy<EmployeeEntity> {
                when (it.status) {
                    EmploymentStatus.ACTIVE -> 0
                    EmploymentStatus.RESIGNED -> 1
                    EmploymentStatus.TERMINATED -> 2
                }
            }
                .thenBy { it.employeeId.trim().toIntOrNull() ?: Int.MAX_VALUE }
                .thenBy { it.employeeId.lowercase() }
        )

        val former = employees
            .filter { it.status == EmploymentStatus.RESIGNED || it.status == EmploymentStatus.TERMINATED }
            .sortedByDescending { it.updatedAt }

        val recent = employees.sortedByDescending { it.createdAt }.take(5)
        val flagged = employees.filter { it.needsVerification }

        val activeCount = employees.count { it.status == EmploymentStatus.ACTIVE }
        val resignedCount = employees.count { it.status == EmploymentStatus.RESIGNED }
        val terminatedCount = employees.count { it.status == EmploymentStatus.TERMINATED }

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

        val designations = designationGroups.map { it.designation }.sorted()

        val now = System.currentTimeMillis()
        val millisPerDay = 24L * 60L * 60L * 1000L
        val overdue = employees.isNotEmpty() && prefs.backupReminderDays > 0 && (
            prefs.lastBackupTimestamp == 0L ||
                (now - prefs.lastBackupTimestamp) > prefs.backupReminderDays * millisPerDay
            )

        return DirectoryUiState(
            allEmployees = employees,
            filteredEmployees = filtered,
            formerEmployees = former,
            recentlyAddedEmployees = recent,
            verificationFlaggedEmployees = flagged,
            totalCount = employees.size,
            activeCount = activeCount,
            resignedCount = resignedCount,
            terminatedCount = terminatedCount,
            designationStats = designationGroups,
            availableDesignations = designations,
            searchQuery = query,
            selectedStatusFilter = statusFilter,
            selectedDesignationFilter = designationFilter,
            isManagementMode = prefs.isManagementModeEnabled,
            lastBackupTimestamp = prefs.lastBackupTimestamp,
            backupReminderDays = prefs.backupReminderDays,
            isBackupOverdue = overdue,
            themeMode = prefs.themeMode,
            isLoading = false
        )
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setStatusFilter(status: EmploymentStatus?) {
        _selectedStatusFilter.value = status
    }

    fun setDesignationFilter(designation: String?) {
        _selectedDesignationFilter.value = designation
    }

    fun clearAllFilters() {
        _searchQuery.value = ""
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
        if (titleTapCount in 4..6) {
            val remaining = 7 - titleTapCount
            val action = if (currentMode) "lock" else "unlock"
            viewModelScope.launch {
                _events.emit(UiFeedbackEvent.ShowSnackbar("$remaining more taps to $action Management Mode"))
            }
        } else if (titleTapCount >= 7) {
            titleTapCount = 0
            setManagementMode(!currentMode)
        }
    }

    fun setManagementMode(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setManagementMode(enabled)
            val msg = if (enabled) {
                "Management Mode enabled — editing controls unlocked"
            } else {
                "Management Mode disabled — read-only browsing active"
            }
            _events.emit(UiFeedbackEvent.ShowSnackbar(msg))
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
            val cleanId = employeeId.trim()
            val photoPath = if (pendingPhotoUri != null && cleanId.isNotBlank()) {
                repository.saveEmployeePhotoLocally(cleanId, pendingPhotoUri)
            } else null

            val entity = EmployeeEntity(
                employeeId = cleanId,
                fullName = fullName.trim(),
                designation = designation.trim(),
                department = department.trim(),
                photoPath = photoPath,
                joiningDate = joiningDate.trim(),
                contactNumber = contactNumber.trim(),
                remarks = remarks.trim(),
                status = EmploymentStatus.ACTIVE,
                needsVerification = needsVerification
            )

            when (val result = repository.addEmployee(entity)) {
                is AddEmployeeResult.Success -> {
                    _events.emit(UiFeedbackEvent.EmployeeSaved)
                    _events.emit(UiFeedbackEvent.ShowSnackbar("Added $cleanId (${entity.fullName})"))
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
        fullName: String,
        designation: String,
        department: String,
        joiningDate: String,
        contactNumber: String,
        remarks: String,
        needsVerification: Boolean
    ) {
        viewModelScope.launch {
            if (fullName.isBlank() || designation.isBlank()) {
                _events.emit(UiFeedbackEvent.AddFormError("Full Name and Designation cannot be empty."))
                return@launch
            }
            repository.updateEmployee(
                existing.copy(
                    fullName = fullName.trim(),
                    designation = designation.trim(),
                    department = department.trim(),
                    joiningDate = joiningDate.trim(),
                    contactNumber = contactNumber.trim(),
                    remarks = remarks.trim(),
                    needsVerification = needsVerification
                )
            )
            _events.emit(UiFeedbackEvent.EmployeeSaved)
            _events.emit(UiFeedbackEvent.ShowSnackbar("Updated ${existing.fullName}"))
        }
    }

    fun updateEmployeePhoto(employee: EmployeeEntity, photoUri: Uri) {
        viewModelScope.launch {
            val savedPath = repository.saveEmployeePhotoLocally(employee.employeeId, photoUri)
            if (savedPath != null) {
                repository.updateEmployee(employee.copy(photoPath = savedPath))
                _events.emit(UiFeedbackEvent.ShowSnackbar("Photo updated for ${employee.fullName}"))
            } else {
                _events.emit(UiFeedbackEvent.ShowSnackbar("Could not load selected photo"))
            }
        }
    }

    fun removeEmployeePhoto(employee: EmployeeEntity) {
        viewModelScope.launch {
            repository.removeEmployeePhoto(employee)
            _events.emit(UiFeedbackEvent.ShowSnackbar("Photo removed"))
        }
    }

    fun changeEmployeeStatus(
        employee: EmployeeEntity,
        newStatus: EmploymentStatus,
        leavingDate: String?,
        departureRemarks: String?
    ) {
        viewModelScope.launch {
            repository.updateStatus(employee, newStatus, leavingDate, departureRemarks)
            val msg = when (newStatus) {
                EmploymentStatus.ACTIVE -> "${employee.fullName} restored to Active"
                EmploymentStatus.RESIGNED -> "${employee.fullName} moved to Former Employees (Resigned)"
                EmploymentStatus.TERMINATED -> "${employee.fullName} moved to Former Employees (Terminated)"
            }
            _events.emit(UiFeedbackEvent.ShowSnackbar(msg))
        }
    }

    fun deleteEmployee(employee: EmployeeEntity) {
        viewModelScope.launch {
            repository.deleteEmployee(employee.employeeId)
            _events.emit(UiFeedbackEvent.ShowSnackbar("Deleted ${employee.fullName} (${employee.employeeId})"))
        }
    }

    fun deleteAllEmployees() {
        viewModelScope.launch {
            repository.deleteAllEmployees()
            _events.emit(UiFeedbackEvent.ShowSnackbar("All employee records cleared"))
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

    fun prepareImportFromUri(uri: Uri, isJson: Boolean) {
        viewModelScope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    val text = getApplication<Application>().contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        ?: error("Could not read selected file")
                    if (isJson) BackupSerializer.parseJsonEmployees(text)
                    else BackupSerializer.parseCsvEmployees(text)
                }
            }
            parsed.onSuccess { candidates ->
                if (candidates.isEmpty()) {
                    _events.emit(UiFeedbackEvent.ShowSnackbar("No valid employee records found in file"))
                } else {
                    val existingKeys = uiState.value.allEmployees.map { it.employeeId.uppercase() }.toSet()
                    val dupes = candidates.count { existingKeys.contains(it.employeeId.trim().uppercase()) }
                    _importPreviewState.value = ImportPreview(
                        formatLabel = if (isJson) "JSON Backup" else "CSV Roster",
                        candidates = candidates,
                        duplicateCount = dupes
                    )
                }
            }.onFailure { err ->
                _events.emit(UiFeedbackEvent.ShowSnackbar("Invalid file format: ${err.message}"))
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
                        "JSON" to BackupSerializer.parseJsonEmployees(trimmed)
                    } else {
                        "CSV" to BackupSerializer.parseCsvEmployees(trimmed)
                    }
                }
            }
            parsed.onSuccess { (label, candidates) ->
                if (candidates.isEmpty()) {
                    _events.emit(UiFeedbackEvent.ShowSnackbar("Could not find valid ID + Name rows"))
                } else {
                    val existingKeys = uiState.value.allEmployees.map { it.employeeId.uppercase() }.toSet()
                    val dupes = candidates.count { existingKeys.contains(it.employeeId.trim().uppercase()) }
                    _importPreviewState.value = ImportPreview(
                        formatLabel = "$label Paste",
                        candidates = candidates,
                        duplicateCount = dupes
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
            val summary: ImportSummary = repository.importEmployees(
                candidates = preview.candidates,
                replaceExistingDatabase = replaceExistingDatabase
            )
            val msg = buildString {
                append("Imported ${summary.importedCount} employees")
                if (summary.skippedDuplicateCount > 0) {
                    append(" • Skipped ${summary.skippedDuplicateCount} duplicate IDs")
                }
            }
            _events.emit(UiFeedbackEvent.ShowSnackbar(msg))
        }
    }
}
