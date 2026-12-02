package com.example.data.repository

import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import org.json.JSONArray
import org.json.JSONObject

data class ImportSummary(
    val importedCount: Int,
    val skippedDuplicateCount: Int,
    val skippedInvalidCount: Int,
    val duplicateIds: List<String> = emptyList()
)

object BackupSerializer {

    fun toJsonBackup(employees: List<EmployeeEntity>): String {
        val root = JSONObject()
        root.put("app", "SAB Electroplaters Employee Directory")
        root.put("schemaVersion", 1)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("totalCount", employees.size)

        val array = JSONArray()
        employees.forEach { emp ->
            val obj = JSONObject()
            obj.put("employeeId", emp.employeeId)
            obj.put("fullName", emp.fullName)
            obj.put("designation", emp.designation)
            obj.put("department", emp.department)
            obj.put("photoPath", emp.photoPath ?: JSONObject.NULL)
            obj.put("joiningDate", emp.joiningDate)
            obj.put("contactNumber", emp.contactNumber)
            obj.put("remarks", emp.remarks)
            obj.put("status", emp.status.name)
            obj.put("leavingDate", emp.leavingDate ?: JSONObject.NULL)
            obj.put("departureRemarks", emp.departureRemarks ?: JSONObject.NULL)
            obj.put("needsVerification", emp.needsVerification)
            obj.put("createdAt", emp.createdAt)
            obj.put("updatedAt", emp.updatedAt)
            array.put(obj)
        }
        root.put("employees", array)
        return root.toString(2)
    }

    fun parseJsonEmployees(jsonText: String): List<EmployeeEntity> {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) return emptyList()

