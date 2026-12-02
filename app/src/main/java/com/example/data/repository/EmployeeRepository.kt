package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.local.EmployeeDao
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.model.StatusHistoryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

class EmployeeRepository(
    private val context: Context,
    private val employeeDao: EmployeeDao
) {
    val allEmployees: Flow<List<EmployeeEntity>> = employeeDao.getAllEmployees()

    fun observeEmployee(employeeId: String): Flow<EmployeeEntity?> =
        employeeDao.observeEmployeeById(employeeId)

    fun observeStatusHistory(employeeId: String): Flow<List<StatusHistoryEntity>> =
        employeeDao.observeStatusHistory(employeeId)

    private fun photoStorageDir(): File {
        return File(context.filesDir, "employee_photos").apply {
            if (!exists()) mkdirs()
        }
    }

    suspend fun addEmployee(
        employee: EmployeeEntity,
        pendingPhotoUri: Uri? = null
    ): AddEmployeeResult = withContext(Dispatchers.IO) {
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

        // Case-insensitive duplicate check BEFORE copying any photo
        val existingCount = employeeDao.countByEmployeeId(cleanId)
        if (existingCount > 0) {
            return@withContext AddEmployeeResult.DuplicateId(cleanId)
        }

        var copiedPhotoFile: File? = null
        try {
            val savedPath = if (pendingPhotoUri != null) {
                copyUriToPhotoFile(cleanId, pendingPhotoUri)?.also { copiedPhotoFile = File(it) }
            } else {
                employee.photoPath?.takeIf { File(it).exists() }
            }

            val now = System.currentTimeMillis()
            val prepared = employee.copy(
                employeeId = cleanId,
                fullName = cleanName,
                designation = cleanDesignation,
                department = employee.department.trim(),
                photoPath = savedPath,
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
            employeeDao.addEmployeeWithHistory(prepared, initialHistory)
            AddEmployeeResult.Success
        } catch (t: Throwable) {
            // Rollback copied photo so failed insert never leaves an orphan file
            copiedPhotoFile?.let { runCatching { it.delete() } }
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

        // Prevent case-insensitive duplicate ID when changing employeeId
        if (!cleanId.equals(original.employeeId, ignoreCase = true)) {
            if (employeeDao.countByEmployeeId(cleanId) > 0) {
                return@withContext UpdateEmployeeResult.DuplicateId(cleanId)
            }
        }

        val oldPhotoPath = original.photoPath
        var newlyCopiedPhotoFile: File? = null
        val finalPhotoPath: String? = when {
            pendingPhotoUri != null -> {
                val copied = copyUriToPhotoFile(cleanId, pendingPhotoUri)
                    ?: return@withContext UpdateEmployeeResult.ValidationError("Could not load selected photo. Existing photo was preserved.")
                newlyCopiedPhotoFile = File(copied)
                copied
            }
            removeExistingPhoto -> null
            else -> oldPhotoPath?.takeIf { File(it).exists() }
        }

        val now = System.currentTimeMillis()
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
                statusHistoryEntry = historyEntry
            )
            if (oldPhotoPath != null && oldPhotoPath != finalPhotoPath) {
                runCatching { File(oldPhotoPath).delete() }
            }
            UpdateEmployeeResult.Success(cleanId)
        } catch (t: Throwable) {
            newlyCopiedPhotoFile?.let { runCatching { it.delete() } }
            UpdateEmployeeResult.ValidationError(t.message ?: "Failed to update employee.")
        }
    }

    suspend fun updateStatus(
        employee: EmployeeEntity,
        newStatus: EmploymentStatus,
        leavingDate: String?,
        departureRemarks: String?
    ): UpdateEmployeeResult = withContext(Dispatchers.IO) {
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
        val existing = employeeDao.getEmployeeById(employeeId)
        employeeDao.deleteEmployeeWithHistory(employeeId)
        existing?.photoPath?.let { path ->
            runCatching { File(path).delete() }
        }
    }

    suspend fun deleteAllEmployees() = withContext(Dispatchers.IO) {
        employeeDao.deleteAllWithHistory()
        val photoDir = photoStorageDir()
        photoDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    suspend fun updateEmployeePhoto(employee: EmployeeEntity, sourceUri: Uri): String? = withContext(Dispatchers.IO) {
        val newPath = copyUriToPhotoFile(employee.employeeId, sourceUri) ?: return@withContext null
        val newFile = File(newPath)
        val oldPath = employee.photoPath
        try {
            employeeDao.updateEmployee(
                employee.copy(photoPath = newPath, updatedAt = System.currentTimeMillis())
            )
            if (oldPath != null && oldPath != newPath) {
                runCatching { File(oldPath).delete() }
            }
            newPath
        } catch (_: Throwable) {
            runCatching { newFile.delete() }
            null
        }
    }

    suspend fun removeEmployeePhoto(employee: EmployeeEntity) = withContext(Dispatchers.IO) {
        val oldPath = employee.photoPath
        employeeDao.updateEmployee(
            employee.copy(photoPath = null, updatedAt = System.currentTimeMillis())
        )
        oldPath?.let { path ->
            runCatching { File(path).delete() }
        }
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
        // 1. Validate complete dataset BEFORE touching any existing database or photos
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
                    if (promotedPath != null) restoredPhotos++
                    emp.copy(photoPath = promotedPath)
                }

                val validIds = preparedEmployees.map { it.employeeId.lowercase(Locale.ROOT) }.toSet()
                val validHistory = historyCandidates.filter {
                    validIds.contains(it.employeeId.trim().lowercase(Locale.ROOT))
                }

                // 2. Atomic Room @Transaction: deletes + inserts all or rolls back cleanly on any failure
                employeeDao.replaceAllAtomic(preparedEmployees, validHistory)

                // 3. Only after DB transaction commits, remove unreferenced old photo files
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
                    if (promotedPath != null) restoredPhotos++
                    toInsert.add(emp.copy(photoPath = promotedPath))
                }

                val insertedKeys = toInsert.map { it.employeeId.lowercase(Locale.ROOT) }.toSet()
                val historyToInsert = historyCandidates.filter {
                    insertedKeys.contains(it.employeeId.trim().lowercase(Locale.ROOT))
                }

                if (toInsert.isNotEmpty()) {
                    employeeDao.insertBatchWithHistory(toInsert, historyToInsert)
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
        } catch (t: Throwable) {
            // Rollback any newly created photo files if Room transaction failed
            newlyCreatedPhotoFiles.forEach { runCatching { it.delete() } }
            ImportExecutionResult.Failure("Import aborted safely without modifying database: ${t.message}")
        }
    }

    suspend fun pruneOrphanPhotoFiles(): Int = withContext(Dispatchers.IO) {
        val activePaths = employeeDao.getAllEmployeesOnce()
            .mapNotNull { it.photoPath }
            .toSet()
        pruneOrphanPhotoFilesInternal(activePaths)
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

    private fun copyUriToPhotoFile(employeeId: String, sourceUri: Uri): String? {
        return runCatching {
            val photoDir = photoStorageDir()
            val safeId = employeeId.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val destFile = File(photoDir, "emp_${safeId}_${System.currentTimeMillis()}.jpg")

            val copied = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
                true
            } ?: false

            if (!copied || destFile.length() == 0L) {
                runCatching { destFile.delete() }
                null
            } else {
                destFile.absolutePath
            }
        }.getOrNull()
    }

    private fun todayIso(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}
