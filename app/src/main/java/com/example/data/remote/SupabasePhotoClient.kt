package com.example.data.remote

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class RemotePhotoRecord(
    val employeeId: String,
    val photoUrl: String,
    val storagePath: String,
    val photoHash: String,
    val updatedAt: Long
)

interface SupabasePhotoTransport {
    fun isConfigured(): Boolean
    fun checkStorageObjectExists(objectPath: String): Result<Boolean>
    fun uploadPhoto(objectPath: String, jpegBytes: ByteArray): Result<String>
    fun upsertPhotoReference(record: RemotePhotoRecord): Result<Unit>
    fun deletePhotoReference(employeeId: String, storagePath: String?): Result<Unit>
    fun fetchRemotePhotoReferences(): Result<List<RemotePhotoRecord>>
    fun downloadPhotoBytes(storagePath: String?, photoUrl: String?): Result<ByteArray>
}

object SupabasePayloadMapper {

    fun toUpsertJson(record: RemotePhotoRecord): String {
        return JSONObject().apply {
            put("employee_id", record.employeeId)
            put("photo_url", record.photoUrl)
            put("storage_path", record.storagePath)
            put("photo_hash", record.photoHash)
            put("updated_at", record.updatedAt)
        }.toString()
    }

    fun parseEmployeePhotosArray(jsonText: String): List<RemotePhotoRecord> {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty() || trimmed == "[]") return emptyList()
        val array = JSONArray(trimmed)
        val result = mutableListOf<RemotePhotoRecord>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val empId = obj.optString("employee_id").trim()
            if (empId.isBlank()) continue
            result.add(
                RemotePhotoRecord(
                    employeeId = empId,
                    photoUrl = obj.optString("photo_url").trim(),
                    storagePath = obj.optString("storage_path").trim(),
                    photoHash = obj.optString("photo_hash").trim(),
                    updatedAt = obj.optLong("updated_at", 0L)
                )
            )
        }
        return result
    }

    /**
     * Fallback parser for Supabase Storage list responses when PostgREST table is unavailable.
     * Supports "employees/<id>/<hash>.jpg" or "<id>.jpg".
     */
    fun parseStorageListObjectNames(
        jsonText: String,
        prefix: String,
        urlBuilder: (String) -> String
    ): List<RemotePhotoRecord> {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty() || trimmed == "[]") return emptyList()
        val array = JSONArray(trimmed)
        val records = mutableListOf<RemotePhotoRecord>()
        val cleanPrefix = prefix.trim('/')

        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            if (name.isBlank() || obj.isNull("id")) continue
            val fullPath = if (cleanPrefix.isEmpty()) name else "$cleanPrefix/$name"
            val empId = extractEmployeeIdFromStoragePath(fullPath) ?: continue
            val fileHashHint = extractHashHintFromFileName(name)
            records.add(
                RemotePhotoRecord(
                    employeeId = empId,
                    photoUrl = urlBuilder(fullPath),
                    storagePath = fullPath,
                    photoHash = fileHashHint,
                    updatedAt = 0L
                )
            )
        }
        return records
    }

    fun extractEmployeeIdFromStoragePath(storagePath: String): String? {
        val segments = storagePath.trim('/').split('/').filter { it.isNotBlank() }
        if (segments.size >= 3 && segments[0] == "employees") {
            return segments[1]
        }
        val fileName = segments.lastOrNull() ?: return null
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) fileName.substring(0, dot).trim().takeIf { it.isNotBlank() } else null
    }

    private fun extractHashHintFromFileName(fileName: String): String {
        val base = fileName.substringBeforeLast('.')
        return if (base.length >= 12 && base.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            base.lowercase()
        } else {
            ""
        }
    }
}

class HttpUrlConnectionSupabaseClient : SupabasePhotoTransport {

    companion object {
        private const val CONNECT_TIMEOUT_MS = 12_000
        private const val READ_TIMEOUT_MS = 20_000
        private const val MAX_DOWNLOAD_BYTES = 10 * 1024 * 1024
    }

    override fun isConfigured(): Boolean = SupabaseConfig.isConfigured

