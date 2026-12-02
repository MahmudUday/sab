package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "status_history",
    indices = [Index(value = ["employeeId"])]
)
data class StatusHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val employeeId: String,
    val previousStatus: EmploymentStatus?,
    val newStatus: EmploymentStatus,
    val effectiveDate: String,
    val remarks: String,
    val changedAt: Long = System.currentTimeMillis()
)
