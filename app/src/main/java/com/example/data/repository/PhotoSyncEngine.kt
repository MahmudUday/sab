package com.example.data.repository

import com.example.data.local.EmployeeDao
import com.example.data.model.EmployeeSyncAction
import com.example.data.model.PendingPhotoSyncEntity
import com.example.data.model.PhotoSyncAction
import com.example.data.model.PhotoSyncStatus
import com.example.data.remote.RemotePhotoRecord
import com.example.data.remote.SupabaseConfig
import com.example.data.remote.SupabasePhotoTransport
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.security.MessageDigest
import java.util.Locale

data class PhotoSyncSummary(
    val uploadedCount: Int = 0,
    val deduplicatedCount: Int = 0,
    val removedCount: Int = 0,
    val failedCount: Int = 0,
    val pendingRemaining: Int = 0,
    val skippedOffline: Boolean = false,
    val skippedUnconfigured: Boolean = false,
    val skippedOwnerAuth: Boolean = false,
    val failedItems: List<String> = emptyList(),
    val message: String = ""
)

data class CloudRecoverySummary(
    val downloadedCount: Int = 0,
    val skippedUnchangedCount: Int = 0,
    val skippedPendingLocalCount: Int = 0,
    val unmatchedRemoteCount: Int = 0,
    val failedCount: Int = 0,
    val failedItems: List<String> = emptyList(),
    val message: String = ""
)

