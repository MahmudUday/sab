package com.example.data.repository

import com.example.data.local.InitialEmployeeSeed
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.model.PhotoSyncStatus
import com.example.data.model.StatusHistoryEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ImportSummary(
    val importedCount: Int,
    val skippedDuplicateCount: Int,
    val skippedInvalidCount: Int,
    val duplicateIds: List<String> = emptyList(),
    val restoredPhotosCount: Int = 0
)

data class ParsedBackupPayload(
    val employees: List<EmployeeEntity>,
    val statusHistory: List<StatusHistoryEntity>,
    val portablePhotoEntries: Map<String, String> = emptyMap() // employeeId -> zip entry path like "photos/abc.jpg"
)

object BackupSerializer {

    fun toJsonBackup(
        employees: List<EmployeeEntity>,
        statusHistory: List<StatusHistoryEntity> = emptyList(),
        usePortablePhotoNames: Boolean = false
    ): String {
        val root = JSONObject()
        root.put("app", "SAB Electroplaters Employee Directory")
        root.put("schemaVersion", 4)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("totalCount", employees.size)

        val array = JSONArray()
        employees.forEach { emp ->
            val obj = JSONObject()
            obj.put("employeeId", emp.employeeId)
            obj.put("fullName", emp.fullName)
            obj.put("designation", emp.designation)
            obj.put("department", emp.department)
            obj.put("teamName", emp.teamName)
            obj.put("reportingPersonName", emp.reportingPersonName)
            obj.put("customFieldsJson", emp.customFieldsJson)
            val portableName = emp.photoPath?.let { path ->
                val file = File(path)
                if (file.exists()) BackupZipArchive.portablePhotoEntryName(emp.employeeId, file.name) else null
            }
            if (usePortablePhotoNames) {
                obj.put("photoFileName", portableName ?: JSONObject.NULL)
                obj.put("photoPath", JSONObject.NULL)
            } else {
                obj.put("photoFileName", portableName ?: JSONObject.NULL)
                obj.put("photoPath", emp.photoPath ?: JSONObject.NULL)
            }
            obj.put("photoHash", emp.photoHash ?: JSONObject.NULL)
            obj.put("remotePhotoUrl", emp.remotePhotoUrl ?: JSONObject.NULL)
            obj.put("photoSyncStatus", emp.photoSyncStatus.name)
            obj.put("photoUpdatedAt", emp.photoUpdatedAt)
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

        val historyArray = JSONArray()
        statusHistory.forEach { entry ->
            val hObj = JSONObject()
            hObj.put("employeeId", entry.employeeId)
            hObj.put("previousStatus", entry.previousStatus?.name ?: JSONObject.NULL)
            hObj.put("newStatus", entry.newStatus.name)
            hObj.put("effectiveDate", entry.effectiveDate)
            hObj.put("remarks", entry.remarks)
            hObj.put("changedAt", entry.changedAt)
            historyArray.put(hObj)
        }
        root.put("statusHistory", historyArray)

        return root.toString(2)
    }

    fun parseJsonBackup(jsonText: String): ParsedBackupPayload {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) {
            throw IllegalArgumentException("Backup file is empty.")
        }

        val rootObj: JSONObject?
        val array = if (trimmed.startsWith("[")) {
            rootObj = null
            JSONArray(trimmed)
        } else {
            val root = JSONObject(trimmed)
            rootObj = root
            when {
                root.has("employees") -> root.getJSONArray("employees")
                root.has("data") -> root.getJSONArray("data")
                else -> throw IllegalArgumentException("JSON backup must contain an 'employees' array.")
            }
        }

        val now = System.currentTimeMillis()
        val employees = mutableListOf<EmployeeEntity>()
        val portablePhotos = mutableMapOf<String, String>()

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

            val portableFileName = if (obj.isNull("photoFileName")) null else obj.optString("photoFileName").takeIf { it.isNotBlank() }
            if (portableFileName != null) {
                portablePhotos[id] = portableFileName
            }
            val photoRaw = if (obj.isNull("photoPath")) null else obj.optString("photoPath").takeIf { it.isNotBlank() }
            val photoHashRaw = if (obj.isNull("photoHash")) null else obj.optString("photoHash").takeIf { it.isNotBlank() }
            val remoteUrlRaw = if (obj.isNull("remotePhotoUrl")) null else obj.optString("remotePhotoUrl").takeIf { it.isNotBlank() }
            val syncStatusRaw = PhotoSyncStatus.fromString(obj.optString("photoSyncStatus", "NONE"))
            val photoUpdatedRaw = obj.optLong("photoUpdatedAt", 0L)
            val leavingRaw = if (obj.isNull("leavingDate")) null else obj.optString("leavingDate").takeIf { it.isNotBlank() }
            val depRemarksRaw = if (obj.isNull("departureRemarks")) null else obj.optString("departureRemarks").takeIf { it.isNotBlank() }

            employees.add(
                EmployeeEntity(
                    employeeId = id,
                    fullName = name,
                    designation = designation.ifBlank { "Staff" },
                    department = obj.optString("department", "").trim(),
                    teamName = obj.optString("teamName", "").trim(),
                    reportingPersonName = obj.optString("reportingPersonName", "").trim(),
                    customFieldsJson = obj.optString("customFieldsJson", "{}").ifBlank { "{}" },
                    photoPath = photoRaw,
                    joiningDate = obj.optString("joiningDate", "").trim(),
                    contactNumber = obj.optString("contactNumber", "").trim(),
                    remarks = obj.optString("remarks", "").trim(),
                    status = EmploymentStatus.fromString(obj.optString("status", "ACTIVE")),
                    leavingDate = leavingRaw,
                    departureRemarks = depRemarksRaw,
                    needsVerification = obj.optBoolean("needsVerification", false),
                    createdAt = obj.optLong("createdAt", now + i),
                    updatedAt = obj.optLong("updatedAt", now + i),
                    photoHash = photoHashRaw,
                    remotePhotoUrl = remoteUrlRaw,
                    photoSyncStatus = syncStatusRaw,
                    photoUpdatedAt = photoUpdatedRaw
                )
            )
        }

