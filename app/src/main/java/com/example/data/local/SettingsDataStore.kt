package com.example.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.remote.OwnerSession
import com.example.ui.theme.ThemeMode
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sab_directory_prefs")

private object OwnerSessionCrypto {
    private const val KEY_ALIAS = "sab_owner_session_aes_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH_BYTES = 12
    private const val TAG_LENGTH_BITS = 128

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val payload = ByteBuffer.allocate(1 + cipher.iv.size + encrypted.size)
            .put(cipher.iv.size.toByte())
            .put(cipher.iv)
            .put(encrypted)
            .array()
        return Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    fun decrypt(encoded: String): String {
        val payload = Base64.decode(encoded, Base64.NO_WRAP)
        require(payload.size > 1 + IV_LENGTH_BYTES) { "Invalid encrypted owner session" }
        val buffer = ByteBuffer.wrap(payload)
        val ivLength = buffer.get().toInt() and 0xff
        require(ivLength == IV_LENGTH_BYTES && buffer.remaining() > ivLength) {
            "Invalid encrypted owner session"
        }
        val iv = ByteArray(ivLength).also(buffer::get)
        val encrypted = ByteArray(buffer.remaining()).also(buffer::get)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }
}

data class AppPreferences(
    val lastBackupTimestamp: Long = 0L,
    val lastCloudSyncTimestamp: Long = 0L,
    val backupReminderDays: Int = 7,
    val isManagementModeEnabled: Boolean = false,
    val hasSeededInitialRoster: Boolean = false,
    val hasVerifiedExcelSyncV2: Boolean = false,
    val hasCompletedInitialCloudPull: Boolean = false,
    val autoCloudSyncEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val ownerSession: OwnerSession? = null
)

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val LAST_BACKUP_TIMESTAMP = longPreferencesKey("last_backup_timestamp")
        val LAST_CLOUD_SYNC_TIMESTAMP = longPreferencesKey("last_cloud_sync_timestamp")
        val BACKUP_REMINDER_DAYS = intPreferencesKey("backup_reminder_days")
        val MANAGEMENT_MODE = booleanPreferencesKey("management_mode_enabled")
        val INITIAL_ROSTER_SEEDED = booleanPreferencesKey("initial_roster_seeded_v1")
        val VERIFIED_EXCEL_ROSTER_SYNC_V2_DONE = booleanPreferencesKey("verified_excel_roster_sync_v2_done")
        val INITIAL_CLOUD_PULL_DONE = booleanPreferencesKey("initial_cloud_pull_done_v1")
        val AUTO_CLOUD_SYNC_ENABLED = booleanPreferencesKey("auto_cloud_sync_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ENCRYPTED_OWNER_SESSION = stringPreferencesKey("owner_session_encrypted_v1")
        // Legacy plaintext keys are retained only for one-time, backward-compatible migration.
        val OWNER_ACCESS_TOKEN = stringPreferencesKey("owner_access_token")
        val OWNER_REFRESH_TOKEN = stringPreferencesKey("owner_refresh_token")
        val OWNER_EXPIRES_AT = longPreferencesKey("owner_expires_at")
        val OWNER_USER_ID = stringPreferencesKey("owner_user_id")
        val OWNER_EMAIL = stringPreferencesKey("owner_email")
    }

    private fun ownerSessionFrom(prefs: Preferences): OwnerSession? {
        val encrypted = prefs[Keys.ENCRYPTED_OWNER_SESSION]
        val sessionText = if (!encrypted.isNullOrBlank()) {
            runCatching { OwnerSessionCrypto.decrypt(encrypted) }.getOrNull()
        } else {
            null
        }
        if (sessionText != null) {
            val fields = sessionText.split("\\n", limit = 5)
            if (fields.size == 5 && fields[0].isNotBlank() && fields[1].isNotBlank()) {
                return OwnerSession(
                    accessToken = fields[0],
                    refreshToken = fields[1],
                    expiresAtEpochSec = fields[2].toLongOrNull() ?: 0L,
                    userId = fields[3],
                    email = fields[4]
                )
            }
            return null
        }
        // A corrupted encrypted value must never fall back to stale plaintext credentials.
        if (!encrypted.isNullOrBlank()) return null
        val accessToken = prefs[Keys.OWNER_ACCESS_TOKEN].orEmpty().trim()
        val refreshToken = prefs[Keys.OWNER_REFRESH_TOKEN].orEmpty().trim()
        return if (accessToken.isNotBlank() && refreshToken.isNotBlank()) {
            OwnerSession(
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtEpochSec = prefs[Keys.OWNER_EXPIRES_AT] ?: 0L,
                userId = prefs[Keys.OWNER_USER_ID].orEmpty().trim(),
                email = prefs[Keys.OWNER_EMAIL].orEmpty().trim()
            )
        } else null
    }

    private suspend fun migrateLegacyOwnerSession() {
        val snapshot = context.dataStore.data.first()
        if (!snapshot[Keys.ENCRYPTED_OWNER_SESSION].isNullOrBlank()) {
            // Remove any leftover plaintext after a previous interrupted migration.
            context.dataStore.edit { prefs -> removeLegacyKeys(prefs) }
            return
        }
        val legacySession = ownerSessionFrom(snapshot) ?: return
        val serialized = listOf(
            legacySession.accessToken,
            legacySession.refreshToken,
            legacySession.expiresAtEpochSec.toString(),
            legacySession.userId,
            legacySession.email
        ).joinToString("\\n")
        // If encryption fails, leave legacy values untouched so the user is not locked out.
        val encrypted = runCatching { OwnerSessionCrypto.encrypt(serialized) }.getOrNull() ?: return
        context.dataStore.edit { prefs ->
            if (prefs[Keys.ENCRYPTED_OWNER_SESSION].isNullOrBlank()) {
                prefs[Keys.ENCRYPTED_OWNER_SESSION] = encrypted
                removeLegacyKeys(prefs)
            }
        }
    }

    private fun removeLegacyKeys(prefs: androidx.datastore.preferences.core.MutablePreferences) {
        prefs.remove(Keys.OWNER_ACCESS_TOKEN)
        prefs.remove(Keys.OWNER_REFRESH_TOKEN)
        prefs.remove(Keys.OWNER_EXPIRES_AT)
        prefs.remove(Keys.OWNER_USER_ID)
        prefs.remove(Keys.OWNER_EMAIL)
    }

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data
        .onStart { migrateLegacyOwnerSession() }
        .map { prefs ->
            val session = ownerSessionFrom(prefs)
            AppPreferences(
                lastBackupTimestamp = prefs[Keys.LAST_BACKUP_TIMESTAMP] ?: 0L,
                lastCloudSyncTimestamp = prefs[Keys.LAST_CLOUD_SYNC_TIMESTAMP] ?: 0L,
                backupReminderDays = prefs[Keys.BACKUP_REMINDER_DAYS] ?: 7,
                isManagementModeEnabled = (prefs[Keys.MANAGEMENT_MODE] ?: false) && session != null,
                hasSeededInitialRoster = prefs[Keys.INITIAL_ROSTER_SEEDED] ?: false,
                hasVerifiedExcelSyncV2 = prefs[Keys.VERIFIED_EXCEL_ROSTER_SYNC_V2_DONE] ?: false,
                hasCompletedInitialCloudPull = prefs[Keys.INITIAL_CLOUD_PULL_DONE] ?: false,
                autoCloudSyncEnabled = prefs[Keys.AUTO_CLOUD_SYNC_ENABLED] ?: true,
                themeMode = ThemeMode.fromString(prefs[Keys.THEME_MODE]),
                ownerSession = session
            )
        }

    suspend fun setLastBackupTimestamp(timestamp: Long) {
        context.dataStore.edit { prefs -> prefs[Keys.LAST_BACKUP_TIMESTAMP] = timestamp }
    }

    suspend fun setLastCloudSyncTimestamp(timestamp: Long) {
        context.dataStore.edit { prefs -> prefs[Keys.LAST_CLOUD_SYNC_TIMESTAMP] = timestamp }
    }

    suspend fun setBackupReminderDays(days: Int) {
        context.dataStore.edit { prefs -> prefs[Keys.BACKUP_REMINDER_DAYS] = days }
    }

    suspend fun setManagementMode(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            val hasSession = ownerSessionFrom(prefs) != null
            prefs[Keys.MANAGEMENT_MODE] = enabled && hasSession
        }
    }

    suspend fun saveOwnerSession(session: OwnerSession, enableManagementMode: Boolean = true) {
        val serialized = listOf(
            session.accessToken,
            session.refreshToken,
            session.expiresAtEpochSec.toString(),
            session.userId,
            session.email
        ).joinToString("\\n")
        val encrypted = OwnerSessionCrypto.encrypt(serialized)
        context.dataStore.edit { prefs ->
            prefs[Keys.ENCRYPTED_OWNER_SESSION] = encrypted
            removeLegacyKeys(prefs)
            if (enableManagementMode) prefs[Keys.MANAGEMENT_MODE] = true
        }
    }

    suspend fun clearOwnerSession() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.ENCRYPTED_OWNER_SESSION)
            removeLegacyKeys(prefs)
            prefs[Keys.MANAGEMENT_MODE] = false
        }
    }

    suspend fun setInitialRosterSeeded(seeded: Boolean) {
        context.dataStore.edit { prefs -> prefs[Keys.INITIAL_ROSTER_SEEDED] = seeded }
    }

    suspend fun setVerifiedExcelSyncV2Done(done: Boolean) {
        context.dataStore.edit { prefs -> prefs[Keys.VERIFIED_EXCEL_ROSTER_SYNC_V2_DONE] = done }
    }

    suspend fun setInitialCloudPullDone(done: Boolean) {
        context.dataStore.edit { prefs -> prefs[Keys.INITIAL_CLOUD_PULL_DONE] = done }
    }

    suspend fun setAutoCloudSyncEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[Keys.AUTO_CLOUD_SYNC_ENABLED] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { prefs -> prefs[Keys.THEME_MODE] = mode.name }
    }
}
