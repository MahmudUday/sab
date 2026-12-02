package com.example

import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.repository.EmployeeValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmployeeValidatorTest {

    @Test
    fun validEmployeeFieldsPassValidation() {
        val error = EmployeeValidator.validateEmployeeFields(
            employeeId = "237",
            fullName = "Anower Hossain",
            designation = "Tech Leader",
            joiningDate = "2024-03-15",
            contactNumber = "+880 1711-000111"
        )
        assertNull(error)
    }

    @Test
    fun blankOrInvalidFieldsAreRejected() {
        assertNotNull(
            EmployeeValidator.validateEmployeeFields("", "Anower Hossain", "Tech Leader", "", "")
        )
        assertNotNull(
            EmployeeValidator.validateEmployeeFields("237/1", "Anower Hossain", "Tech Leader", "", "")
        )
        assertNotNull(
            EmployeeValidator.validateEmployeeFields("A".repeat(33), "Anower Hossain", "Tech Leader", "", "")
        )
        assertNotNull(
            EmployeeValidator.validateEmployeeFields("237", "A", "Tech Leader", "", "")
        )
        assertNotNull(
            EmployeeValidator.validateEmployeeFields("237", "Anower Hossain", "", "", "")
        )
    }

    @Test
    fun strictCalendarAndPhoneValidationRejectsBadFormats() {
        assertNotNull(EmployeeValidator.validateOptionalDate("15-03-2024", "Joining Date"))
        assertNotNull(EmployeeValidator.validateOptionalDate("2026-02-30", "Joining Date"))
        assertNull(EmployeeValidator.validateOptionalDate("2024-02-29", "Joining Date"))
        assertNull(EmployeeValidator.validateOptionalDate("", "Joining Date"))

        assertNotNull(EmployeeValidator.validateOptionalPhone("12345"))
        assertNotNull(EmployeeValidator.validateOptionalPhone("abc-999999"))
        assertNull(EmployeeValidator.validateOptionalPhone("+91 (987) 654-3210"))
        assertNull(EmployeeValidator.validateOptionalPhone(""))
    }

    @Test
    fun batchValidationDetectsCaseInsensitiveDuplicatesAndInvalidRows() {
        val candidates = listOf(
            EmployeeEntity(
                employeeId = "  emp-10  ",
                fullName = "Rahim Uddin",
                designation = "Operator",
                status = EmploymentStatus.ACTIVE
            ),
            EmployeeEntity(
                employeeId = "EMP-10",
                fullName = "Duplicate Case Variant",
                designation = "Operator",
                status = EmploymentStatus.ACTIVE
            ),
            EmployeeEntity(
                employeeId = "11",
                fullName = "X",
                designation = "Helper",
                joiningDate = "bad-date",
                status = EmploymentStatus.ACTIVE
            ),
            EmployeeEntity(
                employeeId = "12",
                fullName = "Karim Ali",
                designation = "Helper",
                joiningDate = "2025-01-10",
                status = EmploymentStatus.RESIGNED,
                leavingDate = "2026-01-10"
            )
        )

        val result = EmployeeValidator.validateImportBatch(candidates)

        assertEquals(2, result.validEmployees.size)
        assertEquals("emp-10", result.validEmployees[0].employeeId)
        assertEquals("12", result.validEmployees[1].employeeId)
        assertEquals(listOf("EMP-10"), result.batchDuplicateIds)
        assertEquals(1, result.invalidRowCount)
        assertTrue(result.errors.isNotEmpty())
    }

    @Test
    fun emptyImportBatchProducesValidationError() {
        val result = EmployeeValidator.validateImportBatch(emptyList())
        assertTrue(result.validEmployees.isEmpty())
        assertTrue(result.errors.isNotEmpty())
    }

    @Test
    fun invalidLeavingDateIsRejectedInBatchAndSingleValidation() {
        assertNotNull(EmployeeValidator.validateOptionalDate("2026-13-01", "Leaving Date"))
        assertNull(EmployeeValidator.validateOptionalDate("2026-11-30", "Leaving Date"))

        val invalidRow = EmployeeEntity(
            employeeId = "5001",
            fullName = "Test Worker",
            designation = "Operator",
            status = EmploymentStatus.RESIGNED,
            leavingDate = "invalid-date"
        )
        val result = EmployeeValidator.validateImportBatch(listOf(invalidRow))
        assertTrue(result.validEmployees.isEmpty())
        assertEquals(1, result.invalidRowCount)
    }
}