class PhotoSyncEngine(
    private val employeeDao: EmployeeDao,
    private val supabase: SupabasePhotoTransport,
    private val photoDirProvider: () -> File,
    private val isOnline: () -> Boolean,
    private val canWriteToCloud: () -> Boolean = { true },
    private val saveDownloadedPhoto: (employeeId: String, bytes: ByteArray, photoDir: File) -> ProcessedPhotoResult? =
        { empId, bytes, dir -> PhotoImageProcessor.savePrecompressedBytes(empId, bytes, dir) }
) {
    private val syncMutex = Mutex()

    /**
     * Ensures any employee that has a local photo file without a confirmed cloud URL
     * is represented in photo_sync_queue so One-Click Sync never skips unqueued photos.
     */
    suspend fun enqueueMissingLocalPhotos(): Int {
        val employees = employeeDao.getAllEmployeesOnce()
        val existingPhotoQueueIds = employeeDao.getPendingPhotoSyncsOnce()
            .map { it.employeeId.trim().lowercase(Locale.ROOT) }
            .toSet()
        val deletingEmployeeIds = employeeDao.getPendingEmployeeSyncsOnce()
            .filter { it.action == EmployeeSyncAction.DELETE }
            .map { it.employeeId.trim().lowercase(Locale.ROOT) }
            .toSet()

        val toEnqueue = mutableListOf<PendingPhotoSyncEntity>()
        val now = System.currentTimeMillis()
        for (emp in employees) {
            val key = emp.employeeId.trim().lowercase(Locale.ROOT)
            if (key in existingPhotoQueueIds || key in deletingEmployeeIds) continue
            val localPath = emp.photoPath?.takeIf { it.isNotBlank() } ?: continue
            val localFile = File(localPath)
            if (!localFile.exists() || localFile.length() == 0L) continue
            val needsUpload = emp.remotePhotoUrl.isNullOrBlank() || emp.photoSyncStatus != PhotoSyncStatus.SYNCED
            if (!needsUpload) continue

            val resolvedHash = emp.photoHash?.takeIf { it.isNotBlank() }
                ?: runCatching { sha256FileHex(localFile) }.getOrNull()
                ?: continue
            toEnqueue.add(
                PendingPhotoSyncEntity(
                    employeeId = emp.employeeId,
                    localFilePath = localFile.absolutePath,
                    photoHash = resolvedHash,
                    storageObjectPath = SupabaseConfig.buildObjectPath(emp.employeeId, resolvedHash),
                    action = PhotoSyncAction.UPLOAD,
                    enqueuedAt = now
                )
            )
        }
        if (toEnqueue.isNotEmpty()) {
            employeeDao.upsertPendingPhotoSyncBatch(toEnqueue)
        }
        return toEnqueue.size
    }

    suspend fun syncPendingPhotos(
        onProgress: (processed: Int, total: Int, detail: String) -> Unit = { _, _, _ -> }
    ): PhotoSyncSummary = syncMutex.withLock {
        enqueueMissingLocalPhotos()
        val queue = employeeDao.getPendingPhotoSyncsOnce()
        if (queue.isEmpty()) {
            return@withLock PhotoSyncSummary(message = "All employee photos are up to date.")
        }
        if (!supabase.isConfigured()) {
            return@withLock PhotoSyncSummary(
                pendingRemaining = queue.size,
                skippedUnconfigured = true,
                message = "${queue.size} photo(s) queued locally. Configure SUPABASE_URL & SUPABASE_ANON_KEY in Secrets to sync."
            )
        }
        if (!isOnline()) {
            return@withLock PhotoSyncSummary(
                pendingRemaining = queue.size,
                skippedOffline = true,
                message = "Offline: ${queue.size} photo(s) safely queued for auto-sync when connected."
            )
        }
        if (!canWriteToCloud()) {
            return@withLock PhotoSyncSummary(
                pendingRemaining = queue.size,
                skippedOwnerAuth = true,
                message = "Read-only mode: ${queue.size} local photo(s) queued safely. Sign in as Owner in Settings to upload."
            )
        }

        var uploaded = 0
        var deduplicated = 0
        var removed = 0
        var failed = 0
        val failedItems = mutableListOf<String>()

        queue.forEachIndexed { index, item ->
            val employee = employeeDao.getEmployeeByIdIgnoreCase(item.employeeId)
            if (employee == null) {
                employeeDao.deletePendingPhotoSync(item.employeeId)
                onProgress(index + 1, queue.size, "Cleaned stale queue item for ID ${item.employeeId}")
                return@forEachIndexed
            }

            if (item.action == PhotoSyncAction.REMOVE) {
                onProgress(index + 1, queue.size, "Removing cloud photo for ID ${employee.employeeId}...")
                val res = supabase.deletePhotoReference(employee.employeeId, item.storageObjectPath.takeIf { it.isNotBlank() })
                if (res.isSuccess) {
                    employeeDao.deletePendingPhotoSync(item.employeeId)
                    removed++
                } else {
                    failed++
                    val errMsg = res.exceptionOrNull()?.message ?: "Failed to delete remote photo"
                    failedItems.add("Photo delete ID ${employee.employeeId}: $errMsg")
                    employeeDao.upsertPendingPhotoSync(
                        item.copy(
                            attemptCount = item.attemptCount + 1,
                            lastAttemptAt = System.currentTimeMillis(),
                            lastError = errMsg
                        )
                    )
                }
                return@forEachIndexed
            }

            // UPLOAD action
            val localFile = File(item.localFilePath)
            if (!localFile.exists() || localFile.length() == 0L) {
                employeeDao.deletePendingPhotoSync(item.employeeId)
                onProgress(index + 1, queue.size, "Skipped missing local photo for ID ${employee.employeeId}")
                return@forEachIndexed
            }

            // Duplicate upload prevention: skip if already synced with same hash
            if (employee.photoHash == item.photoHash &&
                employee.photoSyncStatus == PhotoSyncStatus.SYNCED &&
                !employee.remotePhotoUrl.isNullOrBlank()
            ) {
                employeeDao.deletePendingPhotoSync(item.employeeId)
                deduplicated++
                onProgress(index + 1, queue.size, "Skipped unchanged photo for ID ${employee.employeeId}")
                return@forEachIndexed
            }

            val objectPath = item.storageObjectPath.ifBlank {
                SupabaseConfig.buildObjectPath(employee.employeeId, item.photoHash)
            }

            onProgress(index + 1, queue.size, "Syncing photo for ID ${employee.employeeId} (${index + 1}/${queue.size})...")
            val uploadOutcome = runCatching {
                val alreadyInCloud = supabase.checkStorageObjectExists(objectPath).getOrDefault(false)
                val publicUrl = if (alreadyInCloud) {
                    deduplicated++
                    SupabaseConfig.buildPublicObjectUrl(objectPath)
                } else {
                    val bytes = localFile.readBytes()
                    val url = supabase.uploadPhoto(objectPath, bytes).getOrThrow()
                    uploaded++
                    url
                }

                val now = System.currentTimeMillis()
                supabase.upsertPhotoReference(
                    RemotePhotoRecord(
                        employeeId = employee.employeeId,
                        photoUrl = publicUrl,
                        storagePath = objectPath,
                        photoHash = item.photoHash,
                        updatedAt = now
                    )
                ).getOrThrow()

                // Only mark SYNCED if the employee still points to this hash or had no hash recorded yet
                val latestEmployee = employeeDao.getEmployeeById(employee.employeeId)
                if (latestEmployee == null ||
                    latestEmployee.photoHash.isNullOrBlank() ||
                    latestEmployee.photoHash == item.photoHash
                ) {
                    employeeDao.markPhotoSyncedAndDequeue(
                        employeeId = employee.employeeId,
                        photoPath = localFile.absolutePath,
                        photoHash = item.photoHash,
                        remotePhotoUrl = publicUrl,
                        photoUpdatedAt = now,
                        updatedAt = now
                    )
                }
            }

            if (uploadOutcome.isFailure) {
                failed++
                val errMsg = uploadOutcome.exceptionOrNull()?.message ?: "Upload error"
                failedItems.add("Photo upload ID ${employee.employeeId}: $errMsg")
                employeeDao.upsertPendingPhotoSync(
                    item.copy(
                        attemptCount = item.attemptCount + 1,
                        lastAttemptAt = System.currentTimeMillis(),
                        lastError = errMsg
                    )
                )
                employeeDao.updateEmployeePhotoMetadataOnly(
                    employeeId = employee.employeeId,
                    photoPath = employee.photoPath,
                    photoHash = employee.photoHash,
                    remotePhotoUrl = employee.remotePhotoUrl,
                    photoSyncStatus = PhotoSyncStatus.FAILED,
                    photoUpdatedAt = employee.photoUpdatedAt,
                    updatedAt = System.currentTimeMillis()
                )
            }
        }

        val remaining = employeeDao.getPendingPhotoSyncsOnce().size
        val summaryMsg = buildString {
            append("Photo sync: ")
            val parts = mutableListOf<String>()
            if (uploaded > 0) parts.add("$uploaded uploaded")
            if (deduplicated > 0) parts.add("$deduplicated deduplicated")
            if (removed > 0) parts.add("$removed removed")
            if (failed > 0) parts.add("$failed failed (retry ready)")
            if (parts.isEmpty()) parts.add("no changes")
            append(parts.joinToString(", "))
        }
        return@withLock PhotoSyncSummary(
            uploadedCount = uploaded,
            deduplicatedCount = deduplicated,
            removedCount = removed,
            failedCount = failed,
            pendingRemaining = remaining,
            failedItems = failedItems,
            message = summaryMsg
        )
    }

    suspend fun recoverPhotosFromSupabase(
        onProgress: (processed: Int, total: Int, detail: String) -> Unit = { _, _, _ -> }
    ): CloudRecoverySummary = syncMutex.withLock {
        if (!supabase.isConfigured()) {
            return@withLock CloudRecoverySummary(
                message = "Configure SUPABASE_URL and SUPABASE_ANON_KEY in Secrets to recover cloud photos."
            )
        }
        if (!isOnline()) {
            return@withLock CloudRecoverySummary(
                message = "Offline: connect to the internet to recover photos from Supabase."
            )
        }

        val remoteRecords = supabase.fetchRemotePhotoReferences().getOrElse { err ->
            return@withLock CloudRecoverySummary(
                failedCount = 1,
                failedItems = listOf("Cloud photo listing failed: ${err.message}"),
                message = "Cloud recovery failed: ${err.message}"
            )
        }

        if (remoteRecords.isEmpty()) {
            return@withLock CloudRecoverySummary(message = "No remote employee photos found in Supabase.")
        }

        val localEmployees = employeeDao.getAllEmployeesOnce()
            .associateBy { it.employeeId.trim().lowercase(Locale.ROOT) }
        val pendingIds = employeeDao.getPendingPhotoSyncsOnce()
            .map { it.employeeId.trim().lowercase(Locale.ROOT) }
            .toSet()

        val photoDir = photoDirProvider()
        var downloaded = 0
        var skippedUnchanged = 0
        var skippedPending = 0
        var unmatchedRemote = 0
        var failed = 0
        val failedItems = mutableListOf<String>()

        remoteRecords.forEachIndexed { index, remote ->
            val key = remote.employeeId.trim().lowercase(Locale.ROOT)
            val local = localEmployees[key]
            if (local == null) {
                unmatchedRemote++
                return@forEachIndexed
            }

            if (pendingIds.contains(key)) {
                skippedPending++
                return@forEachIndexed
            }

            val localFileExists = !local.photoPath.isNullOrBlank() && File(local.photoPath).exists()
            val hashMatches = remote.photoHash.isNotBlank() &&
                !local.photoHash.isNullOrBlank() &&
                local.photoHash.equals(remote.photoHash, ignoreCase = true)
            val urlMatches = remote.photoUrl.isNotBlank() &&
                local.remotePhotoUrl == remote.photoUrl

            if (localFileExists && (hashMatches || (remote.photoHash.isBlank() && urlMatches))) {
                skippedUnchanged++
                return@forEachIndexed
            }

            onProgress(index + 1, remoteRecords.size, "Downloading cloud photo for ID ${local.employeeId}...")
            val bytesResult = supabase.downloadPhotoBytes(
                storagePath = remote.storagePath.takeIf { it.isNotBlank() },
                photoUrl = remote.photoUrl.takeIf { it.isNotBlank() }
            )
            if (bytesResult.isFailure) {
                failed++
                failedItems.add("Download ID ${local.employeeId}: ${bytesResult.exceptionOrNull()?.message ?: "HTTP error"}")
                return@forEachIndexed
            }

            val rawBytes = bytesResult.getOrThrow()
            val saved = saveDownloadedPhoto(local.employeeId, rawBytes, photoDir)
            if (saved == null) {
                failed++
                failedItems.add("Download ID ${local.employeeId}: Could not decode image bytes")
                return@forEachIndexed
            }

            val oldLocalPath = local.photoPath
            val now = System.currentTimeMillis()
            val resolvedHash = remote.photoHash.ifBlank { saved.sha256Hex }
            employeeDao.updateEmployeePhotoMetadataOnly(
                employeeId = local.employeeId,
                photoPath = saved.file.absolutePath,
                photoHash = resolvedHash,
                remotePhotoUrl = remote.photoUrl.ifBlank { local.remotePhotoUrl },
                photoSyncStatus = PhotoSyncStatus.SYNCED,
                photoUpdatedAt = if (remote.updatedAt > 0L) remote.updatedAt else now,
                updatedAt = now
            )
            if (oldLocalPath != null && oldLocalPath != saved.file.absolutePath) {
                runCatching { File(oldLocalPath).delete() }
            }
            downloaded++
        }

        val msg = "Cloud recovery: $downloaded downloaded, $skippedUnchanged up-to-date" +
            (if (skippedPending > 0) ", $skippedPending local pending kept" else "") +
            (if (failed > 0) ", $failed failed" else "")

        return@withLock CloudRecoverySummary(
            downloadedCount = downloaded,
            skippedUnchangedCount = skippedUnchanged,
            skippedPendingLocalCount = skippedPending,
            unmatchedRemoteCount = unmatchedRemote,
            failedCount = failed,
            failedItems = failedItems,
            message = msg
        )
    }

    private fun sha256FileHex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
