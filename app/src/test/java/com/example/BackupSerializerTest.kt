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
            BackupZipArchive.readZipBackup(ByteArrayInputStream(distinctZip), staging)
        } finally {
            staging.deleteRecursively()
        }
    }

    @Test
    fun zipArchiveRejectsDuplicatePhotoEntriesInsteadOfOverwritingStagedFiles() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write("""{"app":"SAB Electroplaters Employee Directory","schemaVersion":4,"totalCount":0,"employees":[]}""".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("photos/photoA.jpg"))
            zip.write(byteArrayOf(1, 2, 3))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("photos/photoB.jpg"))
            zip.write(byteArrayOf(4, 5, 6))
            zip.closeEntry()
        }
        // ZipOutputStream rejects duplicate names itself. Rewrite the second entry
        // name in both local and central-directory records to simulate a hostile ZIP.
        val distinctZip = baos.toByteArray()
        val from = "photoB".toByteArray(Charsets.UTF_8)
        val to = "photoA".toByteArray(Charsets.UTF_8)
        for (index in 0..distinctZip.size - from.size) {
            if (from.indices.all { distinctZip[index + it] == from[it] }) {
                to.copyInto(distinctZip, index)
            }
        }
        val staging = File.createTempFile("zip_duplicate_", "_dir").apply {
            delete()
            mkdirs()
        }
        try {
            var rejected = false
            try {
                BackupZipArchive.readZipBackup(ByteArrayInputStream(baos.toByteArray()), staging)
            } catch (_: IllegalArgumentException) {
                rejected = true
            }
            assertTrue("Duplicate photo entry must be rejected", rejected)
        } finally {
            staging.deleteRecursively()
        }
    }

    @Test
    fun zipArchiveRejectsPhotoPathTraversal() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write("""{"app":"SAB Electroplaters Employee Directory","schemaVersion":4,"totalCount":0,"employees":[]}""".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("photos/../outside.jpg"))
            zip.write(byteArrayOf(1))
            zip.closeEntry()
        }
        val staging = File.createTempFile("zip_traversal_", "_dir").apply {
            delete()
            mkdirs()
        }
        try {
            var rejected = false
            try {
                BackupZipArchive.readZipBackup(ByteArrayInputStream(baos.toByteArray()), staging)
            } catch (_: SecurityException) {
                rejected = true
            }
            assertTrue("Path traversal entry must be rejected", rejected)
        } finally {
            staging.deleteRecursively()
        }
    }


    @Test
    fun zipArchiveRejectsExcessivePhotoEntryCount() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write("""{"app":"SAB Electroplaters Employee Directory","schemaVersion":4,"totalCount":0,"employees":[]}""".toByteArray())
            zip.closeEntry()
            repeat(1_001) { index ->
                zip.putNextEntry(ZipEntry("photos/$index.jpg"))
                zip.write(byteArrayOf(1))
                zip.closeEntry()
            }
        }
        val staging = File.createTempFile("zip_many_", "_dir").apply {
            delete()
            mkdirs()
        }
        try {
            var rejected = false
            try {
                BackupZipArchive.readZipBackup(ByteArrayInputStream(baos.toByteArray()), staging)
            } catch (_: IllegalArgumentException) {
                rejected = true
            }
            assertTrue("Archives with more than 1,000 photos must be rejected", rejected)
        } finally {
            staging.deleteRecursively()
        }
    }


    @Test
    fun zipBackupKeepsPhotosDistinctWhenDifferentEmployeesHaveSameFileName() {
        val root = File.createTempFile("zip_photo_names_", "_dir").apply {
            delete()
            mkdirs()
        }
        val firstDir = File(root, "first").apply { mkdirs() }
        val secondDir = File(root, "second").apply { mkdirs() }
        val firstPhoto = File(firstDir, "avatar.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val secondPhoto = File(secondDir, "avatar.jpg").apply { writeBytes(byteArrayOf(7, 8, 9)) }
        val staging = File(root, "staging")
        try {
            val employees = listOf(
                EmployeeEntity(employeeId = "101", fullName = "First Person", designation = "Staff", photoPath = firstPhoto.absolutePath),
                EmployeeEntity(employeeId = "102", fullName = "Second Person", designation = "Staff", photoPath = secondPhoto.absolutePath)
            )
            val archive = ByteArrayOutputStream()
            BackupZipArchive.writeZipBackup(archive, employees, emptyList())
            val extracted = BackupZipArchive.readZipBackup(ByteArrayInputStream(archive.toByteArray()), staging)

            val firstEntry = extracted.payload.portablePhotoEntries["101"]
            val secondEntry = extracted.payload.portablePhotoEntries["102"]
            assertTrue(firstEntry != null && secondEntry != null)
            assertTrue("Each employee must have a unique photo entry", firstEntry != secondEntry)
            assertEquals(byteArrayOf(1, 2, 3).toList(), extracted.stagedPhotoFiles[firstEntry]?.readBytes()?.toList())
            assertEquals(byteArrayOf(7, 8, 9).toList(), extracted.stagedPhotoFiles[secondEntry]?.readBytes()?.toList())
        } finally {
            root.deleteRecursively()
        }
    }

}
