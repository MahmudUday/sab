package com.example.data.local

import android.content.Context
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sab_directory_prefs")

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
        val OWNER_ACCESS_TOKEN = stringPreferencesKey("owner_access_token")
        val OWNER_REFRESH_TOKEN = stringPreferencesKey("owner_refresh_token")
        val OWNER_EXPIRES_AT = longPreferencesKey("owner_expires_at")
        val OWNER_USER_ID = stringPreferencesKey("owner_user_id")
        val OWNER_EMAIL = stringPreferencesKey("owner_email")
    }

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        val accessToken = prefs[Keys.OWNER_ACCESS_TOKEN].orEmpty().trim()
        val refreshToken = prefs[Keys.OWNER_REFRESH_TOKEN].orEmpty().trim()
        val session = if (accessToken.isNotBlank() && refreshToken.isNotBlank()) {
            OwnerSession(
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtEpochSec = prefs[Keys.OWNER_EXPIRES_AT] ?: 0L,
                userId = prefs[Keys.OWNER_USER_ID].orEmpty().trim(),
                email = prefs[Keys.OWNER_EMAIL].orEmpty().trim()
            )
        } else {
            null
        }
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
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_BACKUP_TIMESTAMP] = timestamp
        }
    }

    suspend fun setLastCloudSyncTimestamp(timestamp: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_CLOUD_SYNC_TIMESTAMP] = timestamp
        }
    }

    suspend fun setBackupReminderDays(days: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.BACKUP_REMINDER_DAYS] = days
        }
    }

    suspend fun setManagementMode(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            val hasSession = !prefs[Keys.OWNER_ACCESS_TOKEN].isNullOrBlank()
            prefs[Keys.MANAGEMENT_MODE] = enabled && hasSession
        }
    }

    suspend fun saveOwnerSession(session: OwnerSession, enableManagementMode: Boolean = true) {
        context.dataStore.edit { prefs ->
            prefs[Keys.OWNER_ACCESS_TOKEN] = session.accessToken
            prefs[Keys.OWNER_REFRESH_TOKEN] = session.refreshToken
            prefs[Keys.OWNER_EXPIRES_AT] = session.expiresAtEpochSec
            prefs[Keys.OWNER_USER_ID] = session.userId
            prefs[Keys.OWNER_EMAIL] = session.email
            if (enableManagementMode) {
                prefs[Keys.MANAGEMENT_MODE] = true
            }
        }
    }

    suspend fun clearOwnerSession() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.OWNER_ACCESS_TOKEN)
            prefs.remove(Keys.OWNER_REFRESH_TOKEN)
            prefs.remove(Keys.OWNER_EXPIRES_AT)
            prefs.remove(Keys.OWNER_USER_ID)
            prefs.remove(Keys.OWNER_EMAIL)
            prefs[Keys.MANAGEMENT_MODE] = false
        }
    }

    suspend fun setInitialRosterSeeded(seeded: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.INITIAL_ROSTER_SEEDED] = seeded
        }
    }

    suspend fun setVerifiedExcelSyncV2Done(done: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.VERIFIED_EXCEL_ROSTER_SYNC_V2_DONE] = done
        }
    }

    suspend fun setInitialCloudPullDone(done: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.INITIAL_CLOUD_PULL_DONE] = done
        }
    }

    suspend fun setAutoCloudSyncEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AUTO_CLOUD_SYNC_ENABLED] = enabled
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }
}
