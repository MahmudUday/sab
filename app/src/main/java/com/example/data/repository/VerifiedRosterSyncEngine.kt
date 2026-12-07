package com.example.data.repository

import com.example.data.local.InitialEmployeeSeed
import com.example.data.local.VerifiedExcelEmployeeRecord
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.model.StatusHistoryEntity
import java.util.Locale

data class VerifiedFieldUpdate(
    val employeeId: String,
    val fullName: String,
    val designation: String,
    val contactNumber: String,
    val joiningDate: String,
    val updatedAt: Long
)

data class FieldConflictDetail(
    val fieldName: String,
    val existingValue: String,
    val excelValue: String
)

data class ConflictedRosterRecord(
    val employeeId: String,
    val existingName: String,
    val excelName: String,
    val conflicts: List<FieldConflictDetail>
) {
    fun summaryText(): String = conflicts.joinToString("; ") {
        "${it.fieldName}: existing '${it.existingValue}' vs Excel '${it.excelValue}'"
    }
}

data class UnmatchedDatabaseRecord(
    val employeeId: String,
    val fullName: String,
    val designation: String,
    val status: EmploymentStatus
)

data class FailedRosterRecord(
    val employeeId: String,
    val fullName: String,
    val reason: String
)

data class VerifiedRosterSyncPlan(
    val sourceRecordCount: Int,
    val toInsert: List<EmployeeEntity>,
    val toUpdate: List<VerifiedFieldUpdate>,
    val historyToInsert: List<StatusHistoryEntity>,
    val updatedIds: List<String>,
    val newlyAddedIds: List<String>,
    val unchangedIds: List<String>,
    val conflicts: List<ConflictedRosterRecord>,
    val unmatchedExisting: List<UnmatchedDatabaseRecord>,
    val failed: List<FailedRosterRecord>,
    val warnings: List<String>
) {
    val isValidationFailed: Boolean get() = failed.isNotEmpty()
    val hasChanges: Boolean get() = toInsert.isNotEmpty() || toUpdate.isNotEmpty()
}

