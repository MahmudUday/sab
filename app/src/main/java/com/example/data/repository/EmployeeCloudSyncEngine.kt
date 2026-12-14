package com.example.data.repository

import com.example.data.local.EmployeeDao
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmployeeSyncAction
import com.example.data.model.PhotoSyncStatus
import com.example.data.model.SectionProfileEntity
import com.example.data.model.SectionSlot
import com.example.data.remote.PostgresChangeEvent
import com.example.data.remote.RealtimeOperation
import com.example.data.remote.RemotePhotoRecord
import com.example.data.remote.SupabaseConfig
import com.example.data.remote.SupabaseDatabaseHealth
import com.example.data.remote.SupabaseEmployeeMapper
import com.example.data.remote.SupabaseEmployeeRecord
import com.example.data.remote.SupabaseEmployeeTransport
import com.example.data.remote.SupabaseHistoryRecord
import com.example.data.remote.SupabasePhotoTransport
import com.example.data.remote.SupabaseSchemaSql
import com.example.data.remote.SupabaseSectionProfileRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.Locale

enum class RealtimeApplyOutcome {
    APPLIED_UPSERT,
    APPLIED_DELETE,
    IGNORED_ECHO,
    IGNORED_PENDING_LOCAL,
    NEEDS_FULL_SYNC,
    NO_OP
}

