package com.example.data.repository

import com.example.data.model.Department
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import org.w3c.dom.Element
import org.w3c.dom.NodeList
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

enum class ExcelImportRowStatus {
    VALID,
    DUPLICATE_IN_FILE,
    DUPLICATE_IN_DB,
    ERROR
}

data class ExcelImportRowDraft(
    val rowNumber: Int,
    val employeeId: String,
    val fullName: String,
    val phoneNumber: String,
    val designation: String,
    val joiningDate: String,
    val departmentInput: String,
    val teamName: String = "",
    val reportingPersonName: String = "",
    val resolvedDepartment: Department? = null,
    val status: ExcelImportRowStatus = ExcelImportRowStatus.VALID,
    val issues: List<String> = emptyList()
) {
    val canImport: Boolean get() = status == ExcelImportRowStatus.VALID
    val isDuplicate: Boolean
        get() = status == ExcelImportRowStatus.DUPLICATE_IN_FILE ||
            status == ExcelImportRowStatus.DUPLICATE_IN_DB
}

data class ExcelImportPreviewData(
    val fileName: String,
    val detectedFormatLabel: String,
    val rows: List<ExcelImportRowDraft>,
    val missingColumnsWarning: String? = null
) {
    val totalCount: Int get() = rows.size
    val validCount: Int get() = rows.count { it.status == ExcelImportRowStatus.VALID }
    val duplicateCount: Int get() = rows.count { it.isDuplicate }
    val errorCount: Int get() = rows.count { it.status == ExcelImportRowStatus.ERROR }
    val validRows: List<ExcelImportRowDraft> get() = rows.filter { it.status == ExcelImportRowStatus.VALID }
}

data class ExcelImportReport(
    val fileName: String,
    val totalFileRows: Int,
    val importedCount: Int,
    val skippedDuplicateCount: Int,
    val skippedErrorCount: Int,
    val departmentCounts: Map<Department, Int>,
    val importedIds: List<String>,
    val message: String
)

data class ExcelRawParseResult(
    val formatLabel: String,
    val headers: List<String>,
    val rows: List<Map<Int, String>>
)

object ExcelWorkbookCodec {

    val TEMPLATE_HEADERS = listOf(
        "Employee ID",
        "Name",
        "Phone Number",
        "Designation",
        "Joining Date",
        "Department",
        "Team / Line",
        "Reporting Person"
    )

    private val BUILTIN_DATE_FORMAT_IDS = setOf(14, 15, 16, 17, 18, 19, 20, 21, 22, 45, 46, 47)

