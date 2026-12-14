package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.example.data.local.BulkPhotoUpdateTuple
import com.example.data.local.EmployeeDao
import com.example.data.local.InitialEmployeeSeed
import com.example.data.model.Department
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmployeeSyncAction
import com.example.data.model.EmploymentStatus
import com.example.data.model.PendingEmployeeSyncEntity
import com.example.data.model.PendingPhotoSyncEntity
import com.example.data.model.PhotoSyncAction
import com.example.data.model.PhotoSyncStatus
import com.example.data.model.SectionProfileEntity
import com.example.data.model.SectionSlot
import com.example.data.model.StatusHistoryEntity
import com.example.data.local.SettingsDataStore
import com.example.data.remote.HttpUrlConnectionSupabaseAuthClient
import com.example.data.remote.HttpUrlConnectionSupabaseClient
import com.example.data.remote.HttpUrlConnectionSupabaseEmployeeClient
import com.example.data.remote.OwnerAuthResult
import com.example.data.remote.OwnerSession
import com.example.data.remote.PostgresChangeEvent
import com.example.data.remote.RealtimeConnectionState
import com.example.data.remote.SupabaseAuthTransport
import com.example.data.remote.SupabaseConfig
import com.example.data.remote.SupabaseEmployeeTransport
import com.example.data.remote.SupabasePhotoTransport
import com.example.data.remote.SupabaseRealtimeClient
import com.example.data.remote.SupabaseSectionProfileRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import coil.imageLoader
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class StorageCacheStats(
    val coilCacheBytes: Long = 0L,
    val offlinePhotoBytes: Long = 0L,
    val offlinePhotoCount: Int = 0
)

data class FastFirstInstallOutcome(
    val usedFastEssentialPull: Boolean,
    val essentialSummary: EmployeeCloudSyncEngine.EssentialPullSummary? = null,
    val needsFullMigrationOrAudit: Boolean = false
)

sealed class AddEmployeeResult {
    data object Success : AddEmployeeResult()
    data class DuplicateId(val existingId: String) : AddEmployeeResult()
    data class ValidationError(val message: String) : AddEmployeeResult()
}

sealed class UpdateEmployeeResult {
    data class Success(val savedEmployeeId: String) : UpdateEmployeeResult()
    data class DuplicateId(val existingId: String) : UpdateEmployeeResult()
    data class ValidationError(val message: String) : UpdateEmployeeResult()
}

sealed class ImportExecutionResult {
    data class Success(val summary: ImportSummary) : ImportExecutionResult()
    data class Failure(val message: String) : ImportExecutionResult()
}

enum class BulkPhotoItemStatus {
    IMPORTED_AND_SYNCED,
    IMPORTED_PENDING_SYNC,
    SKIPPED_EXISTING,
    SKIPPED_IDENTICAL,
    FAILED
}

data class BulkPhotoItemResult(
    val candidate: MatchedPhotoCandidate,
    val status: BulkPhotoItemStatus,
    val detailMessage: String
)

data class BulkPhotoImportResult(
    val importedCount: Int,
    val skippedExistingCount: Int,
    val skippedIdenticalCount: Int,
    val failedDecodeCount: Int,
    val queuedSyncCount: Int,
    val itemResults: List<BulkPhotoItemResult> = emptyList()
) {
    val failedCandidates: List<MatchedPhotoCandidate>
        get() = itemResults.filter { it.status == BulkPhotoItemStatus.FAILED }.map { it.candidate }

    val pendingSyncCount: Int
        get() = itemResults.count { it.status == BulkPhotoItemStatus.IMPORTED_PENDING_SYNC }
}

