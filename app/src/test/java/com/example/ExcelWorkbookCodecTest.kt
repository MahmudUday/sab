package com.example

import com.example.data.model.Department
import com.example.data.repository.ExcelImportRowStatus
import com.example.data.repository.ExcelWorkbookCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class ExcelWorkbookCodecTest {

    @Test
    fun sampleTemplateXlsxRoundTripsThroughParserAndValidation() {
        val xlsxBytes = ExcelWorkbookCodec.generateSampleTemplateXlsxBytes()
        assertTrue(xlsxBytes.isNotEmpty())

        val raw = ExcelWorkbookCodec.parseExcelInputStream(
            inputStream = ByteArrayInputStream(xlsxBytes),
            fileName = "sab_employee_template.xlsx"
        )
        assertEquals(ExcelWorkbookCodec.TEMPLATE_HEADERS, raw.headers.take(8))
        assertEquals(2, raw.rows.size)

        val preview = ExcelWorkbookCodec.buildPreviewFromRaw(
            raw = raw,
            fileName = "sab_employee_template.xlsx",
            existingEmployeeIds = setOf("237")
        )
        assertEquals(2, preview.validCount)
        assertEquals(0, preview.duplicateCount)
        assertEquals(0, preview.errorCount)
        assertEquals(Department.ELECTROPLATERS, preview.rows[0].resolvedDepartment)
        assertEquals(Department.QC, preview.rows[1].resolvedDepartment)

        val entities = ExcelWorkbookCodec.toEmployeeEntities(preview.validRows, now = 9_000L)
        assertEquals(2, entities.size)
        assertEquals("5201", entities[0].employeeId)
        assertEquals("Electroplaters", entities[0].department)
        assertEquals("Barrel Line A", entities[0].teamName)
        assertEquals("Mr. Rahman", entities[0].reportingPersonName)
        assertEquals("QC", entities[1].department)
        assertEquals("QC Lab", entities[1].teamName)
        assertEquals("Ms. Jahan", entities[1].reportingPersonName)
    }

    @Test
    fun suppliedRosterFileNamesForceCanonicalDepartmentsAndKeepSourceDesignations() {
        assertEquals(Department.QC, ExcelWorkbookCodec.suggestedDepartmentForFileName("QC.xlsx"))
        assertEquals(
            Department.RECEIVER_DELIVERY,
            ExcelWorkbookCodec.suggestedDepartmentForFileName("Receiver& Delivery.xlsx")
        )

        val qcCsv = """
            ID,Name,Designation,DEPARTMENT,JOINING,Mobile Number
            2704,TIPUL CHAKMA,Junior Operator,IPQC,2022-08-14,01674314688
            4356,Sohel Rana,Helper,FQC,2025-05-08,01824127211
        """.trimIndent()
        val qcRaw = ExcelWorkbookCodec.parseExcelInputStream(
            ByteArrayInputStream(qcCsv.toByteArray(Charsets.UTF_8)),
            "QC.xlsx"
        )
        val qcPreview = ExcelWorkbookCodec.buildPreviewFromRaw(
            raw = qcRaw,
            fileName = "QC.xlsx",
            existingEmployeeIds = emptySet()
        )
        assertEquals(2, qcPreview.validCount)
        assertTrue(qcPreview.rows.all { it.resolvedDepartment == Department.QC })
        assertEquals("Junior Operator", qcPreview.rows[0].designation)
        assertEquals("Helper", qcPreview.rows[1].designation)
        assertEquals("01674314688", qcPreview.rows[0].phoneNumber)
        assertEquals("01824127211", qcPreview.rows[1].phoneNumber)
        assertEquals("2022-08-14", qcPreview.rows[0].joiningDate)

        val receiverCsv = """
            ID,Name,Designation,DEPARTMENT,JOINING,Mobile Number
            2349,Bijoy Kumar Roy,Supervisor,Scheduler,2021-12-12,01717274423
            4150,Akramul Haq,Helper,Delivery,2024-11-07,01993578509
            4991,Tanbir Hossen,Scanner,Order Follower,2026-09-02,01631227299
        """.trimIndent()
        val receiverRaw = ExcelWorkbookCodec.parseExcelInputStream(
            ByteArrayInputStream(receiverCsv.toByteArray(Charsets.UTF_8)),
            "Receiver& Delivery.xlsx"
        )
        val receiverPreview = ExcelWorkbookCodec.buildPreviewFromRaw(
            raw = receiverRaw,
            fileName = "Receiver& Delivery.xlsx",
            existingEmployeeIds = emptySet()
        )
        assertEquals(3, receiverPreview.validCount)
        assertTrue(receiverPreview.rows.all { it.resolvedDepartment == Department.RECEIVER_DELIVERY })
        assertEquals("Supervisor", receiverPreview.rows[0].designation)
        assertEquals("Helper", receiverPreview.rows[1].designation)
        assertEquals("Scanner", receiverPreview.rows[2].designation)
        assertEquals("01717274423", receiverPreview.rows[0].phoneNumber)
        assertEquals("2026-09-02", receiverPreview.rows[2].joiningDate)
    }

    @Test
    fun csvAndExcelFallbackFlagsDbDuplicatesFileDuplicatesAndInvalidDepartmentsAndSupportsInlineRevalidation() {
        val csvContent = """
            Employee ID,Name,Phone Number,Designation,Joining Date,Department
            237,Existing Worker,01712345678,Operator,2026-01-10,Electroplaters
            6001,Duplicate One,01712345679,Helper,15/03/2026,Maintenance
            6001,Duplicate Two,01712345680,Helper,2026-03-16,Maintenance
            6002,Bad Dept Worker,01712345681,Supervisor,46096,UnknownSection
            6003,Valid Dispatch,01712345682,Dispatcher,2026-03-20,Receiver/Delivery
        """.trimIndent()

        val raw = ExcelWorkbookCodec.parseExcelInputStream(
            inputStream = ByteArrayInputStream(csvContent.toByteArray(Charsets.UTF_8)),
            fileName = "staff.csv"
        )
        val preview = ExcelWorkbookCodec.buildPreviewFromRaw(
            raw = raw,
            fileName = "staff.csv",
            existingEmployeeIds = setOf("237")
        )

        assertEquals(5, preview.totalCount)
        assertEquals(ExcelImportRowStatus.DUPLICATE_IN_DB, preview.rows[0].status)
        assertEquals(ExcelImportRowStatus.DUPLICATE_IN_FILE, preview.rows[1].status)
        assertEquals(ExcelImportRowStatus.DUPLICATE_IN_FILE, preview.rows[2].status)
        assertEquals(ExcelImportRowStatus.ERROR, preview.rows[3].status)
        assertEquals(ExcelImportRowStatus.VALID, preview.rows[4].status)
        assertEquals("2026-03-15", preview.rows[1].joiningDate)
        assertEquals(Department.RECEIVER_DELIVERY, preview.rows[4].resolvedDepartment)

        // Inline fix of row 4 department + row 3 duplicate ID
        val edited = preview.rows.map { row ->
            when (row.rowNumber) {
                4 -> row.copy(employeeId = "6004")
                5 -> row.copy(departmentInput = Department.MANAGEMENT.displayName)
                else -> row
            }
        }
        val revalidated = ExcelWorkbookCodec.revalidateDrafts(
            drafts = edited,
            existingEmployeeIds = setOf("237")
        )
        assertEquals(ExcelImportRowStatus.VALID, revalidated[1].status)
        assertEquals(ExcelImportRowStatus.VALID, revalidated[2].status)
        assertEquals(ExcelImportRowStatus.VALID, revalidated[3].status)
        assertEquals(Department.MANAGEMENT, revalidated[3].resolvedDepartment)
    }
}
