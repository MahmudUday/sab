package com.example.data.remote

import com.example.BuildConfig

object SupabaseConfig {
    val baseUrl: String
        get() = BuildConfig.SUPABASE_URL.trim().trimEnd('/')

    val anonKey: String
        get() = BuildConfig.SUPABASE_ANON_KEY.trim()

    val bucket: String
        get() = BuildConfig.SUPABASE_STORAGE_BUCKET.trim().ifBlank { "employee-photos" }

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

    fun buildPublicObjectUrl(objectPath: String): String {
        val cleanPath = objectPath.trimStart('/')
        return "$baseUrl/storage/v1/object/public/$bucket/$cleanPath"
    }
}