    override fun checkStorageObjectExists(objectPath: String): Result<Boolean> = runCatching {
        requireConfigured()
        val encodedPath = encodeStoragePath(objectPath)
        val endpoint = "${SupabaseConfig.baseUrl}/storage/v1/object/info/${SupabaseConfig.bucket}/$encodedPath"
        val conn = openConnection(endpoint, "HEAD")
        try {
            val code = conn.responseCode
            when (code) {
                in 200..299 -> true
                404 -> false
                400 -> false // Supabase returns 400 with "not_found" on missing storage info
                else -> error("Storage check HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    override fun uploadPhoto(objectPath: String, jpegBytes: ByteArray): Result<String> = runCatching {
        requireConfigured()
        val encodedPath = encodeStoragePath(objectPath)
        val endpoint = "${SupabaseConfig.baseUrl}/storage/v1/object/${SupabaseConfig.bucket}/$encodedPath"
        val conn = openConnection(endpoint, "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "image/jpeg")
            setRequestProperty("x-upsert", "true")
            setRequestProperty("Cache-Control", "public, max-age=31536000, immutable")
            setFixedLengthStreamingMode(jpegBytes.size)
        }
        try {
            conn.outputStream.use { out ->
                out.write(jpegBytes)
                out.flush()
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = readErrorBody(conn)
                error("Supabase Storage upload failed (HTTP $code): $errBody")
            }
            SupabaseConfig.buildPublicObjectUrl(objectPath)
        } finally {
            conn.disconnect()
        }
    }

    override fun upsertPhotoReference(record: RemotePhotoRecord): Result<Unit> = runCatching {
        requireConfigured()
        val endpoint = "${SupabaseConfig.baseUrl}/rest/v1/employee_photos?on_conflict=employee_id"
        val payload = SupabasePayloadMapper.toUpsertJson(record).toByteArray(Charsets.UTF_8)
        val conn = openConnection(endpoint, "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Prefer", "resolution=merge-duplicates,return=minimal")
            setFixedLengthStreamingMode(payload.size)
        }
        try {
            conn.outputStream.use { out ->
                out.write(payload)
                out.flush()
            }
            val code = conn.responseCode
            // If optional employee_photos table hasn't been created yet (404), keep Storage upload valid
            if (code == 404) return@runCatching
            if (code !in 200..299) {
                val errBody = readErrorBody(conn)
                error("Supabase photo reference upsert failed (HTTP $code): $errBody")
            }
        } finally {
            conn.disconnect()
        }
    }

    override fun deletePhotoReference(employeeId: String, storagePath: String?): Result<Unit> = runCatching {
        requireConfigured()
        if (!storagePath.isNullOrBlank()) {
            val encoded = encodeStoragePath(storagePath)
            val storageEndpoint = "${SupabaseConfig.baseUrl}/storage/v1/object/${SupabaseConfig.bucket}/$encoded"
            val sConn = openConnection(storageEndpoint, "DELETE")
            try {
                val code = sConn.responseCode
                if (code !in 200..299 && code != 404 && code != 400) {
                    error("Storage delete failed (HTTP $code)")
                }
            } finally {
                sConn.disconnect()
            }
        }
        val encodedId = URLEncoder.encode(employeeId, Charsets.UTF_8.name())
        val dbEndpoint = "${SupabaseConfig.baseUrl}/rest/v1/employee_photos?employee_id=eq.$encodedId"
        val dConn = openConnection(dbEndpoint, "DELETE")
        try {
            val code = dConn.responseCode
            if (code !in 200..299 && code != 404) {
                error("Reference delete failed (HTTP $code)")
            }
        } finally {
            dConn.disconnect()
        }
    }

    override fun fetchRemotePhotoReferences(): Result<List<RemotePhotoRecord>> = runCatching {
        requireConfigured()
        val endpoint = "${SupabaseConfig.baseUrl}/rest/v1/employee_photos?select=employee_id,photo_url,storage_path,photo_hash,updated_at&limit=2000"
        val conn = openConnection(endpoint, "GET").apply {
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            if (code in 200..299) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                return@runCatching SupabasePayloadMapper.parseEmployeePhotosArray(body)
            }
            if (code != 404) {
                error("Supabase photo query failed (HTTP $code): ${readErrorBody(conn)}")
            }
        } finally {
            conn.disconnect()
        }

        // Fallback: list bucket folders if employee_photos table does not exist
        listBucketFallback()
    }

    private fun listBucketFallback(): List<RemotePhotoRecord> {
        val results = mutableListOf<RemotePhotoRecord>()
        val foldersEndpoint = "${SupabaseConfig.baseUrl}/storage/v1/object/list/${SupabaseConfig.bucket}"
        val rootFoldersJson = listFolderRaw(foldersEndpoint, "employees")
        val folders = runCatching { JSONArray(rootFoldersJson) }.getOrNull() ?: return emptyList()
        for (i in 0 until folders.length()) {
            val folderObj = folders.optJSONObject(i) ?: continue
            val empFolder = folderObj.optString("name").trim()
            if (empFolder.isBlank()) continue
            if (folderObj.isNull("id")) {
                val prefix = "employees/$empFolder"
                val filesJson = listFolderRaw(foldersEndpoint, prefix)
                results.addAll(
                    SupabasePayloadMapper.parseStorageListObjectNames(filesJson, prefix) { path ->
                        SupabaseConfig.buildPublicObjectUrl(path)
                    }
                )
            }
        }
        return results
    }

    private fun listFolderRaw(endpoint: String, prefix: String): String {
        val bodyBytes = JSONObject().apply {
            put("prefix", prefix)
            put("limit", 1000)
        }.toString().toByteArray(Charsets.UTF_8)
        val conn = openConnection(endpoint, "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setFixedLengthStreamingMode(bodyBytes.size)
        }
        return try {
            conn.outputStream.use { it.write(bodyBytes) }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                "[]"
            }
        } finally {
            conn.disconnect()
        }
    }

