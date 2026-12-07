package com.example.data.local

import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import java.text.SimpleDateFormat
import java.util.Locale

data class VerifiedExcelEmployeeRecord(
    val employeeId: String,
    val fullName: String,
    val designation: String,
    val contactNumber: String,
    val rawContactNumber: String,
    val joiningDateIso: String,
    val rawJoiningDate: String
)

object InitialEmployeeSeed {

    private data class RawExcelRow(
        val id: String,
        val name: String,
        val designation: String,
        val contact: String,
        val joiningDate: String
    )

    private val rawRows: List<RawExcelRow> = listOf(
        RawExcelRow("237", "Anower Hossain", "Tech Leader", "01861748157", "23-06-2018"),
        RawExcelRow("381", "Md.Jahid Hossen", "Sr.Leader", "01851893561", "06-10-2018"),
        RawExcelRow("468", "Md. Parvez", "Junior Operator", "0162152654", "30-01-2019"),
        RawExcelRow("916", "Md Khokhon Mia", "Junior Operator", "01966310236", "16-06-2019"),
        RawExcelRow("1418", "Md Khorshed Alam", "Tec Technician", "01726908159", "03-02-2020"),
        RawExcelRow("1669", "Gohin Chakma", "Operator", "01648641644", "18-09-2020"),
        RawExcelRow("1701", "Rana Hamid", "Junior Operator", "01306574530", "02-11-2020"),
        RawExcelRow("2685", "Rikhen Chakma", "Junior Operator", "01889744141", "09-08-2022"),
        RawExcelRow("3003", "Md. Shanto Islam", "Sr. Operator", "01300638919", "22-01-2023"),
        RawExcelRow("3006", "Md.Rasel Mia", "Sr. Operator", "01961222302", "26-01-2023"),
        RawExcelRow("3098", "Md.Raihan", "Operator", "01784677220", "06-05-2023"),
        RawExcelRow("3105", "Zahirul Islam", "Operator", "01331361868", "06-05-2023"),
        RawExcelRow("3293", "Md.Mahin Uddin", "Operator", "01873031599", "19-08-2023"),
        RawExcelRow("3345", "Nilron Chakma", "Junior Operator", "01581812852", "12-09-2023"),
        RawExcelRow("3358", "Md. Delour Hossian", "Tec Technician", "01738385972", "20-09-2023"),
        RawExcelRow("3495", "Md.Maruf Khan", "Junior Operator", "01614325996", "17-12-2023"),
        RawExcelRow("3827", "Prantu Chakma", "Helper", "01629163704", "09-05-2024"),
        RawExcelRow("3840", "Md. Rashedul Karim", "Operator", "01748014372", "14-05-2024"),
        RawExcelRow("3922", "Md. Mehedi Hasan", "Helper", "01700569554", "13-07-2024"),
        RawExcelRow("4034", "Salman Parsi", "Helper", "01831324972", "17-09-2024"),
        RawExcelRow("4212", "Md. Sujan Mia", "Sr. Operator", "01601980788", "15-01-2025"),
        RawExcelRow("4215", "Abdul Karim", "Helper", "01779210134", "16-01-2025"),
        RawExcelRow("4228", "Lisan Tripura", "Helper", "01623193518", "18-01-2025"),
        RawExcelRow("4290", "Md. Shah Jahan", "Sr. Operator", "01641981198", "10-04-2025"),
        RawExcelRow("4372", "Usapru Marma", "Junior Operator", "01540330645", "14-06-2025"),
        RawExcelRow("4398", "Hamanta Tripura", "Helper", "01704776332", "20-07-2025"),
        RawExcelRow("4407", "Joshim Uddin", "Helper", "01644304681", "03-08-2025"),
        RawExcelRow("4425", "Md.Moznu Mia", "Helper", "01797707201", "17-08-2025"),
        RawExcelRow("4467", "Abuhoria", "Tec Technician", "01908902707", "20-09-2025"),
        RawExcelRow("4474", "Md. Hazrut Ali", "Helper", "01310431328", "23-09-2025"),
        RawExcelRow("4479", "Md. Lukman Mia", "Operator", "01757547321", "06-10-2025"),
        RawExcelRow("4550", "Sujib Chakma", "Helper", "01538040109", "08-01-2026"),
        RawExcelRow("4570", "Abdul Jalil", "Tec Technician", "01601686274", "17-01-2026"),
        RawExcelRow("4586", "Md. Jahidul Islam", "Tec Technician", "01916197746", "02-02-2026"),
        RawExcelRow("4664", "Md. Rahidul Islam", "Helper", "01300189881", "02-04-2026"),
        RawExcelRow("4665", "Md. Anisur Rahman", "Helper", "01773995321", "02-04-2026"),
        RawExcelRow("4739", "Md. Aminar Islam", "Operator", "01966264026", "12-04-2026"),
        RawExcelRow("4803", "Md. Toufiq Ahmmed Pranto", "Helper", "01650186962", "04-06-2026"),
        RawExcelRow("4836", "Md. Sweet Rahman", "Sr. Operator", "01873367984", "10-06-2026"),
        RawExcelRow("4846", "MD. Jahid Hasan Tanim", "Operator", "01723389970", "13-06-2026"),
        RawExcelRow("4849", "Md. Eklasur Rahman", "Helper", "01798903179", "13-06-2026"),
        RawExcelRow("4863", "Md. Suzan Hossain", "Operator", "01304445959", "16-06-2026"),
        RawExcelRow("4874", "Md. Tanvir Ahamed", "Operator", "01604782847", "22-06-2026"),
        RawExcelRow("4913", "Mohammad", "Helper", "01738057769", "08-08-2026"),
        RawExcelRow("4929", "Md. Selim Reza", "Helper", "01797886632", "09-08-2026"),
        RawExcelRow("4932", "Md. Faruk Hossen", "Helper", "01769693800", "10-08-2026"),
        RawExcelRow("4973", "Razaul Karim", "Operator", "01607416009", "22-08-2026"),
        RawExcelRow("4974", "HEBALL TRIPURA", "Helper", "01518903121", "22-08-2026"),
        RawExcelRow("4979", "Md. Mehedi Hasan", "Sr. Operator", "01880509093", "23-08-2026"),
        RawExcelRow("5042", "Md. Kawser", "Operator", "01328386989", "14-09-2026"),
        RawExcelRow("5043", "MD. Sojib Hossain", "Tec Technician", "01744804166", "15-09-2026"),
        RawExcelRow("5044", "Md. Hosan Ali", "Operator", "01954537262", "15-09-2026"),
        RawExcelRow("5045", "Sourov Chandra Goswami", "Operator", "01606457542", "15-09-2026"),
        RawExcelRow("5052", "Md Toufik Khandoker", "Helper", "01902901943", "16-09-2026"),
        RawExcelRow("5139", "CHIKKOLO CHAKMA", "Junior Operator", "01615045110", "09-11-2026"),
        RawExcelRow("5162", "SREE DIPON CHANDRA RAY", "Operator", "01786975849", "21-11-2026")
    )

