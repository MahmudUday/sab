package com.example

import com.example.data.local.InitialEmployeeSeed
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.model.PhotoSyncStatus
import com.example.data.repository.VerifiedRosterSyncEngine
import com.example.data.repository.VerifiedRosterSyncReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VerifiedRosterSyncEngineTest {

    @Test
    fun validatesAll56VerifiedExcelRecordsWithoutErrors() {
        val failures = VerifiedRosterSyncEngine.validateSourceRecords(InitialEmployeeSeed.verifiedRecords)
        assertTrue("Expected zero validation failures, got $failures", failures.isEmpty())
        assertEquals(56, InitialEmployeeSeed.verifiedRecords.size)
    }

    @Test
    fun reconcilesLegacy54SeedDatabaseUpdating54AndAdding4849And4974WithoutTouchToPhotosOrUnrelated() {
        val legacy54 = InitialEmployeeSeed.verifiedRecords
            .filter { it.employeeId != "4849" && it.employeeId != "4974" }
            .map { rec ->
                EmployeeEntity(
                    employeeId = rec.employeeId,
                    fullName = rec.fullName,
                    designation = rec.designation,
                    department = "Electroplating",
                    photoPath = if (rec.employeeId == "237") "/app/photos/emp_237.jpg" else null,
                    remotePhotoUrl = if (rec.employeeId == "237") "https://cdn.example.com/237.jpg" else null,
                    photoSyncStatus = if (rec.employeeId == "237") PhotoSyncStatus.SYNCED else PhotoSyncStatus.NONE,
                    joiningDate = "",
                    contactNumber = "",
                    status = EmploymentStatus.ACTIVE
                )
            }
        val extraManualRecord = EmployeeEntity(
            employeeId = "5201",
            fullName = "Custom Added Worker",
            designation = "Helper",
            status = EmploymentStatus.RESIGNED
        )

        val plan = VerifiedRosterSyncEngine.buildSyncPlan(
            verifiedRecords = InitialEmployeeSeed.verifiedRecords,
            existingEmployees = legacy54 + extraManualRecord,
            overwriteConflicts = false,
            nowTimestamp = 10_000L
        )

        assertFalse(plan.isValidationFailed)
        assertEquals(54, plan.toUpdate.size)
        assertEquals(2, plan.toInsert.size)
        assertEquals(listOf("4849", "4974"), plan.toInsert.map { it.employeeId })
        assertTrue(plan.conflicts.isEmpty())
        assertEquals(listOf("5201"), plan.unmatchedExisting.map { it.employeeId })
        assertTrue(plan.warnings.any { it.contains("468") && it.contains("0162152654") })
    }

    @Test
    fun reportsConflictingExistingRecordInsteadOfSilentlyOverwriting() {
        val conflicting237 = EmployeeEntity(
            employeeId = "237",
            fullName = "Anower Hossain",
            designation = "Tech Leader",
            joiningDate = "2019-01-01",
            contactNumber = "01700000000",
            status = EmploymentStatus.ACTIVE
        )

        val safePlan = VerifiedRosterSyncEngine.buildSyncPlan(
            verifiedRecords = InitialEmployeeSeed.verifiedRecords,
            existingEmployees = listOf(conflicting237),
            overwriteConflicts = false,
            nowTimestamp = 20_000L
        )

        assertEquals(1, safePlan.conflicts.size)
        assertEquals("237", safePlan.conflicts.first().employeeId)
        assertTrue(safePlan.toUpdate.none { it.employeeId == "237" })
        assertEquals(55, safePlan.toInsert.size)

        val forcePlan = VerifiedRosterSyncEngine.buildSyncPlan(
            verifiedRecords = InitialEmployeeSeed.verifiedRecords,
            existingEmployees = listOf(conflicting237),
            overwriteConflicts = true,
            nowTimestamp = 20_000L
        )
        assertTrue(forcePlan.conflicts.isEmpty())
        assertEquals(1, forcePlan.toUpdate.size)
        assertEquals("01861748157", forcePlan.toUpdate.first().contactNumber)
        assertEquals("2018-06-23", forcePlan.toUpdate.first().joiningDate)
    }

    @Test
    fun reportJsonSerializationRoundTripsCleanly() {
        val report = VerifiedRosterSyncReport(
            executedAt = 1700000000L,
            backupFileName = "pre_excel_update_20261207_024000.zip",
            sourceRecordCount = 56,
            updatedIds = listOf("237", "381"),
            newlyAddedIds = listOf("4849", "4974"),
            unchangedIds = emptyList(),
            conflicts = emptyList(),
            unmatchedExisting = emptyList(),
            failed = emptyList(),
            warnings = listOf("ID 468 has 10 digits"),
            totalRecordsInDatabase = 56
        )

        val decoded = VerifiedRosterSyncReport.fromJsonString(report.toJsonString())
        assertNotNull(decoded)
        assertEquals(report.backupFileName, decoded?.backupFileName)
        assertEquals(listOf("4849", "4974"), decoded?.newlyAddedIds)
        assertEquals(listOf("237", "381"), decoded?.updatedIds)
        assertEquals(56, decoded?.totalRecordsInDatabase)
    }
}
