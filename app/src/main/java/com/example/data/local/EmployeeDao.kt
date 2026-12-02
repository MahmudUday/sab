package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.EmployeeEntity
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

    @Query("DELETE FROM employees WHERE employeeId = :employeeId")
    suspend fun deleteEmployeeById(employeeId: String)

    @Query("DELETE FROM employees")
    suspend fun deleteAllEmployees()

    // Status history queries
    @Query("SELECT * FROM status_history WHERE UPPER(employeeId) = UPPER(:employeeId) ORDER BY changedAt DESC, id DESC")
    fun observeStatusHistory(employeeId: String): Flow<List<StatusHistoryEntity>>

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

    @Transaction
    suspend fun addEmployeeWithHistory(
        employee: EmployeeEntity,
        initialHistory: StatusHistoryEntity
    ) {
        insertEmployee(employee)
        insertStatusHistory(initialHistory)
    }

    @Query("UPDATE employees SET employeeId = :newId WHERE employeeId = :oldId")
    suspend fun renameEmployeePrimaryKey(oldId: String, newId: String)

    @Query("UPDATE status_history SET employeeId = :newId WHERE UPPER(employeeId) = UPPER(:oldId)")
    suspend fun renameStatusHistoryEmployeeId(oldId: String, newId: String)

    @Transaction
    suspend fun saveEditedEmployeeAtomic(
        originalEmployeeId: String,
        updatedEmployee: EmployeeEntity,
        statusHistoryEntry: StatusHistoryEntity?
    ) {
        if (originalEmployeeId != updatedEmployee.employeeId) {
            renameEmployeePrimaryKey(originalEmployeeId, updatedEmployee.employeeId)
            renameStatusHistoryEmployeeId(originalEmployeeId, updatedEmployee.employeeId)
        }
        updateEmployee(updatedEmployee)
        if (statusHistoryEntry != null) {
            insertStatusHistory(statusHistoryEntry)
        }
    }

    @Transaction
    suspend fun updateEmployeeStatusWithHistory(
        updatedEmployee: EmployeeEntity,
        historyEntry: StatusHistoryEntity
    ) {
        updateEmployee(updatedEmployee)
        insertStatusHistory(historyEntry)
    }

    @Transaction
    suspend fun replaceAllAtomic(
        employees: List<EmployeeEntity>,
        historyEntries: List<StatusHistoryEntity>
    ) {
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
            insertEmployeesIgnoreDuplicates(employees)
        }
        if (historyEntries.isNotEmpty()) {
            insertStatusHistoryBatch(historyEntries)
        }
    }

    @Transaction
    suspend fun deleteEmployeeWithHistory(employeeId: String) {
        deleteStatusHistoryForEmployee(employeeId)
        deleteEmployeeById(employeeId)
    }

    @Transaction
    suspend fun deleteAllWithHistory() {
        deleteAllStatusHistory()
        deleteAllEmployees()
    }
}