class EmployeeRepository(
    private val context: Context,
    private val employeeDao: EmployeeDao,
    supabaseClientOverride: SupabasePhotoTransport? = null,
    supabaseEmployeeClientOverride: SupabaseEmployeeTransport? = null,
    private val authTransport: SupabaseAuthTransport = HttpUrlConnectionSupabaseAuthClient(),
    private val settingsStore: SettingsDataStore? = null
) {
    @Volatile
    private var cachedOwnerSession: OwnerSession? = null

    private val supabaseClient: SupabasePhotoTransport =
        supabaseClientOverride ?: HttpUrlConnectionSupabaseClient(
            accessTokenProvider = { cachedOwnerSession?.accessToken }
        )

    private val supabaseEmployeeClient: SupabaseEmployeeTransport =
        supabaseEmployeeClientOverride ?: HttpUrlConnectionSupabaseEmployeeClient(
            accessTokenProvider = { cachedOwnerSession?.accessToken }
        )

    val allEmployees: Flow<List<EmployeeEntity>> = employeeDao.getAllEmployees()
    val pendingPhotoSyncs: Flow<List<PendingPhotoSyncEntity>> = employeeDao.observePendingPhotoSyncs()
    val pendingEmployeeSyncs: Flow<List<PendingEmployeeSyncEntity>> = employeeDao.observePendingEmployeeSyncs()
    val sectionProfiles: Flow<List<SectionProfileEntity>> = employeeDao.observeSectionProfiles()
    val recentStatusChanges: Flow<List<StatusHistoryEntity>> = employeeDao.observeRecentStatusChanges(12)

    private val recentlyPushedTimestamps = ConcurrentHashMap<String, Long>()
    private val realtimeClient = SupabaseRealtimeClient()
    val realtimeConnectionState: StateFlow<RealtimeConnectionState> = realtimeClient.connectionState
    val realtimeEvents: SharedFlow<PostgresChangeEvent> = realtimeClient.events

    private val photoSyncEngine = PhotoSyncEngine(
        employeeDao = employeeDao,
        supabase = supabaseClient,
        photoDirProvider = { photoStorageDir() },
        isOnline = { isNetworkConnected() },
        canWriteToCloud = { cachedOwnerSession != null }
    )

    private val cloudSyncEngine = EmployeeCloudSyncEngine(
        employeeDao = employeeDao,
        transport = supabaseEmployeeClient,
        photoTransport = supabaseClient,
        isOnline = { isNetworkConnected() },
        canWriteToCloud = { cachedOwnerSession != null }
    )

    fun startRealtime() {
        realtimeClient.start { cachedOwnerSession?.accessToken }
    }

    fun stopRealtime() {
        realtimeClient.stop()
    }

    suspend fun applyRealtimeEvent(event: PostgresChangeEvent): RealtimeApplyOutcome =
        withContext(Dispatchers.IO) {
            cloudSyncEngine.applyRealtimeEvent(
                event = event,
                recentlyPushedAt = { key -> recentlyPushedTimestamps[key] }
            )
        }

    fun observeEmployee(employeeId: String): Flow<EmployeeEntity?> =
        employeeDao.observeEmployeeById(employeeId)

    fun observeStatusHistory(employeeId: String): Flow<List<StatusHistoryEntity>> =
        employeeDao.observeStatusHistory(employeeId)

    suspend fun ensureDefaultSectionSlots() = withContext(Dispatchers.IO) {
        employeeDao.insertSectionProfilesIgnore(SectionSlot.defaultEmptyProfiles())
        migrateSectionLeadershipToManagement()
    }

    /**
     * One-time, idempotent bridge: Section Leadership profiles become regular
     * Management directory records while retaining their local/cloud portraits.
     * Stable IDs prevent duplicates across launches and devices.
     */
    private suspend fun migrateSectionLeadershipToManagement() {
        val profiles = employeeDao.getSectionProfilesOnce()
        val employees = employeeDao.getAllEmployeesOnce()
        profiles.sortedBy { it.displayOrder }.forEachIndexed { index, profile ->
            val name = profile.fullName.trim()
            if (name.isBlank()) return@forEachIndexed
            val stableId = when (profile.slotKey) {
                "chinese_boss_01" -> "MGT-001"
                "chinese_boss_02" -> "MGT-002"
                "supervisor" -> "MGT-003"
                else -> "MGT-${(index + 1).toString().padStart(3, '0')}"
            }
            val existingByName = employees.firstOrNull {
                it.fullName.trim().equals(name, ignoreCase = true)
            }
            val existingById = employeeDao.getEmployeeById(stableId)
            if (existingById != null && !existingById.fullName.trim().equals(name, ignoreCase = true)) {
                return@forEachIndexed
            }

            val now = maxOf(System.currentTimeMillis(), profile.updatedAt)
            val localPhoto = profile.photoPath?.takeIf { File(it).exists() }
            val remotePhoto = profile.remotePhotoUrl?.takeIf { it.isNotBlank() }
            val photoHash = profile.photoHash?.takeIf { it.isNotBlank() }
            val target = existingByName ?: existingById
            if (target != null) {
                val needsPhotoUpload = target.remotePhotoUrl.isNullOrBlank() &&
                    remotePhoto.isNullOrBlank() && target.photoPath.isNullOrBlank() &&
                    localPhoto != null && photoHash != null
                val updated = target.copy(
                    department = Department.MANAGEMENT.displayName,
                    designation = profile.designation.ifBlank { target.designation },
                    teamName = profile.department.ifBlank { target.teamName },
                    contactNumber = profile.contactInfo.ifBlank { target.contactNumber },
                    remarks = profile.remarks.ifBlank { target.remarks },
                    photoPath = target.photoPath?.takeIf { File(it).exists() } ?: localPhoto,
                    photoHash = target.photoHash ?: photoHash,
                    remotePhotoUrl = target.remotePhotoUrl ?: remotePhoto,
                    photoSyncStatus = when {
                        target.remotePhotoUrl != null || remotePhoto != null -> PhotoSyncStatus.SYNCED
                        needsPhotoUpload -> PhotoSyncStatus.PENDING_UPLOAD
                        else -> target.photoSyncStatus
                    },
                    photoUpdatedAt = maxOf(target.photoUpdatedAt, profile.photoUpdatedAt),
                    updatedAt = now
                )
                employeeDao.updateEmployee(updated)
                employeeDao.upsertPendingEmployeeSync(
                    PendingEmployeeSyncEntity(employeeId = updated.employeeId, action = EmployeeSyncAction.UPSERT, enqueuedAt = now)
                )
                if (needsPhotoUpload) {
                    employeeDao.upsertPendingPhotoSync(
                        PendingPhotoSyncEntity(
                            employeeId = updated.employeeId,
                            localFilePath = localPhoto!!,
                            photoHash = photoHash!!,
                            storageObjectPath = SupabaseConfig.buildObjectPath(updated.employeeId, photoHash),
                            action = PhotoSyncAction.UPLOAD,
                            enqueuedAt = now
                        )
                    )
                }
                return@forEachIndexed
            }

            val needsUpload = localPhoto != null && remotePhoto == null && photoHash != null
            val employee = EmployeeEntity(
                employeeId = stableId,
                fullName = name,
                designation = profile.designation.ifBlank { "Management" },
                department = Department.MANAGEMENT.displayName,
                teamName = profile.department,
                photoPath = localPhoto,
                contactNumber = profile.contactInfo,
                remarks = profile.remarks,
                status = EmploymentStatus.ACTIVE,
                createdAt = now,
                updatedAt = now,
                photoHash = photoHash,
                remotePhotoUrl = remotePhoto,
                photoSyncStatus = when {
                    needsUpload -> PhotoSyncStatus.PENDING_UPLOAD
                    remotePhoto != null -> PhotoSyncStatus.SYNCED
                    else -> PhotoSyncStatus.NONE
                },
                photoUpdatedAt = profile.photoUpdatedAt,
                customFieldsJson = """{"source":"Section Leadership","original_department":"${profile.department.replace("\"", "\\\"")}"}"""
            )
            val pendingPhoto = if (needsUpload) PendingPhotoSyncEntity(
                employeeId = stableId,
                localFilePath = localPhoto!!,
                photoHash = photoHash!!,
                storageObjectPath = SupabaseConfig.buildObjectPath(stableId, photoHash),
                action = PhotoSyncAction.UPLOAD,
                enqueuedAt = now
            ) else null
            employeeDao.addEmployeeWithHistory(
                employee = employee,
                initialHistory = StatusHistoryEntity(
                    employeeId = stableId,
                    previousStatus = null,
                    newStatus = EmploymentStatus.ACTIVE,
                    effectiveDate = todayIso(),
                    remarks = "Migrated from Section Leadership",
                    changedAt = now
                ),
                pendingPhotoSync = pendingPhoto
            )
        }
    }

    suspend fun saveSectionProfile(
        slot: SectionSlot,
        fullName: String,
        designation: String,
        department: String,
        contactInfo: String,
        remarks: String,
        pendingPhotoUri: Uri? = null,
        removeExistingPhoto: Boolean = false
    ): Result<SectionProfileEntity> = withContext(Dispatchers.IO) {
        if (!hasOwnerManagementAccess()) return@withContext Result.failure(SecurityException(ownerAccessDeniedMessage()))
        runCatching {
            ensureDefaultSectionSlots()
            val existing = employeeDao.getSectionProfile(slot.slotKey)
                ?: SectionProfileEntity(
                    slotKey = slot.slotKey,
                    slotTitle = slot.slotTitle,
                    displayOrder = slot.displayOrder
                )
            val now = System.currentTimeMillis()
            val oldPhotoPath = existing.photoPath

            var finalPhotoPath = existing.photoPath?.takeIf { File(it).exists() }
            var finalPhotoHash = existing.photoHash
            var finalRemoteUrl = existing.remotePhotoUrl
            var finalSyncStatus = existing.photoSyncStatus
            var finalPhotoUpdatedAt = existing.photoUpdatedAt

            when {
                pendingPhotoUri != null -> {
                    val processed = PhotoImageProcessor.processAndSaveFromUri(
                        context = context,
                        employeeId = "section_${slot.slotKey}",
                        sourceUri = pendingPhotoUri,
                        photoDir = photoStorageDir()
                    ) ?: error("Could not process selected photo.")
                    finalPhotoPath = processed.file.absolutePath
                    finalPhotoHash = processed.sha256Hex
                    finalRemoteUrl = null
                    finalSyncStatus = PhotoSyncStatus.PENDING_UPLOAD
                    finalPhotoUpdatedAt = now
                }
                removeExistingPhoto -> {
                    finalPhotoPath = null
                    finalPhotoHash = null
                    finalRemoteUrl = null
                    finalSyncStatus = PhotoSyncStatus.NONE
                    finalPhotoUpdatedAt = now
                }
            }

            var updated = existing.copy(
                slotTitle = slot.slotTitle,
                displayOrder = slot.displayOrder,
                fullName = fullName.trim(),
                designation = designation.trim(),
                department = department.trim(),
                contactInfo = contactInfo.trim(),
                remarks = remarks.trim(),
                photoPath = finalPhotoPath,
                photoHash = finalPhotoHash,
                remotePhotoUrl = finalRemoteUrl,
                photoSyncStatus = finalSyncStatus,
                photoUpdatedAt = finalPhotoUpdatedAt,
                updatedAt = now,
                pendingSync = true
            )

            // Save locally first so offline edits never lose user input
            employeeDao.upsertSectionProfile(updated)
            if (oldPhotoPath != null && oldPhotoPath != finalPhotoPath && !isFileReferencedByAnyEmployee(oldPhotoPath)) {
                runCatching { File(oldPhotoPath).delete() }
            }

            // If Owner is online & Supabase is configured, push photo + metadata right away
            if (cachedOwnerSession != null && isNetworkConnected() && supabaseEmployeeClient.isConfigured()) {
                ensureFreshOwnerSession()
                if (finalPhotoPath != null && finalPhotoHash != null && finalRemoteUrl == null) {
                    val file = File(finalPhotoPath)
                    if (file.exists()) {
                        val objectPath = SupabaseConfig.buildSectionObjectPath(slot.slotKey, finalPhotoHash)
                        val uploadRes = supabaseClient.uploadPhoto(objectPath, file.readBytes())
                        if (uploadRes.isSuccess) {
                            updated = updated.copy(
                                remotePhotoUrl = uploadRes.getOrThrow(),
                                photoSyncStatus = PhotoSyncStatus.SYNCED
                            )
                            employeeDao.upsertSectionProfile(updated)
                        }
                    }
                }
                val pushRes = supabaseEmployeeClient.upsertSectionProfiles(
                    listOf(SupabaseSectionProfileRecord.fromEntity(updated))
                )
                if (pushRes.isSuccess) {
                    updated = updated.copy(pendingSync = false)
                    employeeDao.upsertSectionProfile(updated)
                }
            }
            updated
        }
    }

    fun isSupabaseConfigured(): Boolean = supabaseClient.isConfigured()

    fun updateOwnerSession(session: OwnerSession?) {
        val changed = cachedOwnerSession?.accessToken != session?.accessToken
        cachedOwnerSession = session
        if (changed && session != null) {
            realtimeClient.updateAccessToken(session.accessToken)
        }
    }

    fun isOwnerSignedIn(): Boolean = cachedOwnerSession != null

    /** Defense-in-depth for every user-initiated local mutation. Cloud sync and
     * first-install migrations deliberately use their dedicated internal paths. */
    private suspend fun hasOwnerManagementAccess(): Boolean {
        val preferences = settingsStore?.preferencesFlow?.first()
        val session = cachedOwnerSession ?: preferences?.ownerSession
        if (cachedOwnerSession == null) cachedOwnerSession = session
        return session != null && (preferences?.isManagementModeEnabled ?: (settingsStore == null))
    }

    private fun ownerAccessDeniedMessage(): String =
        "Owner access is required. Sign in and enable Management Mode to make changes."

    suspend fun signInOwner(email: String, password: String): OwnerAuthResult = withContext(Dispatchers.IO) {
        val result = authTransport.signInWithPassword(email, password)
        if (result is OwnerAuthResult.Success) {
            cachedOwnerSession = result.session
            settingsStore?.saveOwnerSession(result.session, enableManagementMode = true)
        }
        result
    }

    suspend fun signOutOwner() = withContext(Dispatchers.IO) {
        val token = cachedOwnerSession?.accessToken
        // Revoke local access immediately, even if the remote sign-out request fails.
        cachedOwnerSession = null
        stopRealtime()
        try {
            if (!token.isNullOrBlank()) {
                authTransport.signOut(token)
            }
        } finally {
            // Local encrypted credentials must never survive a failed/offline logout.
            settingsStore?.clearOwnerSession()
        }
    }

    suspend fun ensureFreshOwnerSession(): OwnerSession? = withContext(Dispatchers.IO) {
        val current = cachedOwnerSession ?: settingsStore?.preferencesFlow?.first()?.ownerSession?.also {
            cachedOwnerSession = it
        } ?: return@withContext null

        if (!current.isExpiredOrNearExpiry()) {
            return@withContext current
        }
        if (!isNetworkConnected() || !supabaseEmployeeClient.isConfigured()) {
            return@withContext current
        }

        when (val refreshed = authTransport.refreshSession(current.refreshToken)) {
            is OwnerAuthResult.Success -> {
                cachedOwnerSession = refreshed.session
                settingsStore?.saveOwnerSession(refreshed.session, enableManagementMode = false)
                refreshed.session
            }
            is OwnerAuthResult.Error -> {
                if (refreshed.isInvalidCredentials || refreshed.isNotOwner) {
                    cachedOwnerSession = null
                    settingsStore?.clearOwnerSession()
                    null
                } else {
                    current
                }
            }
        }
    }

    private fun photoStorageDir(): File {
        return File(context.filesDir, "employee_photos").apply {
            if (!exists()) mkdirs()
        }
    }

    private fun isNetworkConnected(): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(false)
    }

    suspend fun addEmployee(
        employee: EmployeeEntity,
        pendingPhotoUri: Uri? = null
    ): AddEmployeeResult = withContext(Dispatchers.IO) {
        if (!hasOwnerManagementAccess()) return@withContext AddEmployeeResult.ValidationError(ownerAccessDeniedMessage())
        val cleanId = employee.employeeId.trim()
        val cleanName = employee.fullName.trim()
        val cleanDesignation = employee.designation.trim()

        val validationError = EmployeeValidator.validateEmployeeFields(
            employeeId = cleanId,
            fullName = cleanName,
            designation = cleanDesignation,
            joiningDate = employee.joiningDate,
            contactNumber = employee.contactNumber
        )
        if (validationError != null) {
            return@withContext AddEmployeeResult.ValidationError(validationError)
        }

        val existingCount = employeeDao.countByEmployeeId(cleanId)
        if (existingCount > 0) {
            return@withContext AddEmployeeResult.DuplicateId(cleanId)
        }

        var newlyCreatedPhotoFile: File? = null
        try {
            val processed = if (pendingPhotoUri != null) {
                PhotoImageProcessor.processAndSaveFromUri(context, cleanId, pendingPhotoUri, photoStorageDir())
                    ?.also { newlyCreatedPhotoFile = it.file }
            } else {
                null
            }

            val now = System.currentTimeMillis()
            val prepared = employee.copy(
                employeeId = cleanId,
                fullName = cleanName,
                designation = cleanDesignation,
                department = employee.department.trim(),
                photoPath = processed?.file?.absolutePath ?: employee.photoPath?.takeIf { File(it).exists() },
                photoHash = processed?.sha256Hex ?: employee.photoHash,
                photoSyncStatus = if (processed != null) PhotoSyncStatus.PENDING_UPLOAD else employee.photoSyncStatus,
                photoUpdatedAt = if (processed != null) now else employee.photoUpdatedAt,
                joiningDate = employee.joiningDate.trim(),
                contactNumber = employee.contactNumber.trim(),
                remarks = employee.remarks.trim(),
                createdAt = now,
                updatedAt = now
            )
            val initialHistory = StatusHistoryEntity(
                employeeId = cleanId,
                previousStatus = null,
                newStatus = prepared.status,
                effectiveDate = prepared.joiningDate.ifBlank { todayIso() },
                remarks = if (prepared.remarks.isNotBlank()) prepared.remarks else "Initial record created",
                changedAt = now
            )
            val syncItem = processed?.let {
                PendingPhotoSyncEntity(
                    employeeId = cleanId,
                    localFilePath = it.file.absolutePath,
                    photoHash = it.sha256Hex,
                    storageObjectPath = SupabaseConfig.buildObjectPath(cleanId, it.sha256Hex),
                    action = PhotoSyncAction.UPLOAD,
                    enqueuedAt = now
                )
            }
            employeeDao.addEmployeeWithHistory(prepared, initialHistory, syncItem)
            AddEmployeeResult.Success
        } catch (t: Throwable) {
            newlyCreatedPhotoFile?.let { file ->
                if (!isFileReferencedByAnyEmployee(file.absolutePath)) {
                    runCatching { file.delete() }
                }
            }
            val existingNow = employeeDao.countByEmployeeId(cleanId)
            if (existingNow > 0) {
                AddEmployeeResult.DuplicateId(cleanId)
            } else {
                AddEmployeeResult.ValidationError(t.message ?: "Failed to save employee.")
            }
        }
    }

    suspend fun updateEmployee(
        original: EmployeeEntity,
        updated: EmployeeEntity,
        pendingPhotoUri: Uri? = null,
        removeExistingPhoto: Boolean = false
    ): UpdateEmployeeResult = withContext(Dispatchers.IO) {
        if (!hasOwnerManagementAccess()) return@withContext UpdateEmployeeResult.ValidationError(ownerAccessDeniedMessage())
        val cleanId = updated.employeeId.trim()
        val cleanName = updated.fullName.trim()
        val cleanDesignation = updated.designation.trim()

        val validationError = EmployeeValidator.validateEmployeeFields(
            employeeId = cleanId,
            fullName = cleanName,
            designation = cleanDesignation,
            joiningDate = updated.joiningDate,
            contactNumber = updated.contactNumber
        )
        if (validationError != null) {
            return@withContext UpdateEmployeeResult.ValidationError(validationError)
        }

        if (updated.status != EmploymentStatus.ACTIVE) {
            val leavingErr = EmployeeValidator.validateOptionalDate(updated.leavingDate.orEmpty(), "Leaving Date")
            if (leavingErr != null) {
                return@withContext UpdateEmployeeResult.ValidationError(leavingErr)
            }
        }

        if (!cleanId.equals(original.employeeId, ignoreCase = true)) {
            if (employeeDao.countByEmployeeId(cleanId) > 0) {
                return@withContext UpdateEmployeeResult.DuplicateId(cleanId)
            }
        }

        val now = System.currentTimeMillis()
        val oldPhotoPath = original.photoPath
        var newlyCreatedFile: File? = null

        var finalPhotoPath = oldPhotoPath?.takeIf { File(it).exists() }
        var finalPhotoHash = original.photoHash
        var finalRemoteUrl = original.remotePhotoUrl
        var finalSyncStatus = original.photoSyncStatus
        var finalPhotoUpdatedAt = original.photoUpdatedAt
        var syncItem: PendingPhotoSyncEntity? = null

        when {
            pendingPhotoUri != null -> {
                val processed = PhotoImageProcessor.processAndSaveFromUri(context, cleanId, pendingPhotoUri, photoStorageDir())
                    ?: return@withContext UpdateEmployeeResult.ValidationError("Could not load selected photo. Existing photo was preserved.")
                newlyCreatedFile = processed.file
                val isSameAsSynced = original.photoHash == processed.sha256Hex &&
                    original.photoSyncStatus == PhotoSyncStatus.SYNCED &&
                    !original.remotePhotoUrl.isNullOrBlank()
                finalPhotoPath = processed.file.absolutePath
                finalPhotoHash = processed.sha256Hex
                finalPhotoUpdatedAt = now
                if (!isSameAsSynced) {
                    finalRemoteUrl = null
                    finalSyncStatus = PhotoSyncStatus.PENDING_UPLOAD
                    syncItem = PendingPhotoSyncEntity(
                        employeeId = cleanId,
                        localFilePath = processed.file.absolutePath,
                        photoHash = processed.sha256Hex,
                        storageObjectPath = SupabaseConfig.buildObjectPath(cleanId, processed.sha256Hex),
                        action = PhotoSyncAction.UPLOAD,
                        enqueuedAt = now
                    )
                }
            }
            removeExistingPhoto -> {
                val oldStoragePath = if (!original.photoHash.isNullOrBlank()) {
                    SupabaseConfig.buildObjectPath(cleanId, original.photoHash)
                } else ""
                finalPhotoPath = null
                finalPhotoHash = null
                finalRemoteUrl = null
                finalSyncStatus = PhotoSyncStatus.NONE
                finalPhotoUpdatedAt = now
                if (oldPhotoPath != null || !original.remotePhotoUrl.isNullOrBlank()) {
                    syncItem = PendingPhotoSyncEntity(
                        employeeId = cleanId,
                        localFilePath = "",
                        photoHash = "",
                        storageObjectPath = oldStoragePath,
                        action = PhotoSyncAction.REMOVE,
                        enqueuedAt = now
                    )
                }
            }
        }

        val statusChanged = updated.status != original.status
        val effectiveLeavingDate = if (updated.status == EmploymentStatus.ACTIVE) {
            null
        } else {
            updated.leavingDate?.trim()?.takeIf { it.isNotBlank() } ?: todayIso()
        }
        val effectiveDepartureRemarks = if (updated.status == EmploymentStatus.ACTIVE) {
            null
        } else {
            updated.departureRemarks?.trim()?.takeIf { it.isNotBlank() }
        }

        val prepared = updated.copy(
            employeeId = cleanId,
            fullName = cleanName,
            designation = cleanDesignation,
            department = updated.department.trim(),
            photoPath = finalPhotoPath,
            photoHash = finalPhotoHash,
            remotePhotoUrl = finalRemoteUrl,
            photoSyncStatus = finalSyncStatus,
            photoUpdatedAt = finalPhotoUpdatedAt,
            joiningDate = updated.joiningDate.trim(),
            contactNumber = updated.contactNumber.trim(),
            remarks = updated.remarks.trim(),
            leavingDate = effectiveLeavingDate,
            departureRemarks = effectiveDepartureRemarks,
            updatedAt = now
        )

        val historyEntry = if (statusChanged) {
            StatusHistoryEntity(
                employeeId = cleanId,
                previousStatus = original.status,
                newStatus = prepared.status,
                effectiveDate = effectiveLeavingDate ?: todayIso(),
                remarks = effectiveDepartureRemarks ?: when (prepared.status) {
                    EmploymentStatus.ACTIVE -> "Restored to Active employment"
                    EmploymentStatus.RESIGNED -> "Marked as Resigned"
                    EmploymentStatus.TERMINATED -> "Marked as Terminated"
                },
                changedAt = now
            )
        } else {
            null
        }

        try {
            employeeDao.saveEditedEmployeeAtomic(
                originalEmployeeId = original.employeeId,
                updatedEmployee = prepared,
                statusHistoryEntry = historyEntry,
                pendingPhotoSync = syncItem
            )
            if (oldPhotoPath != null && oldPhotoPath != finalPhotoPath && !isFileReferencedByAnyEmployee(oldPhotoPath)) {
                runCatching { File(oldPhotoPath).delete() }
            }
            UpdateEmployeeResult.Success(cleanId)
        } catch (t: Throwable) {
            newlyCreatedFile?.let { file ->
                if (!isFileReferencedByAnyEmployee(file.absolutePath)) {
                    runCatching { file.delete() }
                }
            }
            UpdateEmployeeResult.ValidationError(t.message ?: "Failed to update employee.")
        }
    }

    suspend fun updateStatus(
        employee: EmployeeEntity,
        newStatus: EmploymentStatus,
        leavingDate: String?,
        departureRemarks: String?
    ): UpdateEmployeeResult = withContext(Dispatchers.IO) {
        if (!hasOwnerManagementAccess()) return@withContext UpdateEmployeeResult.ValidationError(ownerAccessDeniedMessage())
        if (newStatus != EmploymentStatus.ACTIVE) {
            val dateErr = EmployeeValidator.validateOptionalDate(leavingDate.orEmpty(), "Leaving Date")
            if (dateErr != null) {
                return@withContext UpdateEmployeeResult.ValidationError(dateErr)
            }
        }

        val now = System.currentTimeMillis()
        val effectiveDate = leavingDate?.trim()?.takeIf { it.isNotBlank() } ?: todayIso()
        val cleanDepRemarks = departureRemarks?.trim()?.takeIf { it.isNotBlank() }

        val updated = if (newStatus == EmploymentStatus.ACTIVE) {
            employee.copy(
                status = EmploymentStatus.ACTIVE,
                leavingDate = null,
                departureRemarks = null,
                updatedAt = now
            )
        } else {
            employee.copy(
                status = newStatus,
                leavingDate = effectiveDate,
                departureRemarks = cleanDepRemarks,
                updatedAt = now
            )
        }

        val historyEntry = StatusHistoryEntity(
            employeeId = employee.employeeId,
            previousStatus = employee.status,
            newStatus = newStatus,
            effectiveDate = effectiveDate,
            remarks = cleanDepRemarks ?: when (newStatus) {
                EmploymentStatus.ACTIVE -> "Restored to Active employment"
                EmploymentStatus.RESIGNED -> "Marked as Resigned"
                EmploymentStatus.TERMINATED -> "Marked as Terminated"
            },
            changedAt = now
        )
        employeeDao.updateEmployeeStatusWithHistory(updated, historyEntry)
        UpdateEmployeeResult.Success(employee.employeeId)
    }

    suspend fun deleteEmployee(employeeId: String) = withContext(Dispatchers.IO) {
        if (!hasOwnerManagementAccess()) return@withContext
        val existing = employeeDao.getEmployeeById(employeeId)
        employeeDao.deleteEmployeeWithHistory(employeeId)
        existing?.photoPath?.let { path ->
            if (!isFileReferencedByAnyEmployee(path)) {
                runCatching { File(path).delete() }
            }
        }
    }

    suspend fun deleteAllEmployees() = withContext(Dispatchers.IO) {
        if (!hasOwnerManagementAccess()) return@withContext
        employeeDao.deleteAllWithHistory()
        val photoDir = photoStorageDir()
        photoDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    suspend fun updateEmployeePhoto(employee: EmployeeEntity, sourceUri: Uri): String? = withContext(Dispatchers.IO) {
        if (!hasOwnerManagementAccess()) return@withContext null
        val processed = PhotoImageProcessor.processAndSaveFromUri(context, employee.employeeId, sourceUri, photoStorageDir())
            ?: return@withContext null
        val oldPath = employee.photoPath
        val now = System.currentTimeMillis()
        val isIdenticalSynced = employee.photoHash == processed.sha256Hex &&
            employee.photoSyncStatus == PhotoSyncStatus.SYNCED &&
            !employee.remotePhotoUrl.isNullOrBlank()

        val syncItem = if (isIdenticalSynced) {
            null
        } else {
            PendingPhotoSyncEntity(
                employeeId = employee.employeeId,
                localFilePath = processed.file.absolutePath,
                photoHash = processed.sha256Hex,
                storageObjectPath = SupabaseConfig.buildObjectPath(employee.employeeId, processed.sha256Hex),
                action = PhotoSyncAction.UPLOAD,
                enqueuedAt = now
            )
        }

        try {
            employeeDao.applyPhotoMetadataAndEnqueueSync(
                employeeId = employee.employeeId,
                photoPath = processed.file.absolutePath,
                photoHash = processed.sha256Hex,
                remotePhotoUrl = if (isIdenticalSynced) employee.remotePhotoUrl else null,
                photoSyncStatus = if (isIdenticalSynced) PhotoSyncStatus.SYNCED else PhotoSyncStatus.PENDING_UPLOAD,
                photoUpdatedAt = now,
                updatedAt = now,
                pendingPhotoSync = syncItem
            )
            if (oldPath != null && oldPath != processed.file.absolutePath && !isFileReferencedByAnyEmployee(oldPath)) {
                runCatching { File(oldPath).delete() }
            }
            processed.file.absolutePath
        } catch (_: Throwable) {
            if (!isFileReferencedByAnyEmployee(processed.file.absolutePath)) {
                runCatching { processed.file.delete() }
            }
            null
        }
    }

    suspend fun removeEmployeePhoto(employee: EmployeeEntity) = withContext(Dispatchers.IO) {
        if (!hasOwnerManagementAccess()) return@withContext
        val oldPath = employee.photoPath
        val now = System.currentTimeMillis()
        val oldStoragePath = if (!employee.photoHash.isNullOrBlank()) {
            SupabaseConfig.buildObjectPath(employee.employeeId, employee.photoHash)
        } else ""
        val syncItem = if (oldPath != null || !employee.remotePhotoUrl.isNullOrBlank()) {
            PendingPhotoSyncEntity(
                employeeId = employee.employeeId,
                localFilePath = "",
                photoHash = "",
                storageObjectPath = oldStoragePath,
                action = PhotoSyncAction.REMOVE,
                enqueuedAt = now
            )
        } else null

        employeeDao.applyPhotoMetadataAndEnqueueSync(
            employeeId = employee.employeeId,
            photoPath = null,
            photoHash = null,
            remotePhotoUrl = null,
            photoSyncStatus = PhotoSyncStatus.NONE,
            photoUpdatedAt = now,
            updatedAt = now,
            pendingPhotoSync = syncItem
        )
        oldPath?.let { path ->
            if (!isFileReferencedByAnyEmployee(path)) {
                runCatching { File(path).delete() }
            }
        }
    }

    suspend fun buildBulkPhotoImportPreview(files: List<SelectedPhotoFile>): BulkPhotoPreview =
        withContext(Dispatchers.IO) {
            val employees = employeeDao.getAllEmployeesOnce()
            BulkPhotoMatcher.classifySelection(files, employees) { path -> File(path).exists() }
        }

    /**
     * Compresses, deduplicates, stores locally, updates ONLY photo columns in Room,
     * and enqueues pending Supabase sync items without ever modifying other employee data.
     */
    suspend fun applyBulkPhotoImport(
        preview: BulkPhotoPreview,
        allowOverwriteExisting: Boolean,
        onProgress: (processed: Int, total: Int) -> Unit = { _, _ -> }
    ): BulkPhotoImportResult = withContext(Dispatchers.IO) {
        if (!hasOwnerManagementAccess()) {
            val deniedItems = preview.matched.map { candidate ->
                BulkPhotoItemResult(candidate, BulkPhotoItemStatus.FAILED, ownerAccessDeniedMessage())
            }
            return@withContext BulkPhotoImportResult(0, 0, 0, 0, 0, deniedItems)
        }
        val itemResults = mutableListOf<BulkPhotoItemResult>()
        val targets = mutableListOf<MatchedPhotoCandidate>()

        for (candidate in preview.matched) {
            if (!allowOverwriteExisting && candidate.hasExistingPhoto) {
                itemResults.add(
                    BulkPhotoItemResult(
                        candidate = candidate,
                        status = BulkPhotoItemStatus.SKIPPED_EXISTING,
                        detailMessage = "Skipped: existing photo protected"
                    )
                )
            } else {
                targets.add(candidate)
            }
        }
        val skippedExisting = preview.matched.size - targets.size

        if (targets.isEmpty()) {
            return@withContext BulkPhotoImportResult(
                importedCount = 0,
                skippedExistingCount = skippedExisting,
                skippedIdenticalCount = 0,
                failedDecodeCount = 0,
                queuedSyncCount = 0,
                itemResults = itemResults
            )
        }

        val photoDir = photoStorageDir()
        val updates = mutableListOf<BulkPhotoUpdateTuple>()
        val syncItems = mutableListOf<PendingPhotoSyncEntity>()
        val oldPathsToClean = mutableListOf<String>()
        val newlySavedFiles = mutableListOf<File>()
        val pendingImportedResults = mutableListOf<BulkPhotoItemResult>()

        var skippedIdentical = 0
        var failedDecode = 0

        targets.forEachIndexed { index, candidate ->
            onProgress(index + 1, targets.size)
            val latestEmp = employeeDao.getEmployeeById(candidate.employee.employeeId)
            if (latestEmp == null) {
                failedDecode++
                itemResults.add(
                    BulkPhotoItemResult(
                        candidate = candidate,
                        status = BulkPhotoItemStatus.FAILED,
                        detailMessage = "Employee ID '${candidate.employee.employeeId}' no longer exists"
                    )
                )
                return@forEachIndexed
            }

            val uri = runCatching { Uri.parse(candidate.file.uriString) }.getOrNull()
            if (uri == null) {
                failedDecode++
                itemResults.add(
                    BulkPhotoItemResult(
                        candidate = candidate,
                        status = BulkPhotoItemStatus.FAILED,
                        detailMessage = "Invalid content URI"
                    )
                )
                return@forEachIndexed
            }

            val outcome = PhotoImageProcessor.processSafUriDetailed(
                context = context,
                employeeId = latestEmp.employeeId,
                sourceUri = uri,
                photoDir = photoDir
            )
            if (outcome is PhotoProcessingOutcome.Failure) {
                failedDecode++
                itemResults.add(
                    BulkPhotoItemResult(
                        candidate = candidate,
                        status = BulkPhotoItemStatus.FAILED,
                        detailMessage = outcome.reason
                    )
                )
                return@forEachIndexed
            }

            val processed = (outcome as PhotoProcessingOutcome.Success).result
            newlySavedFiles.add(processed.file)

            val localFileExists = !latestEmp.photoPath.isNullOrBlank() && File(latestEmp.photoPath).exists()
            val identicalLocalAndSynced = localFileExists &&
                latestEmp.photoHash == processed.sha256Hex &&
                latestEmp.photoSyncStatus == PhotoSyncStatus.SYNCED &&
                !latestEmp.remotePhotoUrl.isNullOrBlank()

            if (identicalLocalAndSynced) {
                skippedIdentical++
                itemResults.add(
                    BulkPhotoItemResult(
                        candidate = candidate,
                        status = BulkPhotoItemStatus.SKIPPED_IDENTICAL,
                        detailMessage = "Identical photo already synced"
                    )
                )
                return@forEachIndexed
            }

            val now = System.currentTimeMillis()
            val objectPath = SupabaseConfig.buildObjectPath(latestEmp.employeeId, processed.sha256Hex)
            updates.add(
                BulkPhotoUpdateTuple(
                    employeeId = latestEmp.employeeId,
                    photoPath = processed.file.absolutePath,
                    photoHash = processed.sha256Hex,
                    remotePhotoUrl = if (latestEmp.photoHash == processed.sha256Hex) latestEmp.remotePhotoUrl else null,
                    photoSyncStatus = PhotoSyncStatus.PENDING_UPLOAD,
                    photoUpdatedAt = now,
                    updatedAt = now
                )
            )
            syncItems.add(
                PendingPhotoSyncEntity(
                    employeeId = latestEmp.employeeId,
                    localFilePath = processed.file.absolutePath,
                    photoHash = processed.sha256Hex,
                    storageObjectPath = objectPath,
                    action = PhotoSyncAction.UPLOAD,
                    enqueuedAt = now
                )
            )
            pendingImportedResults.add(
                BulkPhotoItemResult(
                    candidate = candidate,
                    status = BulkPhotoItemStatus.IMPORTED_PENDING_SYNC,
                    detailMessage = "Saved locally (${processed.width}x${processed.height}), queued for cloud upload"
                )
            )
            latestEmp.photoPath?.let { oldPath ->
                if (oldPath != processed.file.absolutePath) {
                    oldPathsToClean.add(oldPath)
                }
            }
        }

        try {
            if (updates.isNotEmpty()) {
                employeeDao.applyBulkPhotoUpdatesAtomic(updates, syncItems)
            }
            oldPathsToClean.forEach { oldPath ->
                if (!isFileReferencedByAnyEmployee(oldPath)) {
                    runCatching { File(oldPath).delete() }
                }
            }
            itemResults.addAll(0, pendingImportedResults)
            BulkPhotoImportResult(
                importedCount = updates.size,
                skippedExistingCount = skippedExisting,
                skippedIdenticalCount = skippedIdentical,
                failedDecodeCount = failedDecode,
                queuedSyncCount = syncItems.size,
                itemResults = itemResults
            )
        } catch (t: Throwable) {
            newlySavedFiles.forEach { file ->
                if (!isFileReferencedByAnyEmployee(file.absolutePath)) {
                    runCatching { file.delete() }
                }
            }
            throw t
        }
    }

    suspend fun enrichBulkImportWithSyncResults(result: BulkPhotoImportResult): BulkPhotoImportResult =
        withContext(Dispatchers.IO) {
            val pendingMap = employeeDao.getPendingPhotoSyncsOnce()
                .associateBy { it.employeeId.trim().lowercase(Locale.ROOT) }
            val empMap = employeeDao.getAllEmployeesOnce()
                .associateBy { it.employeeId.trim().lowercase(Locale.ROOT) }

            val updatedItems = result.itemResults.map { item ->
                if (item.status != BulkPhotoItemStatus.IMPORTED_PENDING_SYNC) {
                    return@map item
                }
                val key = item.candidate.employee.employeeId.trim().lowercase(Locale.ROOT)
                val emp = empMap[key]
                val pending = pendingMap[key]
                when {
                    emp?.photoSyncStatus == PhotoSyncStatus.SYNCED && pending == null ->
                        item.copy(
                            status = BulkPhotoItemStatus.IMPORTED_AND_SYNCED,
                            detailMessage = "Saved locally & uploaded to Supabase Storage"
                        )
                    pending?.lastError?.isNotBlank() == true ->
                        item.copy(
                            status = BulkPhotoItemStatus.IMPORTED_PENDING_SYNC,
                            detailMessage = "Saved locally — upload pending retry: ${pending.lastError}"
                        )
                    else -> item
                }
            }
            val sortedItems = updatedItems.sortedBy { item ->
                when (item.status) {
                    BulkPhotoItemStatus.FAILED -> 0
                    BulkPhotoItemStatus.IMPORTED_PENDING_SYNC -> 1
                    BulkPhotoItemStatus.IMPORTED_AND_SYNCED -> 2
                    BulkPhotoItemStatus.SKIPPED_EXISTING -> 3
                    BulkPhotoItemStatus.SKIPPED_IDENTICAL -> 4
                }
            }
            result.copy(itemResults = sortedItems)
        }

    suspend fun syncPendingPhotos(): PhotoSyncSummary = withContext(Dispatchers.IO) {
        ensureFreshOwnerSession()
        photoSyncEngine.syncPendingPhotos()
    }

    suspend fun recoverPhotosFromSupabase(
        onProgress: (processed: Int, total: Int, detail: String) -> Unit = { _, _, _ -> }
    ): CloudRecoverySummary = withContext(Dispatchers.IO) {
        ensureFreshOwnerSession()
        photoSyncEngine.recoverPhotosFromSupabase(onProgress = onProgress)
    }

    suspend fun recoverMissingLocalPhotosFast(
        onProgress: (processed: Int, total: Int, detail: String) -> Unit = { _, _, _ -> }
    ): CloudRecoverySummary = withContext(Dispatchers.IO) {
        ensureFreshOwnerSession()
        photoSyncEngine.recoverMissingLocalPhotosFast(onProgress = onProgress)
    }

    suspend fun performFastFirstInstallSync(
        onProgress: (CloudSyncProgress) -> Unit = {}
    ): FastFirstInstallOutcome = withContext(Dispatchers.IO) {
        ensureFreshOwnerSession()
        ensureDefaultSectionSlots()
        if (!supabaseEmployeeClient.isConfigured() || !isNetworkConnected()) {
            return@withContext FastFirstInstallOutcome(usedFastEssentialPull = false)
        }
        val pendingEmployees = employeeDao.getPendingEmployeeSyncsOnce()
        val pendingPhotos = employeeDao.getPendingPhotoSyncsOnce()
        if (cachedOwnerSession != null && (pendingEmployees.isNotEmpty() || pendingPhotos.isNotEmpty())) {
            return@withContext FastFirstInstallOutcome(
                usedFastEssentialPull = false,
                needsFullMigrationOrAudit = true
            )
        }

        val fastResult = cloudSyncEngine.pullEssentialCloudRosterFirst(onProgress)
        fastResult.fold(
            onSuccess = { summary ->
                if (summary.remoteEmployeesCount > 0) {
                    settingsStore?.setInitialCloudPullDone(true)
                    settingsStore?.setLastCloudSyncTimestamp(System.currentTimeMillis())
                    FastFirstInstallOutcome(
                        usedFastEssentialPull = true,
                        essentialSummary = summary,
                        needsFullMigrationOrAudit = false
                    )
                } else {
                    FastFirstInstallOutcome(
                        usedFastEssentialPull = false,
                        essentialSummary = summary,
                        needsFullMigrationOrAudit = cachedOwnerSession != null
                    )
                }
            },
            onFailure = {
                FastFirstInstallOutcome(
                    usedFastEssentialPull = false,
                    needsFullMigrationOrAudit = true
                )
            }
        )
    }

    suspend fun syncDirectoryWithSupabase(
        isInitialInstallPull: Boolean = false,
        onProgress: (CloudSyncProgress) -> Unit = {}
    ): CloudDirectorySyncReport = withContext(Dispatchers.IO) {
        ensureFreshOwnerSession()
        ensureDefaultSectionSlots()
        if (!supabaseEmployeeClient.isConfigured() || !isNetworkConnected()) {
            return@withContext cloudSyncEngine.syncWithSupabase(
                isInitialInstallPull = isInitialInstallPull,
                onProgress = onProgress
            )
        }

        onProgress(CloudSyncProgress("Checking Supabase", "Checking database tables & Storage bucket...", 1, 6))
        val preHealth = cloudSyncEngine.inspectHealthOnly()
        val health = preHealth.getOrNull()
        if (health == null || health.permissionErrorMessage != null || !health.isSchemaHealthy) {
            return@withContext cloudSyncEngine.syncWithSupabase(
                isInitialInstallPull = isInitialInstallPull,
                precheckedHealth = health,
                onProgress = onProgress
            )
        }

        val photoUploadSummary = photoSyncEngine.syncPendingPhotos { done, total, detail ->
            onProgress(
                CloudSyncProgress(
                    stage = "Uploading Local Photos",
                    detail = detail,
                    processed = done,
                    total = total
                )
            )
        }

        // Upload any pending Section Management photos if Owner is signed in
        if (cachedOwnerSession != null) {
            val sectionPendingPhotos = employeeDao.getSectionProfilesOnce()
                .filter { !it.photoPath.isNullOrBlank() && !it.photoHash.isNullOrBlank() && it.remotePhotoUrl.isNullOrBlank() }
            sectionPendingPhotos.forEach { slot ->
                val localFile = File(slot.photoPath!!)
                if (localFile.exists() && localFile.length() > 0L) {
                    val objectPath = SupabaseConfig.buildSectionObjectPath(slot.slotKey, slot.photoHash!!)
                    supabaseClient.uploadPhoto(objectPath, localFile.readBytes()).onSuccess { url ->
                        employeeDao.upsertSectionProfile(
                            slot.copy(
                                remotePhotoUrl = url,
                                photoSyncStatus = PhotoSyncStatus.SYNCED,
                                pendingSync = true
                            )
                        )
                    }
                }
            }
        }

        val report = cloudSyncEngine.syncWithSupabase(
            isInitialInstallPull = isInitialInstallPull,
            photoSyncSummary = photoUploadSummary,
            precheckedHealth = health,
            onCloudWriteCommitted = { keys ->
                val stamp = System.currentTimeMillis()
                keys.forEach { key -> recentlyPushedTimestamps[key] = stamp }
                if (recentlyPushedTimestamps.size > 400) {
                    val cutoff = stamp - 15_000L
                    recentlyPushedTimestamps.entries.removeIf { it.value < cutoff }
                }
            },
            onProgress = onProgress
        )

        var finalReport = report
        if (report.schemaHealthy && !report.permissionDenied && !report.isOffline && report.isConfigured) {
            val recovery = photoSyncEngine.recoverMissingLocalPhotosFast { done, total, detail ->
                onProgress(
                    CloudSyncProgress(
                        stage = "Caching Cloud Photos",
                        detail = detail,
                        processed = done,
                        total = total
                    )
                )
            }
            val combinedErrors = (report.failedDetails + recovery.failedItems).distinct()
            finalReport = report.copy(
                photoDownloadedCount = recovery.downloadedCount,
                photoFailedCount = report.photoFailedCount + recovery.failedCount,
                failedDetails = combinedErrors,
                verificationPassed = report.verificationPassed && recovery.failedCount == 0 && combinedErrors.isEmpty(),
                errorMessage = report.errorMessage ?: recovery.failedItems.firstOrNull()
            )
            settingsStore?.setLastCloudSyncTimestamp(finalReport.executedAt)
        }
        onProgress(
            CloudSyncProgress(
                stage = if (finalReport.isFullySynced) "Verified Complete" else "Sync Finished",
                detail = finalReport.verificationMessage.ifBlank { finalReport.summaryMessage },
                processed = 6,
                total = 6
            )
        )
        finalReport
    }

    suspend fun computeStorageStats(): StorageCacheStats = withContext(Dispatchers.IO) {
        val coilDir = File(context.cacheDir, "coil_image_cache")
        val coilBytes = directorySizeBytes(coilDir)

        val photoDir = photoStorageDir()
        var photoBytes = 0L
        var photoCount = 0
        photoDir.listFiles()?.forEach { file ->
            if (file.isFile) {
                photoBytes += file.length()
                photoCount++
            }
        }
        StorageCacheStats(
            coilCacheBytes = coilBytes,
            offlinePhotoBytes = photoBytes,
            offlinePhotoCount = photoCount
        )
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    suspend fun clearImageCache(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val loader = context.applicationContext.imageLoader
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
            true
        }.getOrDefault(false)
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var sum = 0L
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        while (stack.isNotEmpty()) {
            val curr = stack.removeLast()
            if (curr.isFile) {
                sum += curr.length()
            } else if (curr.isDirectory) {
                curr.listFiles()?.forEach { stack.addLast(it) }
            }
        }
        return sum
    }

    private fun backupStorageDir(): File {
        return File(context.filesDir, "backups").apply {
            if (!exists()) mkdirs()
        }
    }

    private fun latestReportFile(): File = File(backupStorageDir(), "verified_roster_sync_report.json")

    suspend fun loadLastVerifiedRosterReport(): VerifiedRosterSyncReport? = withContext(Dispatchers.IO) {
        val file = latestReportFile()
        if (!file.exists()) return@withContext null
        runCatching { file.readText(Charsets.UTF_8) }
            .getOrNull()
            ?.let { VerifiedRosterSyncReport.fromJsonString(it) }
    }

    /**
     * Takes a complete pre-update ZIP backup (JSON + status history + all photos),
     * validates all 56 Excel records first, then executes an atomic Room transaction
     * matching strictly by Employee ID without overwriting existing photos or conflicts.
     */
    suspend fun syncVerifiedExcelRoster(
        overwriteConflicts: Boolean = false
    ): VerifiedRosterSyncReport = withContext(Dispatchers.IO) {
        if (!hasOwnerManagementAccess()) {
            val now = System.currentTimeMillis()
            return@withContext VerifiedRosterSyncReport(
                executedAt = now, backupFileName = null,
                sourceRecordCount = InitialEmployeeSeed.verifiedRecords.size,
                updatedIds = emptyList(), newlyAddedIds = emptyList(), unchangedIds = emptyList(),
                conflicts = emptyList(), unmatchedExisting = emptyList(),
                failed = listOf(FailedRosterRecord("AUTH", "Owner Authorization", ownerAccessDeniedMessage())),
                warnings = emptyList(), totalRecordsInDatabase = employeeDao.getAllEmployeesOnce().size
            )
        }
        val now = System.currentTimeMillis()
        val existingEmployees = employeeDao.getAllEmployeesOnce()
        val existingHistory = employeeDao.getAllStatusHistoryOnce()

        val plan = VerifiedRosterSyncEngine.buildSyncPlan(
            verifiedRecords = InitialEmployeeSeed.verifiedRecords,
            existingEmployees = existingEmployees,
            overwriteConflicts = overwriteConflicts,
            nowTimestamp = now
        )

        if (plan.isValidationFailed) {
            val failedReport = VerifiedRosterSyncReport(
                executedAt = now,
                backupFileName = null,
                sourceRecordCount = plan.sourceRecordCount,
                updatedIds = emptyList(),
                newlyAddedIds = emptyList(),
                unchangedIds = emptyList(),
                conflicts = plan.conflicts,
                unmatchedExisting = plan.unmatchedExisting,
                failed = plan.failed,
                warnings = plan.warnings,
                totalRecordsInDatabase = existingEmployees.size
            )
            runCatching { latestReportFile().writeText(failedReport.toJsonString(), Charsets.UTF_8) }
            return@withContext failedReport
        }

        var backupFileName: String? = null
        if (existingEmployees.isNotEmpty() && plan.hasChanges) {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))
            val backupFile = File(backupStorageDir(), "pre_excel_update_$stamp.zip")
            try {
                backupFile.outputStream().use { out ->
                    BackupZipArchive.writeZipBackup(out, existingEmployees, existingHistory)
                }
                if (!backupFile.exists() || backupFile.length() <= 0L) {
                    error("Pre-update ZIP backup was empty.")
                }
                backupFileName = backupFile.name
            } catch (t: Throwable) {
                runCatching { backupFile.delete() }
                val backupFailedReport = VerifiedRosterSyncReport(
                    executedAt = now,
                    backupFileName = null,
                    sourceRecordCount = plan.sourceRecordCount,
                    updatedIds = emptyList(),
                    newlyAddedIds = emptyList(),
                    unchangedIds = emptyList(),
                    conflicts = plan.conflicts,
                    unmatchedExisting = plan.unmatchedExisting,
                    failed = listOf(
                        FailedRosterRecord(
                            employeeId = "BACKUP",
                            fullName = "Pre-Update Backup",
                            reason = "Aborted safely before DB changes: ${t.message ?: "Backup failed"}"
                        )
                    ),
                    warnings = plan.warnings,
                    totalRecordsInDatabase = existingEmployees.size
                )
                runCatching { latestReportFile().writeText(backupFailedReport.toJsonString(), Charsets.UTF_8) }
                return@withContext backupFailedReport
            }
        }

        try {
            if (plan.hasChanges) {
                employeeDao.applyVerifiedRosterSyncAtomic(
                    toInsert = plan.toInsert,
                    toUpdate = plan.toUpdate,
                    historyEntries = plan.historyToInsert
                )
                if (overwriteConflicts) {
                    val syncNow = System.currentTimeMillis()
                    val queueItems = (plan.toInsert.map { it.employeeId } + plan.toUpdate.map { it.employeeId })
                        .distinct()
                        .map { PendingEmployeeSyncEntity(it, EmployeeSyncAction.UPSERT, enqueuedAt = syncNow) }
                    if (queueItems.isNotEmpty()) {
                        employeeDao.upsertPendingEmployeeSyncBatch(queueItems)
                    }
                }
            }
            val finalCount = employeeDao.getAllEmployeesOnce().size
            val report = VerifiedRosterSyncReport(
                executedAt = now,
                backupFileName = backupFileName,
                sourceRecordCount = plan.sourceRecordCount,
                updatedIds = plan.updatedIds,
                newlyAddedIds = plan.newlyAddedIds,
                unchangedIds = plan.unchangedIds,
                conflicts = plan.conflicts,
                unmatchedExisting = plan.unmatchedExisting,
                failed = emptyList(),
                warnings = plan.warnings,
                totalRecordsInDatabase = finalCount
            )
            runCatching { latestReportFile().writeText(report.toJsonString(), Charsets.UTF_8) }
            report
        } catch (t: Throwable) {
            val failedReport = VerifiedRosterSyncReport(
                executedAt = now,
                backupFileName = backupFileName,
                sourceRecordCount = plan.sourceRecordCount,
                updatedIds = emptyList(),
                newlyAddedIds = emptyList(),
                unchangedIds = emptyList(),
                conflicts = plan.conflicts,
                unmatchedExisting = plan.unmatchedExisting,
                failed = listOf(
                    FailedRosterRecord(
                        employeeId = "TRANSACTION",
                        fullName = "Database Transaction",
                        reason = "Rolled back cleanly without data loss: ${t.message ?: "Unknown error"}"
                    )
                ),
                warnings = plan.warnings,
                totalRecordsInDatabase = existingEmployees.size
            )
            runCatching { latestReportFile().writeText(failedReport.toJsonString(), Charsets.UTF_8) }
            failedReport
        }
    }

    suspend fun getLatestPreSyncBackupFile(): File? = withContext(Dispatchers.IO) {
        backupStorageDir().listFiles()
            ?.filter { it.isFile && it.name.startsWith("pre_excel_update_") && it.name.endsWith(".zip") }
            ?.maxByOrNull { it.lastModified() }
    }

    suspend fun exportJsonString(): String = withContext(Dispatchers.IO) {
        val list = employeeDao.getAllEmployeesOnce()
        val history = employeeDao.getAllStatusHistoryOnce()
        BackupSerializer.toJsonBackup(list, history, usePortablePhotoNames = false)
    }

    suspend fun exportCsvString(): String = withContext(Dispatchers.IO) {
        val list = employeeDao.getAllEmployeesOnce()
        BackupSerializer.toCsv(list)
    }

    suspend fun exportZipBackup(outputStream: OutputStream) = withContext(Dispatchers.IO) {
        val list = employeeDao.getAllEmployeesOnce()
        val history = employeeDao.getAllStatusHistoryOnce()
        BackupZipArchive.writeZipBackup(outputStream, list, history)
    }

    suspend fun importZipBackup(
        inputStream: InputStream,
        replaceExistingDatabase: Boolean
    ): ImportExecutionResult = withContext(Dispatchers.IO) {
        val stagingDir = File(context.cacheDir, "zip_restore_${System.currentTimeMillis()}")
        try {
            val extracted = BackupZipArchive.readZipBackup(inputStream, stagingDir)
            importEmployees(
                candidates = extracted.payload.employees,
                historyCandidates = extracted.payload.statusHistory,
                portablePhotoEntries = extracted.payload.portablePhotoEntries,
                stagedPhotoFiles = extracted.stagedPhotoFiles,
                replaceExistingDatabase = replaceExistingDatabase
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            ImportExecutionResult.Failure(t.message ?: "Invalid ZIP backup archive.")
        } finally {
            runCatching { stagingDir.deleteRecursively() }
        }
    }

    suspend fun importEmployees(
        candidates: List<EmployeeEntity>,
        historyCandidates: List<StatusHistoryEntity> = emptyList(),
        portablePhotoEntries: Map<String, String> = emptyMap(),
        stagedPhotoFiles: Map<String, File> = emptyMap(),
        replaceExistingDatabase: Boolean
    ): ImportExecutionResult = withContext(Dispatchers.IO) {
        if (!hasOwnerManagementAccess()) return@withContext ImportExecutionResult.Failure(ownerAccessDeniedMessage())
        val validation = EmployeeValidator.validateImportBatch(candidates)
        if (validation.validEmployees.isEmpty()) {
            val reason = validation.errors.firstOrNull()
                ?: "No valid employee records found in backup."
            return@withContext ImportExecutionResult.Failure(reason)
        }

        val photoDir = photoStorageDir()
        val newlyCreatedPhotoFiles = mutableListOf<File>()

        try {
            if (replaceExistingDatabase) {
                var restoredPhotos = 0
                val preparedEmployees = validation.validEmployees.map { emp ->
                    val promotedPath = resolveRestoredPhoto(
                        emp = emp,
                        portableEntry = portablePhotoEntries[emp.employeeId],
                        stagedPhotoFiles = stagedPhotoFiles,
                        photoDir = photoDir,
                        newlyCreatedTracker = newlyCreatedPhotoFiles
                    )
                    val computedHash = if (promotedPath != null) {
                        emp.photoHash ?: PhotoImageProcessor.sha256Hex(File(promotedPath))
                    } else null
                    if (promotedPath != null) restoredPhotos++
                    emp.copy(photoPath = promotedPath, photoHash = computedHash)
                }

                val validIds = preparedEmployees.map { it.employeeId.lowercase(Locale.ROOT) }.toSet()
                val validHistory = historyCandidates.filter {
                    validIds.contains(it.employeeId.trim().lowercase(Locale.ROOT))
                }

                employeeDao.replaceAllAtomic(preparedEmployees, validHistory)
                val syncNow = System.currentTimeMillis()
                employeeDao.upsertPendingEmployeeSyncBatch(
                    preparedEmployees.map {
                        PendingEmployeeSyncEntity(it.employeeId, EmployeeSyncAction.UPSERT, enqueuedAt = syncNow)
                    }
                )
                pruneOrphanPhotoFilesInternal(preparedEmployees.mapNotNull { it.photoPath }.toSet())

                ImportExecutionResult.Success(
                    ImportSummary(
                        importedCount = preparedEmployees.size,
                        skippedDuplicateCount = validation.batchDuplicateIds.size,
                        skippedInvalidCount = validation.invalidRowCount,
                        duplicateIds = validation.batchDuplicateIds,
                        restoredPhotosCount = restoredPhotos
                    )
                )
            } else {
                val existingIds = employeeDao.getAllEmployeesOnce()
                    .map { it.employeeId.trim().lowercase(Locale.ROOT) }
                    .toMutableSet()

                val toInsert = mutableListOf<EmployeeEntity>()
                val duplicateIds = mutableListOf<String>().apply { addAll(validation.batchDuplicateIds) }
                var restoredPhotos = 0

                for (emp in validation.validEmployees) {
                    val key = emp.employeeId.lowercase(Locale.ROOT)
                    if (!existingIds.add(key)) {
                        duplicateIds.add(emp.employeeId)
                        continue
                    }
                    val promotedPath = resolveRestoredPhoto(
                        emp = emp,
                        portableEntry = portablePhotoEntries[emp.employeeId],
                        stagedPhotoFiles = stagedPhotoFiles,
                        photoDir = photoDir,
                        newlyCreatedTracker = newlyCreatedPhotoFiles
                    )
                    val computedHash = if (promotedPath != null) {
                        emp.photoHash ?: PhotoImageProcessor.sha256Hex(File(promotedPath))
                    } else null
                    if (promotedPath != null) restoredPhotos++
                    toInsert.add(emp.copy(photoPath = promotedPath, photoHash = computedHash))
                }

                val insertedKeys = toInsert.map { it.employeeId.lowercase(Locale.ROOT) }.toSet()
                val historyToInsert = historyCandidates.filter {
                    insertedKeys.contains(it.employeeId.trim().lowercase(Locale.ROOT))
                }

                if (toInsert.isNotEmpty()) {
                    employeeDao.insertBatchWithHistory(toInsert, historyToInsert)
                    val syncNow = System.currentTimeMillis()
                    employeeDao.upsertPendingEmployeeSyncBatch(
                        toInsert.map {
                            PendingEmployeeSyncEntity(it.employeeId, EmployeeSyncAction.UPSERT, enqueuedAt = syncNow)
                        }
                    )
                }

                ImportExecutionResult.Success(
                    ImportSummary(
                        importedCount = toInsert.size,
                        skippedDuplicateCount = duplicateIds.size,
                        skippedInvalidCount = validation.invalidRowCount,
                        duplicateIds = duplicateIds,
                        restoredPhotosCount = restoredPhotos
                    )
                )
            }
        } catch (cancelled: CancellationException) {
            newlyCreatedPhotoFiles.forEach { file ->
                if (!isFileReferencedByAnyEmployee(file.absolutePath)) {
                    runCatching { file.delete() }
                }
            }
            throw cancelled
        } catch (t: Throwable) {
            newlyCreatedPhotoFiles.forEach { file ->
                if (!isFileReferencedByAnyEmployee(file.absolutePath)) {
                    runCatching { file.delete() }
                }
            }
            ImportExecutionResult.Failure("Import aborted safely without modifying database: ${t.message}")
        }
    }

    suspend fun pruneOrphanPhotoFiles(): Int = withContext(Dispatchers.IO) {
        val activePaths = employeeDao.getAllEmployeesOnce()
            .mapNotNull { it.photoPath }
            .toSet() + employeeDao.getSectionProfilesOnce().mapNotNull { it.photoPath }
        pruneOrphanPhotoFilesInternal(activePaths)
    }

    private suspend fun isFileReferencedByAnyEmployee(path: String): Boolean {
        return employeeDao.getAllEmployeesOnce().any { it.photoPath == path } ||
            employeeDao.getSectionProfilesOnce().any { it.photoPath == path }
    }

    private fun pruneOrphanPhotoFilesInternal(referencedPaths: Set<String>): Int {
        val dir = photoStorageDir()
        var deleted = 0
        dir.listFiles()?.forEach { file ->
            if (file.isFile && !referencedPaths.contains(file.absolutePath)) {
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    deleted++
                }
            }
        }
        return deleted
    }

    private fun resolveRestoredPhoto(
        emp: EmployeeEntity,
        portableEntry: String?,
        stagedPhotoFiles: Map<String, File>,
        photoDir: File,
        newlyCreatedTracker: MutableList<File>
    ): String? {
        val stagedFile = portableEntry?.let { stagedPhotoFiles[it] }
        if (stagedFile != null && stagedFile.exists()) {
            val safeId = emp.employeeId.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val dest = File(photoDir, "emp_${safeId}_${System.nanoTime()}.jpg")
            stagedFile.copyTo(dest, overwrite = true)
            newlyCreatedTracker.add(dest)
            return dest.absolutePath
        }
        return emp.photoPath?.takeIf { File(it).exists() }
    }

    suspend fun importExcelEmployees(
        candidates: List<EmployeeEntity>
    ): ImportExecutionResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val normalizedCandidates = candidates.map { emp ->
            emp.copy(
                department = Department.fromStorageOrAlias(emp.department).displayName,
                createdAt = now,
                updatedAt = now
            )
        }
        val history = normalizedCandidates.map { emp ->
            StatusHistoryEntity(
                employeeId = emp.employeeId.trim(),
                previousStatus = null,
                newStatus = emp.status,
                effectiveDate = emp.joiningDate.trim().ifBlank { todayIso() },
                remarks = emp.remarks.ifBlank { "Imported from Excel (${emp.department})" },
                changedAt = now
            )
        }
        importEmployees(
            candidates = normalizedCandidates,
            historyCandidates = history,
            replaceExistingDatabase = false
        )
    }

    private fun todayIso(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}
