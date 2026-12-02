package com.example

import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.repository.BackupSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupSerializerTest {

    @Test
    fun csvRoundTripHandlesCommasQuotesAndStatus() {
        val original = listOf(
            EmployeeEntity(
                employeeId = "SAB-201",
                fullName = "S. Nair",
                designation = "Polisher, Senior",
                department = "Finishing",
                joiningDate = "2023-06-01",
                contactNumber = "+91 9876543210",
                remarks = "Note with \"quotes\" and, comma",
                status = EmploymentStatus.TERMINATED,
                leavingDate = "2026-01-15",
                departureRemarks = "Policy violation",
                needsVerification = true
            )
        )

        val csv = BackupSerializer.toCsv(original)
        val parsed = BackupSerializer.parseCsvEmployees(csv)

        assertEquals(1, parsed.size)
        assertEquals("SAB-201", parsed[0].employeeId)
        assertEquals("S. Nair", parsed[0].fullName)
        assertEquals("Polisher, Senior", parsed[0].designation)
        assertEquals("Finishing", parsed[0].department)
        assertEquals("2023-06-01", parsed[0].joiningDate)
        assertEquals("+91 9876543210", parsed[0].contactNumber)
        assertEquals("Note with \"quotes\" and, comma", parsed[0].remarks)
        assertEquals(EmploymentStatus.TERMINATED, parsed[0].status)
        assertEquals("2026-01-15", parsed[0].leavingDate)
        assertEquals("Policy violation", parsed[0].departureRemarks)
        assertTrue(parsed[0].needsVerification)
    }
}
