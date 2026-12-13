package com.example

import com.example.data.model.Department
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.repository.SearchMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchMatcherTest {

    private fun employee(
        id: String,
        name: String,
        designation: String = "Operator",
        department: String = "Electroplating",
        contactNumber: String = "",
        teamName: String = "",
        reportingPersonName: String = "",
        status: EmploymentStatus = EmploymentStatus.ACTIVE
    ) = EmployeeEntity(
        employeeId = id,
        fullName = name,
        designation = designation,
        department = department,
        contactNumber = contactNumber,
        teamName = teamName,
        reportingPersonName = reportingPersonName,
        status = status
    )

    @Test
    fun matchesPartialEnglishNameMultiWordAndEmployeeId() {
        val employees = listOf(
            employee("3003", "Md. Shanto Islam", designation = "Sr. Operator"),
            employee("237", "Anower Hossain", designation = "Tech Leader"),
            employee("381", "Md.Jahid Hossen", designation = "Sr.Leader")
        )

        val byPartialName = SearchMatcher.filterAndSort(employees, "shan isl", null, null)
        assertEquals(listOf("3003"), byPartialName.map { it.employeeId })

        val byId = SearchMatcher.filterAndSort(employees, "23", null, null)
        assertEquals(listOf("237"), byId.map { it.employeeId })

        val byCaseInsensitive = SearchMatcher.filterAndSort(employees, "JAHID", null, null)
        assertEquals(listOf("381"), byCaseInsensitive.map { it.employeeId })
    }

    @Test
    fun matchesBanglaPartialNamesAndDecomposedNfdCharacters() {
        // Store NFC form of 'আনোয়ার হোসেন' (\u09DF for 'য়') and 'রফিকুল ইসলাম'
        val nfcName = "আনো\u09DFার হোসেন"
        val employees = listOf(
            employee("237", nfcName, designation = "টেক লিডার"),
            employee("468", "মোঃ পারভেজ", designation = "জুনিয়র অপারেটর")
        )

        // Query typed using decomposed NFD sequence for 'য়' (\u09AF + \u09BC) + partial surname
        val nfdQuery = "আনো\u09AF\u09BCার হো"
        val result = SearchMatcher.filterAndSort(employees, nfdQuery, null, null)
        assertEquals(listOf("237"), result.map { it.employeeId })

        // Query with zero-width joiner/space noise stripped safely
        val partialBangla = SearchMatcher.filterAndSort(employees, "পার", null, null)
        assertEquals(listOf("468"), partialBangla.map { it.employeeId })
    }

    @Test
    fun matchesBanglaDigitsAgainstAsciiEmployeeIdAndPhone() {
        val employees = listOf(
            employee("237", "Anower Hossain", contactNumber = "01712345678"),
            employee("1418", "Md Khorshed Alam", contactNumber = "01899887766")
        )

        val byBanglaId = SearchMatcher.filterAndSort(employees, "২৩৭", null, null)
        assertEquals(listOf("237"), byBanglaId.map { it.employeeId })

        val byBanglaPhone = SearchMatcher.filterAndSort(employees, "০১৮৯৯", null, null)
        assertEquals(listOf("1418"), byBanglaPhone.map { it.employeeId })
    }

    @Test
    fun searchesByTeamAndReportingPerson() {
        val employees = listOf(
            employee("501", "Karim Mia", teamName = "Barrel Line A", reportingPersonName = "Mr. Rahman"),
            employee("502", "Nusrat Jahan", teamName = "QC Lab", reportingPersonName = "Ms. Jahan")
        )
        assertEquals(listOf("501"), SearchMatcher.filterAndSort(employees, "barrel", null, null).map { it.employeeId })
        assertEquals(listOf("501"), SearchMatcher.filterAndSort(employees, "rahman", null, null).map { it.employeeId })
    }

    @Test
    fun filtersByStatusAndDesignationAndSortsDeterministically() {
        val employees = listOf(
            employee("1418", "Md Khorshed Alam", designation = "Operator", status = EmploymentStatus.RESIGNED),
            employee("381", "Md.Jahid Hossen", designation = "Operator", status = EmploymentStatus.ACTIVE),
            employee("237", "Anower Hossain", designation = "Operator", status = EmploymentStatus.ACTIVE),
            employee("916", "Md Khokhon Mia", designation = "Helper", status = EmploymentStatus.ACTIVE),
            employee("468", "Md. Parvez", designation = "Operator", status = EmploymentStatus.TERMINATED)
        )

        val allOperators = SearchMatcher.filterAndSort(
            employees = employees,
            query = "",
            statusFilter = null,
            designationFilter = "operator"
        )
        assertEquals(
            listOf("237", "381", "1418", "468"),
            allOperators.map { it.employeeId }
        )

        val activeOperatorsOnly = SearchMatcher.filterAndSort(
            employees = employees,
            query = "md",
            statusFilter = EmploymentStatus.ACTIVE,
            designationFilter = "Operator"
        )
        assertEquals(listOf("381"), activeOperatorsOnly.map { it.employeeId })
    }

    @Test
    fun filtersByCanonicalDepartmentAndMapsLegacyElectroplatingAlias() {
        val employees = listOf(
            employee("101", "Legacy Worker", department = "Electroplating"),
            employee("102", "Plater Two", department = "Electroplaters"),
            employee("201", "QC Lead", department = "QC"),
            employee("301", "Dispatch Staff", department = "Receiver/Delivery")
        )

        val electroplaters = SearchMatcher.filterAndSort(
            employees = employees,
            query = "",
            statusFilter = null,
            designationFilter = null,
            departmentFilter = Department.ELECTROPLATERS.displayName
        )
        assertEquals(listOf("101", "102"), electroplaters.map { it.employeeId })

        val deliveryBySearch = SearchMatcher.filterAndSort(
            employees = employees,
            query = "delivery",
            statusFilter = null,
            designationFilter = null,
            departmentFilter = null
        )
        assertEquals(listOf("301"), deliveryBySearch.map { it.employeeId })

        assertEquals(7, Department.entries.size)
        assertEquals(Department.ELECTROPLATERS, Department.fromStorageOrAlias("Electroplating"))
        assertEquals(Department.RECEIVER_DELIVERY, Department.parseStrictForExcel("Receiver / Delivery"))
        assertNull(Department.parseStrictForExcel("UnknownDept"))
    }
}
