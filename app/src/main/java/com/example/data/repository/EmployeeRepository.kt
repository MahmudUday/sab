package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.local.EmployeeDao
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

sealed class AddEmployeeResult {
    data object Success : AddEmployeeResult()
    data class DuplicateId(val existingId: String) : AddEmployeeResult()
    data class ValidationError(val message: String) : AddEmployeeResult()
}

class EmployeeRepository(
    private val context: Context,
    private val employeeDao: EmployeeDao
) {
    val allEmployees: Flow<List<EmployeeEntity>> = employeeDao.getAllEmployees()

    fun observeEmployee(employeeId: String): Flow<EmployeeEntity?> =
        employeeDao.observeEmployeeById(employeeId)

    suspend fun addEmployee(employee: EmployeeEntity): AddEmployeeResult = withContext(Dispatchers.IO) {
        val cleanId = employee.employeeId.trim()
        val cleanName = employee.fullName.trim()
        val cleanDesignation = employee.designation.trim()

        if (cleanId.isBlank()) return@withContext AddEmployeeResult.ValidationError("Employee ID is required.")
        if (cleanName.isBlank()) return@withContext AddEmployeeResult.ValidationError("Full Name is required.")
        if (cleanDesignation.isBlank()) return@withContext AddEmployeeResult.ValidationError("Designation is required.")

        val existingCount = employeeDao.countByEmployeeId(cleanId)
        if (existingCount > 0) {
            return@withContext AddEmployeeResult.DuplicateId(cleanId)
        }

        val now = System.currentTimeMillis()
        employeeDao.insertEmployee(
            employee.copy(
                employeeId = cleanId,
                fullName = cleanName,
                designation = cleanDesignation,
                department = employee.department.trim(),
                joiningDate = employee.joiningDate.trim(),
                contactNumber = employee.contactNumber.trim(),
                remarks = employee.remarks.trim(),
                createdAt = now,
                updatedAt = now
            )
        )
        AddEmployeeResult.Success
    }

    suspend fun updateEmployee(employee: EmployeeEntity) = withContext(Dispatchers.IO) {
        employeeDao.updateEmployee(
            employee.copy(
                fullName = employee.fullName.trim(),
                designation = employee.designation.trim(),
                department = employee.department.trim(),
                joiningDate = employee.joiningDate.trim(),
                contactNumber = employee.contactNumber.trim(),
                remarks = employee.remarks.trim(),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun updateStatus(
        employee: EmployeeEntity,
        newStatus: EmploymentStatus,
        leavingDate: String?,
        departureRemarks: String?
    ) = withContext(Dispatchers.IO) {
        val updated = if (newStatus == EmploymentStatus.ACTIVE) {
            employee.copy(
                status = EmploymentStatus.ACTIVE,
                leavingDate = null,
                departureRemarks = null,
                updatedAt = System.currentTimeMillis()
            )
        } else {
            employee.copy(
                status = newStatus,
                leavingDate = leavingDate?.trim()?.takeIf { it.isNotBlank() },
                departureRemarks = departureRemarks?.trim()?.takeIf { it.isNotBlank() },
                updatedAt = System.currentTimeMillis()
            )
        }
        employeeDao.updateEmployee(updated)
    }

    suspend fun deleteEmployee(employeeId: String) = withContext(Dispatchers.IO) {
        val existing = employeeDao.getEmployeeById(employeeId)
        existing?.photoPath?.let { path ->
            runCatching { File(path).delete() }
        }
        employeeDao.deleteEmployeeById(employeeId)
    }

    suspend fun deleteAllEmployees() = withContext(Dispatchers.IO) {
        val photoDir = File(context.filesDir, "employee_photos")
        if (photoDir.exists()) {
            photoDir.listFiles()?.forEach { runCatching { it.delete() } }
        }
        employeeDao.deleteAllEmployees()
    }

    suspend fun saveEmployeePhotoLocally(employeeId: String, sourceUri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val photoDir = File(context.filesDir, "employee_photos").apply {
                if (!exists()) mkdirs()
            }
            val safeId = employeeId.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val destFile = File(photoDir, "emp_${safeId}_${System.currentTimeMillis()}.jpg")

            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@runCatching null

            // Clean old photo for this employee if replaced
            val existing = employeeDao.getEmployeeById(employeeId)
            existing?.photoPath?.let { oldPath ->
                if (oldPath != destFile.absolutePath) {
                    runCatching { File(oldPath).delete() }
                }
            }
            destFile.absolutePath
        }.getOrNull()
    }

    suspend fun removeEmployeePhoto(employee: EmployeeEntity) = withContext(Dispatchers.IO) {
        employee.photoPath?.let { oldPath ->
            runCatching { File(oldPath).delete() }
        }
        employeeDao.updateEmployee(
            employee.copy(photoPath = null, updatedAt = System.currentTimeMillis())
        )
    }

    suspend fun exportJsonString(): String = withContext(Dispatchers.IO) {
        val list = employeeDao.getAllEmployeesOnce()
        BackupSerializer.toJsonBackup(list)
    }

    suspend fun exportCsvString(): String = withContext(Dispatchers.IO) {
        val list = employeeDao.getAllEmployeesOnce()
        BackupSerializer.toCsv(list)
    }

    suspend fun importEmployees(
        candidates: List<EmployeeEntity>,
        replaceExistingDatabase: Boolean
    ): ImportSummary = withContext(Dispatchers.IO) {
        if (replaceExistingDatabase) {
            employeeDao.deleteAllEmployees()
        }

        val existingIds = employeeDao.getAllEmployeesOnce()
            .map { it.employeeId.trim().uppercase() }
            .toMutableSet()

        val seenInBatch = mutableSetOf<String>()
        val toInsert = mutableListOf<EmployeeEntity>()
        val duplicateIds = mutableListOf<String>()
        var invalidCount = 0

        for (emp in candidates) {
            val cleanId = emp.employeeId.trim()
            val cleanName = emp.fullName.trim()
            if (cleanId.isBlank() || cleanName.isBlank()) {
                invalidCount++
                continue
            }
            val normalizedKey = cleanId.uppercase()
            if (existingIds.contains(normalizedKey) || seenInBatch.contains(normalizedKey)) {
                duplicateIds.add(cleanId)
                continue
            }
            seenInBatch.add(normalizedKey)
            existingIds.add(normalizedKey)
            // Keep photoPath only if the file actually exists on disk
            val validPhotoPath = emp.photoPath?.takeIf { File(it).exists() }
            toInsert.add(emp.copy(employeeId = cleanId, fullName = cleanName, photoPath = validPhotoPath))
        }

        if (toInsert.isNotEmpty()) {
            employeeDao.insertEmployeesIgnoreDuplicates(toInsert)
        }

        ImportSummary(
            importedCount = toInsert.size,
            skippedDuplicateCount = duplicateIds.size,
            skippedInvalidCount = invalidCount,
            duplicateIds = duplicateIds
        )
    }
}
