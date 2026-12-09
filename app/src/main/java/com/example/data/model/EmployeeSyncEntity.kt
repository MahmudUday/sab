package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class EmployeeSyncAction {
    UPSERT,
    DELETE;

    companion object {
        fun fromString(value: String?): EmployeeSyncAction {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: UPSERT
        }
    }
}

enum class CloudSyncStatus(val label: String) {
    SYNCED("Synced"),
    SYNCING("Syncing"),
    PENDING("Pending"),
    FAILED("Failed")
}

@Entity(tableName = "employee_sync_queue")
data class PendingEmployeeSyncEntity(
    @PrimaryKey val employeeId: String,
    val action: EmployeeSyncAction,
    val attemptCount: Int = 0,
    val lastError: String? = null,
    val enqueuedAt: Long = System.currentTimeMillis(),
    val lastAttemptAt: Long? = null
)
