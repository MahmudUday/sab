package com.example.data.repository

import com.example.data.model.EmployeeEntity
import com.example.data.model.StatusHistoryEntity
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ExtractedZipBackup(
    val payload: ParsedBackupPayload,
    val stagedPhotoFiles: Map<String, File> // archive entry name ("photos/...") -> staged File
)

object BackupZipArchive {

    private const val BACKUP_JSON_ENTRY = "backup.json"
    private const val MAX_JSON_BYTES = 20L * 1024L * 1024L
    private const val MAX_PHOTO_BYTES = 15L * 1024L * 1024L
    private const val MAX_TOTAL_EXPANDED_BYTES = 300L * 1024L * 1024L
    private const val MAX_PHOTO_ENTRIES = 1_000

    fun portablePhotoEntryName(employeeId: String, fileName: String): String {
        val safeId = employeeId.toByteArray(Charsets.UTF_8)
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        return "photos/$safeId-$fileName"
    }

    fun writeZipBackup(
        outputStream: OutputStream,
        employees: List<EmployeeEntity>,
        statusHistory: List<StatusHistoryEntity>
    ) {
        val jsonBytes = BackupSerializer.toJsonBackup(
            employees = employees,
            statusHistory = statusHistory,
            usePortablePhotoNames = true
        ).toByteArray(Charsets.UTF_8)
        require(jsonBytes.size.toLong() <= MAX_JSON_BYTES) {
            "Backup JSON exceeds maximum allowed size."
        }

        val photoEntries = employees.mapNotNull { emp ->
            val path = emp.photoPath ?: return@mapNotNull null
            val file = File(path)
            if (!file.exists() || !file.isFile) return@mapNotNull null
            portablePhotoEntryName(emp.employeeId, file.name) to file
        }.distinctBy { it.first }

        require(photoEntries.size <= MAX_PHOTO_ENTRIES) {
            "Backup contains too many photo files."
        }
        var expandedBytes = jsonBytes.size.toLong()
        photoEntries.forEach { (_, file) ->
            require(file.length() <= MAX_PHOTO_BYTES) {
                "Photo '${file.name}' exceeds maximum backup size."
            }
            expandedBytes += file.length()
            require(expandedBytes <= MAX_TOTAL_EXPANDED_BYTES) {
                "Backup exceeds maximum total expanded size."
            }
        }

        ZipOutputStream(outputStream.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(BACKUP_JSON_ENTRY))
            zip.write(jsonBytes)
            zip.closeEntry()

            photoEntries.forEach { (entryName, file) ->
                zip.putNextEntry(ZipEntry(entryName))
                FileInputStream(file).use { input ->
                    input.copyTo(zip)
                }
                zip.closeEntry()
            }
        }
    }

    fun readZipBackup(
        inputStream: InputStream,
        stagingPhotoDir: File
    ): ExtractedZipBackup {
        if (!stagingPhotoDir.exists()) {
            stagingPhotoDir.mkdirs()
        }
        val canonicalStagingRoot = stagingPhotoDir.canonicalPath + File.separator
        var jsonText: String? = null
        val stagedPhotos = mutableMapOf<String, File>()
        val seenEntries = mutableSetOf<String>()
        var totalExpandedBytes = 0L
        var photoEntryCount = 0

        ZipInputStream(inputStream.buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val entryName = entry.name.replace('\\', '/')
                if (!entry.isDirectory) {
                    if (!seenEntries.add(entryName)) {
                        throw IllegalArgumentException("Duplicate ZIP entry: $entryName")
                    }
                    when {
                        entryName == BACKUP_JSON_ENTRY -> {
                            val remaining = MAX_TOTAL_EXPANDED_BYTES - totalExpandedBytes
                            val json = readBoundedUtf8(zip, minOf(MAX_JSON_BYTES, remaining))
                            val bytes = json.toByteArray(Charsets.UTF_8).size.toLong()
                            totalExpandedBytes += bytes
                            jsonText = json
                        }
                        entryName.startsWith("photos/") -> {
                            val segments = entryName.split('/')
                            if (segments.size < 2 || segments.any { it.isBlank() || it == "." || it == ".." } ||
                                entryName.startsWith("/") || entryName.contains(':')
                            ) {
                                throw SecurityException("Invalid ZIP photo entry path: $entryName")
                            }
                            photoEntryCount++
                            if (photoEntryCount > MAX_PHOTO_ENTRIES) {
                                throw IllegalArgumentException("Backup contains too many photo files.")
                            }
                            val target = File(stagingPhotoDir, entryName)
                            if (!target.canonicalPath.startsWith(canonicalStagingRoot)) {
                                throw SecurityException("Invalid ZIP photo entry path: $entryName")
                            }
                            target.parentFile?.mkdirs()
                            val remaining = MAX_TOTAL_EXPANDED_BYTES - totalExpandedBytes
                            val written = writeBoundedFile(zip, target, minOf(MAX_PHOTO_BYTES, remaining))
                            totalExpandedBytes += written
                            stagedPhotos[entryName] = target
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val rawJson = jsonText
            ?: throw IllegalArgumentException("Invalid ZIP backup: missing '$BACKUP_JSON_ENTRY'.")
        val payload = BackupSerializer.parseJsonBackup(rawJson)
        return ExtractedZipBackup(
            payload = payload,
            stagedPhotoFiles = stagedPhotos
        )
    }

    private fun readBoundedUtf8(input: InputStream, maxBytes: Long): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Backup JSON exceeds maximum allowed size.")
            }
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun writeBoundedFile(input: InputStream, target: File, maxBytes: Long): Long {
        val buffer = ByteArray(8192)
        var total = 0L
        FileOutputStream(target).use { out ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw IllegalArgumentException("Photo entry '${target.name}' exceeds allowed backup size.")
                }
                out.write(buffer, 0, read)
            }
        }
        return total
    }
}