data class CloudSyncProgress(
    val stage: String,
    val detail: String = "",
    val processed: Int = 0,
    val total: Int = 0
) {
    val fraction: Float?
        get() = if (total > 0) (processed.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
}

data class CloudDirectorySyncReport(
    val executedAt: Long = System.currentTimeMillis(),
    val isConfigured: Boolean = false,
    val isOffline: Boolean = false,
    val readOnlyMode: Boolean = false,
    val schemaHealthy: Boolean = false,
    val permissionDenied: Boolean = false,
    val missingTables: List<String> = emptyList(),
    val bucketMismatchWarning: String? = null,
    val bucketAccessible: Boolean = true,
    val bucketError: String? = null,
    val targetBucket: String = SupabaseConfig.DEFAULT_PHOTO_BUCKET,
    val remoteEmployeesBefore: Int = 0,
    val remoteEmployeesAfter: Int = 0,
    val localEmployeesAfter: Int = 0,
    val migratedToCloudCount: Int = 0,
    val patchedRemoteFieldsCount: Int = 0,
    val unchangedCount: Int = 0,
    val pulledToDeviceCount: Int = 0,
    val pushedDeletesCount: Int = 0,
    val storagePhotosFoundCount: Int = 0,
    val photosLinkedInCloudCount: Int = 0,
    val photosLinkedLocallyCount: Int = 0,
    val photoUploadedCount: Int = 0,
    val photoDeduplicatedCount: Int = 0,
    val photoDownloadedCount: Int = 0,
    val photoFailedCount: Int = 0,
    val unmatchedPhotoFiles: List<String> = emptyList(),
    val failedDetails: List<String> = emptyList(),
    val pendingEmployeeQueueRemaining: Int = 0,
    val historyMigratedCount: Int = 0,
    val historyPulledCount: Int = 0,
    val sectionProfilesSyncedCount: Int = 0,
    val sectionProfilesTableAvailable: Boolean = true,
    val verificationPassed: Boolean = false,
    val verificationMessage: String = "",
    val errorMessage: String? = null,
    val summaryMessage: String = "",
    val sqlSchemaScript: String = SupabaseSchemaSql.SCRIPT,
    val syncedRemotePhotos: List<RemotePhotoRecord> = emptyList()
) {
    val isFullySynced: Boolean
        get() = isConfigured &&
            !isOffline &&
            schemaHealthy &&
            !permissionDenied &&
            verificationPassed &&
            errorMessage == null &&
            pendingEmployeeQueueRemaining == 0 &&
            photoFailedCount == 0 &&
            failedDetails.isEmpty()
}

class EmployeeCloudSyncEngine(
    private val employeeDao: EmployeeDao,
    private val transport: SupabaseEmployeeTransport,
    private val photoTransport: SupabasePhotoTransport,
    private val isOnline: () -> Boolean,
    private val canWriteToCloud: () -> Boolean = { true },
    private val localFileExists: (String) -> Boolean = { path -> File(path).exists() }
) {
    private val syncMutex = Mutex()
    @Volatile private var cachedHealth: SupabaseDatabaseHealth? = null
    @Volatile private var cachedHealthAt: Long = 0L

    suspend fun inspectHealthOnly(forceRefresh: Boolean = false): Result<SupabaseDatabaseHealth> {
        val now = System.currentTimeMillis()
        val cached = cachedHealth
        if (!forceRefresh && cached != null && now - cachedHealthAt < HEALTH_CACHE_TTL_MS) {
            return Result.success(cached)
        }
        return transport.inspectDatabaseHealth().onSuccess {
            cachedHealth = it
            cachedHealthAt = System.currentTimeMillis()
        }
    }

    private companion object {
        const val HEALTH_CACHE_TTL_MS = 120_000L
    }

    data class EssentialPullSummary(
        val remoteEmployeesCount: Int,
        val pulledToDeviceCount: Int,
        val linkedRemotePhotosCount: Int,
        val sectionProfilesSyncedCount: Int
    )

    /**
     * Ultra-fast first-install sync stage: fetches only essential employee profiles, remote photo URLs,
     * and section leadership slots in 3 parallel HTTP requests and commits immediately to Room so
     * the UI & Coil render live cloud data right away without waiting for Storage tree crawls or bulk JPEG downloads.
     */
    suspend fun pullEssentialCloudRosterFirst(
        onProgress: (CloudSyncProgress) -> Unit = {}
    ): Result<EssentialPullSummary> = syncMutex.withLock {
        try {
            check(transport.isConfigured()) { "Supabase is not configured." }
            check(isOnline()) { "Offline" }

            onProgress(CloudSyncProgress("Fast Cloud Sync", "Loading employee directory from Supabase...", 1, 3))
            val (remoteEmployeesRes, remoteSectionsRes, remoteHistoryRes) = coroutineScope {
                val empDef = async { transport.fetchAllEmployees() }
                val secDef = async { transport.fetchSectionProfiles() }
                val histDef = async { transport.fetchAllStatusHistory() }
                Triple(empDef.await(), secDef.await(), histDef.await())
            }

            val remoteEmployees = remoteEmployeesRes.getOrThrow()
            // Treat every essential first-install dataset as required. If history or section
            // profiles fail to load, let the caller fall back to the full audited sync instead
            // of marking the initial cloud pull complete with silently missing data.
            val remoteSections = remoteSectionsRes.getOrThrow()
            val remoteHistory = remoteHistoryRes.getOrThrow()
            val pendingQueue = employeeDao.getPendingEmployeeSyncsOnce()
            val pendingKeys = pendingQueue.map { normKey(it.employeeId) }.toSet()

            val localEmployees = employeeDao.getAllEmployeesOnce()
            val localByKey = localEmployees.associateBy { normKey(it.employeeId) }
            val remoteByKey = remoteEmployees.associateBy { normKey(it.employeeId) }

            val toUpsertLocal = mutableListOf<EmployeeEntity>()
            val staleSeedIdsToRemove = mutableListOf<String>()
            var pulledCount = 0
            var linkedPhotos = 0

            for (remote in remoteEmployees) {
                val key = normKey(remote.employeeId)
                if (key in pendingKeys) continue
                val local = localByKey[key]
                val localPhotoPath = local?.photoPath
                val localPhotoExists = !localPhotoPath.isNullOrBlank() && localFileExists(localPhotoPath)
                if (local == null ||
                    remote.updatedAt >= local.updatedAt ||
                    local.remotePhotoUrl != remote.photoUrl ||
                    local.fullName != remote.fullName ||
                    local.status != remote.status ||
                    local.contactNumber != remote.contactNumber
                ) {
                    toUpsertLocal.add(
                        remote.toEntity(
                            existingLocal = local,
                            localPhotoPathToKeep = if (localPhotoExists) localPhotoPath else null
                        )
                    )
                    pulledCount++
                }
                if (!remote.photoUrl.isNullOrBlank()) {
                    linkedPhotos++
                }
            }

            if (remoteEmployees.isNotEmpty() && pendingQueue.isEmpty() && !canWriteToCloud()) {
                localEmployees.forEach { local ->
                    if (normKey(local.employeeId) !in remoteByKey) {
                        staleSeedIdsToRemove.add(local.employeeId)
                    }
                }
            }

            val localHistoryKeys = employeeDao.getAllStatusHistoryOnce()
                .map { historyKey(it.employeeId, it.changedAt, it.newStatus.name) }
                .toSet()
            val historyToPull = remoteHistory
                .filter { historyKey(it.employeeId, it.changedAt, it.newStatus.name) !in localHistoryKeys }
                .map { it.toEntity() }

            if (toUpsertLocal.isNotEmpty() || historyToPull.isNotEmpty()) {
                employeeDao.applyRemoteCloudPullAtomic(toUpsertLocal, historyToPull)
            }
            if (staleSeedIdsToRemove.isNotEmpty()) {
                employeeDao.deleteEmployeesLocalCacheOnly(staleSeedIdsToRemove)
            }

            var sectionsSynced = 0
            if (remoteSectionsRes.isSuccess) {
                val remoteSectionsByKey = remoteSections
                    .associateBy { it.slotKey.lowercase(Locale.ROOT) }
                val localSections = employeeDao.getSectionProfilesOnce()
                    .associateBy { it.slotKey.lowercase(Locale.ROOT) }
                val sectionUpserts = mutableListOf<SectionProfileEntity>()
                for (slot in SectionSlot.entries) {
                    val k = slot.slotKey.lowercase(Locale.ROOT)
                    val remoteSlot = remoteSectionsByKey[k] ?: continue
                    val localSlot = localSections[k]
                    if (localSlot == null || (!localSlot.pendingSync && remoteSlot.updatedAt >= localSlot.updatedAt)) {
                        val keepPhoto = localSlot?.photoPath?.takeIf { localFileExists(it) }
                        sectionUpserts.add(
                            remoteSlot.toEntity(
                                existingLocal = localSlot,
                                localPhotoPathToKeep = keepPhoto
                            )
                        )
                        sectionsSynced++
                    }
                }
                if (sectionUpserts.isNotEmpty()) {
                    employeeDao.upsertSectionProfilesBatch(sectionUpserts)
                }
            }

            onProgress(
                CloudSyncProgress(
                    stage = "Essential Data Ready",
                    detail = "Loaded ${remoteEmployees.size} records (${linkedPhotos} photo links)",
                    processed = 3,
                    total = 3
                )
            )
            Result.success(
                EssentialPullSummary(
                    remoteEmployeesCount = remoteEmployees.size,
                    pulledToDeviceCount = pulledCount,
                    linkedRemotePhotosCount = linkedPhotos,
                    sectionProfilesSyncedCount = sectionsSynced
                )
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    /**
     * Applies a single Supabase Realtime `postgres_changes` payload directly into Room under [syncMutex],
     * protecting pending local edits and suppressing self-triggered echoes within [echoWindowMs].
     */
    suspend fun applyRealtimeEvent(
        event: PostgresChangeEvent,
        recentlyPushedAt: (String) -> Long? = { null },
        echoWindowMs: Long = 4_000L
    ): RealtimeApplyOutcome = syncMutex.withLock {
        val now = System.currentTimeMillis()
        when (event.table) {
            "employees" -> {
                val empId = event.employeeId ?: return@withLock RealtimeApplyOutcome.NO_OP
                val key = normKey(empId)
                val pushedAt = recentlyPushedAt(key)
                if (pushedAt != null && (now - pushedAt) <= echoWindowMs) {
                    val eventUpdated = event.updatedAtMs
                    if (eventUpdated == 0L || eventUpdated <= pushedAt + 1_500L) {
                        return@withLock RealtimeApplyOutcome.IGNORED_ECHO
                    }
                }

                val pendingEmp = employeeDao.getPendingEmployeeSyncsOnce()
                    .any { normKey(it.employeeId) == key }
                val pendingPhoto = employeeDao.getPendingPhotoSyncsOnce()
                    .any { normKey(it.employeeId) == key }
                if (pendingEmp || pendingPhoto) {
                    return@withLock RealtimeApplyOutcome.IGNORED_PENDING_LOCAL
                }

                if (event.operation == RealtimeOperation.DELETE) {
                    val existing = employeeDao.getEmployeeByIdIgnoreCase(empId)
                    if (existing != null) {
                        employeeDao.deleteEmployeesLocalCacheOnly(listOf(existing.employeeId))
                        return@withLock RealtimeApplyOutcome.APPLIED_DELETE
                    }
                    return@withLock RealtimeApplyOutcome.NO_OP
                }

                val remote = SupabaseEmployeeMapper.parseEmployeeMap(event.record)
                    ?: return@withLock RealtimeApplyOutcome.NEEDS_FULL_SYNC
                val local = employeeDao.getEmployeeByIdIgnoreCase(remote.employeeId)
                val keepLocalPhoto = local?.photoPath?.takeIf { localFileExists(it) }
                if (local == null ||
                    remote.updatedAt >= local.updatedAt ||
                    local.remotePhotoUrl != remote.photoUrl ||
                    local.fullName != remote.fullName ||
                    local.department != remote.department ||
                    local.status != remote.status ||
                    local.contactNumber != remote.contactNumber
                ) {
                    employeeDao.applyRemoteCloudPullAtomic(
                        upserts = listOf(
                            remote.toEntity(
                                existingLocal = local,
                                localPhotoPathToKeep = keepLocalPhoto
                            )
                        ),
                        historyToInsert = emptyList()
                    )
                    return@withLock RealtimeApplyOutcome.APPLIED_UPSERT
                }
                RealtimeApplyOutcome.NO_OP
            }
            "section_profiles" -> {
                val remoteSlot = SupabaseEmployeeMapper.parseSectionProfileMap(event.record)
                    ?: return@withLock RealtimeApplyOutcome.NEEDS_FULL_SYNC
                val localSlot = employeeDao.getSectionProfile(remoteSlot.slotKey)
                if (localSlot != null && localSlot.pendingSync) {
                    return@withLock RealtimeApplyOutcome.IGNORED_PENDING_LOCAL
                }
                if (localSlot == null || remoteSlot.updatedAt >= localSlot.updatedAt) {
                    val keepPhoto = localSlot?.photoPath?.takeIf { localFileExists(it) }
                    employeeDao.upsertSectionProfile(
                        remoteSlot.toEntity(
                            existingLocal = localSlot,
                            localPhotoPathToKeep = keepPhoto
                        )
                    )
                    return@withLock RealtimeApplyOutcome.APPLIED_UPSERT
                }
                RealtimeApplyOutcome.NO_OP
            }
            "employee_photos", "status_history" -> RealtimeApplyOutcome.NEEDS_FULL_SYNC
            else -> RealtimeApplyOutcome.NO_OP
        }
    }

    suspend fun syncWithSupabase(
        isInitialInstallPull: Boolean = false,
        photoSyncSummary: PhotoSyncSummary? = null,
        precheckedHealth: SupabaseDatabaseHealth? = null,
        onCloudWriteCommitted: (Set<String>) -> Unit = {},
        onProgress: (CloudSyncProgress) -> Unit = {}
    ): CloudDirectorySyncReport =
        syncMutex.withLock {
            val now = System.currentTimeMillis()
            val pendingQueue = employeeDao.getPendingEmployeeSyncsOnce()
            val pendingByKey = pendingQueue.associateBy { normKey(it.employeeId) }
            val photoUploaded = photoSyncSummary?.uploadedCount ?: 0
            val photoDeduplicated = photoSyncSummary?.deduplicatedCount ?: 0
            val photoFailedFromUpload = photoSyncSummary?.failedCount ?: 0
            val accumulatedErrors = mutableListOf<String>().apply {
                photoSyncSummary?.failedItems?.let { addAll(it) }
            }

            if (!transport.isConfigured()) {
                val diag = SupabaseConfig.configurationDiagnostic()
                    ?: "SUPABASE_URL and SUPABASE_ANON_KEY are not configured."
                return@withLock CloudDirectorySyncReport(
                    executedAt = now,
                    isConfigured = false,
                    pendingEmployeeQueueRemaining = pendingQueue.size,
                    localEmployeesAfter = employeeDao.getAllEmployeesOnce().size,
                    errorMessage = diag,
                    summaryMessage = "Supabase credentials missing in Secrets."
                )
            }

            if (!isOnline()) {
                return@withLock CloudDirectorySyncReport(
                    executedAt = now,
                    isConfigured = true,
                    isOffline = true,
                    pendingEmployeeQueueRemaining = pendingQueue.size,
                    localEmployeesAfter = employeeDao.getAllEmployeesOnce().size,
                    summaryMessage = "Offline: ${pendingQueue.size} directory change(s) queued safely for auto-sync."
                )
            }

            val health = precheckedHealth ?: run {
                onProgress(CloudSyncProgress("Checking Supabase", "Verifying PostgreSQL tables, RLS & Storage bucket...", 1, 6))
                transport.inspectDatabaseHealth().getOrElse { err ->
                    return@withLock CloudDirectorySyncReport(
                        executedAt = now,
                        isConfigured = true,
                        pendingEmployeeQueueRemaining = pendingQueue.size,
                        localEmployeesAfter = employeeDao.getAllEmployeesOnce().size,
                        photoUploadedCount = photoUploaded,
                        photoDeduplicatedCount = photoDeduplicated,
                        photoFailedCount = photoFailedFromUpload,
                        failedDetails = accumulatedErrors,
                        errorMessage = err.message ?: "Failed to connect to Supabase.",
                        summaryMessage = "Supabase check failed: ${err.message}"
                    )
                }
            }

            val bucketWarning = if (health.bucketMismatchDetected) {
                "Secrets has SUPABASE_STORAGE_BUCKET='${health.configuredBucketRaw}'. App is targeting '${health.targetBucket}' automatically; update the Secret to 'employee-photos'."
            } else null

            val permError = health.permissionErrorMessage
            if (permError != null) {
                val localCount = employeeDao.getAllEmployeesOnce().size
                return@withLock CloudDirectorySyncReport(
                    executedAt = now,
                    isConfigured = true,
                    schemaHealthy = false,
                    permissionDenied = true,
                    missingTables = health.missingTables,
                    bucketMismatchWarning = bucketWarning,
                    bucketAccessible = health.storageAccessible,
                    bucketError = health.storageError,
                    targetBucket = health.targetBucket,
                    localEmployeesAfter = localCount,
                    storagePhotosFoundCount = health.storageObjectsFound,
                    pendingEmployeeQueueRemaining = pendingQueue.size,
                    errorMessage = "Supabase permission/auth error ($permError). Verify SUPABASE_ANON_KEY in Secrets and run schema.sql GRANT/RLS statements in Supabase SQL Editor.",
                    summaryMessage = "Supabase permission or key error ($permError)."
                )
            }

            if (!health.isSchemaHealthy) {
                val missingList = health.missingTables.joinToString(", ")
                val localCount = employeeDao.getAllEmployeesOnce().size
                return@withLock CloudDirectorySyncReport(
                    executedAt = now,
                    isConfigured = true,
                    schemaHealthy = false,
                    missingTables = health.missingTables,
                    bucketMismatchWarning = bucketWarning,
                    bucketAccessible = health.storageAccessible,
                    bucketError = health.storageError,
                    targetBucket = health.targetBucket,
                    remoteEmployeesBefore = health.employeesTable.rowCountSampled,
                    remoteEmployeesAfter = health.employeesTable.rowCountSampled,
                    localEmployeesAfter = localCount,
                    storagePhotosFoundCount = health.storageObjectsFound,
                    pendingEmployeeQueueRemaining = pendingQueue.size,
                    errorMessage = "Missing PostgreSQL table(s) in Supabase (PGRST205): $missingList. Run schema.sql in Supabase SQL Editor, then tap Sync Now.",
                    summaryMessage = "PostgreSQL tables missing ($missingList). Run SQL setup script to enable cloud sync."
                )
            }

            val ownerWriteAllowed = canWriteToCloud()

            // 1. Flush queued DELETE mutations first ONLY when authenticated as Owner
            val deletedKeys = mutableSetOf<String>()
            var pushedDeletes = 0
            val deleteQueue = pendingQueue.filter { it.action == EmployeeSyncAction.DELETE }
            if (ownerWriteAllowed) {
                if (deleteQueue.isNotEmpty()) {
                    onProgress(CloudSyncProgress("Syncing Deletes", "Applying ${deleteQueue.size} pending delete(s)...", 0, deleteQueue.size))
                }
                deleteQueue.forEachIndexed { idx, item ->
                    val delRes = transport.deleteEmployee(item.employeeId)
                    if (delRes.isSuccess) {
                        employeeDao.deletePendingEmployeeSync(item.employeeId)
                        deletedKeys.add(normKey(item.employeeId))
                        pushedDeletes++
                    } else {
                        val errText = delRes.exceptionOrNull()?.message ?: "Delete sync error"
                        accumulatedErrors.add("Delete ID ${item.employeeId}: $errText")
                        employeeDao.upsertPendingEmployeeSync(
                            item.copy(
                                attemptCount = item.attemptCount + 1,
                                lastError = errText
                            )
                        )
                    }
                    onProgress(CloudSyncProgress("Syncing Deletes", "Processed delete ${idx + 1}/${deleteQueue.size}", idx + 1, deleteQueue.size))
                }
            } else {
                deleteQueue.forEach { deletedKeys.add(normKey(it.employeeId)) }
            }

            val pendingUpsertItems = employeeDao.getPendingEmployeeSyncsOnce()
                .filter { it.action == EmployeeSyncAction.UPSERT }
            val pendingUpsertKeys = pendingUpsertItems.map { normKey(it.employeeId) }.toSet()

            // 2. Fetch authoritative cloud employees, history, bucket photos, photo refs, and section profiles concurrently
            onProgress(CloudSyncProgress("Fetching Cloud State", "Reading remote directory, history & photos...", 2, 6))
            val (remoteEmployeesRes, remoteHistoryRes, bucketPhotosRes, tablePhotoRefsRes, remoteSectionsRes) = coroutineScope {
                val empDef = async { transport.fetchAllEmployees() }
                val histDef = async { transport.fetchAllStatusHistory() }
                // Routine sync uses employee_photos references and avoids a full Storage
                // tree crawl. Keep the expensive legacy bucket scan for initial recovery only.
                val bucketDef = async {
                    if (ownerWriteAllowed && isInitialInstallPull) transport.listBucketPhotos()
                    else Result.success(emptyList())
                }
                val photoRefDef = async {
                    try {
                        photoTransport.fetchRemotePhotoReferences()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        Result.failure(error)
                    }
                }
                val sectionsDef = async { transport.fetchSectionProfiles() }
                Tuple5(
                    empDef.await(),
                    histDef.await(),
                    bucketDef.await(),
                    photoRefDef.await(),
                    sectionsDef.await()
                )
            }

            val bucketPhotos = bucketPhotosRes.getOrDefault(emptyList())
            val effectiveBucketError = bucketPhotosRes.exceptionOrNull()?.message ?: health.storageError
            val bucketOk = health.storageAccessible && bucketPhotosRes.isSuccess

            val remoteEmployees = remoteEmployeesRes.getOrElse { err ->
                return@withLock CloudDirectorySyncReport(
                    executedAt = now,
                    isConfigured = true,
                    schemaHealthy = true,
                    bucketMismatchWarning = bucketWarning,
                    bucketAccessible = bucketOk,
                    bucketError = effectiveBucketError,
                    targetBucket = health.targetBucket,
                    localEmployeesAfter = employeeDao.getAllEmployeesOnce().size,
                    pushedDeletesCount = pushedDeletes,
                    storagePhotosFoundCount = bucketPhotos.size,
                    photoUploadedCount = photoUploaded,
                    photoDeduplicatedCount = photoDeduplicated,
                    photoFailedCount = photoFailedFromUpload,
                    failedDetails = accumulatedErrors,
                    pendingEmployeeQueueRemaining = employeeDao.getPendingEmployeeSyncsOnce().size,
                    errorMessage = err.message ?: "Failed to fetch remote employees",
                    summaryMessage = "Cloud fetch failed: ${err.message}"
                )
            }

            val remoteHistory = remoteHistoryRes.getOrDefault(emptyList())
            if (remoteHistoryRes.isFailure) {
                accumulatedErrors.add("Status history fetch: ${remoteHistoryRes.exceptionOrNull()?.message}")
            }

            val tablePhotoRefs = tablePhotoRefsRes.getOrDefault(emptyList())

            // Merge bucket Storage photos and employee_photos table references keyed by Employee ID
            val mergedPhotoByKey = linkedMapOf<String, RemotePhotoRecord>()
            bucketPhotos.forEach { rec ->
                val k = normKey(rec.employeeId)
                if (k.isNotEmpty() && k !in deletedKeys) {
                    mergedPhotoByKey[k] = rec
                }
            }
            tablePhotoRefs.forEach { ref ->
                val k = normKey(ref.employeeId)
                if (k.isNotEmpty() && k !in deletedKeys && ref.photoUrl.isNotBlank()) {
                    val existing = mergedPhotoByKey[k]
                    val shouldPreferRef = existing == null ||
                        ref.photoHash.isNotBlank() ||
                        ref.updatedAt > existing.updatedAt
                    if (shouldPreferRef) {
                        mergedPhotoByKey[k] = ref
                    }
                }
            }

            val localEmployees = employeeDao.getAllEmployeesOnce()
            val localByKey = localEmployees.associateBy { normKey(it.employeeId) }
            val remoteByKey = remoteEmployees
                .filterNot { normKey(it.employeeId) in deletedKeys }
                .associateBy { normKey(it.employeeId) }

            val allKnownEmployeeKeys = localByKey.keys + remoteByKey.keys
            val unmatchedPhotos = bucketPhotos
                .filter { normKey(it.employeeId) !in allKnownEmployeeKeys }
                .map { "${it.employeeId} (${it.storagePath})" }

            val toUpsertCloud = mutableListOf<SupabaseEmployeeRecord>()
            val cloudActionWasMigration = mutableSetOf<String>()
            val photoRefsToUpsertCloud = mutableListOf<RemotePhotoRecord>()
            val toUpsertLocal = mutableListOf<EmployeeEntity>()
            val staleSeedIdsToRemove = mutableListOf<String>()
            val candidateDequeueByKey = mutableMapOf<String, String>()

            var unchangedCount = 0
            var pulledToDevice = 0
            var photosLinkedInCloud = 0
            var photosLinkedLocally = 0

            // 3A. Reconcile all local employees against remote employees + Storage photos
            for (local in localEmployees) {
                val key = normKey(local.employeeId)
                if (key in deletedKeys) continue

                val remote = remoteByKey[key]
                val matchedPhoto = mergedPhotoByKey[key]
                val localPhotoExists = !local.photoPath.isNullOrBlank() && localFileExists(local.photoPath)

                val candidateUrl = local.remotePhotoUrl?.takeIf { it.isNotBlank() }
                    ?: remote?.photoUrl?.takeIf { it.isNotBlank() }
                    ?: matchedPhoto?.photoUrl?.takeIf { it.isNotBlank() }
                val candidateStoragePath = local.photoHash?.takeIf { it.isNotBlank() }?.let {
                    SupabaseConfig.buildObjectPath(local.employeeId, it)
                } ?: remote?.photoStoragePath?.takeIf { it.isNotBlank() }
                    ?: matchedPhoto?.storagePath?.takeIf { it.isNotBlank() }
                val candidateHash = local.photoHash?.takeIf { it.isNotBlank() }
                    ?: remote?.photoHash?.takeIf { it.isNotBlank() }
                    ?: matchedPhoto?.photoHash?.takeIf { it.isNotBlank() }

                if (remote == null) {
                    if (ownerWriteAllowed) {
                        val baseRecord = SupabaseEmployeeRecord.fromEntity(local).copy(
                            photoUrl = candidateUrl,
                            photoStoragePath = candidateStoragePath,
                            photoHash = candidateHash,
                            photoUpdatedAt = if (local.photoUpdatedAt > 0L) local.photoUpdatedAt else matchedPhoto?.updatedAt ?: 0L
                        )
                        toUpsertCloud.add(baseRecord)
                        cloudActionWasMigration.add(key)

                        if (candidateUrl != null && candidateStoragePath != null) {
                            photosLinkedInCloud++
                            photoRefsToUpsertCloud.add(
                                RemotePhotoRecord(
                                    employeeId = local.employeeId,
                                    photoUrl = candidateUrl,
                                    storagePath = candidateStoragePath,
                                    photoHash = candidateHash.orEmpty(),
                                    updatedAt = if (local.photoUpdatedAt > 0L) local.photoUpdatedAt else now
                                )
                            )
                        }

                        if (matchedPhoto != null && local.remotePhotoUrl.isNullOrBlank()) {
                            toUpsertLocal.add(
                                local.copy(
                                    remotePhotoUrl = matchedPhoto.photoUrl,
                                    photoHash = local.photoHash ?: matchedPhoto.photoHash.takeIf { it.isNotBlank() },
                                    photoSyncStatus = PhotoSyncStatus.SYNCED,
                                    photoUpdatedAt = if (local.photoUpdatedAt > 0L) local.photoUpdatedAt else now
                                )
                            )
                            photosLinkedLocally++
                        }

                        if (key in pendingUpsertKeys) {
                            candidateDequeueByKey[key] = local.employeeId
                        }
                    } else {
                        if (isInitialInstallPull && remoteEmployees.isNotEmpty() && pendingQueue.isEmpty()) {
                            staleSeedIdsToRemove.add(local.employeeId)
                        } else if (matchedPhoto != null && local.remotePhotoUrl.isNullOrBlank()) {
                            toUpsertLocal.add(
                                local.copy(
                                    remotePhotoUrl = matchedPhoto.photoUrl,
                                    photoHash = local.photoHash ?: matchedPhoto.photoHash.takeIf { it.isNotBlank() },
                                    photoSyncStatus = PhotoSyncStatus.SYNCED,
                                    photoUpdatedAt = if (local.photoUpdatedAt > 0L) local.photoUpdatedAt else now
                                )
                            )
                            photosLinkedLocally++
                        }
                    }
                } else if (key in pendingUpsertKeys) {
                    if (ownerWriteAllowed) {
                        val photoExplicitlyRemoved = local.photoSyncStatus == PhotoSyncStatus.NONE &&
                            local.photoPath.isNullOrBlank() &&
                            local.remotePhotoUrl.isNullOrBlank() &&
                            local.photoUpdatedAt > remote.photoUpdatedAt
                        val pushed = SupabaseEmployeeRecord.fromEntity(local).copy(
                            photoUrl = if (photoExplicitlyRemoved) null else candidateUrl,
                            photoStoragePath = if (photoExplicitlyRemoved) null else candidateStoragePath,
                            photoHash = if (photoExplicitlyRemoved) null else candidateHash,
                            photoUpdatedAt = maxOf(local.photoUpdatedAt, remote.photoUpdatedAt)
                        )
                        toUpsertCloud.add(pushed)
                        candidateDequeueByKey[key] = local.employeeId

                        if (local.remotePhotoUrl.isNullOrBlank() && !pushed.photoUrl.isNullOrBlank()) {
                            toUpsertLocal.add(
                                local.copy(
                                    remotePhotoUrl = pushed.photoUrl,
                                    photoHash = local.photoHash ?: pushed.photoHash,
                                    photoSyncStatus = PhotoSyncStatus.SYNCED,
                                    photoUpdatedAt = pushed.photoUpdatedAt
                                )
                            )
                            photosLinkedLocally++
                        }
                        if (!pushed.photoUrl.isNullOrBlank() && !pushed.photoStoragePath.isNullOrBlank()) {
                            photoRefsToUpsertCloud.add(
                                RemotePhotoRecord(
                                    employeeId = local.employeeId,
                                    photoUrl = pushed.photoUrl,
                                    storagePath = pushed.photoStoragePath,
                                    photoHash = pushed.photoHash.orEmpty(),
                                    updatedAt = maxOf(pushed.photoUpdatedAt, now)
                                )
                            )
                        }
                    }
                } else {
                    val mergedPhone = remote.contactNumber.ifBlank { local.contactNumber.trim() }
                    val mergedJoining = remote.joiningDate.ifBlank { local.joiningDate.trim() }
                    val mergedDept = remote.department.ifBlank { local.department.trim().ifBlank { "Electroplating" } }
                    val mergedRemarks = remote.remarks.ifBlank { local.remarks.trim() }
                    val mergedPhotoUrl = remote.photoUrl?.takeIf { it.isNotBlank() }
                        ?: matchedPhoto?.photoUrl?.takeIf { it.isNotBlank() }
                        ?: local.remotePhotoUrl?.takeIf { it.isNotBlank() }
                    val mergedStoragePath = remote.photoStoragePath?.takeIf { it.isNotBlank() }
                        ?: matchedPhoto?.storagePath?.takeIf { it.isNotBlank() }
                        ?: candidateStoragePath
                    val mergedPhotoHash = remote.photoHash?.takeIf { it.isNotBlank() }
                        ?: matchedPhoto?.photoHash?.takeIf { it.isNotBlank() }
                        ?: local.photoHash?.takeIf { it.isNotBlank() }

                    val remoteNeedsBackfill = ownerWriteAllowed && (
                        mergedPhone != remote.contactNumber ||
                            mergedJoining != remote.joiningDate ||
                            mergedDept != remote.department ||
                            mergedRemarks != remote.remarks ||
                            mergedPhotoUrl != remote.photoUrl ||
                            mergedStoragePath != remote.photoStoragePath ||
                            mergedPhotoHash != remote.photoHash
                        )

                    val mergedRemote = remote.copy(
                        department = mergedDept,
                        contactNumber = mergedPhone,
                        joiningDate = mergedJoining,
                        remarks = mergedRemarks,
                        photoUrl = mergedPhotoUrl,
                        photoStoragePath = mergedStoragePath,
                        photoHash = mergedPhotoHash,
                        photoUpdatedAt = if (remote.photoUpdatedAt > 0L) remote.photoUpdatedAt else local.photoUpdatedAt,
                        updatedAt = maxOf(remote.updatedAt, if (remoteNeedsBackfill) now else 0L)
                    )

                    if (remoteNeedsBackfill) {
                        toUpsertCloud.add(mergedRemote)
                        if (remote.photoUrl.isNullOrBlank() && !mergedPhotoUrl.isNullOrBlank()) {
                            photosLinkedInCloud++
                        }
                    }

                    if (ownerWriteAllowed && !mergedPhotoUrl.isNullOrBlank() && !mergedStoragePath.isNullOrBlank()) {
                        val existingRef = tablePhotoRefs.firstOrNull { normKey(it.employeeId) == key }
                        if (existingRef == null || existingRef.photoUrl != mergedPhotoUrl) {
                            photoRefsToUpsertCloud.add(
                                RemotePhotoRecord(
                                    employeeId = local.employeeId,
                                    photoUrl = mergedPhotoUrl,
                                    storagePath = mergedStoragePath,
                                    photoHash = mergedPhotoHash.orEmpty(),
                                    updatedAt = maxOf(mergedRemote.photoUpdatedAt, now)
                                )
                            )
                        }
                    }

                    val dataDiffersFromRemote = local.fullName != mergedRemote.fullName ||
                        local.designation != mergedRemote.designation ||
                        local.department != mergedRemote.department ||
                        local.contactNumber != mergedRemote.contactNumber ||
                        local.joiningDate != mergedRemote.joiningDate ||
                        local.remarks != mergedRemote.remarks ||
                        local.status != mergedRemote.status ||
                        local.leavingDate != mergedRemote.leavingDate ||
                        local.departureRemarks != mergedRemote.departureRemarks ||
                        local.needsVerification != mergedRemote.needsVerification

                    val photoUrlDiffers = !mergedPhotoUrl.isNullOrBlank() && local.remotePhotoUrl != mergedPhotoUrl

                    val shouldPullToLocal = isInitialInstallPull ||
                        mergedRemote.updatedAt > local.updatedAt ||
                        (mergedRemote.contactNumber.isNotBlank() && local.contactNumber.isBlank()) ||
                        (mergedRemote.joiningDate.isNotBlank() && local.joiningDate.isBlank()) ||
                        photoUrlDiffers

                    if (shouldPullToLocal && (dataDiffersFromRemote || photoUrlDiffers)) {
                        toUpsertLocal.add(
                            mergedRemote.toEntity(
                                existingLocal = local,
                                localPhotoPathToKeep = if (localPhotoExists) local.photoPath else null
                            )
                        )
                        if (dataDiffersFromRemote) pulledToDevice++
                        if (photoUrlDiffers) photosLinkedLocally++
                    } else if (!remoteNeedsBackfill) {
                        unchangedCount++
                    }
                }
            }

            // 3B. Pull remote-only employees
            for (remote in remoteEmployees) {
                val key = normKey(remote.employeeId)
                if (key in deletedKeys || key in localByKey) continue

                val matchedPhoto = mergedPhotoByKey[key]
                val resolvedUrl = remote.photoUrl?.takeIf { it.isNotBlank() }
                    ?: matchedPhoto?.photoUrl?.takeIf { it.isNotBlank() }
                val resolvedPath = remote.photoStoragePath?.takeIf { it.isNotBlank() }
                    ?: matchedPhoto?.storagePath?.takeIf { it.isNotBlank() }
                val resolvedHash = remote.photoHash?.takeIf { it.isNotBlank() }
                    ?: matchedPhoto?.photoHash?.takeIf { it.isNotBlank() }

                val enrichedRemote = remote.copy(
                    photoUrl = resolvedUrl,
                    photoStoragePath = resolvedPath,
                    photoHash = resolvedHash
                )
                if (ownerWriteAllowed && remote.photoUrl.isNullOrBlank() && !resolvedUrl.isNullOrBlank()) {
                    toUpsertCloud.add(enrichedRemote)
                    photosLinkedInCloud++
                }
                if (ownerWriteAllowed && !resolvedUrl.isNullOrBlank() && !resolvedPath.isNullOrBlank()) {
                    val existingRef = tablePhotoRefs.firstOrNull { normKey(it.employeeId) == key }
                    if (existingRef == null || existingRef.photoUrl != resolvedUrl) {
                        photoRefsToUpsertCloud.add(
                            RemotePhotoRecord(
                                employeeId = remote.employeeId,
                                photoUrl = resolvedUrl,
                                storagePath = resolvedPath,
                                photoHash = resolvedHash.orEmpty(),
                                updatedAt = maxOf(remote.photoUpdatedAt, now)
                            )
                        )
                    }
                }
                toUpsertLocal.add(enrichedRemote.toEntity(localPhotoPathToKeep = null))
                pulledToDevice++
                if (!resolvedUrl.isNullOrBlank()) photosLinkedLocally++
            }

            // 4. Reconcile status_history bidirectionally without duplicating rows
            val localHistory = employeeDao.getAllStatusHistoryOnce()
            val localHistoryKeys = localHistory.map { historyKey(it.employeeId, it.changedAt, it.newStatus.name) }.toSet()
            val remoteHistoryKeys = remoteHistory.map { historyKey(it.employeeId, it.changedAt, it.newStatus.name) }.toSet()

            val historyToPush = if (ownerWriteAllowed) {
                localHistory
                    .filter { normKey(it.employeeId) !in deletedKeys }
                    .filter { historyKey(it.employeeId, it.changedAt, it.newStatus.name) !in remoteHistoryKeys }
                    .map { SupabaseHistoryRecord.fromEntity(it) }
            } else {
                emptyList()
            }

            val historyToPull = remoteHistory
                .filter { normKey(it.employeeId) !in deletedKeys }
                .filter { historyKey(it.employeeId, it.changedAt, it.newStatus.name) !in localHistoryKeys }
                .map { it.toEntity() }

            // 4b. Reconcile Section Management leadership profiles cleanly (non-fatal if table not created yet)
            val sectionTableMissing = remoteSectionsRes.exceptionOrNull()?.message
                ?.contains("PGRST205_SECTION_PROFILES") == true
            val sectionTableAvailable = remoteSectionsRes.isSuccess
            var sectionSyncedCount = 0
            if (sectionTableAvailable) {
                val remoteSections = remoteSectionsRes.getOrDefault(emptyList())
                    .associateBy { it.slotKey.lowercase(Locale.ROOT) }
                val localSections = employeeDao.getSectionProfilesOnce()
                    .associateBy { it.slotKey.lowercase(Locale.ROOT) }

                val sectionPushes = mutableListOf<SupabaseSectionProfileRecord>()
                val sectionLocalUpserts = mutableListOf<SectionProfileEntity>()

                for (slot in SectionSlot.entries) {
                    val key = slot.slotKey.lowercase(Locale.ROOT)
                    val localSlot = localSections[key]
                    val remoteSlot = remoteSections[key]
                    when {
                        remoteSlot != null && (localSlot == null || (!localSlot.pendingSync && remoteSlot.updatedAt > localSlot.updatedAt)) -> {
                            val keepLocalPhoto = localSlot?.photoPath?.takeIf { localFileExists(it) }
                            sectionLocalUpserts.add(
                                remoteSlot.toEntity(
                                    existingLocal = localSlot,
                                    localPhotoPathToKeep = keepLocalPhoto
                                )
                            )
                            sectionSyncedCount++
                        }
                        ownerWriteAllowed && localSlot != null && (localSlot.pendingSync || (remoteSlot == null && localSlot.isAssigned) || (remoteSlot != null && localSlot.updatedAt > remoteSlot.updatedAt)) -> {
                            sectionPushes.add(SupabaseSectionProfileRecord.fromEntity(localSlot))
                            sectionLocalUpserts.add(localSlot.copy(pendingSync = false))
                        }
                    }
                }

                if (ownerWriteAllowed && sectionPushes.isNotEmpty()) {
                    val secPushRes = transport.upsertSectionProfiles(sectionPushes)
                    if (secPushRes.isSuccess) {
                        sectionSyncedCount += sectionPushes.size
                        employeeDao.upsertSectionProfilesBatch(sectionLocalUpserts)
                    }
                } else if (sectionLocalUpserts.isNotEmpty()) {
                    employeeDao.upsertSectionProfilesBatch(sectionLocalUpserts)
                }
            } else if (!sectionTableMissing && remoteSectionsRes.isFailure) {
                accumulatedErrors.add("Section profiles fetch: ${remoteSectionsRes.exceptionOrNull()?.message}")
            }

            // 5. Commit cloud writes ONLY when authenticated as Owner
            var migratedToCloud = 0
            var patchedRemoteFields = 0
            val succeededCloudKeys = mutableSetOf<String>()
            val failedCloudKeys = mutableSetOf<String>()

            if (ownerWriteAllowed && toUpsertCloud.isNotEmpty()) {
                val chunks = toUpsertCloud.chunked(25)
                var processedUpserts = 0
                for (chunk in chunks) {
                    onProgress(
                        CloudSyncProgress(
                            stage = "Uploading Employee Records",
                            detail = "Syncing records (${processedUpserts + chunk.size}/${toUpsertCloud.size})...",
                            processed = processedUpserts + chunk.size,
                            total = toUpsertCloud.size
                        )
                    )
                    val chunkRes = transport.upsertEmployees(chunk)
                    if (chunkRes.isSuccess) {
                        chunk.forEach { rec ->
                            val k = normKey(rec.employeeId)
                            succeededCloudKeys.add(k)
                            if (k in cloudActionWasMigration) migratedToCloud++ else patchedRemoteFields++
                        }
                    } else {
                        for (rec in chunk) {
                            val singleRes = transport.upsertEmployees(listOf(rec))
                            val k = normKey(rec.employeeId)
                            if (singleRes.isSuccess) {
                                succeededCloudKeys.add(k)
                                if (k in cloudActionWasMigration) migratedToCloud++ else patchedRemoteFields++
                            } else {
                                failedCloudKeys.add(k)
                                val prevAttempts = pendingByKey[k]?.attemptCount ?: 0
                                val errText = singleRes.exceptionOrNull()?.message ?: "Upsert failed"
                                accumulatedErrors.add("Employee ID ${rec.employeeId}: $errText")
                                employeeDao.upsertPendingEmployeeSync(
                                    com.example.data.model.PendingEmployeeSyncEntity(
                                        employeeId = rec.employeeId,
                                        action = EmployeeSyncAction.UPSERT,
                                        attemptCount = prevAttempts + 1,
                                        lastError = errText,
                                        enqueuedAt = pendingByKey[k]?.enqueuedAt ?: now,
                                        lastAttemptAt = now
                                    )
                                )
                            }
                        }
                    }
                    processedUpserts += chunk.size
                }
            }

            if (ownerWriteAllowed && photoRefsToUpsertCloud.isNotEmpty()) {
                onProgress(
                    CloudSyncProgress(
                        stage = "Linking Photo URLs",
                        detail = "Linking ${photoRefsToUpsertCloud.size} photo reference(s)...",
                        processed = photoRefsToUpsertCloud.size,
                        total = photoRefsToUpsertCloud.size
                    )
                )
                val refRes = transport.upsertPhotoReferencesBatch(photoRefsToUpsertCloud)
                if (refRes.isFailure) {
                    accumulatedErrors.add("employee_photos link error: ${refRes.exceptionOrNull()?.message}")
                }
            }

            var historyMigratedOk = 0
            if (ownerWriteAllowed && historyToPush.isNotEmpty()) {
                onProgress(
                    CloudSyncProgress(
                        stage = "Syncing Status History",
                        detail = "Uploading ${historyToPush.size} status history event(s)...",
                        processed = historyToPush.size,
                        total = historyToPush.size
                    )
                )
                val histRes = transport.upsertStatusHistory(historyToPush)
                if (histRes.isSuccess) {
                    historyMigratedOk = historyToPush.size
                } else {
                    accumulatedErrors.add("status_history sync error: ${histRes.exceptionOrNull()?.message}")
                }
            }

            // 6. Commit local Room pull & dequeue ONLY employees whose cloud write did not fail
            if (toUpsertLocal.isNotEmpty() || historyToPull.isNotEmpty()) {
                employeeDao.applyRemoteCloudPullAtomic(toUpsertLocal, historyToPull)
            }
            if (staleSeedIdsToRemove.isNotEmpty()) {
                employeeDao.deleteEmployeesLocalCacheOnly(staleSeedIdsToRemove)
            }
            if (ownerWriteAllowed) {
                candidateDequeueByKey.forEach { (key, empId) ->
                    if (key !in failedCloudKeys) {
                        employeeDao.deletePendingEmployeeSync(empId)
                    }
                }
                val committedKeys = succeededCloudKeys + deletedKeys
                if (committedKeys.isNotEmpty()) {
                    onCloudWriteCommitted(committedKeys)
                }
            }

            // 7. Post-upload verification read: skip redundant fetch if nothing changed remotely and read is already fresh
            onProgress(CloudSyncProgress("Verifying Cloud Sync", "Verifying Supabase records & photo links...", 5, 6))
            val remoteMutationsApplied = migratedToCloud > 0 ||
                patchedRemoteFields > 0 ||
                pushedDeletes > 0 ||
                photoUploaded > 0 ||
                photoRefsToUpsertCloud.isNotEmpty()
            val verifyEmployeesRes = if (remoteMutationsApplied) {
                transport.fetchAllEmployees()
            } else {
                Result.success(remoteEmployees)
            }
            val latestLocalEmployees = employeeDao.getAllEmployeesOnce()
            val queueRemaining = employeeDao.getPendingEmployeeSyncsOnce().size

            var verificationPassed = false
            var verificationMessage = ""
            var verifiedRemoteCount = remoteEmployees.size
            var verifiedCloudPhotoLinks = 0
            val storageCountAfter = maxOf(health.storageObjectsFound, bucketPhotos.size)

            if (verifyEmployeesRes.isFailure) {
                val vErr = verifyEmployeesRes.exceptionOrNull()?.message ?: "Unknown verification error"
                accumulatedErrors.add("Post-sync verification failed: $vErr")
                verificationMessage = "Verification failed: could not re-read Supabase records ($vErr)."
            } else {
                val remoteAfter = verifyEmployeesRes.getOrThrow()
                verifiedRemoteCount = remoteAfter.size
                val remoteAfterByKey = remoteAfter.associateBy { normKey(it.employeeId) }
                verifiedCloudPhotoLinks = remoteAfter.count { !it.photoUrl.isNullOrBlank() }

                if (!ownerWriteAllowed) {
                    val pendingPhotoCount = employeeDao.getPendingPhotoSyncsOnce().size
                    when {
                        verifiedRemoteCount == 0 && latestLocalEmployees.isNotEmpty() -> {
                            verificationPassed = false
                            verificationMessage = "Supabase has 0 records. Sign in as Owner in Settings to upload ${latestLocalEmployees.size} local records."
                        }
                        queueRemaining > 0 || pendingPhotoCount > 0 -> {
                            verificationPassed = false
                            verificationMessage = "Read-only sync pulled $verifiedRemoteCount record(s). Sign in as Owner in Settings to upload local queued changes."
                        }
                        accumulatedErrors.isNotEmpty() -> {
                            verificationPassed = false
                            verificationMessage = "Read-only sync completed with ${accumulatedErrors.size} warning(s): ${accumulatedErrors.first()}"
                        }
                        else -> {
                            verificationPassed = true
                            verificationMessage = "Verified $verifiedRemoteCount employee record(s) & $verifiedCloudPhotoLinks cloud photo link(s) synced (Read-Only mode)."
                        }
                    }
                } else {
                    val missingInCloud = latestLocalEmployees
                        .filter { normKey(it.employeeId) !in deletedKeys }
                        .filter { normKey(it.employeeId) !in remoteAfterByKey }
                        .map { it.employeeId }

                    val brokenPhotoLinks = latestLocalEmployees
                        .filter { !it.remotePhotoUrl.isNullOrBlank() }
                        .filter { emp ->
                            val remoteRow = remoteAfterByKey[normKey(emp.employeeId)]
                            remoteRow == null || remoteRow.photoUrl.isNullOrBlank()
                        }
                        .map { it.employeeId }

                    verificationPassed = missingInCloud.isEmpty() &&
                        brokenPhotoLinks.isEmpty() &&
                        accumulatedErrors.isEmpty() &&
                        queueRemaining == 0

                    verificationMessage = when {
                        missingInCloud.isNotEmpty() ->
                            "Verification mismatch: ${missingInCloud.size} local ID(s) still missing in Supabase (${missingInCloud.take(5).joinToString(", ")})."
                        brokenPhotoLinks.isNotEmpty() ->
                            "Verification mismatch: ${brokenPhotoLinks.size} photo URL(s) missing in Supabase (${brokenPhotoLinks.take(5).joinToString(", ")})."
                        accumulatedErrors.isNotEmpty() ->
                            "Synced with ${accumulatedErrors.size} error(s): ${accumulatedErrors.first()}"
                        queueRemaining > 0 ->
                            "$queueRemaining queued item(s) still pending retry."
                        else ->
                            "Verified $verifiedRemoteCount employee record(s) & $verifiedCloudPhotoLinks cloud photo link(s) live in Supabase."
                    }
                }
            }

            val topErrorMessage = accumulatedErrors.firstOrNull()
                ?: if (ownerWriteAllowed && !verificationPassed && verificationMessage.isNotBlank()) verificationMessage else null

            val summaryParts = buildList {
                if (migratedToCloud > 0) add("$migratedToCloud uploaded to Supabase")
                if (patchedRemoteFields > 0) add("$patchedRemoteFields updated in cloud")
                if (pulledToDevice > 0) add("$pulledToDevice pulled to device")
                if (photoUploaded > 0) add("$photoUploaded photo(s) uploaded")
                if (photosLinkedInCloud > 0) add("$photosLinkedInCloud photo(s) linked")
                if (pushedDeletes > 0) add("$pushedDeletes deleted")
                if (unchangedCount > 0 && isEmpty()) add("$unchangedCount unchanged")
                if (isEmpty()) add("$verifiedRemoteCount records in sync")
            }

            val headline = when {
                topErrorMessage != null -> "Cloud sync incomplete: $topErrorMessage"
                !ownerWriteAllowed && !verificationPassed -> verificationMessage
                !ownerWriteAllowed -> "Read-only sync complete: ${summaryParts.joinToString(" • ")}"
                else -> "Verified Supabase sync: ${summaryParts.joinToString(" • ")}"
            }

            CloudDirectorySyncReport(
                executedAt = now,
                isConfigured = true,
                readOnlyMode = !ownerWriteAllowed,
                schemaHealthy = true,
                bucketMismatchWarning = bucketWarning,
                bucketAccessible = bucketOk,
                bucketError = effectiveBucketError,
                targetBucket = health.targetBucket,
                remoteEmployeesBefore = remoteEmployees.size,
                remoteEmployeesAfter = verifiedRemoteCount,
                localEmployeesAfter = latestLocalEmployees.size,
                migratedToCloudCount = migratedToCloud,
                patchedRemoteFieldsCount = patchedRemoteFields,
                unchangedCount = unchangedCount,
                pulledToDeviceCount = pulledToDevice,
                pushedDeletesCount = pushedDeletes,
                storagePhotosFoundCount = storageCountAfter,
                photosLinkedInCloudCount = maxOf(photosLinkedInCloud, verifiedCloudPhotoLinks),
                photosLinkedLocallyCount = photosLinkedLocally,
                photoUploadedCount = photoUploaded,
                photoDeduplicatedCount = photoDeduplicated,
                photoFailedCount = photoFailedFromUpload,
                unmatchedPhotoFiles = unmatchedPhotos,
                failedDetails = accumulatedErrors,
                pendingEmployeeQueueRemaining = queueRemaining,
                historyMigratedCount = historyMigratedOk,
                historyPulledCount = historyToPull.size,
                sectionProfilesSyncedCount = sectionSyncedCount,
                sectionProfilesTableAvailable = sectionTableAvailable,
                verificationPassed = verificationPassed,
                verificationMessage = verificationMessage,
                errorMessage = topErrorMessage,
                summaryMessage = headline,
                syncedRemotePhotos = mergedPhotoByKey.values.toList()
            )
        }

    private data class Tuple5<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )

    private fun normKey(id: String): String = id.trim().lowercase(Locale.ROOT)

    private fun historyKey(employeeId: String, changedAt: Long, newStatus: String): String =
        "${normKey(employeeId)}|$changedAt|${newStatus.trim().uppercase(Locale.ROOT)}"
}