data class VerifiedRosterSyncReport(
    val executedAt: Long,
    val backupFileName: String?,
    val sourceRecordCount: Int,
    val updatedIds: List<String>,
    val newlyAddedIds: List<String>,
    val unchangedIds: List<String>,
    val conflicts: List<ConflictedRosterRecord>,
    val unmatchedExisting: List<UnmatchedDatabaseRecord>,
    val failed: List<FailedRosterRecord>,
    val warnings: List<String>,
    val totalRecordsInDatabase: Int
) {
    val updatedCount: Int get() = updatedIds.size
    val newlyAddedCount: Int get() = newlyAddedIds.size
    val unchangedCount: Int get() = unchangedIds.size
    val conflictCount: Int get() = conflicts.size
    val unmatchedCount: Int get() = unmatchedExisting.size
    val failedCount: Int get() = failed.size

    fun toJsonString(): String {
        fun q(s: String): String = buildString(s.length + 2) {
            append('"')
            for (ch in s) {
                when (ch) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch.code < 0x20) {
                        append("\\u%04x".format(ch.code))
                    } else {
                        append(ch)
                    }
                }
            }
            append('"')
        }

        fun strList(list: List<String>): String = list.joinToString(",", "[", "]") { q(it) }

        val conflictsJson = conflicts.joinToString(",", "[", "]") { c ->
            val fieldsJson = c.conflicts.joinToString(",", "[", "]") { f ->
                """{"fieldName":${q(f.fieldName)},"existingValue":${q(f.existingValue)},"excelValue":${q(f.excelValue)}}"""
            }
            """{"employeeId":${q(c.employeeId)},"existingName":${q(c.existingName)},"excelName":${q(c.excelName)},"conflicts":$fieldsJson}"""
        }

        val unmatchedJson = unmatchedExisting.joinToString(",", "[", "]") { u ->
            """{"employeeId":${q(u.employeeId)},"fullName":${q(u.fullName)},"designation":${q(u.designation)},"status":${q(u.status.name)}}"""
        }

        val failedJson = failed.joinToString(",", "[", "]") { f ->
            """{"employeeId":${q(f.employeeId)},"fullName":${q(f.fullName)},"reason":${q(f.reason)}}"""
        }

        val backupJson = if (backupFileName == null) "null" else q(backupFileName)
        return buildString {
            append('{')
            append("\"executedAt\":$executedAt,")
            append("\"backupFileName\":$backupJson,")
            append("\"sourceRecordCount\":$sourceRecordCount,")
            append("\"totalRecordsInDatabase\":$totalRecordsInDatabase,")
            append("\"updatedIds\":${strList(updatedIds)},")
            append("\"newlyAddedIds\":${strList(newlyAddedIds)},")
            append("\"unchangedIds\":${strList(unchangedIds)},")
            append("\"warnings\":${strList(warnings)},")
            append("\"conflicts\":$conflictsJson,")
            append("\"unmatchedExisting\":$unmatchedJson,")
            append("\"failed\":$failedJson")
            append('}')
        }
    }

    companion object {
        fun fromJsonString(json: String): VerifiedRosterSyncReport? {
            return runCatching {
                @Suppress("UNCHECKED_CAST")
                val root = PureJsonParser(json).parseValue() as? Map<String, Any?> ?: return null

                fun str(map: Map<String, Any?>, key: String): String = map[key] as? String ?: ""
                fun longVal(map: Map<String, Any?>, key: String): Long = (map[key] as? Number)?.toLong() ?: 0L
                fun intVal(map: Map<String, Any?>, key: String): Int = (map[key] as? Number)?.toInt() ?: 0
                @Suppress("UNCHECKED_CAST")
                fun strList(key: String): List<String> =
                    (root[key] as? List<Any?>)?.mapNotNull { it as? String } ?: emptyList()

                @Suppress("UNCHECKED_CAST")
                val conflicts = (root["conflicts"] as? List<Any?>).orEmpty().mapNotNull { entry ->
                    val o = entry as? Map<String, Any?> ?: return@mapNotNull null
                    val fields = (o["conflicts"] as? List<Any?>).orEmpty().mapNotNull { fEntry ->
                        val f = fEntry as? Map<String, Any?> ?: return@mapNotNull null
                        FieldConflictDetail(
                            fieldName = str(f, "fieldName"),
                            existingValue = str(f, "existingValue"),
                            excelValue = str(f, "excelValue")
                        )
                    }
                    ConflictedRosterRecord(
                        employeeId = str(o, "employeeId"),
                        existingName = str(o, "existingName"),
                        excelName = str(o, "excelName"),
                        conflicts = fields
                    )
                }

                @Suppress("UNCHECKED_CAST")
                val unmatched = (root["unmatchedExisting"] as? List<Any?>).orEmpty().mapNotNull { entry ->
                    val o = entry as? Map<String, Any?> ?: return@mapNotNull null
                    UnmatchedDatabaseRecord(
                        employeeId = str(o, "employeeId"),
                        fullName = str(o, "fullName"),
                        designation = str(o, "designation"),
                        status = EmploymentStatus.fromString(str(o, "status").ifBlank { "ACTIVE" })
                    )
                }

                @Suppress("UNCHECKED_CAST")
                val failedList = (root["failed"] as? List<Any?>).orEmpty().mapNotNull { entry ->
                    val o = entry as? Map<String, Any?> ?: return@mapNotNull null
                    FailedRosterRecord(
                        employeeId = str(o, "employeeId"),
                        fullName = str(o, "fullName"),
                        reason = str(o, "reason")
                    )
                }

                VerifiedRosterSyncReport(
                    executedAt = longVal(root, "executedAt"),
                    backupFileName = root["backupFileName"] as? String,
                    sourceRecordCount = intVal(root, "sourceRecordCount"),
                    updatedIds = strList("updatedIds"),
                    newlyAddedIds = strList("newlyAddedIds"),
                    unchangedIds = strList("unchangedIds"),
                    conflicts = conflicts,
                    unmatchedExisting = unmatched,
                    failed = failedList,
                    warnings = strList("warnings"),
                    totalRecordsInDatabase = intVal(root, "totalRecordsInDatabase")
                )
            }.getOrNull()
        }
    }
}

