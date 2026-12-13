package com.example.data.remote

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.Executors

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
        val q = SupabaseEmployeeMapper::jsonQuote
        return buildString {
            append('{')
            append("\"employee_id\":${q(record.employeeId)},")
            append("\"photo_url\":${q(record.photoUrl)},")
            append("\"storage_path\":${q(record.storagePath)},")
            append("\"photo_hash\":${q(record.photoHash)},")
            append("\"updated_at\":${record.updatedAt}")
            append('}')
        }
    }

    fun toStorageListRequestJson(prefix: String, limit: Int, offset: Int): String {
        val q = SupabaseEmployeeMapper::jsonQuote
        return "{\"prefix\":${q(prefix)},\"limit\":$limit,\"offset\":$offset}"
    }

    fun parseEmployeePhotosArray(jsonText: String): List<RemotePhotoRecord> {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty() || trimmed == "[]") return emptyList()
        @Suppress("UNCHECKED_CAST")
        val array = SimpleJsonReader(trimmed).parseValue() as? List<Any?> ?: return emptyList()
        val result = mutableListOf<RemotePhotoRecord>()
        for (entry in array) {
            @Suppress("UNCHECKED_CAST")
            val obj = entry as? Map<String, Any?> ?: continue
            val empId = (obj["employee_id"] as? String).orEmpty().trim()
            if (empId.isBlank()) continue
            result.add(
                RemotePhotoRecord(
                    employeeId = empId,
                    photoUrl = (obj["photo_url"] as? String).orEmpty().trim(),
                    storagePath = (obj["storage_path"] as? String).orEmpty().trim(),
                    photoHash = (obj["photo_hash"] as? String).orEmpty().trim(),
                    updatedAt = (obj["updated_at"] as? Number)?.toLong() ?: 0L
                )
            )
        }
        return result
    }

    /**
     * Parser for Supabase Storage object list responses.
     * Supports both root objects ("237.jpg", "4849.png") and nested folders ("employees/237/<hash>.jpg").
     */
    fun parseStorageListObjectNames(
        jsonText: String,
        prefix: String,
        urlBuilder: (String) -> String
    ): List<RemotePhotoRecord> {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty() || trimmed == "[]") return emptyList()
        @Suppress("UNCHECKED_CAST")
        val array = SimpleJsonReader(trimmed).parseValue() as? List<Any?> ?: return emptyList()
        val records = mutableListOf<RemotePhotoRecord>()
        val cleanPrefix = prefix.trim('/')

        for (entry in array) {
            @Suppress("UNCHECKED_CAST")
            val obj = entry as? Map<String, Any?> ?: continue
            val name = (obj["name"] as? String).orEmpty().trim()
            if (name.isBlank() || name == ".emptyFolderPlaceholder" || obj["id"] == null) continue
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext !in setOf("jpg", "jpeg", "png", "webp", "heic", "heif")) continue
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

    internal fun extractSubfolderNames(jsonText: String): List<String> {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty() || trimmed == "[]") return emptyList()
        @Suppress("UNCHECKED_CAST")
        val array = SimpleJsonReader(trimmed).parseValue() as? List<Any?> ?: return emptyList()
        val folders = mutableListOf<String>()
        for (entry in array) {
            @Suppress("UNCHECKED_CAST")
            val obj = entry as? Map<String, Any?> ?: continue
            val name = (obj["name"] as? String).orEmpty().trim()
            if (name.isNotBlank() && obj["id"] == null) {
                folders.add(name)
            }
        }
        return folders
    }

    internal fun rawObjectArrayCount(jsonText: String): Int {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty() || trimmed == "[]") return 0
        @Suppress("UNCHECKED_CAST")
        return (SimpleJsonReader(trimmed).parseValue() as? List<Any?>)?.size ?: 0
    }

    fun extractEmployeeIdFromStoragePath(storagePath: String): String? {
        val segments = storagePath.trim('/').split('/').filter { it.isNotBlank() }
        if (segments.size >= 2 && segments[0].equals("sections", ignoreCase = true)) {
            return null
        }
        if (segments.size >= 3 && segments[0].equals("employees", ignoreCase = true)) {
            return segments[1].trim().takeIf { it.isNotBlank() }
        }
        val fileName = segments.lastOrNull() ?: return null
        val dot = fileName.lastIndexOf('.')
        val base = (if (dot > 0) fileName.substring(0, dot) else fileName).trim()
        if (base.isBlank()) return null
        // Handle common prefixes like "emp_237", "id-237", "237_photo" -> numeric ID if present
        val numericMatch = Regex("^(?:emp[_-]?|id[_-]?)?(\\d+)(?:[_-].*)?$", RegexOption.IGNORE_CASE).matchEntire(base)
        return numericMatch?.groupValues?.get(1) ?: base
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

class HttpUrlConnectionSupabaseClient(
    private val accessTokenProvider: () -> String? = { null }
) : SupabasePhotoTransport {

    companion object {
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val READ_TIMEOUT_MS = 18_000
        private const val MAX_DOWNLOAD_BYTES = 10 * 1024 * 1024
        private const val LIST_PAGE_LIMIT = 1000
        private const val MAX_FOLDER_DEPTH = 3
        private const val MAX_FOLDERS_SCANNED = 300
        private const val STORAGE_LIST_CONCURRENCY = 4
    }

    override fun isConfigured(): Boolean = SupabaseConfig.isConfigured

    override fun checkStorageObjectExists(objectPath: String): Result<Boolean> = runCatching {
        requireConfigured()
        val encodedPath = encodeStoragePath(objectPath)
        val endpoint = "${SupabaseConfig.baseUrl}/storage/v1/object/info/${SupabaseConfig.effectiveBucket}/$encodedPath"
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
        val bucket = SupabaseConfig.effectiveBucket
        val endpoint = "${SupabaseConfig.baseUrl}/storage/v1/object/$bucket/$encodedPath"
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
            SupabaseConfig.buildPublicObjectUrl(objectPath, bucket)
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
            if (code !in 200..299) {
                val errBody = readErrorBody(conn)
                error("Supabase employee_photos upsert failed (HTTP $code): $errBody")
            }
        } finally {
            conn.disconnect()
        }
    }

    override fun deletePhotoReference(employeeId: String, storagePath: String?): Result<Unit> = runCatching {
        requireConfigured()
        if (!storagePath.isNullOrBlank()) {
            val encoded = encodeStoragePath(storagePath)
            val storageEndpoint = "${SupabaseConfig.baseUrl}/storage/v1/object/${SupabaseConfig.effectiveBucket}/$encoded"
            val sConn = openConnection(storageEndpoint, "DELETE")
            try {
                val code = sConn.responseCode
                if (code !in 200..299 && code != 404 && code != 400) {
                    error("Storage delete failed (HTTP $code): ${readErrorBody(sConn)}")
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
                error("Photo reference delete failed (HTTP $code): ${readErrorBody(dConn)}")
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
        var tableMissing = false
        try {
            val code = conn.responseCode
            if (code in 200..299) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val rows = SupabasePayloadMapper.parseEmployeePhotosArray(body)
                // An empty, successfully queried reference table is authoritative.
                // Do not crawl every Storage folder on every routine sync.
                return@runCatching rows
            } else if (code == 404) {
                tableMissing = true
            } else {
                error("Supabase photo query failed (HTTP $code): ${readErrorBody(conn)}")
            }
        } finally {
            conn.disconnect()
        }

        // If employee_photos table is missing or empty, inspect storage objects directly
        val storagePhotos = listAllStorageObjectsAcrossCandidateBuckets()
        if (tableMissing && storagePhotos.isEmpty()) {
            error("Table public.employee_photos not found (PGRST205) and no storage photos found.")
        }
        storagePhotos
    }

    fun listAllStorageObjectsAcrossCandidateBuckets(): List<RemotePhotoRecord> {
        val byEmpId = linkedMapOf<String, RemotePhotoRecord>()
        var anyBucketSucceeded = false
        var firstFailure: Throwable? = null

        for (bucketName in SupabaseConfig.candidateBuckets) {
            val attempt = runCatching { listBucketObjectsForBucket(bucketName) }
            if (attempt.isSuccess) {
                anyBucketSucceeded = true
                val objects = attempt.getOrThrow()
                objects.forEach { rec ->
                    val key = rec.employeeId.lowercase()
                    val existing = byEmpId[key]
                    // Prefer hashed canonical upload paths over root filenames if both exist
                    if (existing == null || (rec.photoHash.isNotBlank() && existing.photoHash.isBlank())) {
                        byEmpId[key] = rec
                    }
                }
                if (byEmpId.isNotEmpty() && bucketName == SupabaseConfig.DEFAULT_PHOTO_BUCKET) {
                    break
                }
            } else if (firstFailure == null) {
                firstFailure = attempt.exceptionOrNull()
            }
        }

        if (!anyBucketSucceeded && firstFailure != null) {
            throw firstFailure
        }
        return byEmpId.values.toList()
    }

    private fun listBucketObjectsForBucket(bucketName: String): List<RemotePhotoRecord> {
        val results = mutableListOf<RemotePhotoRecord>()
        val foldersEndpoint = "${SupabaseConfig.baseUrl}/storage/v1/object/list/$bucketName"
        val visited = mutableSetOf<String>()
        var frontier = listOf("" to 0)
        val pool = Executors.newFixedThreadPool(STORAGE_LIST_CONCURRENCY)

        try {
            while (frontier.isNotEmpty() && visited.size < MAX_FOLDERS_SCANNED) {
                val batch = frontier.filter { (prefix, _) -> visited.add(prefix) }
                if (batch.isEmpty()) break
                val nextFrontier = mutableListOf<Pair<String, Int>>()

                if (batch.size == 1) {
                    val (prefix, depth) = batch.first()
                    val (recs, subFolders) = scanSingleBucketFolder(foldersEndpoint, bucketName, prefix, depth)
                    results.addAll(recs)
                    subFolders.forEach { if (it.first !in visited) nextFrontier.add(it) }
                } else {
                    val futures = pool.invokeAll(
                        batch.map { (prefix, depth) ->
                            Callable { scanSingleBucketFolder(foldersEndpoint, bucketName, prefix, depth) }
                        }
                    )
                    futures.forEach { future ->
                        val (recs, subFolders) = future.get()
                        results.addAll(recs)
                        subFolders.forEach { if (it.first !in visited) nextFrontier.add(it) }
                    }
                }
                frontier = nextFrontier.take((MAX_FOLDERS_SCANNED - visited.size).coerceAtLeast(0))
            }
        } finally {
            pool.shutdownNow()
        }
        return results
    }

    private fun scanSingleBucketFolder(
        foldersEndpoint: String,
        bucketName: String,
        prefix: String,
        depth: Int
    ): Pair<List<RemotePhotoRecord>, List<Pair<String, Int>>> {
        val recs = mutableListOf<RemotePhotoRecord>()
        val subFolders = mutableListOf<Pair<String, Int>>()
        var offset = 0
        while (true) {
            val pageJson = listFolderRaw(foldersEndpoint, prefix, LIST_PAGE_LIMIT, offset)
            recs.addAll(
                SupabasePayloadMapper.parseStorageListObjectNames(pageJson, prefix) { path ->
                    SupabaseConfig.buildPublicObjectUrl(path, bucketName)
                }
            )
            if (depth < MAX_FOLDER_DEPTH) {
                SupabasePayloadMapper.extractSubfolderNames(pageJson).forEach { folderName ->
                    val nextPrefix = if (prefix.isEmpty()) folderName else "$prefix/$folderName"
                    subFolders.add(nextPrefix to (depth + 1))
                }
            }
            val itemCount = SupabasePayloadMapper.rawObjectArrayCount(pageJson)
            if (itemCount < LIST_PAGE_LIMIT) break
            offset += LIST_PAGE_LIMIT
        }
        return recs to subFolders
    }

    private fun listFolderRaw(endpoint: String, prefix: String, limit: Int, offset: Int): String {
        val bodyBytes = SupabasePayloadMapper.toStorageListRequestJson(prefix, limit, offset).toByteArray(Charsets.UTF_8)
        val conn = openConnection(endpoint, "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setFixedLengthStreamingMode(bodyBytes.size)
        }
        return try {
            conn.outputStream.use { it.write(bodyBytes) }
            val code = conn.responseCode
            if (code in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                val err = readErrorBody(conn)
                error("Storage bucket list failed (HTTP $code): ${err.ifBlank { "Check bucket existence & RLS SELECT policy on storage.objects" }}")
            }
        } finally {
            conn.disconnect()
        }
    }

    override fun downloadPhotoBytes(storagePath: String?, photoUrl: String?): Result<ByteArray> = runCatching {
        requireConfigured()
        val candidates = buildList {
            if (!storagePath.isNullOrBlank()) {
                val encoded = encodeStoragePath(storagePath)
                add("${SupabaseConfig.baseUrl}/storage/v1/object/${SupabaseConfig.effectiveBucket}/$encoded")
            }
            if (!photoUrl.isNullOrBlank() && photoUrl.startsWith("https://")) {
                add(photoUrl)
            }
        }.distinct()

        if (candidates.isEmpty()) {
            error("No valid HTTPS photo URL or storage path available.")
        }

        var lastError: Throwable? = null
        for (targetUrl in candidates) {
            val attempt = runCatching { downloadSingleUrl(targetUrl) }
            if (attempt.isSuccess) {
                return@runCatching attempt.getOrThrow()
            }
            lastError = attempt.exceptionOrNull()
        }
        throw lastError ?: IllegalStateException("Photo download failed")
    }

    private fun downloadSingleUrl(targetUrl: String): ByteArray {
        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            if (targetUrl.startsWith(SupabaseConfig.baseUrl)) {
                setRequestProperty("apikey", SupabaseConfig.anonKey)
                SupabaseConfig.resolveAuthorizationHeader(accessTokenProvider())?.let { auth ->
                    setRequestProperty("Authorization", auth)
                }
            }
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("Photo download failed (HTTP $code): ${readErrorBody(conn)}")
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
            useCaches = false
            setRequestProperty("Connection", "Keep-Alive")
            setRequestProperty("apikey", SupabaseConfig.anonKey)
            SupabaseConfig.resolveAuthorizationHeader(accessTokenProvider())?.let { auth ->
                setRequestProperty("Authorization", auth)
            }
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
            SupabaseConfig.configurationDiagnostic()
                ?: "Supabase is not configured. Set SUPABASE_URL and SUPABASE_ANON_KEY in Secrets."
        }
    }
}
