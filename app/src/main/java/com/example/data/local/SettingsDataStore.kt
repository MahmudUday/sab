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
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sab_directory_prefs")

data class AppPreferences(
    val lastBackupTimestamp: Long = 0L,
    val backupReminderDays: Int = 7,
    val isManagementModeEnabled: Boolean = false,
    val hasSeededInitialRoster: Boolean = false,
    val hasVerifiedExcelSyncV2: Boolean = false,
    val hasCompletedInitialCloudPull: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK
)

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val LAST_BACKUP_TIMESTAMP = longPreferencesKey("last_backup_timestamp")
        val BACKUP_REMINDER_DAYS = intPreferencesKey("backup_reminder_days")
        val MANAGEMENT_MODE = booleanPreferencesKey("management_mode_enabled")
        val INITIAL_ROSTER_SEEDED = booleanPreferencesKey("initial_roster_seeded_v1")
        val VERIFIED_EXCEL_ROSTER_SYNC_V2_DONE = booleanPreferencesKey("verified_excel_roster_sync_v2_done")
        val INITIAL_CLOUD_PULL_DONE = booleanPreferencesKey("initial_cloud_pull_done_v1")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        AppPreferences(
            lastBackupTimestamp = prefs[Keys.LAST_BACKUP_TIMESTAMP] ?: 0L,
            backupReminderDays = prefs[Keys.BACKUP_REMINDER_DAYS] ?: 7,
            isManagementModeEnabled = prefs[Keys.MANAGEMENT_MODE] ?: false,
            hasSeededInitialRoster = prefs[Keys.INITIAL_ROSTER_SEEDED] ?: false,
            hasVerifiedExcelSyncV2 = prefs[Keys.VERIFIED_EXCEL_ROSTER_SYNC_V2_DONE] ?: false,
            hasCompletedInitialCloudPull = prefs[Keys.INITIAL_CLOUD_PULL_DONE] ?: false,
            themeMode = ThemeMode.fromString(prefs[Keys.THEME_MODE])
        )
    }

    suspend fun setLastBackupTimestamp(timestamp: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_BACKUP_TIMESTAMP] = timestamp
        }
    }

    suspend fun setBackupReminderDays(days: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.BACKUP_REMINDER_DAYS] = days
        }
    }

    suspend fun setManagementMode(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.MANAGEMENT_MODE] = enabled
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

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }
}