private class PureJsonParser(private val text: String) {
    private var idx = 0

    private fun skipWs() {
        while (idx < text.length && text[idx].isWhitespace()) idx++
    }

    fun parseValue(): Any? {
        skipWs()
        if (idx >= text.length) error("Unexpected EOF")
        return when (val c = text[idx]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't', 'f' -> parseBoolean()
            'n' -> parseNull()
            '-', in '0'..'9' -> parseNumber()
            else -> error("Unexpected char '$c' at $idx")
        }
    }

    private fun parseObject(): Map<String, Any?> {
        idx++ // '{'
        val map = linkedMapOf<String, Any?>()
        skipWs()
        if (idx < text.length && text[idx] == '}') {
            idx++
            return map
        }
        while (true) {
            skipWs()
            val key = parseString()
            skipWs()
            require(idx < text.length && text[idx] == ':')
            idx++
            map[key] = parseValue()
            skipWs()
            if (idx < text.length && text[idx] == ',') {
                idx++
            } else {
                require(idx < text.length && text[idx] == '}')
                idx++
                return map
            }
        }
    }

    private fun parseArray(): List<Any?> {
        idx++ // '['
        val list = mutableListOf<Any?>()
        skipWs()
        if (idx < text.length && text[idx] == ']') {
            idx++
            return list
        }
        while (true) {
            list.add(parseValue())
            skipWs()
            if (idx < text.length && text[idx] == ',') {
                idx++
            } else {
                require(idx < text.length && text[idx] == ']')
                idx++
                return list
            }
        }
    }

    private fun parseString(): String {
        require(idx < text.length && text[idx] == '"')
        idx++
        val sb = StringBuilder()
        while (idx < text.length) {
            val ch = text[idx++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    val esc = text[idx++]
                    when (esc) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            val hex = text.substring(idx, idx + 4)
                            idx += 4
                            sb.append(hex.toInt(16).toChar())
                        }
                        else -> sb.append(esc)
                    }
                }
                else -> sb.append(ch)
            }
        }
        error("Unterminated JSON string")
    }

    private fun parseBoolean(): Boolean {
        return if (text.startsWith("true", idx)) {
            idx += 4
            true
        } else if (text.startsWith("false", idx)) {
            idx += 5
            false
        } else {
            error("Invalid boolean")
        }
    }

    private fun parseNull(): Any? {
        require(text.startsWith("null", idx))
        idx += 4
        return null
    }

    private fun parseNumber(): Number {
        val start = idx
        if (text[idx] == '-') idx++
        while (idx < text.length && text[idx] in '0'..'9') idx++
        val isFloat = idx < text.length && (text[idx] == '.' || text[idx] == 'e' || text[idx] == 'E')
        if (isFloat) {
            while (idx < text.length && (text[idx] in '0'..'9' || text[idx] in ".eE+-")) idx++
            return text.substring(start, idx).toDouble()
        }
        return text.substring(start, idx).toLong()
    }
}

object VerifiedRosterSyncEngine {

