package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sab_directory_prefs")

data class AppPreferences(
    val lastBackupTimestamp: Long = 0L,
    val backupReminderDays: Int = 7,
    val isManagementModeEnabled: Boolean = false,
    val hasSeededInitialRoster: Boolean = false
)

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val LAST_BACKUP_TIMESTAMP = longPreferencesKey("last_backup_timestamp")
        val BACKUP_REMINDER_DAYS = intPreferencesKey("backup_reminder_days")
        val MANAGEMENT_MODE = booleanPreferencesKey("management_mode_enabled")
        val INITIAL_ROSTER_SEEDED = booleanPreferencesKey("initial_roster_seeded_v1")
    }

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        AppPreferences(
            lastBackupTimestamp = prefs[Keys.LAST_BACKUP_TIMESTAMP] ?: 0L,
            backupReminderDays = prefs[Keys.BACKUP_REMINDER_DAYS] ?: 7,
            isManagementModeEnabled = prefs[Keys.MANAGEMENT_MODE] ?: false,
            hasSeededInitialRoster = prefs[Keys.INITIAL_ROSTER_SEEDED] ?: false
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
}
