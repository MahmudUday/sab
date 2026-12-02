package com.example

import com.example.data.local.InitialEmployeeSeed
import com.example.data.model.EmploymentStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InitialEmployeeSeedTest {

    @Test
    fun seedContainsExactly54UniqueActiveEmployeesWithoutPhotos() {
        val employees = InitialEmployeeSeed.createInitialEntities(baseTimestamp = 1000L)

        assertEquals(54, employees.size)
        assertEquals(54, employees.map { it.employeeId }.toSet().size)
        assertTrue(employees.all { it.status == EmploymentStatus.ACTIVE })
        assertTrue(employees.all { it.photoPath == null })
    }

    @Test
    fun seedPreservesExactIdsNamesDesignationsAndSupportsSearch() {
        val employees = InitialEmployeeSeed.createInitialEntities(baseTimestamp = 1000L)

        val emp237 = employees.firstOrNull { it.employeeId == "237" }
        assertEquals("Anower Hossain", emp237?.fullName)
        assertEquals("Tech Leader", emp237?.designation)

        val emp5162 = employees.firstOrNull { it.employeeId == "5162" }
        assertEquals("SREE DIPON CHANDRA RAY", emp5162?.fullName)
        assertEquals("Operator", emp5162?.designation)

        val emp5043 = employees.firstOrNull { it.employeeId == "5043" }
        assertEquals("MD. Sojib Hossain", emp5043?.fullName)
        assertEquals("Tec Technician", emp5043?.designation)

        assertNull(employees.firstOrNull { it.employeeId == "999999" })

        val partialChakma = employees.filter { it.fullName.contains("chakma", ignoreCase = true) }
        assertEquals(6, partialChakma.size)

        val partialMehedi = employees.filter { it.fullName.contains("mehedi", ignoreCase = true) }
        assertEquals(2, partialMehedi.size)
    }

    @Test
    fun themeModeParsingSupportsLightDarkAndSystem() {
        assertEquals(com.example.ui.theme.ThemeMode.LIGHT, com.example.ui.theme.ThemeMode.fromString("LIGHT"))
        assertEquals(com.example.ui.theme.ThemeMode.DARK, com.example.ui.theme.ThemeMode.fromString("DARK"))
        assertEquals(com.example.ui.theme.ThemeMode.SYSTEM, com.example.ui.theme.ThemeMode.fromString("SYSTEM"))
        assertEquals(com.example.ui.theme.ThemeMode.DARK, com.example.ui.theme.ThemeMode.fromString(null))
    }
}