    fun validateSourceRecords(
        records: List<VerifiedExcelEmployeeRecord> = InitialEmployeeSeed.verifiedRecords
    ): List<FailedRosterRecord> {
        val failures = mutableListOf<FailedRosterRecord>()
        if (records.isEmpty()) {
            failures.add(FailedRosterRecord("", "", "Verified Excel dataset is empty."))
            return failures
        }
        val seenIds = mutableSetOf<String>()
        for (record in records) {
            val cleanId = InitialEmployeeSeed.normalizeSpaces(record.employeeId)
            val key = cleanId.lowercase(Locale.ROOT)
            if (!seenIds.add(key)) {
                failures.add(
                    FailedRosterRecord(
                        employeeId = cleanId,
                        fullName = record.fullName,
                        reason = "Duplicate Employee ID '$cleanId' in Excel dataset."
                    )
                )
                continue
            }
            val fieldErr = EmployeeValidator.validateEmployeeFields(
                employeeId = cleanId,
                fullName = record.fullName,
                designation = record.designation,
                joiningDate = record.joiningDateIso,
                contactNumber = record.contactNumber
            )
            if (fieldErr != null) {
                failures.add(
                    FailedRosterRecord(
                        employeeId = cleanId,
                        fullName = record.fullName,
                        reason = fieldErr
                    )
                )
            }
        }
        return failures
    }

    fun buildSyncPlan(
        verifiedRecords: List<VerifiedExcelEmployeeRecord> = InitialEmployeeSeed.verifiedRecords,
        existingEmployees: List<EmployeeEntity>,
        overwriteConflicts: Boolean = false,
        nowTimestamp: Long = System.currentTimeMillis()
    ): VerifiedRosterSyncPlan {
        val validationFailures = validateSourceRecords(verifiedRecords)
        if (validationFailures.isNotEmpty()) {
            return VerifiedRosterSyncPlan(
                sourceRecordCount = verifiedRecords.size,
                toInsert = emptyList(),
                toUpdate = emptyList(),
                historyToInsert = emptyList(),
                updatedIds = emptyList(),
                newlyAddedIds = emptyList(),
                unchangedIds = emptyList(),
                conflicts = emptyList(),
                unmatchedExisting = existingEmployees.map {
                    UnmatchedDatabaseRecord(it.employeeId, it.fullName, it.designation, it.status)
                },
                failed = validationFailures,
                warnings = emptyList()
            )
        }

        val existingByKey = existingEmployees.associateBy {
            InitialEmployeeSeed.normalizeSpaces(it.employeeId).lowercase(Locale.ROOT)
        }
        val matchedKeys = mutableSetOf<String>()

        val toInsert = mutableListOf<EmployeeEntity>()
        val toUpdate = mutableListOf<VerifiedFieldUpdate>()
        val historyToInsert = mutableListOf<StatusHistoryEntity>()
        val updatedIds = mutableListOf<String>()
        val newlyAddedIds = mutableListOf<String>()
        val unchangedIds = mutableListOf<String>()
        val conflicts = mutableListOf<ConflictedRosterRecord>()
        val warnings = mutableListOf<String>()

        verifiedRecords.forEachIndexed { index, record ->
            val ts = nowTimestamp + index
            val key = record.employeeId.lowercase(Locale.ROOT)
            matchedKeys.add(key)

            if (record.contactNumber.startsWith("01") && record.contactNumber.length != 11) {
                warnings.add(
                    "ID ${record.employeeId} (${record.fullName}): Excel contact '${record.contactNumber}' has ${record.contactNumber.length} digits (standard Bangladeshi mobile is 11 digits); stored as TEXT."
                )
            }

            val existing = existingByKey[key]
            if (existing == null) {
                toInsert.add(
                    EmployeeEntity(
                        employeeId = record.employeeId,
                        fullName = record.fullName,
                        designation = record.designation,
                        department = "Electroplating",
                        photoPath = null,
                        joiningDate = record.joiningDateIso,
                        contactNumber = record.contactNumber,
                        remarks = "",
                        status = EmploymentStatus.ACTIVE,
                        leavingDate = null,
                        departureRemarks = null,
                        needsVerification = false,
                        createdAt = ts,
                        updatedAt = ts
                    )
                )
                historyToInsert.add(
                    StatusHistoryEntity(
                        employeeId = record.employeeId,
                        previousStatus = null,
                        newStatus = EmploymentStatus.ACTIVE,
                        effectiveDate = record.joiningDateIso,
                        remarks = "Added from verified Excel roster",
                        changedAt = ts
                    )
                )
                newlyAddedIds.add(record.employeeId)
            } else {
                val fieldConflicts = detectFieldConflicts(existing, record)
                if (fieldConflicts.isNotEmpty() && !overwriteConflicts) {
                    conflicts.add(
                        ConflictedRosterRecord(
                            employeeId = existing.employeeId,
                            existingName = existing.fullName,
                            excelName = record.fullName,
                            conflicts = fieldConflicts
                        )
                    )
                } else {
                    val needsDbWrite = existing.fullName != record.fullName ||
                        existing.designation != record.designation ||
                        existing.contactNumber != record.contactNumber ||
                        existing.joiningDate != record.joiningDateIso
                    if (needsDbWrite) {
                        toUpdate.add(
                            VerifiedFieldUpdate(
                                employeeId = existing.employeeId,
                                fullName = record.fullName,
                                designation = record.designation,
                                contactNumber = record.contactNumber,
                                joiningDate = record.joiningDateIso,
                                updatedAt = ts
                            )
                        )
                        updatedIds.add(existing.employeeId)
                    } else {
                        unchangedIds.add(existing.employeeId)
                    }
                }
            }
        }

        val unmatchedExisting = existingEmployees
            .filter { emp ->
                !matchedKeys.contains(InitialEmployeeSeed.normalizeSpaces(emp.employeeId).lowercase(Locale.ROOT))
            }
            .map { emp ->
                UnmatchedDatabaseRecord(
                    employeeId = emp.employeeId,
                    fullName = emp.fullName,
                    designation = emp.designation,
                    status = emp.status
                )
            }

        return VerifiedRosterSyncPlan(
            sourceRecordCount = verifiedRecords.size,
            toInsert = toInsert,
            toUpdate = toUpdate,
            historyToInsert = historyToInsert,
            updatedIds = updatedIds,
            newlyAddedIds = newlyAddedIds,
            unchangedIds = unchangedIds,
            conflicts = conflicts,
            unmatchedExisting = unmatchedExisting,
            failed = emptyList(),
            warnings = warnings
        )
    }

