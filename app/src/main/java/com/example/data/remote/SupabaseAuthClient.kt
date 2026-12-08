package com.example.data.remote

import java.net.HttpURLConnection
import java.net.URL

data class OwnerSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSec: Long,
    val userId: String,
    val email: String
) {
    fun isExpiredOrNearExpiry(nowEpochSec: Long = System.currentTimeMillis() / 1000L): Boolean =
        expiresAtEpochSec > 0L && (expiresAtEpochSec - nowEpochSec) <= 90L
}

sealed interface OwnerAuthResult {
    data class Success(val session: OwnerSession) : OwnerAuthResult
    data class Error(
        val message: String,
        val isInvalidCredentials: Boolean = false,
        val isNotOwner: Boolean = false,
        val isSchemaMissing: Boolean = false,
        val isNetworkError: Boolean = false
    ) : OwnerAuthResult
}

interface SupabaseAuthTransport {
    fun signInWithPassword(email: String, password: String): OwnerAuthResult
    fun refreshSession(refreshToken: String): OwnerAuthResult
    fun verifyIsOwner(accessToken: String): Result<Boolean>
    fun claimFirstOwnerIfEmpty(accessToken: String): Result<Boolean>
    fun signOut(accessToken: String)
}

object SupabaseAuthJsonMapper {

    fun toPasswordGrantJson(email: String, password: String): String {
        val q = SupabaseEmployeeMapper::jsonQuote
        return "{\"email\":${q(email.trim())},\"password\":${q(password)}}"
    }

    fun toRefreshGrantJson(refreshToken: String): String {
        val q = SupabaseEmployeeMapper::jsonQuote
        return "{\"refresh_token\":${q(refreshToken.trim())}}"
    }

    fun parseSession(jsonText: String, fallbackEmail: String = "", nowEpochSec: Long = System.currentTimeMillis() / 1000L): OwnerSession? {
        return runCatching {
            @Suppress("UNCHECKED_CAST")
            val root = SimpleJsonReader(jsonText.trim()).parseValue() as? Map<String, Any?> ?: return@runCatching null
            val accessToken = (root["access_token"] as? String).orEmpty().trim()
            val refreshToken = (root["refresh_token"] as? String).orEmpty().trim()
            if (accessToken.isBlank() || refreshToken.isBlank()) return@runCatching null

            val expiresIn = (root["expires_in"] as? Number)?.toLong() ?: 3600L
            val expiresAtRaw = (root["expires_at"] as? Number)?.toLong()
            val expiresAt = expiresAtRaw ?: (nowEpochSec + expiresIn)

            @Suppress("UNCHECKED_CAST")
            val userObj = root["user"] as? Map<String, Any?>
            val userId = (userObj?.get("id") as? String).orEmpty().trim()
            val userEmail = (userObj?.get("email") as? String).orEmpty().trim().ifBlank { fallbackEmail.trim() }

            OwnerSession(
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtEpochSec = expiresAt,
                userId = userId,
                email = userEmail
            )
        }.getOrNull()
    }

    fun parseAuthErrorMessage(jsonText: String, httpCode: Int): String {
        val parsed: Pair<String, String>? = runCatching {
            @Suppress("UNCHECKED_CAST")
            val map = SimpleJsonReader(jsonText.trim()).parseValue() as? Map<String, Any?> ?: return@runCatching null
            val code = (map["error_code"] as? String).orEmpty()
            val msg = (map["msg"] as? String)
                ?: (map["message"] as? String)
                ?: (map["error_description"] as? String)
                ?: (map["error"] as? String)
                ?: ""
            code to msg
        }.getOrNull()

        val code = parsed?.first.orEmpty()
        val msg = parsed?.second.orEmpty()

        return when {
            code.equals("invalid_credentials", ignoreCase = true) ||
                msg.contains("Invalid login credentials", ignoreCase = true) ->
                "Invalid email or password."
            code.equals("email_not_confirmed", ignoreCase = true) ||
                msg.contains("Email not confirmed", ignoreCase = true) ->
                "Owner email is not confirmed yet in Supabase Dashboard -> Authentication -> Users."
            msg.isNotBlank() -> msg
            else -> "Authentication failed (HTTP $httpCode)."
        }
    }

    fun parseBooleanRpcResponse(jsonText: String): Boolean? {
        return when (jsonText.trim().lowercase()) {
            "true" -> true
            "false" -> false
            else -> null
        }
    }
}

class HttpUrlConnectionSupabaseAuthClient : SupabaseAuthTransport {

    companion object {
        private const val CONNECT_TIMEOUT_MS = 12_000
        private const val READ_TIMEOUT_MS = 20_000
    }

    override fun signInWithPassword(email: String, password: String): OwnerAuthResult {
        if (!SupabaseConfig.isConfigured) {
            return OwnerAuthResult.Error(
                SupabaseConfig.configurationDiagnostic() ?: "Supabase credentials are missing."
            )
        }
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || password.isEmpty()) {
            return OwnerAuthResult.Error("Enter both owner email and password.", isInvalidCredentials = true)
        }

        val endpoint = "${SupabaseConfig.baseUrl}/auth/v1/token?grant_type=password"
        val payload = SupabaseAuthJsonMapper.toPasswordGrantJson(cleanEmail, password).toByteArray(Charsets.UTF_8)