        val array = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val root = JSONObject(trimmed)
            when {
                root.has("employees") -> root.getJSONArray("employees")
                root.has("data") -> root.getJSONArray("data")
                else -> throw IllegalArgumentException("JSON backup must contain an 'employees' array.")
            }
        }

        val now = System.currentTimeMillis()
        val result = mutableListOf<EmployeeEntity>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("employeeId").ifBlank {
                obj.optString("id").ifBlank { obj.optString("empId") }
            }.trim()
            val name = obj.optString("fullName").ifBlank {
                obj.optString("name")
            }.trim()
            val designation = obj.optString("designation").ifBlank {
                obj.optString("role")
            }.trim()

            if (id.isBlank() || name.isBlank()) continue

            val photoRaw = if (obj.isNull("photoPath")) null else obj.optString("photoPath").takeIf { it.isNotBlank() }
            val leavingRaw = if (obj.isNull("leavingDate")) null else obj.optString("leavingDate").takeIf { it.isNotBlank() }
            val depRemarksRaw = if (obj.isNull("departureRemarks")) null else obj.optString("departureRemarks").takeIf { it.isNotBlank() }

            result.add(
                EmployeeEntity(
                    employeeId = id,
                    fullName = name,
                    designation = designation.ifBlank { "Staff" },
                    department = obj.optString("department", "").trim(),
                    photoPath = photoRaw,
                    joiningDate = obj.optString("joiningDate", "").trim(),
                    contactNumber = obj.optString("contactNumber", "").trim(),
                    remarks = obj.optString("remarks", "").trim(),
                    status = EmploymentStatus.fromString(obj.optString("status", "ACTIVE")),
                    leavingDate = leavingRaw,
                    departureRemarks = depRemarksRaw,
                    needsVerification = obj.optBoolean("needsVerification", false),
                    createdAt = obj.optLong("createdAt", now + i),
                    updatedAt = obj.optLong("updatedAt", now + i)
                )
            )
        }
        return result
    }

    fun toCsv(employees: List<EmployeeEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("Employee ID,Full Name,Designation,Department,Status,Joining Date,Contact Number,Remarks,Leaving Date,Departure Remarks,Needs Verification")
        employees.forEach { emp ->
            val row = listOf(
                emp.employeeId,
                emp.fullName,
                emp.designation,
                emp.department,
                emp.status.name,
                emp.joiningDate,
                emp.contactNumber,
                emp.remarks,
                emp.leavingDate.orEmpty(),
                emp.departureRemarks.orEmpty(),
                emp.needsVerification.toString()
            ).joinToString(",") { escapeCsv(it) }
            sb.appendLine(row)
        }
        return sb.toString()
    }

    fun parseCsvEmployees(csvText: String): List<EmployeeEntity> {
        val lines = parseCsvLines(csvText)
        if (lines.isEmpty()) return emptyList()

        val firstRow = lines.first().map { it.trim().lowercase() }
        val hasHeader = firstRow.any {
            it.contains("id") || it.contains("name") || it.contains("designation")
        }

        val dataRows = if (hasHeader) lines.drop(1) else lines
        val colMap = if (hasHeader) buildHeaderIndexMap(firstRow) else null

        val now = System.currentTimeMillis()
        val result = mutableListOf<EmployeeEntity>()

        dataRows.forEachIndexed { idx, row ->
            if (row.all { it.isBlank() }) return@forEachIndexed
            fun col(key: String, fallbackIndex: Int): String {
                val mappedIdx = colMap?.get(key) ?: fallbackIndex
                return row.getOrNull(mappedIdx)?.trim().orEmpty()
            }

            val id = col("id", 0)
            val name = col("name", 1)
            val designation = col("designation", 2)
            if (id.isBlank() || name.isBlank()) return@forEachIndexed

            val department = col("department", 3)
            val statusStr = col("status", 4)
            val joiningDate = col("joining", 5)
            val contact = col("contact", 6)
            val remarks = col("remarks", 7)
            val leavingDate = col("leaving", 8).takeIf { it.isNotBlank() }
            val departureRemarks = col("departure", 9).takeIf { it.isNotBlank() }
            val verifyStr = col("verification", 10)

            result.add(
                EmployeeEntity(
                    employeeId = id,
                    fullName = name,
                    designation = designation.ifBlank { "Staff" },
                    department = department,
                    photoPath = null,
                    joiningDate = joiningDate,
                    contactNumber = contact,
                    remarks = remarks,
                    status = EmploymentStatus.fromString(statusStr),
                    leavingDate = leavingDate,
                    departureRemarks = departureRemarks,
                    needsVerification = verifyStr.equals("true", ignoreCase = true) || verifyStr == "1",
                    createdAt = now + idx,
                    updatedAt = now + idx
                )
            )
        }
        return result
    }

    private fun buildHeaderIndexMap(headers: List<String>): Map<String, Int> {
        val map = mutableMapOf<String, Int>()
        headers.forEachIndexed { index, h ->
            when {
                h.contains("employee id") || h == "id" || h == "emp id" || h == "emp_id" -> map["id"] = index
                h.contains("full name") || h == "name" -> map["name"] = index
                h.contains("designation") || h.contains("role") || h.contains("title") -> map["designation"] = index
                h.contains("department") || h == "dept" -> map["department"] = index
                h.contains("status") -> map["status"] = index
                h.contains("joining") || h.contains("join date") -> map["joining"] = index
                h.contains("contact") || h.contains("phone") || h.contains("mobile") -> map["contact"] = index
                h.contains("departure") -> map["departure"] = index
                h.contains("remark") || h.contains("note") -> map["remarks"] = index
                h.contains("leaving") || h.contains("exit") -> map["leaving"] = index
                h.contains("verif") -> map["verification"] = index
            }
        }
        return map
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    private fun parseCsvLines(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val currentField = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < input.length) {
            val c = input[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < input.length && input[i + 1] == '"') {
                            currentField.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        currentField.append(c)
                    }
                }
                c == '"' -> inQuotes = true
                c == ',' -> {
                    currentRow.add(currentField.toString())
                    currentField.clear()
                }
                c == '\r' -> {
                    if (i + 1 < input.length && input[i + 1] == '\n') i++
                    currentRow.add(currentField.toString())
                    rows.add(currentRow.toList())
                    currentRow.clear()
                    currentField.clear()
                }
                c == '\n' -> {
                    currentRow.add(currentField.toString())
                    rows.add(currentRow.toList())
                    currentRow.clear()
                    currentField.clear()
                }
                else -> currentField.append(c)
            }
            i++
        }
        if (currentField.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(currentField.toString())
            rows.add(currentRow.toList())
        }
        return rows
    }
}
