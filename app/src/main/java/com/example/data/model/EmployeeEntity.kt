package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "employees")
data class EmployeeEntity(
    @PrimaryKey val employeeId: String,
    val fullName: String,
    val designation: String,
    val department: String = "",
    val teamName: String = "",
    val reportingPersonName: String = "",
    val photoPath: String? = null,
    val joiningDate: String = "",
    val contactNumber: String = "",
    val remarks: String = "",
    val status: EmploymentStatus = EmploymentStatus.ACTIVE,
    val leavingDate: String? = null,
    val departureRemarks: String? = null,
    val needsVerification: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val photoHash: String? = null,
    val remotePhotoUrl: String? = null,
    val photoSyncStatus: PhotoSyncStatus = PhotoSyncStatus.NONE,
    val photoUpdatedAt: Long = 0L,
    val customFieldsJson: String = "{}"
)
