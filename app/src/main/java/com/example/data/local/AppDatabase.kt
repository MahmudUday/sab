package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.EmployeeEntity
import com.example.data.model.PendingEmployeeSyncEntity
import com.example.data.model.PendingPhotoSyncEntity
import com.example.data.model.SectionProfileEntity
import com.example.data.model.StatusHistoryEntity

@Database(
    entities = [
        EmployeeEntity::class,
        StatusHistoryEntity::class,
        PendingPhotoSyncEntity::class,
        PendingEmployeeSyncEntity::class,
        SectionProfileEntity::class
    ],
    version = 7,
    exportSchema = false
)
@TypeConverters(EmployeeConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun employeeDao(): EmployeeDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `status_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `employeeId` TEXT NOT NULL,
                        `previousStatus` TEXT,
                        `newStatus` TEXT NOT NULL,
                        `effectiveDate` TEXT NOT NULL,
                        `remarks` TEXT NOT NULL,
                        `changedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_status_history_employeeId` ON `status_history` (`employeeId`)"
                )
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `employees` ADD COLUMN `photoHash` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `employees` ADD COLUMN `remotePhotoUrl` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `employees` ADD COLUMN `photoSyncStatus` TEXT NOT NULL DEFAULT 'NONE'")
                db.execSQL("ALTER TABLE `employees` ADD COLUMN `photoUpdatedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `photo_sync_queue` (
                        `employeeId` TEXT NOT NULL,
                        `localFilePath` TEXT NOT NULL,
                        `photoHash` TEXT NOT NULL,
                        `storageObjectPath` TEXT NOT NULL,
                        `action` TEXT NOT NULL,
                        `attemptCount` INTEGER NOT NULL,
                        `lastError` TEXT,
                        `enqueuedAt` INTEGER NOT NULL,
                        `lastAttemptAt` INTEGER,
                        PRIMARY KEY(`employeeId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `employee_sync_queue` (
                        `employeeId` TEXT NOT NULL,
                        `action` TEXT NOT NULL,
                        `attemptCount` INTEGER NOT NULL,
                        `lastError` TEXT,
                        `enqueuedAt` INTEGER NOT NULL,
                        `lastAttemptAt` INTEGER,
                        PRIMARY KEY(`employeeId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `section_profiles` (
                        `slotKey` TEXT NOT NULL,
                        `slotTitle` TEXT NOT NULL,
                        `displayOrder` INTEGER NOT NULL,
                        `fullName` TEXT NOT NULL,
                        `designation` TEXT NOT NULL,
                        `department` TEXT NOT NULL,
                        `contactInfo` TEXT NOT NULL,
                        `remarks` TEXT NOT NULL,
                        `photoPath` TEXT,
                        `photoHash` TEXT,
                        `remotePhotoUrl` TEXT,
                        `photoSyncStatus` TEXT NOT NULL DEFAULT 'NONE',
                        `photoUpdatedAt` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0,
                        `pendingSync` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`slotKey`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `employees` ADD COLUMN `teamName` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `employees` ADD COLUMN `reportingPersonName` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `employees` ADD COLUMN `customFieldsJson` TEXT NOT NULL DEFAULT '{}'")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "sab_electroplaters_directory.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