    override fun downloadPhotoBytes(storagePath: String?, photoUrl: String?): Result<ByteArray> = runCatching {
        requireConfigured()
        val targetUrl = when {
            !storagePath.isNullOrBlank() -> {
                val encoded = encodeStoragePath(storagePath)
                "${SupabaseConfig.baseUrl}/storage/v1/object/${SupabaseConfig.bucket}/$encoded"
            }
            !photoUrl.isNullOrBlank() && photoUrl.startsWith("https://") -> photoUrl
            else -> error("No valid HTTPS photo URL or storage path available.")
        }

        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            if (targetUrl.startsWith(SupabaseConfig.baseUrl)) {
                setRequestProperty("apikey", SupabaseConfig.anonKey)
                setRequestProperty("Authorization", "Bearer ${SupabaseConfig.anonKey}")
            }
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("Photo download failed (HTTP $code)")
            }
            readBoundedBytes(conn.inputStream, MAX_DOWNLOAD_BYTES)
        } finally {
            conn.disconnect()
        }
    }

    private fun openConnection(urlStr: String, method: String): HttpURLConnection {
        val url = URL(urlStr)
        require(url.protocol.equals("https", ignoreCase = true)) {
            "Supabase URL must use HTTPS."
        }
        return (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("apikey", SupabaseConfig.anonKey)
            setRequestProperty("Authorization", "Bearer ${SupabaseConfig.anonKey}")
        }
    }

    private fun encodeStoragePath(objectPath: String): String {
        return objectPath.trimStart('/')
            .split('/')
            .filter { it.isNotBlank() }
            .joinToString("/") { segment ->
                URLEncoder.encode(segment, Charsets.UTF_8.name()).replace("+", "%20")
            }
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                error("Downloaded image exceeds maximum allowed size.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun readErrorBody(conn: HttpURLConnection): String {
        return runCatching {
            conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText().take(200) }.orEmpty()
        }.getOrDefault("")
    }

    private fun requireConfigured() {
        check(SupabaseConfig.isConfigured) {
            "Supabase is not configured. Set SUPABASE_URL and SUPABASE_ANON_KEY in Secrets."
        }
    }
}
