package com.example.data.repository

import com.example.data.local.EmployeeDao
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmployeeSyncAction
import com.example.data.model.PhotoSyncStatus
import com.example.data.model.StatusHistoryEntity
import com.example.data.remote.RemotePhotoRecord
import com.example.data.remote.SupabaseConfig
import com.example.data.remote.SupabaseEmployeeRecord
import com.example.data.remote.SupabaseEmployeeTransport
import com.example.data.remote.SupabaseHistoryRecord
import com.example.data.remote.SupabasePhotoTransport
import com.example.data.remote.SupabaseSchemaSql
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.Locale

data class CloudDirectorySyncReport(
    val executedAt: Long = System.currentTimeMillis(),
    val isConfigured: Boolean = false,
    val isOffline: Boolean = false,
    val schemaHealthy: Boolean = false,
    val missingTables: List<String> = emptyList(),
    val bucketMismatchWarning: String? = null,
    val targetBucket: String = SupabaseConfig.DEFAULT_PHOTO_BUCKET,
    val remoteEmployeesBefore: Int = 0,
    val remoteEmployeesAfter: Int = 0,
    val localEmployeesAfter: Int = 0,
    val migratedToCloudCount: Int = 0,
    val patchedRemoteFieldsCount: Int = 0,
    val pulledToDeviceCount: Int = 0,
    val pushedDeletesCount: Int = 0,
    val storagePhotosFoundCount: Int = 0,
    val photosLinkedInCloudCount: Int = 0,
    val photosLinkedLocallyCount: Int = 0,
    val unmatchedPhotoFiles: List<String> = emptyList(),
    val pendingEmployeeQueueRemaining: Int = 0,
    val historyMigratedCount: Int = 0,
    val historyPulledCount: Int = 0,
    val errorMessage: String? = null,
    val summaryMessage: String = "",
    val sqlSchemaScript: String = SupabaseSchemaSql.SCRIPT
) {
    val isFullySynced: Boolean
        get() = isConfigured && !isOffline && schemaHealthy && errorMessage == null && pendingEmployeeQueueRemaining == 0
}

