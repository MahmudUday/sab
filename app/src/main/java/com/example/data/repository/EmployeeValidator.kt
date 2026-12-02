package com.example.data.repository

import com.example.data.model.EmployeeEntity
import java.text.SimpleDateFormat
import java.util.Locale

data class BatchValidationResult(
    val validEmployees: List<EmployeeEntity>,
    val batchDuplicateIds: List<String>,
    val invalidRowCount: Int,
    val errors: List<String>
)

object EmployeeValidator {

    private val invalidIdChars = Regex("[\\r\\n\\t/\\\\]")

    fun validateEmployeeFields(
        employeeId: String,
        fullName: String,
        designation: String,
        joiningDate: String,
        contactNumber: String
    ): String? {
        val cleanId = employeeId.trim()
        val cleanName = fullName.trim()
        val cleanDesig = designation.trim()
        val cleanJoin = joiningDate.trim()
        val cleanPhone = contactNumber.trim()

        if (cleanId.isEmpty()) return "Employee ID is required."
        if (cleanId.length > 32) return "Employee ID must be 32 characters or fewer."
        if (invalidIdChars.containsMatchIn(cleanId)) {
            return "Employee ID cannot contain slashes or line breaks."
        }

        if (cleanName.isEmpty()) return "Full Name is required."
        if (cleanName.length < 2) return "Full Name must be at least 2 characters."

        if (cleanDesig.isEmpty()) return "Designation is required."

        val dateError = validateOptionalDate(cleanJoin, "Joining Date")
        if (dateError != null) return dateError

        val phoneError = validateOptionalPhone(cleanPhone)
        if (phoneError != null) return phoneError

        return null
    }

    fun validateOptionalDate(dateStr: String, fieldLabel: String): String? {
        val trimmed = dateStr.trim()
        if (trimmed.isEmpty()) return null
        val regex = Regex("^\\d{4}-\\d{2}-\\d{2}$")
        if (!regex.matches(trimmed)) {
            return "$fieldLabel must use YYYY-MM-DD format (e.g. 2026-03-15)."
        }
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            isLenient = false
        }
        return try {
            sdf.parse(trimmed)
            null
        } catch (_: Exception) {
            "$fieldLabel '$trimmed' is not a valid calendar date."
        }
    }

    fun validateOptionalPhone(phone: String): String? {
        val trimmed = phone.trim()
        if (trimmed.isEmpty()) return null
        val allowedChars = Regex("^[+()\\-\\s0-9]+$")
        if (!allowedChars.matches(trimmed)) {
            return "Contact Number can only contain digits, spaces, +, -, and parentheses."
        }
        val digitsCount = trimmed.count { it.isDigit() }
        if (digitsCount !in 6..18) {
            return "Contact Number must contain between 6 and 18 digits."
        }
        return null
    }

    fun validateImportBatch(candidates: List<EmployeeEntity>): BatchValidationResult {
        if (candidates.isEmpty()) {
            return BatchValidationResult(
                validEmployees = emptyList(),
                batchDuplicateIds = emptyList(),
                invalidRowCount = 0,
                errors = listOf("No employee records found in import source.")
            )
        }

        val seenKeys = mutableSetOf<String>()
        val valid = mutableListOf<EmployeeEntity>()
        val duplicates = mutableListOf<String>()
        val errors = mutableListOf<String>()
        var invalidCount = 0

        for (emp in candidates) {
            val cleanId = emp.employeeId.trim()
            val cleanName = emp.fullName.trim()
            val cleanDesig = emp.designation.trim().ifBlank { "Staff" }
            val fieldErr = validateEmployeeFields(
                employeeId = cleanId,
                fullName = cleanName,
                designation = cleanDesig,
                joiningDate = emp.joiningDate,
                contactNumber = emp.contactNumber
            )
            if (fieldErr != null) {
                invalidCount++
                if (errors.size < 5) {
                    errors.add("Row '${cleanId.ifBlank { cleanName.ifBlank { "?" } }}': $fieldErr")
                }
                continue
            }

            val leavingErr = validateOptionalDate(emp.leavingDate.orEmpty(), "Leaving Date")
            if (leavingErr != null) {
                invalidCount++
                if (errors.size < 5) {
                    errors.add("Row '$cleanId': $leavingErr")
                }
                continue
            }

            val normalizedKey = cleanId.lowercase(Locale.ROOT)
            if (!seenKeys.add(normalizedKey)) {
                duplicates.add(cleanId)
                continue
            }

            valid.add(
                emp.copy(
                    employeeId = cleanId,
                    fullName = cleanName,
                    designation = cleanDesig,
                    department = emp.department.trim(),
                    joiningDate = emp.joiningDate.trim(),
                    contactNumber = emp.contactNumber.trim(),
                    remarks = emp.remarks.trim(),
                    leavingDate = emp.leavingDate?.trim()?.takeIf { it.isNotBlank() },
                    departureRemarks = emp.departureRemarks?.trim()?.takeIf { it.isNotBlank() }
                )
            )
        }

        return BatchValidationResult(
            validEmployees = valid,
            batchDuplicateIds = duplicates,
            invalidRowCount = invalidCount,
            errors = errors
        )
    }
}
