package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class PhotoSyncStatus(val label: String) {
    NONE("Local Only"),
    PENDING_UPLOAD("Pending Sync"),
    SYNCED("Synced"),
    FAILED("Sync Retry Pending");

    companion object {
        fun fromString(value: String?): PhotoSyncStatus {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: NONE
        }
    }
}

enum class PhotoSyncAction {
    UPLOAD,
    REMOVE;

    companion object {
        fun fromString(value: String?): PhotoSyncAction {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: UPLOAD
        }
    }
}

@Entity(tableName = "photo_sync_queue")
data class PendingPhotoSyncEntity(
    @PrimaryKey val employeeId: String,
    val localFilePath: String,
    val photoHash: String,
    val storageObjectPath: String,
    val action: PhotoSyncAction,
    val attemptCount: Int = 0,
    val lastError: String? = null,
    val enqueuedAt: Long = System.currentTimeMillis(),
    val lastAttemptAt: Long? = null
)
