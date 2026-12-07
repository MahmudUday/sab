package com.example

import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.repository.BulkPhotoMatcher
import com.example.data.repository.SelectedPhotoFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BulkPhotoMatcherTest {

    private fun employee(
        id: String,
        name: String,
        photoPath: String? = null,
        remoteUrl: String? = null
    ) = EmployeeEntity(
        employeeId = id,
        fullName = name,
        designation = "Operator",
        department = "Electroplating",
        photoPath = photoPath,
        remotePhotoUrl = remoteUrl,
        status = EmploymentStatus.ACTIVE
    )

    @Test
    fun matchesSupportedExtensionsAndSeparatesUnmatchedDuplicatesAndInvalid() {
        val employees = listOf(
            employee("237", "Anower Hossain"),
            employee("381", "Md.Jahid Hossen", photoPath = "/data/photos/381.jpg"),
            employee("EMP-10", "Rana Hamid"),
            employee("3003", "Md. Shanto Islam", remoteUrl = "https://cdn.example.com/3003.jpg")
        )

        val existingPaths = setOf("/data/photos/381.jpg")

        val selection = listOf(
            SelectedPhotoFile("content://doc/1", "237.jpg", "image/jpeg", 45_000),
            SelectedPhotoFile("content://doc/2", "381.JPEG", "image/jpeg", 50_000),
            SelectedPhotoFile("content://doc/3", "emp-10.png", "image/png", 61_000),
            SelectedPhotoFile("content://doc/4", "3003.webp", "image/webp", 38_000),
            SelectedPhotoFile("content://doc/5", "237.png", "image/png", 40_000),          // duplicate ID 237
            SelectedPhotoFile("content://doc/6", "9999.jpg", "image/jpeg", 42_000),         // unmatched ID
            SelectedPhotoFile("content://doc/7", "468.gif", "image/gif", 22_000),           // invalid extension
            SelectedPhotoFile("content://doc/8", "1418.jpg", "image/jpeg", 0L),             // empty file
            SelectedPhotoFile("content://doc/9", "../237.jpg", "image/jpeg", 12_000)        // invalid path chars
        )

        val preview = BulkPhotoMatcher.classifySelection(
            files = selection,
            employees = employees,
            fileExists = { path -> existingPaths.contains(path) }
        )

        assertEquals(9, preview.totalSelected)
        assertEquals(4, preview.matched.size)
        assertEquals(1, preview.unmatched.size)
        assertEquals(1, preview.duplicates.size)
        assertEquals(3, preview.invalid.size)

        // Matched: new vs existing photo detection
        val matchedById = preview.matched.associateBy { it.employee.employeeId }
        assertFalse(matchedById.getValue("237").hasExistingPhoto)
        assertTrue(matchedById.getValue("381").hasExistingPhoto)
        assertFalse(matchedById.getValue("EMP-10").hasExistingPhoto)
        assertTrue(matchedById.getValue("3003").hasExistingPhoto)

        assertEquals(2, preview.matchedNewCount)
        assertEquals(2, preview.matchedExistingCount)

        // Unmatched ID
        assertEquals("9999", preview.unmatched.first().parsedId)

        // Duplicate ID
        assertEquals("237", preview.duplicates.first().parsedId)
        assertEquals("237.png", preview.duplicates.first().file.displayName)

        // Invalid reasons
        assertTrue(preview.invalid.any { it.file.displayName == "468.gif" })
        assertTrue(preview.invalid.any { it.file.displayName == "1418.jpg" })
        assertTrue(preview.invalid.any { it.file.displayName == "../237.jpg" })
    }

    @Test
    fun staleMissingLocalFileWithoutRemoteUrlDoesNotBlockAsExistingPhoto() {
        val employees = listOf(
            employee("468", "Md. Parvez", photoPath = "/missing/path/468.jpg", remoteUrl = null)
        )
        val preview = BulkPhotoMatcher.classifySelection(
            files = listOf(SelectedPhotoFile("content://doc/10", "468.webp", "image/webp", 10_000)),
            employees = employees,
            fileExists = { false }
        )

        assertEquals(1, preview.matched.size)
        assertFalse(preview.matched.first().hasExistingPhoto)
        assertEquals(1, preview.matchedNewCount)
        assertEquals(0, preview.matchedExistingCount)
    }

    @Test
    fun acceptsExtensionlessFileWhenMimeTypeIsSupportedImage() {
        val employees = listOf(employee("1669", "Gohin Chakma"))
        val preview = BulkPhotoMatcher.classifySelection(
            files = listOf(SelectedPhotoFile("content://doc/11", "1669", "image/jpeg", 25_000)),
            employees = employees,
            fileExists = { false }
        )

        assertEquals(1, preview.matched.size)
        assertEquals("1669", preview.matched.first().parsedId)
    }

    @Test
    fun matchesHeicAndHeifExtensionsAndMimeTypes() {
        val employees = listOf(
            employee("237", "Anower Hossain"),
            employee("381", "Md.Jahid Hossen"),
            employee("468", "Md. Parvez")
        )
        val selection = listOf(
            SelectedPhotoFile("content://doc/12", "237.heic", "image/heic", 55_000),
            SelectedPhotoFile("content://doc/13", "381.HEIF", "image/heif", 60_000),
            SelectedPhotoFile("content://doc/14", "468", "image/heic", 48_000)
        )

        val preview = BulkPhotoMatcher.classifySelection(
            files = selection,
            employees = employees,
            fileExists = { false }
        )

        assertEquals(3, preview.matched.size)
        assertEquals(0, preview.invalid.size)
        assertEquals(listOf("237", "381", "468"), preview.matched.map { it.employee.employeeId })
    }
}