    private fun detectFieldConflicts(
        existing: EmployeeEntity,
        excel: VerifiedExcelEmployeeRecord
    ): List<FieldConflictDetail> {
        val conflicts = mutableListOf<FieldConflictDetail>()

        val existingNameNorm = InitialEmployeeSeed.normalizeSpaces(existing.fullName)
        if (existingNameNorm.isNotEmpty() && existingNameNorm != excel.fullName) {
            conflicts.add(
                FieldConflictDetail("Name", existing.fullName, excel.fullName)
            )
        }

        val existingDesigNorm = InitialEmployeeSeed.normalizeSpaces(existing.designation)
        if (existingDesigNorm.isNotEmpty() && existingDesigNorm != excel.designation) {
            conflicts.add(
                FieldConflictDetail("Designation", existing.designation, excel.designation)
            )
        }

        val existingPhoneNorm = InitialEmployeeSeed.normalizeBangladeshiMobileText(existing.contactNumber)
        if (existingPhoneNorm.isNotEmpty() && existingPhoneNorm != excel.contactNumber) {
            conflicts.add(
                FieldConflictDetail("Contact Number", existing.contactNumber, excel.contactNumber)
            )
        }

        val existingJoinNorm = runCatching {
            InitialEmployeeSeed.normalizeDateToIso(existing.joiningDate)
        }.getOrElse { InitialEmployeeSeed.normalizeSpaces(existing.joiningDate) }
        if (existingJoinNorm.isNotEmpty() && existingJoinNorm != excel.joiningDateIso) {
            conflicts.add(
                FieldConflictDetail("Joining Date", existing.joiningDate, excel.joiningDateIso)
            )
        }

        return conflicts
    }
}
