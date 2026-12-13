package com.example

import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.repository.BackupSerializer
import com.example.data.repository.BackupZipArchive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupSerializerTest {

    @Test
    fun csvRoundTripHandlesCommasQuotesAndStatus() {
        val original = listOf(
            EmployeeEntity(
                employeeId = "SAB-201",
                fullName = "S. Nair",
                designation = "Polisher, Senior",
                department = "Finishing",
                teamName = "Polishing",
                reportingPersonName = "Line Supervisor",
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
        assertEquals("Polishing", parsed[0].teamName)
        assertEquals("Line Supervisor", parsed[0].reportingPersonName)
        assertEquals("2023-06-01", parsed[0].joiningDate)
        assertEquals("+91 9876543210", parsed[0].contactNumber)
        assertEquals("Note with \"quotes\" and, comma", parsed[0].remarks)
        assertEquals(EmploymentStatus.TERMINATED, parsed[0].status)
        assertEquals("2026-01-15", parsed[0].leavingDate)
        assertEquals("Policy violation", parsed[0].departureRemarks)
        assertTrue(parsed[0].needsVerification)
    }

    @Test
    fun csvParserSupportsHeaderAliasesAndSkipsBlankRows() {
        val csv = """
            Emp ID,Name,Role,Dept,Status
            101,Hasan Mia,Operator,Plating,RESIGNED
            ,,,,
            102,Kamal Uddin,Helper,Packing,ACTIVE
        """.trimIndent()

        val parsed = BackupSerializer.parseCsvEmployees(csv)
        assertEquals(2, parsed.size)
        assertEquals("101", parsed[0].employeeId)
        assertEquals("Hasan Mia", parsed[0].fullName)
        assertEquals("Operator", parsed[0].designation)
        assertEquals("Plating", parsed[0].department)
        assertEquals(EmploymentStatus.RESIGNED, parsed[0].status)
        assertEquals("102", parsed[1].employeeId)
        assertEquals(EmploymentStatus.ACTIVE, parsed[1].status)
    }

    @Test(expected = IllegalArgumentException::class)
    fun zipArchiveRejectsArchiveWithoutBackupJson() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("photos/test.jpg"))
            zip.write(byteArrayOf(1, 2, 3))
            zip.closeEntry()
        }
        val staging = File.createTempFile("zip_test_", "_dir").apply {
            delete()
            mkdirs()
        }
        try {
            BackupZipArchive.readZipBackup(ByteArrayInputStream(baos.toByteArray()), staging)
        } finally {
            staging.deleteRecursively()
        }
    }
}
