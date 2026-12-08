package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class SectionSlot(
    val slotKey: String,
    val slotTitle: String,
    val displayOrder: Int
) {
    CHINESE_BOSS_01("chinese_boss_01", "Chinese Boss 01", 1),
    CHINESE_BOSS_02("chinese_boss_02", "Chinese Boss 02", 2),
    SUPERVISOR("supervisor", "Supervisor", 3);

    companion object {
        fun fromKey(key: String?): SectionSlot? =
            entries.firstOrNull { it.slotKey.equals(key?.trim(), ignoreCase = true) }

        fun defaultEmptyProfiles(now: Long = 0L): List<SectionProfileEntity> =
            entries.map { slot ->
                SectionProfileEntity(
                    slotKey = slot.slotKey,
                    slotTitle = slot.slotTitle,
                    displayOrder = slot.displayOrder,
                    updatedAt = now
                )
            }
    }
}

@Entity(tableName = "section_profiles")
data class SectionProfileEntity(
    @PrimaryKey val slotKey: String,
    val slotTitle: String,
    val displayOrder: Int,
    val fullName: String = "",
    val designation: String = "",
    val department: String = "",
    val contactInfo: String = "",
    val remarks: String = "",
    val photoPath: String? = null,
    val photoHash: String? = null,
    val remotePhotoUrl: String? = null,
    val photoSyncStatus: PhotoSyncStatus = PhotoSyncStatus.NONE,
    val photoUpdatedAt: Long = 0L,
    val updatedAt: Long = 0L,
    val pendingSync: Boolean = false
) {
    val isAssigned: Boolean
        get() = fullName.isNotBlank() ||
            designation.isNotBlank() ||
            department.isNotBlank() ||
            contactInfo.isNotBlank() ||
            remarks.isNotBlank() ||
            !photoPath.isNullOrBlank() ||
            !remotePhotoUrl.isNullOrBlank()
}