        val session = try {
            val conn = openAuthConnection(endpoint, "POST", accessToken = null).apply {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setFixedLengthStreamingMode(payload.size)
            }
            try {
                conn.outputStream.use { it.write(payload) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val errBody = readErrorBody(conn)
                    val friendly = SupabaseAuthJsonMapper.parseAuthErrorMessage(errBody, code)
                    return OwnerAuthResult.Error(
                        message = friendly,
                        isInvalidCredentials = code == 400 || code == 401
                    )
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                SupabaseAuthJsonMapper.parseSession(body, fallbackEmail = cleanEmail)
                    ?: return OwnerAuthResult.Error("Invalid session response from Supabase Auth.")
            } finally {
                conn.disconnect()
            }
        } catch (t: Throwable) {
            return OwnerAuthResult.Error(
                message = "Could not connect to Supabase Auth: ${t.message ?: "Network error"}",
                isNetworkError = true
            )
        }

        val isOwnerRes = verifyIsOwner(session.accessToken)
        if (isOwnerRes.isFailure) {
            val msg = isOwnerRes.exceptionOrNull()?.message.orEmpty()
            val schemaMissing = msg.contains("PGRST202") || msg.contains("PGRST205") || msg.contains("404")
            signOut(session.accessToken)
            return OwnerAuthResult.Error(
                message = if (schemaMissing) {
                    "Database security setup is not initialized yet. Run supabase/schema.sql in Supabase Dashboard -> SQL Editor first."
                } else {
                    "Could not verify owner role: $msg"
                },
                isSchemaMissing = schemaMissing
            )
        }

        if (isOwnerRes.getOrThrow()) {
            return OwnerAuthResult.Success(session)
        }

        // First-time bootstrap if app_owners table is still empty
        val claimed = claimFirstOwnerIfEmpty(session.accessToken).getOrDefault(false)
        if (claimed) {
            return OwnerAuthResult.Success(session)
        }

        signOut(session.accessToken)
        return OwnerAuthResult.Error(
            message = "This account is not the authorized directory owner.",
            isNotOwner = true
        )
    }

    override fun refreshSession(refreshToken: String): OwnerAuthResult {
        if (!SupabaseConfig.isConfigured) {
            return OwnerAuthResult.Error("Supabase credentials are missing.")
        }
        val cleanRefresh = refreshToken.trim()
        if (cleanRefresh.isBlank()) {
            return OwnerAuthResult.Error("Session expired. Sign in again.", isInvalidCredentials = true)
        }

        val endpoint = "${SupabaseConfig.baseUrl}/auth/v1/token?grant_type=refresh_token"
        val payload = SupabaseAuthJsonMapper.toRefreshGrantJson(cleanRefresh).toByteArray(Charsets.UTF_8)

        return try {
            val conn = openAuthConnection(endpoint, "POST", accessToken = null).apply {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setFixedLengthStreamingMode(payload.size)
            }
            val session = try {
                conn.outputStream.use { it.write(payload) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val errBody = readErrorBody(conn)
                    return OwnerAuthResult.Error(
                        message = SupabaseAuthJsonMapper.parseAuthErrorMessage(errBody, code),
                        isInvalidCredentials = code == 400 || code == 401
                    )
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                SupabaseAuthJsonMapper.parseSession(body)
                    ?: return OwnerAuthResult.Error("Invalid refresh response from Supabase Auth.")
            } finally {
                conn.disconnect()
            }

            val isOwner = verifyIsOwner(session.accessToken).getOrDefault(false)
            if (!isOwner) {
                OwnerAuthResult.Error("Owner access revoked for this account.", isNotOwner = true)
            } else {
                OwnerAuthResult.Success(session)
            }
        } catch (t: Throwable) {
            OwnerAuthResult.Error(
                message = "Session refresh failed: ${t.message ?: "Network error"}",
                isNetworkError = true
            )
        }
    }

    override fun verifyIsOwner(accessToken: String): Result<Boolean> = callBooleanRpc(
        rpcName = "is_directory_owner",
        accessToken = accessToken
    )

    override fun claimFirstOwnerIfEmpty(accessToken: String): Result<Boolean> = callBooleanRpc(
        rpcName = "claim_first_owner",
        accessToken = accessToken
    )

    override fun signOut(accessToken: String) {
        if (!SupabaseConfig.isConfigured || accessToken.isBlank()) return
        runCatching {
            val endpoint = "${SupabaseConfig.baseUrl}/auth/v1/logout"
            val conn = openAuthConnection(endpoint, "POST", accessToken = accessToken)
            try {
                conn.responseCode
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun callBooleanRpc(rpcName: String, accessToken: String): Result<Boolean> = runCatching {
        val endpoint = "${SupabaseConfig.baseUrl}/rest/v1/rpc/$rpcName"
        val conn = openAuthConnection(endpoint, "POST", accessToken = accessToken).apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            val body = "{}".toByteArray(Charsets.UTF_8)
            setFixedLengthStreamingMode(body.size)
            outputStream.use { it.write(body) }
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = readErrorBody(conn)
                error("RPC $rpcName failed (HTTP $code): $errBody")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            SupabaseAuthJsonMapper.parseBooleanRpcResponse(body)
                ?: error("Unexpected RPC $rpcName response: $body")
        } finally {
            conn.disconnect()
        }
    }

    private fun openAuthConnection(
        urlStr: String,
        method: String,
        accessToken: String?
    ): HttpURLConnection {
        val url = URL(urlStr)
        require(url.protocol.equals("https", ignoreCase = true)) {
            "Supabase URL must use HTTPS."
        }
        return (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("apikey", SupabaseConfig.anonKey)
            SupabaseConfig.resolveAuthorizationHeader(accessToken)?.let { auth ->
                setRequestProperty("Authorization", auth)
            }
        }
    }

    private fun readErrorBody(conn: HttpURLConnection): String {
        return runCatching {
            conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText().take(240) }.orEmpty()
        }.getOrDefault("")
    }
}