class EmployeeCloudSyncEngine(
    private val employeeDao: EmployeeDao,
    private val transport: SupabaseEmployeeTransport,
    private val photoTransport: SupabasePhotoTransport,
    private val isOnline: () -> Boolean,
    private val localFileExists: (String) -> Boolean = { path -> File(path).exists() }
) {
    private val syncMutex = Mutex()

    suspend fun syncWithSupabase(isInitialInstallPull: Boolean = false): CloudDirectorySyncReport =
        syncMutex.withLock {
            val now = System.currentTimeMillis()
            val pendingQueue = employeeDao.getPendingEmployeeSyncsOnce()

            if (!transport.isConfigured()) {
                return@withLock CloudDirectorySyncReport(
                    executedAt = now,
                    isConfigured = false,
                    pendingEmployeeQueueRemaining = pendingQueue.size,
                    localEmployeesAfter = employeeDao.getAllEmployeesOnce().size,
                    errorMessage = "SUPABASE_URL and SUPABASE_ANON_KEY are not configured.",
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

            val health = transport.inspectDatabaseHealth().getOrElse { err ->
                return@withLock CloudDirectorySyncReport(
                    executedAt = now,
                    isConfigured = true,
                    pendingEmployeeQueueRemaining = pendingQueue.size,
                    localEmployeesAfter = employeeDao.getAllEmployeesOnce().size,
                    errorMessage = err.message ?: "Failed to connect to Supabase.",
                    summaryMessage = "Supabase check failed: ${err.message}"
                )
            }

            val bucketWarning = if (health.bucketMismatchDetected) {
                "Secrets has SUPABASE_STORAGE_BUCKET='${health.configuredBucketRaw}'. App is targeting '${health.targetBucket}' automatically; update the Secret to 'employee-photos'."
            } else null

            val bucketPhotos = transport.listBucketPhotos().getOrDefault(emptyList())

            if (!health.isSchemaHealthy) {
                val missingList = health.missingTables.joinToString(", ")
                val localCount = employeeDao.getAllEmployeesOnce().size
                return@withLock CloudDirectorySyncReport(
                    executedAt = now,
                    isConfigured = true,
                    schemaHealthy = false,
                    missingTables = health.missingTables,
                    bucketMismatchWarning = bucketWarning,
                    targetBucket = health.targetBucket,
                    remoteEmployeesBefore = health.employeesTable.rowCountSampled,
                    remoteEmployeesAfter = health.employeesTable.rowCountSampled,
                    localEmployeesAfter = localCount,
                    storagePhotosFoundCount = maxOf(health.storageObjectsFound, bucketPhotos.size),
                    pendingEmployeeQueueRemaining = pendingQueue.size,
                    errorMessage = "Missing PostgreSQL table(s) in Supabase (PGRST205): $missingList. Run schema.sql in Supabase SQL Editor, then tap Sync Now.",
                    summaryMessage = "0 remote tables found ($missingList missing). Run SQL setup script to enable cloud sync."
                )
            }

            // 1. Flush queued DELETE mutations first so deleted records are not resurrected
            val deletedKeys = mutableSetOf<String>()
            var pushedDeletes = 0
            for (item in pendingQueue.filter { it.action == EmployeeSyncAction.DELETE }) {
                val delRes = transport.deleteEmployee(item.employeeId)
                if (delRes.isSuccess) {
                    employeeDao.deletePendingEmployeeSync(item.employeeId)
                    deletedKeys.add(normKey(item.employeeId))
                    pushedDeletes++
                } else {
                    employeeDao.upsertPendingEmployeeSync(
                        item.copy(
                            attemptCount = item.attemptCount + 1,
                            lastError = delRes.exceptionOrNull()?.message ?: "Delete sync error"
                        )
                    )
                }
            }

            val pendingUpsertItems = employeeDao.getPendingEmployeeSyncsOnce()
                .filter { it.action == EmployeeSyncAction.UPSERT }
            val pendingUpsertKeys = pendingUpsertItems.map { normKey(it.employeeId) }.toSet()

            // 2. Fetch authoritative cloud employees, history, and Storage + table photos
            val remoteEmployees = transport.fetchAllEmployees().getOrElse { err ->
                return@withLock CloudDirectorySyncReport(
                    executedAt = now,
                    isConfigured = true,
                    schemaHealthy = true,
                    bucketMismatchWarning = bucketWarning,
                    targetBucket = health.targetBucket,
                    localEmployeesAfter = employeeDao.getAllEmployeesOnce().size,
                    pushedDeletesCount = pushedDeletes,
                    storagePhotosFoundCount = bucketPhotos.size,
                    pendingEmployeeQueueRemaining = employeeDao.getPendingEmployeeSyncsOnce().size,
                    errorMessage = err.message ?: "Failed to fetch remote employees",
                    summaryMessage = "Cloud fetch failed: ${err.message}"
                )
            }

            val remoteHistory = transport.fetchAllStatusHistory().getOrDefault(emptyList())
            val tablePhotoRefs = runCatching {
                photoTransport.fetchRemotePhotoReferences().getOrDefault(emptyList())
            }.getOrDefault(emptyList())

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
            val photoRefsToUpsertCloud = mutableListOf<RemotePhotoRecord>()
            val toUpsertLocal = mutableListOf<EmployeeEntity>()
            val dequeuedUpsertEmployeeIds = mutableListOf<String>()

            var migratedToCloud = 0
            var patchedRemoteFields = 0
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

                val candidateUrl = remote?.photoUrl?.takeIf { it.isNotBlank() }
                    ?: local.remotePhotoUrl?.takeIf { it.isNotBlank() }
                    ?: matchedPhoto?.photoUrl?.takeIf { it.isNotBlank() }
                val candidateStoragePath = remote?.photoStoragePath?.takeIf { it.isNotBlank() }
                    ?: matchedPhoto?.storagePath?.takeIf { it.isNotBlank() }
                    ?: local.photoHash?.takeIf { it.isNotBlank() }?.let {
                        SupabaseConfig.buildObjectPath(local.employeeId, it)
                    }
                val candidateHash = remote?.photoHash?.takeIf { it.isNotBlank() }
                    ?: local.photoHash?.takeIf { it.isNotBlank() }
                    ?: matchedPhoto?.photoHash?.takeIf { it.isNotBlank() }

                if (remote == null) {
                    // Missing in Supabase -> migrate record without modifying local fields
                    val baseRecord = SupabaseEmployeeRecord.fromEntity(local).copy(
                        photoUrl = candidateUrl,
                        photoStoragePath = candidateStoragePath,
                        photoHash = candidateHash,
                        photoUpdatedAt = if (local.photoUpdatedAt > 0L) local.photoUpdatedAt else matchedPhoto?.updatedAt ?: 0L
                    )
                    toUpsertCloud.add(baseRecord)
                    migratedToCloud++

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
                        dequeuedUpsertEmployeeIds.add(local.employeeId)
                    }
                } else if (key in pendingUpsertKeys) {
                    val photoExplicitlyRemoved = local.photoSyncStatus == PhotoSyncStatus.NONE &&
                        local.photoPath.isNullOrBlank() &&
                        local.remotePhotoUrl.isNullOrBlank() &&
                        local.photoUpdatedAt > remote.photoUpdatedAt
                    val pushed = SupabaseEmployeeRecord.fromEntity(local).copy(
                        photoUrl = if (photoExplicitlyRemoved) null else (local.remotePhotoUrl?.takeIf { it.isNotBlank() } ?: candidateUrl),
                        photoStoragePath = if (photoExplicitlyRemoved) null else candidateStoragePath,
                        photoHash = if (photoExplicitlyRemoved) null else (local.photoHash?.takeIf { it.isNotBlank() } ?: candidateHash),
                        photoUpdatedAt = maxOf(local.photoUpdatedAt, remote.photoUpdatedAt)
                    )
                    toUpsertCloud.add(pushed)
                    patchedRemoteFields++
                    dequeuedUpsertEmployeeIds.add(local.employeeId)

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
                } else {
                    // Record exists on both sides & no pending local edit:
                    // 1) Never overwrite existing valid remote fields; only backfill blank remote fields or link unmatched Storage photo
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

                    val remoteNeedsBackfill = mergedPhone != remote.contactNumber ||
                        mergedJoining != remote.joiningDate ||
                        mergedDept != remote.department ||
                        mergedRemarks != remote.remarks ||
                        mergedPhotoUrl != remote.photoUrl ||
                        mergedStoragePath != remote.photoStoragePath ||
                        mergedPhotoHash != remote.photoHash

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
                        patchedRemoteFields++
                        if (remote.photoUrl.isNullOrBlank() && !mergedPhotoUrl.isNullOrBlank()) {
                            photosLinkedInCloud++
                        }
                    }

                    if (!mergedPhotoUrl.isNullOrBlank() && !mergedStoragePath.isNullOrBlank()) {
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

                    // 2) Pull authoritative Supabase state to local Room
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
                    }
                }
            }

            // 3B. Pull remote-only employees (fresh reinstall recovery or added from another device)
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
                if (remote.photoUrl.isNullOrBlank() && !resolvedUrl.isNullOrBlank()) {
                    toUpsertCloud.add(enrichedRemote)
                    photosLinkedInCloud++
                }
                if (!resolvedUrl.isNullOrBlank() && !resolvedPath.isNullOrBlank()) {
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

            val historyToPush = localHistory
                .filter { normKey(it.employeeId) !in deletedKeys }
                .filter { historyKey(it.employeeId, it.changedAt, it.newStatus.name) !in remoteHistoryKeys }
                .map { SupabaseHistoryRecord.fromEntity(it) }

            val historyToPull = remoteHistory
                .filter { normKey(it.employeeId) !in deletedKeys }
                .filter { historyKey(it.employeeId, it.changedAt, it.newStatus.name) !in localHistoryKeys }
                .map { it.toEntity() }

            // 5. Commit cloud changes first; if any cloud write fails, keep pending queue intact
            var writeError: String? = null
            if (toUpsertCloud.isNotEmpty()) {
                val res = transport.upsertEmployees(toUpsertCloud)
                if (res.isFailure) {
                    writeError = res.exceptionOrNull()?.message ?: "Failed to save employees to Supabase"
                }
            }
            if (writeError == null && photoRefsToUpsertCloud.isNotEmpty()) {
                transport.upsertPhotoReferencesBatch(photoRefsToUpsertCloud)
            }
            if (writeError == null && historyToPush.isNotEmpty()) {
                val histRes = transport.upsertStatusHistory(historyToPush)
                if (histRes.isFailure) {
                    writeError = histRes.exceptionOrNull()?.message ?: "Failed to upload status history"
                }
            }

            if (writeError != null) {
                val curRemoteCount = remoteEmployees.size
                return@withLock CloudDirectorySyncReport(
                    executedAt = now,
                    isConfigured = true,
                    schemaHealthy = true,
                    bucketMismatchWarning = bucketWarning,
                    targetBucket = health.targetBucket,
                    remoteEmployeesBefore = remoteEmployees.size,
                    remoteEmployeesAfter = curRemoteCount,
                    localEmployeesAfter = localEmployees.size,
                    pushedDeletesCount = pushedDeletes,
                    storagePhotosFoundCount = bucketPhotos.size,
                    unmatchedPhotoFiles = unmatchedPhotos,
                    pendingEmployeeQueueRemaining = employeeDao.getPendingEmployeeSyncsOnce().size,
                    errorMessage = writeError,
                    summaryMessage = "Cloud sync error: $writeError"
                )
            }

            // 6. Commit local Room pull & dequeue successfully pushed items
            if (toUpsertLocal.isNotEmpty() || historyToPull.isNotEmpty()) {
                employeeDao.applyRemoteCloudPullAtomic(toUpsertLocal, historyToPull)
            }
            dequeuedUpsertEmployeeIds.forEach { empId ->
                employeeDao.deletePendingEmployeeSync(empId)
            }

            val remoteCountAfter = transport.fetchAllEmployees()
                .map { it.size }
                .getOrElse { remoteByKey.size + migratedToCloud }
            val localCountAfter = employeeDao.getAllEmployeesOnce().size
            val queueRemaining = employeeDao.getPendingEmployeeSyncsOnce().size

            val summaryParts = buildList {
                if (migratedToCloud > 0) add("$migratedToCloud migrated to Supabase")
                if (patchedRemoteFields > 0) add("$patchedRemoteFields updated in cloud")
                if (pulledToDevice > 0) add("$pulledToDevice restored from cloud")
                val totalPhotosLinked = maxOf(photosLinkedInCloud, photosLinkedLocally)
                if (totalPhotosLinked > 0) add("$totalPhotosLinked photo(s) linked")
                if (pushedDeletes > 0) add("$pushedDeletes deleted")
                if (isEmpty()) add("$remoteCountAfter records in sync")
            }

            CloudDirectorySyncReport(
                executedAt = now,
                isConfigured = true,
                schemaHealthy = true,
                bucketMismatchWarning = bucketWarning,
                targetBucket = health.targetBucket,
                remoteEmployeesBefore = remoteEmployees.size,
                remoteEmployeesAfter = remoteCountAfter,
                localEmployeesAfter = localCountAfter,
                migratedToCloudCount = migratedToCloud,
                patchedRemoteFieldsCount = patchedRemoteFields,
                pulledToDeviceCount = pulledToDevice,
                pushedDeletesCount = pushedDeletes,
                storagePhotosFoundCount = maxOf(health.storageObjectsFound, bucketPhotos.size),
                photosLinkedInCloudCount = photosLinkedInCloud,
                photosLinkedLocallyCount = photosLinkedLocally,
                unmatchedPhotoFiles = unmatchedPhotos,
                pendingEmployeeQueueRemaining = queueRemaining,
                historyMigratedCount = historyToPush.size,
                historyPulledCount = historyToPull.size,
                summaryMessage = "Supabase sync: ${summaryParts.joinToString(" • ")}"
            )
        }

    private fun normKey(id: String): String = id.trim().lowercase(Locale.ROOT)

    private fun historyKey(employeeId: String, changedAt: Long, newStatus: String): String =
        "${normKey(employeeId)}|$changedAt|${newStatus.trim().uppercase(Locale.ROOT)}"
}
