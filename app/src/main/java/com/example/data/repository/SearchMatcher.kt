package com.example.data.repository

import com.example.data.model.Department
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import java.text.Normalizer
import java.util.Locale

object SearchMatcher {

    private val whitespaceRegex = Regex("\\s+")

    fun normalizeForSearch(input: String): String {
        if (input.isEmpty()) return ""
        val cleaned = input.replace("\u200B", "").trim()
        return Normalizer.normalize(cleaned, Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
    }

    fun banglaDigitsToAscii(input: String): String {
        if (input.isEmpty()) return ""
        var changed = false
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '\u09E6'..'\u09EF') {
                sb.append(('0'.code + (ch.code - '\u09E6'.code)).toChar())
                changed = true
            } else {
                sb.append(ch)
            }
        }
        return if (changed) sb.toString() else input
    }

    fun tokenizeQuery(query: String): List<String> {
        val normalized = normalizeForSearch(query)
        if (normalized.isEmpty()) return emptyList()
        return normalized.split(whitespaceRegex).filter { it.isNotEmpty() }
    }

    private fun fuzzyWordMatch(field: String, token: String): Boolean {
        if (field.contains(token)) return true
        if (token.length < 4) return false
        val maxDistance = if (token.length >= 7) 2 else 1
        return field.split(whitespaceRegex).any { word ->
            if (kotlin.math.abs(word.length - token.length) > maxDistance) return@any false
            var previous = IntArray(token.length + 1) { it }
            for (i in word.indices) {
                val current = IntArray(token.length + 1)
                current[0] = i + 1
                var rowMin = current[0]
                for (j in token.indices) {
                    current[j + 1] = minOf(
                        current[j] + 1,
                        previous[j + 1] + 1,
                        previous[j] + if (word[i] == token[j]) 0 else 1
                    )
                    rowMin = minOf(rowMin, current[j + 1])
                }
                if (rowMin > maxDistance) return@any false
                previous = current
            }
            previous[token.length] <= maxDistance
        }
    }

    fun matchesEmployee(employee: EmployeeEntity, queryTokens: List<String>): Boolean {
        if (queryTokens.isEmpty()) return true

        val idNorm = normalizeForSearch(employee.employeeId)
        val nameNorm = normalizeForSearch(employee.fullName)
        val desigNorm = normalizeForSearch(employee.designation)
        val deptRawNorm = normalizeForSearch(employee.department)
        val deptCanonicalNorm = normalizeForSearch(Department.normalizeForDisplay(employee.department))
        val phoneNorm = normalizeForSearch(employee.contactNumber)
        val teamNorm = normalizeForSearch(employee.teamName)
        val reportingNorm = normalizeForSearch(employee.reportingPersonName)

        return queryTokens.all { token ->
            val asciiToken = banglaDigitsToAscii(token)
            idNorm.contains(token) ||
                (asciiToken != token && idNorm.contains(asciiToken)) ||
                fuzzyWordMatch(nameNorm, token) ||
                fuzzyWordMatch(desigNorm, token) ||
                fuzzyWordMatch(deptRawNorm, token) ||
                fuzzyWordMatch(deptCanonicalNorm, token) ||
                fuzzyWordMatch(teamNorm, token) ||
                fuzzyWordMatch(reportingNorm, token) ||
                (phoneNorm.isNotEmpty() && (phoneNorm.contains(token) ||
                    (asciiToken != token && phoneNorm.contains(asciiToken))))
        }
    }

    fun filterAndSort(
        employees: List<EmployeeEntity>,
        query: String,
        statusFilter: EmploymentStatus?,
        designationFilter: String?,
        departmentFilter: String? = null
    ): List<EmployeeEntity> {
        val tokens = tokenizeQuery(query)
        val normalizedDesigFilter = designationFilter?.let { normalizeForSearch(it) }
        val normalizedDeptFilter = departmentFilter?.takeIf { it.isNotBlank() }
            ?.let { Department.fromStorageOrAlias(it) }

        return employees.filter { emp ->
            val matchesQuery = matchesEmployee(emp, tokens)
            val matchesStatus = statusFilter == null || emp.status == statusFilter
            val matchesDesignation = normalizedDesigFilter == null ||
                normalizeForSearch(emp.designation) == normalizedDesigFilter
            val matchesDepartment = normalizedDeptFilter == null ||
                Department.fromStorageOrAlias(emp.department) == normalizedDeptFilter
            matchesQuery && matchesStatus && matchesDesignation && matchesDepartment
        }.sortedWith(
            compareBy<EmployeeEntity> {
                when (it.status) {
                    EmploymentStatus.ACTIVE -> 0
                    EmploymentStatus.RESIGNED -> 1
                    EmploymentStatus.TERMINATED -> 2
                }
            }
                .thenBy { it.employeeId.trim().toIntOrNull() ?: Int.MAX_VALUE }
                .thenBy { normalizeForSearch(it.employeeId) }
        )
    }
}
