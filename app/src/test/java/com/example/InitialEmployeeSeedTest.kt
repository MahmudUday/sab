package com.example

import com.example.data.local.InitialEmployeeSeed
import com.example.data.model.EmploymentStatus
import com.example.data.repository.SearchMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InitialEmployeeSeedTest {

    @Test
    fun seedContainsExactly56UniqueActiveEmployeesWithVerifiedPhonesAndDatesAndNoPhotos() {
        val employees = InitialEmployeeSeed.createInitialEntities(baseTimestamp = 1000L)

        assertEquals(56, employees.size)
        assertEquals(56, employees.map { it.employeeId }.toSet().size)
        assertEquals(56, employees.map { it.employeeId.lowercase() }.toSet().size)
        assertTrue(employees.all { it.status == EmploymentStatus.ACTIVE })
        assertTrue(employees.all { it.photoPath == null })
        assertTrue(employees.all { it.joiningDate.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) })
        assertTrue(employees.all { it.contactNumber.startsWith("01") })
    }

    @Test
    fun seedContainsUpdatedProfilesAndNewEmployees4849And4974() {
        val employees = InitialEmployeeSeed.createInitialEntities(baseTimestamp = 1000L)
        val byId = employees.associateBy { it.employeeId }

        val emp237 = byId.getValue("237")
        assertEquals("Anower Hossain", emp237.fullName)
        assertEquals("Tech Leader", emp237.designation)
        assertEquals("01861748157", emp237.contactNumber)
        assertEquals("2018-06-23", emp237.joiningDate)

        val emp4849 = byId["4849"]
        assertEquals("Md. Eklasur Rahman", emp4849?.fullName)
        assertEquals("Helper", emp4849?.designation)
        assertEquals("01798903179", emp4849?.contactNumber)
        assertEquals("2026-06-13", emp4849?.joiningDate)

        val emp4974 = byId["4974"]
        assertEquals("HEBALL TRIPURA", emp4974?.fullName)
        assertEquals("Helper", emp4974?.designation)
        assertEquals("01518903121", emp4974?.contactNumber)
        assertEquals("2026-08-22", emp4974?.joiningDate)

        val emp5162 = byId.getValue("5162")
        assertEquals("SREE DIPON CHANDRA RAY", emp5162.fullName)
        assertEquals("Operator", emp5162.designation)
        assertEquals("01786975849", emp5162.contactNumber)
        assertEquals("2026-11-21", emp5162.joiningDate)

        assertNull(byId["999999"])
    }

    @Test
    fun verifiedRosterSupportsSearchByEmployeeIdNameAndContactNumber() {
        val employees = InitialEmployeeSeed.createInitialEntities(baseTimestamp = 1000L)

        val byId = SearchMatcher.filterAndSort(employees, "4974", null, null)
        assertEquals(listOf("4974"), byId.map { it.employeeId })

        val byName = SearchMatcher.filterAndSort(employees, "Eklasur", null, null)
        assertEquals(listOf("4849"), byName.map { it.employeeId })

        val byContact = SearchMatcher.filterAndSort(employees, "01518903121", null, null)
        assertEquals(listOf("4974"), byContact.map { it.employeeId })

        val byBanglaContact = SearchMatcher.filterAndSort(employees, "০১৮৬১৭৪৮১৫৭", null, null)
        assertEquals(listOf("237"), byBanglaContact.map { it.employeeId })
    }

    @Test
    fun normalizationStripsExtraAndNbspSpacesAndFixesMissingLeadingZero() {
        assertEquals("Md. Parvez", InitialEmployeeSeed.normalizeSpaces("  Md.\u00A0  Parvez \u200B "))
        assertEquals("01861748157", InitialEmployeeSeed.normalizeBangladeshiMobileText("1861748157"))
        assertEquals("01861748157", InitialEmployeeSeed.normalizeBangladeshiMobileText("01861748157"))
        assertEquals("2018-06-23", InitialEmployeeSeed.normalizeDateToIso("23-06-2018"))
    }

    @Test
    fun themeModeParsingSupportsLightDarkAndSystem() {
        assertEquals(com.example.ui.theme.ThemeMode.LIGHT, com.example.ui.theme.ThemeMode.fromString("LIGHT"))
        assertEquals(com.example.ui.theme.ThemeMode.DARK, com.example.ui.theme.ThemeMode.fromString("DARK"))
        assertEquals(com.example.ui.theme.ThemeMode.SYSTEM, com.example.ui.theme.ThemeMode.fromString("SYSTEM"))
        assertEquals(com.example.ui.theme.ThemeMode.DARK, com.example.ui.theme.ThemeMode.fromString(null))
    }
}
