package com.example.data.local

import androidx.room.TypeConverter
import com.example.data.model.EmployeeSyncAction
import com.example.data.model.EmploymentStatus
import com.example.data.model.PhotoSyncAction
import com.example.data.model.PhotoSyncStatus

class EmployeeConverters {
    @TypeConverter
    fun fromStatus(status: EmploymentStatus): String = status.name

    @TypeConverter
    fun toStatus(value: String): EmploymentStatus = EmploymentStatus.fromString(value)

    @TypeConverter
    fun fromPhotoSyncStatus(status: PhotoSyncStatus): String = status.name

    @TypeConverter
    fun toPhotoSyncStatus(value: String): PhotoSyncStatus = PhotoSyncStatus.fromString(value)

    @TypeConverter
    fun fromPhotoSyncAction(action: PhotoSyncAction): String = action.name

    @TypeConverter
    fun toPhotoSyncAction(value: String): PhotoSyncAction = PhotoSyncAction.fromString(value)

    @TypeConverter
    fun fromEmployeeSyncAction(action: EmployeeSyncAction): String = action.name

    @TypeConverter
    fun toEmployeeSyncAction(value: String): EmployeeSyncAction = EmployeeSyncAction.fromString(value)
}