    private val whitespaceCollapseRegex = Regex("[\\s\\u00A0\\u2007\\u202F]+")
    private val zeroWidthRegex = Regex("[\\u200B\\u200C\\u200D\\uFEFF]")
    private val tenDigitMissingZeroBdRegex = Regex("^1[3-9]\\d{8}$")
    private val ddmmyyyyRegex = Regex("^(\\d{2})-(\\d{2})-(\\d{4})$")
    private val isoDateRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    fun normalizeSpaces(input: String): String {
        if (input.isEmpty()) return ""
        return input
            .replace(zeroWidthRegex, "")
            .replace('\u00A0', ' ')
            .replace('\u2007', ' ')
            .replace('\u202F', ' ')
            .replace(whitespaceCollapseRegex, " ")
            .trim()
    }

    /**
     * Normalizes Excel contact numbers stored without leading zero (e.g. 1861748157 -> 01861748157)
     * and preserves leading zeros as TEXT. Does not alter partial numbers that already start with '0'.
     */
    fun normalizeBangladeshiMobileText(input: String): String {
        val cleaned = normalizeSpaces(input)
            .replace("-", "")
            .replace(" ", "")
        if (cleaned.isEmpty()) return ""
        return if (tenDigitMissingZeroBdRegex.matches(cleaned)) {
            "0$cleaned"
        } else {
            cleaned
        }
    }

    fun normalizeDateToIso(rawDate: String): String {
        val trimmed = normalizeSpaces(rawDate)
        if (trimmed.isEmpty()) return ""
        val isoCandidate = ddmmyyyyRegex.matchEntire(trimmed)?.let { m ->
            val day = m.groupValues[1]
            val month = m.groupValues[2]
            val year = m.groupValues[3]
            "$year-$month-$day"
        } ?: trimmed

        if (!isoDateRegex.matches(isoCandidate)) {
            throw IllegalArgumentException("Invalid date format '$rawDate'; expected DD-MM-YYYY or YYYY-MM-DD.")
        }
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            isLenient = false
        }
        sdf.parse(isoCandidate) ?: throw IllegalArgumentException("Invalid calendar date '$rawDate'.")
        return isoCandidate
    }

    val verifiedRecords: List<VerifiedExcelEmployeeRecord> by lazy {
        rawRows.map { row ->
            val cleanId = normalizeSpaces(row.id)
            val cleanName = normalizeSpaces(row.name)
            val cleanDesignation = normalizeSpaces(row.designation)
            val cleanContact = normalizeBangladeshiMobileText(row.contact)
            val isoDate = normalizeDateToIso(row.joiningDate)
            VerifiedExcelEmployeeRecord(
                employeeId = cleanId,
                fullName = cleanName,
                designation = cleanDesignation,
                contactNumber = cleanContact,
                rawContactNumber = row.contact,
                joiningDateIso = isoDate,
                rawJoiningDate = row.joiningDate
            )
        }
    }

    fun createInitialEntities(baseTimestamp: Long = System.currentTimeMillis()): List<EmployeeEntity> {
        return verifiedRecords.mapIndexed { index, record ->
            val ts = baseTimestamp + index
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
        }
    }
}