        val history = mutableListOf<StatusHistoryEntity>()
        if (rootObj != null && rootObj.has("statusHistory")) {
            val hArray = rootObj.optJSONArray("statusHistory")
            if (hArray != null) {
                for (i in 0 until hArray.length()) {
                    val hObj = hArray.optJSONObject(i) ?: continue
                    val empId = hObj.optString("employeeId").trim()
                    if (empId.isBlank()) continue
                    val prevStr = if (hObj.isNull("previousStatus")) null else hObj.optString("previousStatus").takeIf { it.isNotBlank() }
                    history.add(
                        StatusHistoryEntity(
                            employeeId = empId,
                            previousStatus = prevStr?.let { EmploymentStatus.fromString(it) },
                            newStatus = EmploymentStatus.fromString(hObj.optString("newStatus", "ACTIVE")),
                            effectiveDate = hObj.optString("effectiveDate", "").trim(),
                            remarks = hObj.optString("remarks", "").trim(),
                            changedAt = hObj.optLong("changedAt", now + i)
                        )
                    )
                }
            }
        }

        return ParsedBackupPayload(
            employees = employees,
            statusHistory = history,
            portablePhotoEntries = portablePhotos
        )
    }

    fun parseJsonEmployees(jsonText: String): List<EmployeeEntity> =
        parseJsonBackup(jsonText).employees

    fun toCsv(employees: List<EmployeeEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("Employee ID,Full Name,Designation,Department,Team,Reporting Person,Status,Joining Date,Contact Number,Remarks,Leaving Date,Departure Remarks,Needs Verification")
        employees.forEach { emp ->
            val row = listOf(
                emp.employeeId,
                emp.fullName,
                emp.designation,
                emp.department,
                emp.teamName,
                emp.reportingPersonName,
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

            val id = InitialEmployeeSeed.normalizeSpaces(col("id", 0))
            val name = InitialEmployeeSeed.normalizeSpaces(col("name", 1))
            val designation = InitialEmployeeSeed.normalizeSpaces(col("designation", 2))
            if (id.isBlank() || name.isBlank()) return@forEachIndexed

            val department = InitialEmployeeSeed.normalizeSpaces(col("department", 3))
            val teamName = InitialEmployeeSeed.normalizeSpaces(colMap?.get("team")?.let { row.getOrNull(it) }.orEmpty())
            val reportingPersonName = InitialEmployeeSeed.normalizeSpaces(colMap?.get("reporting")?.let { row.getOrNull(it) }.orEmpty())
            val statusStr = col("status", 4)
            val rawJoiningDate = InitialEmployeeSeed.normalizeSpaces(col("joining", 5))
            val joiningDate = if (Regex("^\\d{2}-\\d{2}-\\d{4}$").matches(rawJoiningDate)) {
                runCatching { InitialEmployeeSeed.normalizeDateToIso(rawJoiningDate) }.getOrDefault(rawJoiningDate)
            } else {
                rawJoiningDate
            }
            val rawContact = InitialEmployeeSeed.normalizeSpaces(col("contact", 6))
            val contact = if (Regex("^1[3-9]\\d{8}$").matches(rawContact)) {
                "0$rawContact"
            } else {
                rawContact
            }
            val remarks = InitialEmployeeSeed.normalizeSpaces(col("remarks", 7))
            val leavingDate = col("leaving", 8).takeIf { it.isNotBlank() }
            val departureRemarks = col("departure", 9).takeIf { it.isNotBlank() }
            val verifyStr = col("verification", 10)

            result.add(
                EmployeeEntity(
                    employeeId = id,
                    fullName = name,
                    designation = designation.ifBlank { "Staff" },
                    department = department,
                    teamName = teamName,
                    reportingPersonName = reportingPersonName,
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
                h == "team" || h.contains("team / line") -> map["team"] = index
                h.contains("reporting person") || h.contains("supervisor") -> map["reporting"] = index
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
