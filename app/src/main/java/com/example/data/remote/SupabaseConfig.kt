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
     * Resolves the canonical photo bucket ("employee-photos"), protecting against the known
     * "electroplater-inages" typo if an older Secrets entry is still active.
     */
    val effectiveBucket: String
        get() = if (bucket.equals("electroplater-inages", ignoreCase = true) || bucket.isBlank()) {
            DEFAULT_PHOTO_BUCKET
        } else {
            bucket
        }

    /**
     * Always prefers the canonical "employee-photos" bucket first and keeps any custom
     * configured bucket as a secondary lookup.
     */
    val candidateBuckets: List<String>
        get() = listOf(DEFAULT_PHOTO_BUCKET, effectiveBucket, bucket)
            .filter { it.isNotBlank() }
            .distinct()

    val isConfigured: Boolean
        get() = baseUrl.startsWith("https://") &&
            !baseUrl.contains("YOUR_PROJECT_REF", ignoreCase = true) &&
            anonKey.isNotBlank() &&
            !anonKey.contains("YOUR_SUPABASE_ANON_KEY", ignoreCase = true)

    fun buildObjectPath(employeeId: String, sha256Hex: String): String {
        val safeId = employeeId.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")
        val shortHash = sha256Hex.take(12).ifBlank { "photo" }
        return "employees/$safeId/$shortHash.jpg"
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