    fun generateSampleTemplateXlsxBytes(): ByteArray {
        val sampleRows = listOf(
            TEMPLATE_HEADERS,
            listOf("5201", "Karim Mia", "01712345678", "Operator", "2026-03-15", Department.ELECTROPLATERS.displayName, "Barrel Line A", "Mr. Rahman"),
            listOf("5202", "Nusrat Jahan", "01812345679", "QC Inspector", "2026-03-18", Department.QC.displayName, "QC Lab", "Ms. Jahan")
        )

        val baos = ByteArrayOutputStream(8192)
        ZipOutputStream(baos).use { zip ->
            writeZipEntry(
                zip,
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>"""
            )
            writeZipEntry(
                zip,
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )
            writeZipEntry(
                zip,
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""
            )
            writeZipEntry(
                zip,
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Employees" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""
            )
            writeZipEntry(
                zip,
                "xl/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><name val="Calibri"/></font>
  </fonts>
  <fills count="2">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
  </fills>
  <borders count="1">
    <border><left/><right/><top/><bottom/><diagonal/></border>
  </borders>
  <cellStyleXfs count="1">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
  </cellStyleXfs>
  <cellXfs count="2">
    <xf numFmtId="49" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="49" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>
  </cellXfs>
</styleSheet>"""
            )
            val sheetXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append('\n')
                append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
                append("""<cols><col min="1" max="1" width="16" customWidth="1"/><col min="2" max="2" width="24" customWidth="1"/><col min="3" max="3" width="18" customWidth="1"/><col min="4" max="4" width="20" customWidth="1"/><col min="5" max="5" width="16" customWidth="1"/><col min="6" max="6" width="22" customWidth="1"/></cols>""")
                append("<sheetData>")
                sampleRows.forEachIndexed { rIdx, cols ->
                    val rowNum = rIdx + 1
                    val styleIdx = if (rIdx == 0) 1 else 0
                    append("""<row r="$rowNum">""")
                    cols.forEachIndexed { cIdx, cellVal ->
                        val ref = "${columnIndexToLetters(cIdx)}$rowNum"
                        append("""<c r="$ref" s="$styleIdx" t="inlineStr"><is><t>${escapeXml(cellVal)}</t></is></c>""")
                    }
                    append("</row>")
                }
                append("</sheetData></worksheet>")
            }
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", sheetXml)
        }
        return baos.toByteArray()
    }

    fun parseExcelInputStream(inputStream: InputStream, fileName: String? = null): ExcelRawParseResult {
        val bytes = inputStream.readBytes()
        if (bytes.isEmpty()) error("Selected Excel file is empty.")

        return when {
            isZipMagic(bytes) -> parseXlsxBytes(bytes)
            isOle2Magic(bytes) -> parseBiff8XlsBytes(bytes)
            looksLikeXmlWorkbook(bytes) -> parseSpreadsheetMlXml(bytes)
            looksLikeHtmlTable(bytes) -> parseHtmlTableXls(bytes)
            else -> {
                val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
                if (ext == "xlsx") {
                    error("File does not look like a valid .xlsx Excel workbook.")
                } else {
                    parseDelimitedTextAsExcel(bytes)
                }
            }
        }
    }

    /**
     * Detects the two supplied SAB roster formats by filename. Their source department
     * labels are intentionally collapsed into the app's canonical department while the
     * original Designation column remains untouched.
     */
    fun suggestedDepartmentForFileName(fileName: String): Department? {
        val token = fileName.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
        return when {
            token.contains("qualitycontrol") || token.contains("qc") -> Department.QC
            token.contains("receiver") || token.contains("delivery") -> Department.RECEIVER_DELIVERY
            else -> null
        }
    }

    fun buildPreviewFromRaw(
        raw: ExcelRawParseResult,
        fileName: String,
        existingEmployeeIds: Set<String>,
        forcedDepartment: Department? = suggestedDepartmentForFileName(fileName)
    ): ExcelImportPreviewData {
        val columnMap = mapHeaderColumns(raw.headers)
        val missing = buildList {
            if (columnMap.idCol == null) add("Employee ID")
            if (columnMap.nameCol == null) add("Name")
        }
        val warning = if (missing.isNotEmpty()) {
            "Header column(s) ${missing.joinToString(", ")} not matched automatically; fallback column positions used."
        } else null

        val idCol = columnMap.idCol ?: 0
        val nameCol = columnMap.nameCol ?: 1
        val phoneCol = columnMap.phoneCol ?: 2
        val desigCol = columnMap.desigCol ?: 3
        val joinCol = columnMap.joinCol ?: 4
        val deptCol = columnMap.deptCol ?: 5
        val teamCol = columnMap.teamCol
        val reportingCol = columnMap.reportingCol

        val drafts = raw.rows.mapIndexedNotNull { idx, rowMap ->
            val rawId = rowMap[idCol].orEmpty().trim()
            val rawName = rowMap[nameCol].orEmpty().trim()
            val rawPhone = rowMap[phoneCol].orEmpty().trim()
            val rawDesig = rowMap[desigCol].orEmpty().trim()
            val rawJoin = rowMap[joinCol].orEmpty().trim()
            val sourceDept = rowMap[deptCol].orEmpty().trim()
            val rawDept = forcedDepartment?.displayName ?: sourceDept
            val rawTeam = teamCol?.let { rowMap[it].orEmpty().trim() }.orEmpty()
            val rawReporting = reportingCol?.let { rowMap[it].orEmpty().trim() }.orEmpty()

            if (rawId.isEmpty() && rawName.isEmpty() && rawPhone.isEmpty() && rawDesig.isEmpty() && rawJoin.isEmpty() && rawDept.isEmpty() && rawTeam.isEmpty() && rawReporting.isEmpty()) {
                return@mapIndexedNotNull null
            }

            ExcelImportRowDraft(
                rowNumber = idx + 2, // 1-indexed sheet row below header
                employeeId = rawId,
                fullName = rawName,
                phoneNumber = rawPhone,
                designation = rawDesig,
                joiningDate = normalizeDateInput(rawJoin),
                departmentInput = rawDept,
                teamName = rawTeam,
                reportingPersonName = rawReporting
            )
        }

        val validated = revalidateDrafts(drafts, existingEmployeeIds)
        return ExcelImportPreviewData(
            fileName = fileName,
            detectedFormatLabel = raw.formatLabel,
            rows = validated,
            missingColumnsWarning = warning
        )
    }

    fun revalidateDrafts(
        drafts: List<ExcelImportRowDraft>,
        existingEmployeeIds: Set<String>
    ): List<ExcelImportRowDraft> {
        val existingNorm = existingEmployeeIds.map { it.trim().lowercase(Locale.ROOT) }.toSet()
        val idCountsInFile = drafts
            .map { it.employeeId.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .groupingBy { it }
            .eachCount()

        return drafts.map { draft ->
            val cleanId = draft.employeeId.trim()
            val cleanName = draft.fullName.trim()
            val cleanPhone = draft.phoneNumber.trim()
            val cleanDesig = draft.designation.trim()
            val normalizedJoin = normalizeDateInput(draft.joiningDate)
            val cleanDeptInput = draft.departmentInput.trim()

            val issues = mutableListOf<String>()

            if (cleanId.isEmpty()) {
                issues.add("Employee ID is required.")
            } else {
                val idErr = EmployeeValidator.validateEmployeeFields(
                    employeeId = cleanId,
                    fullName = cleanName.ifBlank { "Placeholder" },
                    designation = cleanDesig.ifBlank { "Staff" },
                    joiningDate = "",
                    contactNumber = ""
                )
                if (idErr != null && idErr.contains("Employee ID")) {
                    issues.add(idErr)
                }
            }

            if (cleanName.isEmpty()) {
                issues.add("Name is required.")
            } else if (cleanName.length < 2) {
                issues.add("Name must be at least 2 characters.")
            }

            if (cleanDesig.isEmpty()) {
                issues.add("Designation is required.")
            }

            val joinErr = EmployeeValidator.validateOptionalDate(normalizedJoin, "Joining Date")
            if (joinErr != null) {
                issues.add(joinErr)
            }

            val phoneErr = EmployeeValidator.validateOptionalPhone(cleanPhone)
            if (phoneErr != null) {
                issues.add(phoneErr)
            }

            val parsedDept = Department.parseStrictForExcel(cleanDeptInput)
            if (parsedDept == null) {
                issues.add(
                    if (cleanDeptInput.isBlank()) {
                        "Department is required (${Department.canonicalNames.joinToString(", ")})."
                    } else {
                        "Unknown department '$cleanDeptInput'. Pick one of the 7 departments."
                    }
                )
            }

            val idKey = cleanId.lowercase(Locale.ROOT)
            val isDbDup = cleanId.isNotEmpty() && idKey in existingNorm
            val isFileDup = cleanId.isNotEmpty() && (idCountsInFile[idKey] ?: 0) > 1

            val status = when {
                issues.isNotEmpty() -> ExcelImportRowStatus.ERROR
                isDbDup -> ExcelImportRowStatus.DUPLICATE_IN_DB
                isFileDup -> ExcelImportRowStatus.DUPLICATE_IN_FILE
                else -> ExcelImportRowStatus.VALID
            }

            val finalIssues = buildList {
                addAll(issues)
                if (isDbDup) add("Employee ID '$cleanId' already exists in directory.")
                if (isFileDup) add("Duplicate Employee ID '$cleanId' appears multiple times in this file.")
            }

            draft.copy(
                employeeId = cleanId,
                fullName = cleanName,
                phoneNumber = cleanPhone,
                designation = cleanDesig,
                joiningDate = normalizedJoin,
                departmentInput = parsedDept?.displayName ?: cleanDeptInput,
                resolvedDepartment = parsedDept,
                status = status,
                issues = finalIssues
            )
        }
    }

    fun toEmployeeEntities(validRows: List<ExcelImportRowDraft>, now: Long = System.currentTimeMillis()): List<EmployeeEntity> {
        return validRows
            .filter { it.canImport }
            .map { row ->
                val deptName = row.resolvedDepartment?.displayName
                    ?: Department.fromStorageOrAlias(row.departmentInput).displayName
                EmployeeEntity(
                    employeeId = row.employeeId.trim(),
                    fullName = row.fullName.trim(),
                    designation = row.designation.trim(),
                    department = deptName,
                    teamName = row.teamName.trim(),
                    reportingPersonName = row.reportingPersonName.trim(),
                    joiningDate = row.joiningDate.trim(),
                    contactNumber = row.phoneNumber.trim(),
                    remarks = "Imported from Excel",
                    status = EmploymentStatus.ACTIVE,
                    needsVerification = false,
                    createdAt = now,
                    updatedAt = now
                )
            }
    }

    // ---- Column Header Matching ----

    private data class ColumnMapping(
        val idCol: Int?,
        val nameCol: Int?,
        val phoneCol: Int?,
        val desigCol: Int?,
        val joinCol: Int?,
        val deptCol: Int?,
        val teamCol: Int?,
        val reportingCol: Int?
    )

    private fun mapHeaderColumns(headers: List<String>): ColumnMapping {
        var idCol: Int? = null
        var nameCol: Int? = null
        var phoneCol: Int? = null
        var desigCol: Int? = null
        var joinCol: Int? = null
        var deptCol: Int? = null
        var teamCol: Int? = null
        var reportingCol: Int? = null

        headers.forEachIndexed { idx, rawHeader ->
            val norm = rawHeader.trim().lowercase(Locale.ROOT)
                .replace("_", " ")
                .replace("-", " ")
                .replace(Regex("\\s+"), " ")
            when {
                idCol == null && (norm == "employee id" || norm == "emp id" || norm == "id" || norm == "staff id" || norm == "card no") ->
                    idCol = idx
                nameCol == null && (norm == "name" || norm == "full name" || norm == "employee name" || norm == "worker name") ->
                    nameCol = idx
                phoneCol == null && (norm == "phone number" || norm == "phone" || norm == "contact number" || norm == "contact" || norm == "mobile" || norm == "mobile number" || norm == "mobile no" || norm == "phone no") ->
                    phoneCol = idx
                desigCol == null && (norm == "designation" || norm == "role" || norm == "title" || norm == "position" || norm == "post") ->
                    desigCol = idx
                joinCol == null && (norm == "joining date" || norm == "joining" || norm == "join date" || norm == "date of joining" || norm == "doj" || norm == "joined") ->
                    joinCol = idx
                deptCol == null && (norm == "department" || norm == "dept" || norm == "section") ->
                    deptCol = idx
                teamCol == null && (norm == "team" || norm == "team / line" || norm == "line") ->
                    teamCol = idx
                reportingCol == null && (norm == "reporting person" || norm == "supervisor" || norm == "team leader") ->
                    reportingCol = idx
            }
        }
        return ColumnMapping(idCol, nameCol, phoneCol, desigCol, joinCol, deptCol, teamCol, reportingCol)
    }

    // ---- Date & Number Formatting Helpers ----

    fun normalizeDateInput(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""

        // Pure integer/float matching plausible Excel 1900 date serial (e.g., 36526..60000 => 2000..2064)
        val serialDouble = trimmed.toDoubleOrNull()
        if (serialDouble != null && serialDouble >= 10000.0 && serialDouble <= 75000.0) {
            return excelSerialToIsoDate(serialDouble)
        }

        val slashOrDash = trimmed.replace('.', '-').replace('/', '-')
        val isoRegex = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$")
        isoRegex.matchEntire(slashOrDash)?.let { m ->
            val y = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt()
            val d = m.groupValues[3].toInt()
            if (mo in 1..12 && d in 1..31) {
                return String.format(Locale.US, "%04d-%02d-%02d", y, mo, d)
            }
        }

        val dmyRegex = Regex("^(\\d{1,2})-(\\d{1,2})-(\\d{4})$")
        dmyRegex.matchEntire(slashOrDash)?.let { m ->
            val d = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt()
            val y = m.groupValues[3].toInt()
            if (mo in 1..12 && d in 1..31) {
                return String.format(Locale.US, "%04d-%02d-%02d", y, mo, d)
            }
        }

        val textualFormats = listOf("dd MMM yyyy", "dd-MMM-yyyy", "MMM dd, yyyy", "yyyy/MM/dd", "dd/MM/yyyy")
        for (pattern in textualFormats) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(trimmed)
            }.getOrNull()
            if (parsed != null) {
                return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(parsed)
            }
        }
        return trimmed
    }

    fun excelSerialToIsoDate(serial: Double): String {
        val wholeDays = serial.toInt()
        // Excel 1900 epoch starts at 1899-12-30 for serials > 59 (accounts for Excel's 1900 leap-year bug)
        val adjustedDays = if (wholeDays >= 60) wholeDays else wholeDays + 1
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
            clear()
            set(1899, Calendar.DECEMBER, 30, 0, 0, 0)
            add(Calendar.DAY_OF_YEAR, adjustedDays)
        }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    private fun formatNumericCellString(rawValue: String, isDateFormat: Boolean): String {
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) return ""
        val num = trimmed.toDoubleOrNull() ?: return trimmed
        if (isDateFormat && num in 1000.0..80000.0) {
            return excelSerialToIsoDate(num)
        }
        return if (num == kotlin.math.floor(num) && num <= Long.MAX_VALUE.toDouble() && num >= Long.MIN_VALUE.toDouble()) {
            num.toLong().toString()
        } else {
            trimmed
        }
    }

    // ---- .xlsx OOXML Reader ----

    private fun parseXlsxBytes(bytes: ByteArray): ExcelRawParseResult {
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry: ZipEntry = zis.nextEntry ?: break
                if (!entry.isDirectory) {
                    entries[entry.name.trimStart('/')] = zis.readBytes()
                }
                zis.closeEntry()
            }
        }

        val sharedStrings = entries.findCaseInsensitive("xl/sharedStrings.xml")
            ?.let(::parseSharedStringsXml)
            ?: emptyList()
        val dateStyleIndices = entries.findCaseInsensitive("xl/styles.xml")
            ?.let(::parseDateStyleIndicesXml)
            ?: emptySet()
        val sheetEntryPath = resolveFirstWorksheetPath(entries)
            ?: error("Excel workbook does not contain any worksheet data.")
        val sheetBytes = entries[sheetEntryPath]
            ?: entries.findCaseInsensitive(sheetEntryPath)
            ?: error("Worksheet '$sheetEntryPath' could not be read.")

        val rowsGrid = parseWorksheetXml(sheetBytes, sharedStrings, dateStyleIndices)
        return gridToRawParseResult(".xlsx (Excel Workbook)", rowsGrid)
    }

    private fun resolveFirstWorksheetPath(entries: Map<String, ByteArray>): String? {
        val workbookBytes = entries.findCaseInsensitive("xl/workbook.xml")
        val relsBytes = entries.findCaseInsensitive("xl/_rels/workbook.xml.rels")
        if (workbookBytes != null && relsBytes != null) {
            val relTargetById = mutableMapOf<String, String>()
            runCatching {
                val relDoc = newXmlDocumentBuilder().parse(ByteArrayInputStream(relsBytes))
                val rels = relDoc.getElementsByTagName("Relationship")
                for (i in 0 until rels.length) {
                    val el = rels.item(i) as? Element ?: continue
                    val id = el.getAttribute("Id")
                    val target = el.getAttribute("Target")
                    if (id.isNotBlank() && target.isNotBlank()) {
                        relTargetById[id] = target
                    }
                }
            }
            val firstRid = runCatching {
                val wbDoc = newXmlDocumentBuilder().parse(ByteArrayInputStream(workbookBytes))
                val sheets = wbDoc.getElementsByTagName("sheet")
                if (sheets.length > 0) {
                    val sheetEl = sheets.item(0) as? Element
                    sheetEl?.getAttribute("r:id")?.takeIf { it.isNotBlank() }
                        ?: sheetEl?.getAttributeNS(
                            "http://schemas.openxmlformats.org/officeDocument/2006/relationships",
                            "id"
                        )
                } else null
            }.getOrNull()
            val target = firstRid?.let { relTargetById[it] }
            if (!target.isNullOrBlank()) {
                val cleanTarget = target.trimStart('/')
                val normalized = if (cleanTarget.startsWith("xl/")) cleanTarget else "xl/$cleanTarget"
                if (entries.findCaseInsensitive(normalized) != null) return normalized
            }
        }
        return entries.keys
            .filter { it.startsWith("xl/worksheets/sheet", ignoreCase = true) && it.endsWith(".xml", ignoreCase = true) }
            .sorted()
            .firstOrNull()
    }

    private fun parseSharedStringsXml(bytes: ByteArray): List<String> {
        val doc = newXmlDocumentBuilder().parse(ByteArrayInputStream(bytes))
        val siNodes = doc.getElementsByTagName("si")
        val result = ArrayList<String>(siNodes.length)
        for (i in 0 until siNodes.length) {
            val si = siNodes.item(i) as? Element ?: continue
            val tNodes = si.getElementsByTagName("t")
            if (tNodes.length == 0) {
                result.add("")
            } else {
                val sb = StringBuilder()
                for (j in 0 until tNodes.length) {
                    sb.append(tNodes.item(j).textContent.orEmpty())
                }
                result.add(sb.toString())
            }
        }
        return result
    }

    private fun parseDateStyleIndicesXml(bytes: ByteArray): Set<Int> {
        val dateIndices = mutableSetOf<Int>()
        runCatching {
            val doc = newXmlDocumentBuilder().parse(ByteArrayInputStream(bytes))
            val customDateFmtIds = mutableSetOf<Int>()
            val numFmts = doc.getElementsByTagName("numFmt")
            for (i in 0 until numFmts.length) {
                val el = numFmts.item(i) as? Element ?: continue
                val id = el.getAttribute("numFmtId").toIntOrNull() ?: continue
                val code = el.getAttribute("formatCode").lowercase(Locale.ROOT)
                if (code.contains("yy") || (code.contains("dd") && code.contains("mm"))) {
                    customDateFmtIds.add(id)
                }
            }
            val cellXfsList = doc.getElementsByTagName("cellXfs")
            if (cellXfsList.length > 0) {
                val cellXfs = cellXfsList.item(0) as? Element
                val xfs = cellXfs?.getElementsByTagName("xf")
                if (xfs != null) {
                    for (i in 0 until xfs.length) {
                        val xf = xfs.item(i) as? Element ?: continue
                        val numFmtId = xf.getAttribute("numFmtId").toIntOrNull() ?: 0
                        if (numFmtId in BUILTIN_DATE_FORMAT_IDS || numFmtId in customDateFmtIds) {
                            dateIndices.add(i)
                        }
                    }
                }
            }
        }
        return dateIndices
    }

    private fun parseWorksheetXml(
        bytes: ByteArray,
        sharedStrings: List<String>,
        dateStyleIndices: Set<Int>
    ): List<Map<Int, String>> {
        val doc = newXmlDocumentBuilder().parse(ByteArrayInputStream(bytes))
        val rowNodes = doc.getElementsByTagName("row")
        val rows = mutableListOf<Map<Int, String>>()
        for (i in 0 until rowNodes.length) {
            val rowEl = rowNodes.item(i) as? Element ?: continue
            val cellNodes = rowEl.getElementsByTagName("c")
            val rowMap = linkedMapOf<Int, String>()
            var fallbackCol = 0
            for (cIdx in 0 until cellNodes.length) {
                val cellEl = cellNodes.item(cIdx) as? Element ?: continue
                val cellRef = cellEl.getAttribute("r")
                val colIndex = if (cellRef.isNotBlank()) cellRefToColumnIndex(cellRef) else fallbackCol
                fallbackCol = colIndex + 1

                val type = cellEl.getAttribute("t")
                val styleIdx = cellEl.getAttribute("s").toIntOrNull() ?: -1
                val isDateStyle = styleIdx in dateStyleIndices

                val valueText = when (type) {
                    "s" -> {
                        val idx = firstChildText(cellEl, "v").trim().toIntOrNull()
                        if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                    }
                    "inlineStr" -> {
                        val isNodes = cellEl.getElementsByTagName("t")
                        val sb = StringBuilder()
                        for (tIdx in 0 until isNodes.length) {
                            sb.append(isNodes.item(tIdx).textContent.orEmpty())
                        }
                        sb.toString()
                    }
                    "str", "e" -> firstChildText(cellEl, "v")
                    "b" -> if (firstChildText(cellEl, "v").trim() == "1") "TRUE" else "FALSE"
                    else -> {
                        val rawV = firstChildText(cellEl, "v")
                        if (rawV.isNotBlank()) {
                            formatNumericCellString(rawV, isDateFormat = isDateStyle)
                        } else {
                            ""
                        }
                    }
                }
                if (valueText.isNotEmpty()) {
                    rowMap[colIndex] = valueText.trim()
                }
            }
            if (rowMap.isNotEmpty()) {
                rows.add(rowMap)
            }
        }
        return rows
    }

    // ---- .xls Binary OLE2 CFBF + BIFF8 Reader ----

    private fun parseBiff8XlsBytes(fileBytes: ByteArray): ExcelRawParseResult {
        val workbookStream = extractOle2WorkbookStream(fileBytes)
            ?: error("Could not locate Workbook stream inside .xls file.")

        val rowsByIndex = linkedMapOf<Int, MutableMap<Int, String>>()
        val sharedStrings = mutableListOf<String>()
        val customDateFormats = mutableSetOf<Int>()
        val xfIsDate = mutableListOf<Boolean>()

        var offset = 0
        var lastOpcode = -1
        var bofDepth = 0
        var parsedFirstSheet = false
        val records = mutableListOf<Pair<Int, ByteArray>>()

        // Pass 1: collect BIFF records concatenating CONTINUE cleanly into SST
        while (offset + 4 <= workbookStream.size) {
            val opcode = u16(workbookStream, offset)
            val len = u16(workbookStream, offset + 2)
            offset += 4
            if (offset + len > workbookStream.size) break
            val payload = workbookStream.copyOfRange(offset, offset + len)
            offset += len

            if (opcode == 0x003C && lastOpcode == 0x00FC && records.isNotEmpty()) {
                // Attach CONTINUE marker record right after SST to handle boundary flags safely
                records.add(opcode to payload)
            } else {
                records.add(opcode to payload)
                lastOpcode = opcode
            }
        }

        // Extract Workbook globals: FORMAT, XF, SST
        var i = 0
        while (i < records.size) {
            val (opcode, data) = records[i]
            when (opcode) {
                0x0809 -> { // BOF
                    bofDepth++
                }
                0x000A -> { // EOF
                    bofDepth--
                    if (parsedFirstSheet && bofDepth <= 0) break
                }
                0x041E -> { // FORMAT
                    if (data.size >= 5) {
                        val fmtId = u16(data, 0)
                        val fmtText = readBiff8UnicodeStringAt(data, 2)?.first.orEmpty().lowercase(Locale.ROOT)
                        if (fmtText.contains("yy") || (fmtText.contains("dd") && fmtText.contains("mm"))) {
                            customDateFormats.add(fmtId)
                        }
                    }
                }
                0x00E0 -> { // XF
                    if (data.size >= 4) {
                        val fmtId = u16(data, 2)
                        xfIsDate.add(fmtId in BUILTIN_DATE_FORMAT_IDS || fmtId in customDateFormats)
                    } else {
                        xfIsDate.add(false)
                    }
                }
                0x00FC -> { // SST (+ optional subsequent CONTINUE records)
                    val sstChunks = mutableListOf(data)
                    while (i + 1 < records.size && records[i + 1].first == 0x003C) {
                        i++
                        sstChunks.add(records[i].second)
                    }
                    sharedStrings.clear()
                    sharedStrings.addAll(parseBiff8SstChunks(sstChunks))
                }
                0x0203 -> { // NUMBER
                    if (data.size >= 14) {
                        parsedFirstSheet = true
                        val r = u16(data, 0)
                        val c = u16(data, 2)
                        val xf = u16(data, 4)
                        val num = ByteBuffer.wrap(data, 6, 8).order(ByteOrder.LITTLE_ENDIAN).double
                        val isDate = xf in xfIsDate.indices && xfIsDate[xf]
                        rowsByIndex.getOrPut(r) { linkedMapOf() }[c] =
                            formatNumericCellString(num.toString(), isDateFormat = isDate)
                    }
                }
                0x027E -> { // RK
                    if (data.size >= 10) {
                        parsedFirstSheet = true
                        val r = u16(data, 0)
                        val c = u16(data, 2)
                        val xf = u16(data, 4)
                        val rk = i32(data, 6)
                        val num = decodeRkNumber(rk)
                        val isDate = xf in xfIsDate.indices && xfIsDate[xf]
                        rowsByIndex.getOrPut(r) { linkedMapOf() }[c] =
                            formatNumericCellString(num.toString(), isDateFormat = isDate)
                    }
                }
                0x00BD -> { // MULRK
                    if (data.size >= 10) {
                        parsedFirstSheet = true
                        val r = u16(data, 0)
                        val firstCol = u16(data, 2)
                        val lastCol = u16(data, data.size - 2)
                        var pos = 4
                        for (c in firstCol..lastCol) {
                            if (pos + 6 > data.size - 2) break
                            val xf = u16(data, pos)
                            val rk = i32(data, pos + 2)
                            pos += 6
                            val num = decodeRkNumber(rk)
                            val isDate = xf in xfIsDate.indices && xfIsDate[xf]
                            rowsByIndex.getOrPut(r) { linkedMapOf() }[c] =
                                formatNumericCellString(num.toString(), isDateFormat = isDate)
                        }
                    }
                }
                0x00FD -> { // LABELSST
                    if (data.size >= 10) {
                        parsedFirstSheet = true
                        val r = u16(data, 0)
                        val c = u16(data, 2)
                        val sstIdx = i32(data, 6)
                        if (sstIdx in sharedStrings.indices) {
                            rowsByIndex.getOrPut(r) { linkedMapOf() }[c] = sharedStrings[sstIdx].trim()
                        }
                    }
                }
                0x0204 -> { // LABEL
                    if (data.size >= 9) {
                        parsedFirstSheet = true
                        val r = u16(data, 0)
                        val c = u16(data, 2)
                        val str = readBiff8UnicodeStringAt(data, 6)?.first.orEmpty().trim()
                        if (str.isNotEmpty()) {
                            rowsByIndex.getOrPut(r) { linkedMapOf() }[c] = str
                        }
                    }
                }
                0x00D6 -> { // RSTRING
                    if (data.size >= 9) {
                        parsedFirstSheet = true
                        val r = u16(data, 0)
                        val c = u16(data, 2)
                        val str = readBiff8UnicodeStringAt(data, 6)?.first.orEmpty().trim()
                        if (str.isNotEmpty()) {
                            rowsByIndex.getOrPut(r) { linkedMapOf() }[c] = str
                        }
                    }
                }
            }
            i++
        }

        val orderedRows = rowsByIndex.entries
            .sortedBy { it.key }
            .map { it.value as Map<Int, String> }
        return gridToRawParseResult(".xls (Excel 97-2003)", orderedRows)
    }

    private fun extractOle2WorkbookStream(fileBytes: ByteArray): ByteArray? {
        if (fileBytes.size < 512) return null
        val sectorShift = u16(fileBytes, 30)
        val miniSectorShift = u16(fileBytes, 32)
        val sectorSize = 1 shl sectorShift
        val miniSectorSize = 1 shl miniSectorShift
        val firstDirSector = i32(fileBytes, 48)
        val miniCutoff = i32(fileBytes, 56)
        val firstMiniFatSector = i32(fileBytes, 60)

        // Read DIFAT sectors (109 inline entries at header offset 76)
        val fatSectorIds = mutableListOf<Int>()
        for (idx in 0 until 109) {
            val secId = i32(fileBytes, 76 + idx * 4)
            if (secId >= 0) fatSectorIds.add(secId)
        }
        var difatSec = i32(fileBytes, 68)
        var difatGuard = 0
        while (difatSec >= 0 && difatGuard++ < 256) {
            val secOff = (difatSec + 1) * sectorSize
            if (secOff + sectorSize > fileBytes.size) break
            val intsPerSec = sectorSize / 4
            for (idx in 0 until intsPerSec - 1) {
                val sid = i32(fileBytes, secOff + idx * 4)
                if (sid >= 0) fatSectorIds.add(sid)
            }
            difatSec = i32(fileBytes, secOff + (intsPerSec - 1) * 4)
        }

        val fat = IntArray(fatSectorIds.size * (sectorSize / 4)) { -1 }
        fatSectorIds.forEachIndexed { fIdx, secId ->
            val secOff = (secId + 1) * sectorSize
            if (secOff + sectorSize <= fileBytes.size) {
                val intsPerSec = sectorSize / 4
                for (j in 0 until intsPerSec) {
                    fat[fIdx * intsPerSec + j] = i32(fileBytes, secOff + j * 4)
                }
            }
        }

        fun readChain(startSector: Int, table: IntArray, unitSize: Int, dataSource: ByteArray, isMainFile: Boolean): ByteArray {
            val out = ByteArrayOutputStream()
            var cur = startSector
            var hops = 0
            while (cur >= 0 && cur < table.size && hops++ < 100_000) {
                val off = if (isMainFile) (cur + 1) * unitSize else cur * unitSize
                if (off < 0 || off >= dataSource.size) break
                val copyLen = minOf(unitSize, dataSource.size - off)
                out.write(dataSource, off, copyLen)
                cur = table[cur]
            }
            return out.toByteArray()
        }

        val dirBytes = readChain(firstDirSector, fat, sectorSize, fileBytes, isMainFile = true)
        var rootMiniStreamStart = -2
        var rootMiniStreamSize = 0
        var targetStart = -2
        var targetSize = 0

        var dirOff = 0
        while (dirOff + 128 <= dirBytes.size) {
            val nameLen = u16(dirBytes, dirOff + 64).coerceIn(0, 64)
            val entryName = if (nameLen >= 2) {
                String(dirBytes, dirOff, nameLen - 2, Charsets.UTF_16LE)
            } else ""
            val objType = dirBytes[dirOff + 66].toInt() and 0xFF
            val startSec = i32(dirBytes, dirOff + 116)
            val sizeLow = i32(dirBytes, dirOff + 120)

            if (objType == 5) { // Root Entry
                rootMiniStreamStart = startSec
                rootMiniStreamSize = sizeLow
            } else if (entryName.equals("Workbook", ignoreCase = true) || entryName.equals("Book", ignoreCase = true)) {
                targetStart = startSec
                targetSize = sizeLow
                break
            }
            dirOff += 128
        }

        if (targetStart < 0 || targetSize <= 0) return null

        val rawStream = if (targetSize < miniCutoff && rootMiniStreamStart >= 0 && firstMiniFatSector >= 0) {
            val miniContainer = readChain(rootMiniStreamStart, fat, sectorSize, fileBytes, isMainFile = true)
                .let { if (rootMiniStreamSize > 0 && it.size > rootMiniStreamSize) it.copyOf(rootMiniStreamSize) else it }
            val miniFatBytes = readChain(firstMiniFatSector, fat, sectorSize, fileBytes, isMainFile = true)
            val miniFat = IntArray(miniFatBytes.size / 4) { idx -> i32(miniFatBytes, idx * 4) }
            readChain(targetStart, miniFat, miniSectorSize, miniContainer, isMainFile = false)
        } else {
            readChain(targetStart, fat, sectorSize, fileBytes, isMainFile = true)
        }

        return if (rawStream.size > targetSize) rawStream.copyOf(targetSize) else rawStream
    }

    private fun parseBiff8SstChunks(chunks: List<ByteArray>): List<String> {
        if (chunks.isEmpty() || chunks[0].size < 8) return emptyList()
        val uniqueCount = i32(chunks[0], 4).coerceIn(0, 100_000)
        var chunkIdx = 0
        var pos = 8

        fun currentChunk(): ByteArray = chunks[chunkIdx]

        fun ensureBytesOrAdvance(needed: Int, onCrossChunk: ((Byte) -> Unit)? = null): Boolean {
            while (pos + needed > currentChunk().size) {
                chunkIdx++
                if (chunkIdx >= chunks.size) return false
                pos = 0
                if (onCrossChunk != null && currentChunk().isNotEmpty()) {
                    onCrossChunk(currentChunk()[0])
                    pos = 1
                }
            }
            return true
        }

        fun readU8(): Int? {
            if (!ensureBytesOrAdvance(1)) return null
            return currentChunk()[pos++].toInt() and 0xFF
        }

        fun readU16(): Int? {
            if (!ensureBytesOrAdvance(2)) return null
            val v = u16(currentChunk(), pos)
            pos += 2
            return v
        }

        fun readI32(): Int? {
            if (!ensureBytesOrAdvance(4)) return null
            val v = i32(currentChunk(), pos)
            pos += 4
            return v
        }

        val out = ArrayList<String>(uniqueCount)
        repeat(uniqueCount) {
            val charCount = readU16() ?: return out
            val flags = readU8() ?: return out
            var isUtf16 = (flags and 0x01) != 0
            val hasExt = (flags and 0x04) != 0
            val hasRich = (flags and 0x08) != 0

            val richRuns = if (hasRich) (readU16() ?: 0) else 0
            val extLen = if (hasExt) (readI32() ?: 0) else 0

            val sb = StringBuilder(charCount)
            var remainingChars = charCount
            while (remainingChars > 0) {
                if (pos >= currentChunk().size) {
                    chunkIdx++
                    if (chunkIdx >= chunks.size) return out
                    val contFlags = currentChunk()[0].toInt() and 0xFF
                    isUtf16 = (contFlags and 0x01) != 0
                    pos = 1
                }
                val bytesPerChar = if (isUtf16) 2 else 1
                val availChars = (currentChunk().size - pos) / bytesPerChar
                val takeChars = minOf(remainingChars, availChars)
                if (takeChars <= 0) {
                    chunkIdx++
                    if (chunkIdx >= chunks.size) return out
                    val contFlags = currentChunk()[0].toInt() and 0xFF
                    isUtf16 = (contFlags and 0x01) != 0
                    pos = 1
                    continue
                }
                if (isUtf16) {
                    sb.append(String(currentChunk(), pos, takeChars * 2, Charsets.UTF_16LE))
                    pos += takeChars * 2
                } else {
                    sb.append(String(currentChunk(), pos, takeChars, Charsets.ISO_8859_1))
                    pos += takeChars
                }
                remainingChars -= takeChars
            }

            var skipBytes = richRuns * 4 + extLen
            while (skipBytes > 0) {
                val avail = currentChunk().size - pos
                if (avail >= skipBytes) {
                    pos += skipBytes
                    skipBytes = 0
                } else {
                    skipBytes -= avail
                    chunkIdx++
                    if (chunkIdx >= chunks.size) return out
                    pos = 0
                }
            }
            out.add(sb.toString())
        }
        return out
    }

    private fun readBiff8UnicodeStringAt(data: ByteArray, start: Int): Pair<String, Int>? {
        if (start + 3 > data.size) return null
        val charLen = u16(data, start)
        val flags = data[start + 2].toInt() and 0xFF
        val isUtf16 = (flags and 0x01) != 0
        val byteStart = start + 3
        val byteLen = if (isUtf16) charLen * 2 else charLen
        if (byteStart + byteLen > data.size) return null
        val text = if (isUtf16) {
            String(data, byteStart, byteLen, Charsets.UTF_16LE)
        } else {
            String(data, byteStart, byteLen, Charsets.ISO_8859_1)
        }
        return text to (byteStart + byteLen)
    }

    private fun decodeRkNumber(rk: Int): Double {
        val div100 = (rk and 0x01) != 0
        val isInt = (rk and 0x02) != 0
        val raw = if (isInt) {
            (rk shr 2).toDouble()
        } else {
            val bits64 = (rk and -4).toLong() shl 32
            java.lang.Double.longBitsToDouble(bits64)
        }
        return if (div100) raw / 100.0 else raw
    }

    // ---- Fallback SpreadsheetML 2003 XML & HTML-table .xls & CSV-as-.xls ----

    private fun parseSpreadsheetMlXml(bytes: ByteArray): ExcelRawParseResult {
        val doc = newXmlDocumentBuilder().parse(ByteArrayInputStream(bytes))
        val rowNodes = doc.getElementsByTagName("Row")
        val rows = mutableListOf<Map<Int, String>>()
        for (i in 0 until rowNodes.length) {
            val rowEl = rowNodes.item(i) as? Element ?: continue
            val cellNodes = rowEl.getElementsByTagName("Cell")
            val rowMap = linkedMapOf<Int, String>()
            var colIdx = 0
            for (c in 0 until cellNodes.length) {
                val cellEl = cellNodes.item(c) as? Element ?: continue
                val explicitIdx = cellEl.getAttribute("ss:Index").toIntOrNull()
                    ?: cellEl.getAttributeNS("urn:schemas-microsoft-com:office:spreadsheet", "Index").toIntOrNull()
                if (explicitIdx != null && explicitIdx >= 1) {
                    colIdx = explicitIdx - 1
                }
                val dataNodes = cellEl.getElementsByTagName("Data")
                val value = if (dataNodes.length > 0) dataNodes.item(0).textContent.orEmpty().trim() else ""
                if (value.isNotEmpty()) {
                    rowMap[colIdx] = value
                }
                colIdx++
            }
            if (rowMap.isNotEmpty()) rows.add(rowMap)
        }
        return gridToRawParseResult(".xls (SpreadsheetML XML)", rows)
    }

    private fun parseHtmlTableXls(bytes: ByteArray): ExcelRawParseResult {
        val text = bytes.toString(Charsets.UTF_8)
        val rowRegex = Regex("(?is)<tr[^>]*>(.*?)</tr>")
        val cellRegex = Regex("(?is)<t[hd][^>]*>(.*?)</t[hd]>")
        val tagStripRegex = Regex("<[^>]+>")
        val grid = mutableListOf<Map<Int, String>>()
        rowRegex.findAll(text).forEach { rowMatch ->
            val rowMap = linkedMapOf<Int, String>()
            var col = 0
            cellRegex.findAll(rowMatch.groupValues[1]).forEach { cellMatch ->
                val clean = cellMatch.groupValues[1]
                    .replace(tagStripRegex, " ")
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&nbsp;", " ")
                    .trim()
                if (clean.isNotEmpty()) rowMap[col] = clean
                col++
            }
            if (rowMap.isNotEmpty()) grid.add(rowMap)
        }
        return gridToRawParseResult(".xls (HTML Worksheet)", grid)
    }

    private fun parseDelimitedTextAsExcel(bytes: ByteArray): ExcelRawParseResult {
        val text = bytes.toString(Charsets.UTF_8).trim()
        val lines = text.lineSequence().map { it.trimEnd('\r') }.filter { it.isNotBlank() }.toList()
        if (lines.isEmpty()) error("No readable spreadsheet rows found.")
        val delimiter = if (lines.first().count { it == '\t' } >= lines.first().count { it == ',' }) '\t' else ','
        val grid = lines.map { line ->
            val cells = splitDelimitedLine(line, delimiter)
            cells.mapIndexedNotNull { idx, value ->
                value.trim().takeIf { it.isNotEmpty() }?.let { idx to it }
            }.toMap()
        }.filter { it.isNotEmpty() }
        return gridToRawParseResult(".xls (Text Table)", grid)
    }

    private fun splitDelimitedLine(line: String, delimiter: Char): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                    sb.append('"')
                    i += 2
                    continue
                }
                inQuotes = !inQuotes
            } else if (ch == delimiter && !inQuotes) {
                out.add(sb.toString())
                sb.setLength(0)
            } else {
                sb.append(ch)
            }
            i++
        }
        out.add(sb.toString())
        return out
    }

    private fun gridToRawParseResult(formatLabel: String, grid: List<Map<Int, String>>): ExcelRawParseResult {
        if (grid.isEmpty()) error("The Excel sheet has no data rows.")
        val maxCol = grid.maxOf { row -> row.keys.maxOrNull() ?: 0 }
        val headerRow = grid.first()
        val headers = (0..maxCol).map { idx -> headerRow[idx].orEmpty().trim() }
        val bodyRows = grid.drop(1)
        return ExcelRawParseResult(
            formatLabel = formatLabel,
            headers = headers,
            rows = bodyRows
        )
    }

    // ---- Low-level Utility Functions ----

    private fun isZipMagic(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    private fun isOle2Magic(bytes: ByteArray): Boolean =
        bytes.size >= 8 &&
            bytes[0] == 0xD0.toByte() &&
            bytes[1] == 0xCF.toByte() &&
            bytes[2] == 0x11.toByte() &&
            bytes[3] == 0xE0.toByte()

    private fun looksLikeXmlWorkbook(bytes: ByteArray): Boolean {
        val head = bytes.copyOfRange(0, minOf(bytes.size, 512)).toString(Charsets.UTF_8).trimStart()
        return head.contains("<Workbook", ignoreCase = true)
    }

    private fun looksLikeHtmlTable(bytes: ByteArray): Boolean {
        val head = bytes.copyOfRange(0, minOf(bytes.size, 512)).toString(Charsets.UTF_8).trimStart()
        return head.contains("<html", ignoreCase = true) || head.contains("<table", ignoreCase = true)
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, text: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(text.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun Map<String, ByteArray>.findCaseInsensitive(key: String): ByteArray? {
        return this[key] ?: entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value
    }

    private fun newXmlDocumentBuilder() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
    }.newDocumentBuilder()

    private fun firstChildText(parent: Element, tagName: String): String {
        val nodes: NodeList = parent.getElementsByTagName(tagName)
        return if (nodes.length > 0) nodes.item(0).textContent.orEmpty() else ""
    }

    private fun cellRefToColumnIndex(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z' || ch in 'a'..'z') {
                col = col * 26 + (ch.uppercaseChar() - 'A' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun columnIndexToLetters(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }

    private fun escapeXml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }

    private fun u16(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
    }

    private fun i32(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }
}
