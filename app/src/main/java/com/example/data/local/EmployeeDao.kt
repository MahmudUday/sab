package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmployeeSyncAction
import com.example.data.model.PendingEmployeeSyncEntity
import com.example.data.model.PendingPhotoSyncEntity
import com.example.data.model.PhotoSyncStatus
import com.example.data.model.SectionProfileEntity
import com.example.data.model.StatusHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EmployeeDao {
    @Query("SELECT * FROM employees ORDER BY createdAt DESC, employeeId ASC")
    fun getAllEmployees(): Flow<List<EmployeeEntity>>

    @Query("SELECT * FROM employees WHERE employeeId = :employeeId LIMIT 1")
    fun observeEmployeeById(employeeId: String): Flow<EmployeeEntity?>

    @Query("SELECT * FROM employees WHERE employeeId = :employeeId LIMIT 1")
    suspend fun getEmployeeById(employeeId: String): EmployeeEntity?

    @Query("SELECT * FROM employees WHERE UPPER(employeeId) = UPPER(:employeeId) LIMIT 1")
    suspend fun getEmployeeByIdIgnoreCase(employeeId: String): EmployeeEntity?

    @Query("SELECT COUNT(*) FROM employees WHERE UPPER(employeeId) = UPPER(:employeeId)")
    suspend fun countByEmployeeId(employeeId: String): Int

    @Query("SELECT * FROM employees")
    suspend fun getAllEmployeesOnce(): List<EmployeeEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEmployee(employee: EmployeeEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEmployeesAbort(employees: List<EmployeeEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEmployeesIgnoreDuplicates(employees: List<EmployeeEntity>): List<Long>

    @Update
    suspend fun updateEmployee(employee: EmployeeEntity)

    /**
     * Photo-only column update: guarantees personal details, designation, department,
     * status, and remarks are NEVER modified during bulk photo import or cloud sync.
     */
    @Query(
        """
        UPDATE employees
        SET photoPath = :photoPath,
            photoHash = :photoHash,
            remotePhotoUrl = :remotePhotoUrl,
            photoSyncStatus = :photoSyncStatus,
            photoUpdatedAt = :photoUpdatedAt,
            updatedAt = :updatedAt
        WHERE employeeId = :employeeId
        """
    )
    suspend fun updateEmployeePhotoMetadataOnly(
        employeeId: String,
        photoPath: String?,
        photoHash: String?,
        remotePhotoUrl: String?,
        photoSyncStatus: PhotoSyncStatus,
        photoUpdatedAt: Long,
        updatedAt: Long
    )

    @Query("DELETE FROM employees WHERE employeeId = :employeeId")
    suspend fun deleteEmployeeById(employeeId: String)

    @Query("DELETE FROM employees")
    suspend fun deleteAllEmployees()

    // Status history queries
    @Query("SELECT * FROM status_history WHERE UPPER(employeeId) = UPPER(:employeeId) ORDER BY changedAt DESC, id DESC")
    fun observeStatusHistory(employeeId: String): Flow<List<StatusHistoryEntity>>

    @Query("SELECT * FROM status_history ORDER BY changedAt DESC, id DESC LIMIT :limit")
    fun observeRecentStatusChanges(limit: Int = 12): Flow<List<StatusHistoryEntity>>

    @Query("SELECT * FROM status_history ORDER BY changedAt DESC, id DESC")
    suspend fun getAllStatusHistoryOnce(): List<StatusHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStatusHistory(entry: StatusHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStatusHistoryBatch(entries: List<StatusHistoryEntity>)

    @Query("DELETE FROM status_history WHERE UPPER(employeeId) = UPPER(:employeeId)")
    suspend fun deleteStatusHistoryForEmployee(employeeId: String)

    @Query("DELETE FROM status_history")
    suspend fun deleteAllStatusHistory()

    // Pending photo sync queue queries
    @Query("SELECT * FROM photo_sync_queue ORDER BY enqueuedAt ASC")
    fun observePendingPhotoSyncs(): Flow<List<PendingPhotoSyncEntity>>

    @Query("SELECT * FROM photo_sync_queue ORDER BY enqueuedAt ASC")
    suspend fun getPendingPhotoSyncsOnce(): List<PendingPhotoSyncEntity>

    @Query("SELECT * FROM photo_sync_queue WHERE employeeId = :employeeId LIMIT 1")
    suspend fun getPendingPhotoSync(employeeId: String): PendingPhotoSyncEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPendingPhotoSync(item: PendingPhotoSyncEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPendingPhotoSyncBatch(items: List<PendingPhotoSyncEntity>)

    @Query("DELETE FROM photo_sync_queue WHERE employeeId = :employeeId")
    suspend fun deletePendingPhotoSync(employeeId: String)

    @Query("DELETE FROM photo_sync_queue")
    suspend fun deleteAllPendingPhotoSyncs()

    @Query("UPDATE photo_sync_queue SET employeeId = :newId WHERE employeeId = :oldId")
    suspend fun renamePendingSyncEmployeeId(oldId: String, newId: String)

    // Pending employee PostgreSQL sync queue queries
    @Query("SELECT * FROM employee_sync_queue ORDER BY enqueuedAt ASC")
    fun observePendingEmployeeSyncs(): Flow<List<PendingEmployeeSyncEntity>>

    @Query("SELECT * FROM employee_sync_queue ORDER BY enqueuedAt ASC")
    suspend fun getPendingEmployeeSyncsOnce(): List<PendingEmployeeSyncEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPendingEmployeeSync(item: PendingEmployeeSyncEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPendingEmployeeSyncBatch(items: List<PendingEmployeeSyncEntity>)

    @Query("DELETE FROM employee_sync_queue WHERE employeeId = :employeeId")
    suspend fun deletePendingEmployeeSync(employeeId: String)

    @Query("DELETE FROM employee_sync_queue")
    suspend fun deleteAllPendingEmployeeSyncs()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEmployeesReplace(employees: List<EmployeeEntity>)

    @Transaction
    suspend fun addEmployeeWithHistory(
        employee: EmployeeEntity,
        initialHistory: StatusHistoryEntity,
        pendingPhotoSync: PendingPhotoSyncEntity? = null
    ) {
        insertEmployee(employee)
        insertStatusHistory(initialHistory)
        if (pendingPhotoSync != null) {
            upsertPendingPhotoSync(pendingPhotoSync)
        }
        upsertPendingEmployeeSync(
            PendingEmployeeSyncEntity(
                employeeId = employee.employeeId,
                action = EmployeeSyncAction.UPSERT,
                enqueuedAt = employee.updatedAt
            )
        )
    }

    @Query("UPDATE employees SET employeeId = :newId WHERE employeeId = :oldId")
    suspend fun renameEmployeePrimaryKey(oldId: String, newId: String)

    @Query("UPDATE status_history SET employeeId = :newId WHERE UPPER(employeeId) = UPPER(:oldId)")
    suspend fun renameStatusHistoryEmployeeId(oldId: String, newId: String)

    @Transaction
    suspend fun saveEditedEmployeeAtomic(
        originalEmployeeId: String,
        updatedEmployee: EmployeeEntity,
        statusHistoryEntry: StatusHistoryEntity?,
        pendingPhotoSync: PendingPhotoSyncEntity? = null
    ) {
        if (originalEmployeeId != updatedEmployee.employeeId) {
            renameEmployeePrimaryKey(originalEmployeeId, updatedEmployee.employeeId)
            renameStatusHistoryEmployeeId(originalEmployeeId, updatedEmployee.employeeId)
            renamePendingSyncEmployeeId(originalEmployeeId, updatedEmployee.employeeId)
            upsertPendingEmployeeSync(
                PendingEmployeeSyncEntity(
                    employeeId = originalEmployeeId,
                    action = EmployeeSyncAction.DELETE,
                    enqueuedAt = updatedEmployee.updatedAt
                )
            )
        }
        updateEmployee(updatedEmployee)
        if (statusHistoryEntry != null) {
            insertStatusHistory(statusHistoryEntry)
        }
        if (pendingPhotoSync != null) {
            upsertPendingPhotoSync(pendingPhotoSync)
        }
        upsertPendingEmployeeSync(
            PendingEmployeeSyncEntity(
                employeeId = updatedEmployee.employeeId,
                action = EmployeeSyncAction.UPSERT,
                enqueuedAt = updatedEmployee.updatedAt
            )
        )
    }

    @Transaction
    suspend fun updateEmployeeStatusWithHistory(
        updatedEmployee: EmployeeEntity,
        historyEntry: StatusHistoryEntity
    ) {
        updateEmployee(updatedEmployee)
        insertStatusHistory(historyEntry)
        upsertPendingEmployeeSync(
            PendingEmployeeSyncEntity(
                employeeId = updatedEmployee.employeeId,
                action = EmployeeSyncAction.UPSERT,
                enqueuedAt = updatedEmployee.updatedAt
            )
        )
    }

    @Transaction
    suspend fun applyPhotoMetadataAndEnqueueSync(
        employeeId: String,
        photoPath: String?,
        photoHash: String?,
        remotePhotoUrl: String?,
        photoSyncStatus: PhotoSyncStatus,
        photoUpdatedAt: Long,
        updatedAt: Long,
        pendingPhotoSync: PendingPhotoSyncEntity?
    ) {
        updateEmployeePhotoMetadataOnly(
            employeeId = employeeId,
            photoPath = photoPath,
            photoHash = photoHash,
            remotePhotoUrl = remotePhotoUrl,
            photoSyncStatus = photoSyncStatus,
            photoUpdatedAt = photoUpdatedAt,
            updatedAt = updatedAt
        )
        if (pendingPhotoSync != null) {
            upsertPendingPhotoSync(pendingPhotoSync)
        }
        upsertPendingEmployeeSync(
            PendingEmployeeSyncEntity(
                employeeId = employeeId,
                action = EmployeeSyncAction.UPSERT,
                enqueuedAt = updatedAt
            )
        )
    }

    @Transaction
    suspend fun applyBulkPhotoUpdatesAtomic(
        updates: List<BulkPhotoUpdateTuple>,
        syncItems: List<PendingPhotoSyncEntity>
    ) {
        updates.forEach { u ->
            updateEmployeePhotoMetadataOnly(
                employeeId = u.employeeId,
                photoPath = u.photoPath,
                photoHash = u.photoHash,
                remotePhotoUrl = u.remotePhotoUrl,
                photoSyncStatus = u.photoSyncStatus,
                photoUpdatedAt = u.photoUpdatedAt,
                updatedAt = u.updatedAt
            )
        }
        if (syncItems.isNotEmpty()) {
            upsertPendingPhotoSyncBatch(syncItems)
        }
        if (updates.isNotEmpty()) {
            upsertPendingEmployeeSyncBatch(
                updates.map { u ->
                    PendingEmployeeSyncEntity(
                        employeeId = u.employeeId,
                        action = EmployeeSyncAction.UPSERT,
                        enqueuedAt = u.updatedAt
                    )
                }
            )
        }
    }

    @Transaction
    suspend fun markPhotoSyncedAndDequeue(
        employeeId: String,
        photoPath: String?,
        photoHash: String?,
        remotePhotoUrl: String?,
        photoUpdatedAt: Long,
        updatedAt: Long
    ) {
        updateEmployeePhotoMetadataOnly(
            employeeId = employeeId,
            photoPath = photoPath,
            photoHash = photoHash,
            remotePhotoUrl = remotePhotoUrl,
            photoSyncStatus = PhotoSyncStatus.SYNCED,
            photoUpdatedAt = photoUpdatedAt,
            updatedAt = updatedAt
        )
        deletePendingPhotoSync(employeeId)
    }

    @Transaction
    suspend fun replaceAllAtomic(
        employees: List<EmployeeEntity>,
        historyEntries: List<StatusHistoryEntity>
    ) {
        deleteAllPendingPhotoSyncs()
        deleteAllStatusHistory()
        deleteAllEmployees()
        if (employees.isNotEmpty()) {
            insertEmployeesAbort(employees)
        }
        if (historyEntries.isNotEmpty()) {
            insertStatusHistoryBatch(historyEntries)
        }
    }

    @Transaction
    suspend fun insertBatchWithHistory(
        employees: List<EmployeeEntity>,
        historyEntries: List<StatusHistoryEntity>
    ) {
        if (employees.isNotEmpty()) {
            val insertedIds = insertEmployeesIgnoreDuplicates(employees)
            val now = System.currentTimeMillis()
            val syncItems = employees.mapIndexedNotNull { idx, emp ->
                if (insertedIds.getOrNull(idx) != -1L) {
                    PendingEmployeeSyncEntity(
                        employeeId = emp.employeeId,
                        action = EmployeeSyncAction.UPSERT,
                        enqueuedAt = maxOf(emp.updatedAt, now)
                    )
                } else {
                    null
                }
            }
            if (syncItems.isNotEmpty()) {
                upsertPendingEmployeeSyncBatch(syncItems)
            }
        }
        if (historyEntries.isNotEmpty()) {
            insertStatusHistoryBatch(historyEntries)
        }
    }

    @Transaction
    suspend fun deleteEmployeeWithHistory(employeeId: String) {
        deletePendingPhotoSync(employeeId)
        deleteStatusHistoryForEmployee(employeeId)
        deleteEmployeeById(employeeId)
        upsertPendingEmployeeSync(
            PendingEmployeeSyncEntity(
                employeeId = employeeId,
                action = EmployeeSyncAction.DELETE,
                enqueuedAt = System.currentTimeMillis()
            )
        )
    }

    @Query(
        """
        UPDATE employees
        SET fullName = :fullName,
            designation = :designation,
            contactNumber = :contactNumber,
            joiningDate = :joiningDate,
            updatedAt = :updatedAt
        WHERE employeeId = :employeeId
        """
    )
    suspend fun updateVerifiedRosterFieldsOnly(
        employeeId: String,
        fullName: String,
        designation: String,
        contactNumber: String,
        joiningDate: String,
        updatedAt: Long
    )

    @Transaction
    suspend fun applyVerifiedRosterSyncAtomic(
        toInsert: List<EmployeeEntity>,
        toUpdate: List<com.example.data.repository.VerifiedFieldUpdate>,
        historyEntries: List<StatusHistoryEntity>
    ) {
        if (toInsert.isNotEmpty()) {
            insertEmployeesAbort(toInsert)
        }
        toUpdate.forEach { u ->
            updateVerifiedRosterFieldsOnly(
                employeeId = u.employeeId,
                fullName = u.fullName,
                designation = u.designation,
                contactNumber = u.contactNumber,
                joiningDate = u.joiningDate,
                updatedAt = u.updatedAt
            )
        }
        if (historyEntries.isNotEmpty()) {
            insertStatusHistoryBatch(historyEntries)
        }
    }

    @Transaction
    suspend fun applyRemoteCloudPullAtomic(
        upserts: List<EmployeeEntity>,
        historyToInsert: List<StatusHistoryEntity>
    ) {
        if (upserts.isNotEmpty()) {
            upsertEmployeesReplace(upserts)
        }
        if (historyToInsert.isNotEmpty()) {
            insertStatusHistoryBatch(historyToInsert)
        }
    }

    @Transaction
    suspend fun deleteEmployeesLocalCacheOnly(employeeIds: List<String>) {
        employeeIds.forEach { id ->
            deletePendingPhotoSync(id)
            deleteStatusHistoryForEmployee(id)
            deleteEmployeeById(id)
        }
    }

    @Transaction
    suspend fun deleteAllWithHistory() {
        deleteAllPendingEmployeeSyncs()
        deleteAllPendingPhotoSyncs()
        deleteAllStatusHistory()
        deleteAllEmployees()
    }

    // Section Management leadership slot queries
    @Query("SELECT * FROM section_profiles ORDER BY displayOrder ASC")
    fun observeSectionProfiles(): Flow<List<SectionProfileEntity>>

    @Query("SELECT * FROM section_profiles ORDER BY displayOrder ASC")
    suspend fun getSectionProfilesOnce(): List<SectionProfileEntity>

    @Query("SELECT * FROM section_profiles WHERE slotKey = :slotKey LIMIT 1")
    suspend fun getSectionProfile(slotKey: String): SectionProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSectionProfile(profile: SectionProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSectionProfilesBatch(profiles: List<SectionProfileEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSectionProfilesIgnore(profiles: List<SectionProfileEntity>)
}

data class BulkPhotoUpdateTuple(
    val employeeId: String,
    val photoPath: String?,
    val photoHash: String?,
    val remotePhotoUrl: String?,
    val photoSyncStatus: PhotoSyncStatus,
    val photoUpdatedAt: Long,
    val updatedAt: Long
)
