package com.example.data.remote

import com.example.BuildConfig

object SupabaseConfig {
    const val DEFAULT_PHOTO_BUCKET = "employee-photos"

    val baseUrl: String
        get() = BuildConfig.SUPABASE_URL.trim().trimEnd('/')

    val anonKey: String
        get() = BuildConfig.SUPABASE_ANON_KEY.trim()

    val bucket: String
        get() = BuildConfig.SUPABASE_STORAGE_BUCKET.trim().ifBlank { DEFAULT_PHOTO_BUCKET }

    /**
     * Single canonical Storage bucket used across all uploads, listings, and public URLs.
     * Automatically fixes any legacy/typo'd secret bucket names without requiring secret re-entry.
     */
    val effectiveBucket: String
        get() = DEFAULT_PHOTO_BUCKET

    val candidateBuckets: List<String>
        get() = listOf(DEFAULT_PHOTO_BUCKET)

    fun isPublishableKey(key: String = anonKey): Boolean =
        key.trim().startsWith("sb_publishable_")

    /**
     * Builds the Authorization Bearer token value for unauthenticated requests.
     * Supabase `sb_publishable_` keys are opaque project keys (not JWTs) and must ONLY
     * be passed in the `apikey` header; only an authenticated user's session JWT (or a
     * legacy JWT anon key) belongs in `Authorization: Bearer ...`.
     */
    fun resolveAuthorizationHeader(
        ownerAccessToken: String?,
        projectKey: String = anonKey
    ): String? {
        val sessionJwt = ownerAccessToken?.trim()?.takeIf { it.isNotBlank() }
        if (sessionJwt != null) {
            return "Bearer $sessionJwt"
        }
        val cleanKey = projectKey.trim()
        if (cleanKey.isNotBlank() && !isPublishableKey(cleanKey)) {
            return "Bearer $cleanKey"
        }
        return null
    }

    private fun isValidUrl(url: String): Boolean {
        if (!url.startsWith("https://")) return false
        val host = url.removePrefix("https://").substringBefore('/').trim()
        if (host.isEmpty() || !host.contains('.')) return false
        if (host.contains("YOUR_PROJECT_REF", ignoreCase = true) ||
            host.contains("MY_SUPABASE", ignoreCase = true) ||
            host.contains('<') || host.contains('>') ||
            host.any { it.isWhitespace() }
        ) {
            return false
        }
        return true
    }

    private fun isValidKey(key: String): Boolean {
        if (key.isBlank()) return false
        if (key.contains("YOUR_SUPABASE_ANON_KEY", ignoreCase = true) ||
            key.contains("MY_SUPABASE", ignoreCase = true) ||
            key.contains('<') || key.contains('>') ||
            key.any { it.isWhitespace() }
        ) {
            return false
        }
        return key.length >= 20
    }

    val isConfigured: Boolean
        get() = isValidUrl(baseUrl) && isValidKey(anonKey)

    fun configurationDiagnostic(): String? {
        if (isConfigured) return null
        val issues = buildList {
            if (!isValidUrl(baseUrl)) {
                add("SUPABASE_URL missing or placeholder")
            }
            if (!isValidKey(anonKey)) {
                add("SUPABASE_ANON_KEY missing or placeholder")
            }
        }
        return "Add ${issues.joinToString(" and ")} in the AI Studio Secrets panel (and GitHub Secrets if building via Actions), then rebuild the APK."
    }

    fun buildObjectPath(employeeId: String, sha256Hex: String): String {
        val safeId = employeeId.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")
        val shortHash = sha256Hex.take(12).ifBlank { "photo" }
        return "employees/$safeId/$shortHash.jpg"
    }

    fun buildSectionObjectPath(slotKey: String, sha256Hex: String): String {
        val safeKey = slotKey.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")
        val shortHash = sha256Hex.take(12).ifBlank { "photo" }
        return "sections/$safeKey/$shortHash.jpg"
    }

    fun buildPublicObjectUrl(
        objectPath: String,
        bucketName: String = DEFAULT_PHOTO_BUCKET
    ): String {
        val cleanPath = objectPath.trimStart('/')
        val cleanBucket = bucketName.trim().ifBlank { DEFAULT_PHOTO_BUCKET }
        return "$baseUrl/storage/v1/object/public/$cleanBucket/$cleanPath"
    }
}
