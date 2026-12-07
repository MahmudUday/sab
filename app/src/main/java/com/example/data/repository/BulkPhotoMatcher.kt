package com.example.data.repository

import com.example.data.model.EmployeeEntity
import java.io.File
import java.util.Locale

data class SelectedPhotoFile(
    val uriString: String,
    val displayName: String,
    val mimeType: String?,
    val sizeBytes: Long
)

data class MatchedPhotoCandidate(
    val file: SelectedPhotoFile,
    val employee: EmployeeEntity,
    val parsedId: String,
    val hasExistingPhoto: Boolean
)

data class UnmatchedPhotoItem(
    val file: SelectedPhotoFile,
    val parsedId: String,
    val reason: String
)

data class DuplicatePhotoItem(
    val file: SelectedPhotoFile,
    val parsedId: String,
    val reason: String
)

data class InvalidPhotoItem(
    val file: SelectedPhotoFile,
    val reason: String
)

data class BulkPhotoPreview(
    val matched: List<MatchedPhotoCandidate>,
    val unmatched: List<UnmatchedPhotoItem>,
    val duplicates: List<DuplicatePhotoItem>,
    val invalid: List<InvalidPhotoItem>
) {
    val totalSelected: Int
        get() = matched.size + unmatched.size + duplicates.size + invalid.size

    val matchedNewCount: Int
        get() = matched.count { !it.hasExistingPhoto }

    val matchedExistingCount: Int
        get() = matched.count { it.hasExistingPhoto }
}

object BulkPhotoMatcher {

    val SUPPORTED_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "heic", "heif")
    val SUPPORTED_MIME_TYPES = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp",
        "image/heic",
        "image/heif",
        "image/heic-sequence",
        "image/heif-sequence"
    )
    private val invalidStemChars = Regex("[\\r\\n\\t/\\\\]")

    fun classifySelection(
        files: List<SelectedPhotoFile>,
        employees: List<EmployeeEntity>,
        fileExists: (String) -> Boolean = { path -> File(path).exists() }
    ): BulkPhotoPreview {
        val employeeByKey = employees.associateBy { it.employeeId.trim().lowercase(Locale.ROOT) }
        val seenIdKeys = mutableMapOf<String, String>() // normalizedId -> first filename

        val matched = mutableListOf<MatchedPhotoCandidate>()
        val unmatched = mutableListOf<UnmatchedPhotoItem>()
        val duplicates = mutableListOf<DuplicatePhotoItem>()
        val invalid = mutableListOf<InvalidPhotoItem>()

        for (file in files) {
            val rawName = file.displayName.trim()
            if (rawName.isEmpty()) {
                invalid.add(InvalidPhotoItem(file, "Missing filename"))
                continue
            }

            if (file.sizeBytes == 0L) {
                invalid.add(InvalidPhotoItem(file, "Empty file (0 bytes)"))
                continue
            }

            val validationResult = validateAndExtractId(rawName, file.mimeType)
            if (validationResult.error != null || validationResult.stem == null) {
                invalid.add(InvalidPhotoItem(file, validationResult.error ?: "Invalid image filename"))
                continue
            }

            val stem = validationResult.stem
            val normalizedKey = stem.lowercase(Locale.ROOT)
            val existingWinner = seenIdKeys[normalizedKey]
            if (existingWinner != null) {
                duplicates.add(
                    DuplicatePhotoItem(
                        file = file,
                        parsedId = stem,
                        reason = "Duplicate for ID '$stem' (already matched '$existingWinner')"
                    )
                )
                continue
            }
            seenIdKeys[normalizedKey] = rawName

            val employee = employeeByKey[normalizedKey]
            if (employee == null) {
                unmatched.add(
                    UnmatchedPhotoItem(
                        file = file,
                        parsedId = stem,
                        reason = "No employee record found for ID '$stem'"
                    )
                )
                continue
            }

            val hasLocal = !employee.photoPath.isNullOrBlank() && fileExists(employee.photoPath)
            val hasRemote = !employee.remotePhotoUrl.isNullOrBlank()
            matched.add(
                MatchedPhotoCandidate(
                    file = file,
                    employee = employee,
                    parsedId = stem,
                    hasExistingPhoto = hasLocal || hasRemote
                )
            )
        }

        return BulkPhotoPreview(
            matched = matched,
            unmatched = unmatched,
            duplicates = duplicates,
            invalid = invalid
        )
    }

    private data class StemValidation(val stem: String?, val error: String?)

    private fun validateAndExtractId(fileName: String, mimeType: String?): StemValidation {
        val lastDot = fileName.lastIndexOf('.')
        val ext = if (lastDot in 1 until fileName.length - 1) {
            fileName.substring(lastDot + 1).lowercase(Locale.ROOT)
        } else {
            ""
        }

        val mimeLower = mimeType?.trim()?.lowercase(Locale.ROOT)
        if (ext.isNotEmpty()) {
            if (ext !in SUPPORTED_EXTENSIONS) {
                return StemValidation(null, "Unsupported '.$ext' file (JPG, JPEG, PNG, WEBP, HEIC, HEIF only)")
            }
        } else if (mimeLower == null || mimeLower !in SUPPORTED_MIME_TYPES) {
            return StemValidation(null, "Missing or unsupported image extension")
        }

        val stem = if (lastDot > 0) fileName.substring(0, lastDot).trim() else fileName.trim()
        if (stem.isEmpty()) {
            return StemValidation(null, "Filename does not contain an Employee ID")
        }
        if (stem.length > 32 || stem.contains("..") || invalidStemChars.containsMatchIn(stem)) {
            return StemValidation(null, "Filename '$stem' is not a valid Employee ID")
        }
        return StemValidation(stem, null)
    }
}
