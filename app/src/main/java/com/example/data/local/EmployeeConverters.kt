package com.example.data.local

import androidx.room.TypeConverter
import com.example.data.model.EmploymentStatus

class EmployeeConverters {
    @TypeConverter
    fun fromStatus(status: EmploymentStatus): String = status.name

    @TypeConverter
    fun toStatus(value: String): EmploymentStatus = EmploymentStatus.fromString(value)
}
