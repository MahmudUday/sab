package com.example.data.repository

import com.example.data.local.EmployeeDao
import com.example.data.model.EmployeeSyncAction
import com.example.data.model.PendingPhotoSyncEntity
import com.example.data.model.PhotoSyncAction
import com.example.data.model.PhotoSyncStatus
import com.example.data.remote.RemotePhotoRecord
import com.example.data.remote.SupabaseConfig
import com.example.data.remote.SupabasePhotoTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Collections
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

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

    companion object {
        private const val PHOTO_CONCURRENCY = 4
    }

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

        val uploaded = AtomicInteger(0)
        val deduplicated = AtomicInteger(0)
        val removed = AtomicInteger(0)
        val failed = AtomicInteger(0)
        val completedCount = AtomicInteger(0)
        val failedItems = Collections.synchronizedList(mutableListOf<String>())
        val semaphore = Semaphore(PHOTO_CONCURRENCY)

        coroutineScope {
            queue.map { item ->
                async {
                    semaphore.withPermit {
                        val employee = employeeDao.getEmployeeByIdIgnoreCase(item.employeeId)
                        if (employee == null) {
                            employeeDao.deletePendingPhotoSync(item.employeeId)
                            val done = completedCount.incrementAndGet()
                            onProgress(done, queue.size, "Cleaned stale queue item for ID ${item.employeeId}")
                            return@withPermit
                        }

                        if (item.action == PhotoSyncAction.REMOVE) {
                            val res = executeWithTransientRetry {
                                supabase.deletePhotoReference(employee.employeeId, item.storageObjectPath.takeIf { it.isNotBlank() })
                            }
                            if (res.isSuccess) {
                                employeeDao.deletePendingPhotoSync(item.employeeId)
                                removed.incrementAndGet()
                            } else {
                                failed.incrementAndGet()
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
                            val done = completedCount.incrementAndGet()
                            onProgress(done, queue.size, "Removed photo reference ID ${employee.employeeId} ($done/${queue.size})")
                            return@withPermit
                        }

                        // Resolve already-synced entries before checking the local file. A missing
                        // cache must never invalidate a photo that is already safely stored in cloud.
                        if (employee.photoHash == item.photoHash &&
                            employee.photoSyncStatus == PhotoSyncStatus.SYNCED &&
                            !employee.remotePhotoUrl.isNullOrBlank()
                        ) {
                            employeeDao.deletePendingPhotoSync(item.employeeId)
                            deduplicated.incrementAndGet()
                            val done = completedCount.incrementAndGet()
                            onProgress(done, queue.size, "Skipped unchanged cloud photo for ID ${employee.employeeId}")
                            return@withPermit
                        }

                        val localFile = File(item.localFilePath)
                        if (!localFile.exists() || localFile.length() == 0L) {
                            // Keep the queue visible and retryable: deleting it here would silently
                            // lose the only pointer to an unsynced employee photo.
                            val error = "Local photo file is missing. Restore from backup or select the photo again."
                            failed.incrementAndGet()
                            failedItems.add("Photo upload ID ${employee.employeeId}: $error")
                            employeeDao.upsertPendingPhotoSync(
                                item.copy(
                                    attemptCount = item.attemptCount + 1,
                                    lastAttemptAt = System.currentTimeMillis(),
                                    lastError = error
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
                            val done = completedCount.incrementAndGet()
                            onProgress(done, queue.size, "Photo needs attention for ID ${employee.employeeId}")
                            return@withPermit
                        }

                        val objectPath = item.storageObjectPath.ifBlank {
                            SupabaseConfig.buildObjectPath(employee.employeeId, item.photoHash)
                        }

                        val uploadOutcome = try {
                            Result.success(run {
                            val alreadyInCloud = executeWithTransientRetry {
                                supabase.checkStorageObjectExists(objectPath)
                            }.getOrDefault(false)

                            val publicUrl = if (alreadyInCloud) {
                                deduplicated.incrementAndGet()
                                SupabaseConfig.buildPublicObjectUrl(objectPath)
                            } else {
                                val bytes = localFile.readBytes()
                                val url = executeWithTransientRetry {
                                    supabase.uploadPhoto(objectPath, bytes)
                                }.getOrThrow()
                                uploaded.incrementAndGet()
                                url
                            }

                            val now = System.currentTimeMillis()
                            executeWithTransientRetry {
                                supabase.upsertPhotoReference(
                                    RemotePhotoRecord(
                                        employeeId = employee.employeeId,
                                        photoUrl = publicUrl,
                                        storagePath = objectPath,
                                        photoHash = item.photoHash,
                                        updatedAt = now
                                    )
                                )
                            }.getOrThrow()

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
                            })
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            Result.failure(error)
                        }

                        if (uploadOutcome.isFailure) {
                            failed.incrementAndGet()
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
                        val done = completedCount.incrementAndGet()
                        onProgress(done, queue.size, "Synced photo ID ${employee.employeeId} ($done/${queue.size})")
                    }
                }
            }.awaitAll()
        }

        val uploadedCount = uploaded.get()
        val deduplicatedCount = deduplicated.get()
        val removedCount = removed.get()
        val failedCount = failed.get()
        val remaining = employeeDao.getPendingPhotoSyncsOnce().size

        val summaryMsg = buildString {
            append("Photo sync: ")
            val parts = mutableListOf<String>()
            if (uploadedCount > 0) parts.add("$uploadedCount uploaded")
            if (deduplicatedCount > 0) parts.add("$deduplicatedCount deduplicated")
            if (removedCount > 0) parts.add("$removedCount removed")
            if (failedCount > 0) parts.add("$failedCount failed (retry ready)")
            if (parts.isEmpty()) parts.add("no changes")
            append(parts.joinToString(", "))
        }
        return@withLock PhotoSyncSummary(
            uploadedCount = uploadedCount,
            deduplicatedCount = deduplicatedCount,
            removedCount = removedCount,
            failedCount = failedCount,
            pendingRemaining = remaining,
            failedItems = failedItems.toList(),
            message = summaryMsg
        )
    }

    suspend fun recoverMissingLocalPhotosFast(
        onProgress: (processed: Int, total: Int, detail: String) -> Unit = { _, _, _ -> }
    ): CloudRecoverySummary {
        val employees = employeeDao.getAllEmployeesOnce()
        val pendingIds = employeeDao.getPendingPhotoSyncsOnce()
            .map { it.employeeId.trim().lowercase(Locale.ROOT) }
            .toSet()

        val candidates = employees.mapNotNull { emp ->
            val key = emp.employeeId.trim().lowercase(Locale.ROOT)
            if (key in pendingIds) return@mapNotNull null
            val remoteUrl = emp.remotePhotoUrl?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val localFileExists = !emp.photoPath.isNullOrBlank() && File(emp.photoPath).exists()
            if (localFileExists) return@mapNotNull null
            RemotePhotoRecord(
                employeeId = emp.employeeId,
                photoUrl = remoteUrl,
                storagePath = emp.photoHash?.takeIf { it.isNotBlank() }
                    ?.let { SupabaseConfig.buildObjectPath(emp.employeeId, it) }
                    .orEmpty(),
                photoHash = emp.photoHash.orEmpty(),
                updatedAt = emp.photoUpdatedAt
            )
        }

        if (candidates.isEmpty()) {
            return CloudRecoverySummary(message = "All linked employee photos are cached locally.")
        }
        return recoverPhotosFromSupabase(
            preloadedRemoteRecords = candidates,
            onProgress = onProgress
        )
    }

    suspend fun recoverPhotosFromSupabase(
        preloadedRemoteRecords: List<RemotePhotoRecord>? = null,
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

        val remoteRecords = preloadedRemoteRecords ?: supabase.fetchRemotePhotoReferences().getOrElse { err ->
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
        val downloaded = AtomicInteger(0)
        val skippedUnchanged = AtomicInteger(0)
        val skippedPending = AtomicInteger(0)
        val unmatchedRemote = AtomicInteger(0)
        val failed = AtomicInteger(0)
        val completedCount = AtomicInteger(0)
        val failedItems = Collections.synchronizedList(mutableListOf<String>())
        val semaphore = Semaphore(PHOTO_CONCURRENCY)

        coroutineScope {
            remoteRecords.map { remote ->
                async {
                    semaphore.withPermit {
                        val key = remote.employeeId.trim().lowercase(Locale.ROOT)
                        val local = localEmployees[key]
                        if (local == null) {
                            unmatchedRemote.incrementAndGet()
                            completedCount.incrementAndGet()
                            return@withPermit
                        }

                        if (pendingIds.contains(key)) {
                            skippedPending.incrementAndGet()
                            completedCount.incrementAndGet()
                            return@withPermit
                        }

                        val localFileExists = !local.photoPath.isNullOrBlank() && File(local.photoPath).exists()
                        val hashMatches = remote.photoHash.isNotBlank() &&
                            !local.photoHash.isNullOrBlank() &&
                            local.photoHash.equals(remote.photoHash, ignoreCase = true)
                        val urlMatches = remote.photoUrl.isNotBlank() &&
                            local.remotePhotoUrl == remote.photoUrl

                        if (localFileExists && (hashMatches || (remote.photoHash.isBlank() && urlMatches))) {
                            skippedUnchanged.incrementAndGet()
                            completedCount.incrementAndGet()
                            return@withPermit
                        }

                        val bytesResult = executeWithTransientRetry {
                            supabase.downloadPhotoBytes(
                                storagePath = remote.storagePath.takeIf { it.isNotBlank() },
                                photoUrl = remote.photoUrl.takeIf { it.isNotBlank() }
                            )
                        }
                        if (bytesResult.isFailure) {
                            failed.incrementAndGet()
                            failedItems.add("Download ID ${local.employeeId}: ${bytesResult.exceptionOrNull()?.message ?: "HTTP error"}")
                            val done = completedCount.incrementAndGet()
                            onProgress(done, remoteRecords.size, "Photo check ID ${local.employeeId} ($done/${remoteRecords.size})")
                            return@withPermit
                        }

                        val rawBytes = bytesResult.getOrThrow()
                        val saved = saveDownloadedPhoto(local.employeeId, rawBytes, photoDir)
                        if (saved == null) {
                            failed.incrementAndGet()
                            failedItems.add("Download ID ${local.employeeId}: Could not decode image bytes")
                            val done = completedCount.incrementAndGet()
                            onProgress(done, remoteRecords.size, "Decode skipped ID ${local.employeeId}")
                            return@withPermit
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
                        downloaded.incrementAndGet()
                        val done = completedCount.incrementAndGet()
                        onProgress(done, remoteRecords.size, "Cached photo ID ${local.employeeId} ($done/${remoteRecords.size})")
                    }
                }
            }.awaitAll()
        }

        val dlCount = downloaded.get()
        val unchCount = skippedUnchanged.get()
        val pendCount = skippedPending.get()
        val unmCount = unmatchedRemote.get()
        val failCount = failed.get()

        val msg = "Cloud recovery: $dlCount downloaded, $unchCount up-to-date" +
            (if (pendCount > 0) ", $pendCount local pending kept" else "") +
            (if (failCount > 0) ", $failCount failed" else "")

        return@withLock CloudRecoverySummary(
            downloadedCount = dlCount,
            skippedUnchangedCount = unchCount,
            skippedPendingLocalCount = pendCount,
            unmatchedRemoteCount = unmCount,
            failedCount = failCount,
            failedItems = failedItems.toList(),
            message = msg
        )
    }

    private suspend fun <T> executeWithTransientRetry(
        maxRetries: Int = 2,
        block: () -> Result<T>
    ): Result<T> {
        var attempt = 0
        while (true) {
            val res = try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Result.failure(error)
            }
            if (res.isSuccess || attempt >= maxRetries) {
                return res
            }
            val err = res.exceptionOrNull()
            val msg = err?.message.orEmpty()
            val isTransient = err is IOException ||
                msg.contains("HTTP 429") ||
                msg.contains("HTTP 500") ||
                msg.contains("HTTP 502") ||
                msg.contains("HTTP 503") ||
                msg.contains("HTTP 504") ||
                msg.contains("timeout", ignoreCase = true)
            if (!isTransient) {
                return res
            }
            attempt++
            delay(250L * attempt)
        }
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
