package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.ContentPasteGo
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.RestorePage
import androidx.compose.material.icons.outlined.TableView
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.ui.components.BrandHeader
import com.example.ui.components.ConfirmationDialog
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.SabTheme
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.DirectoryUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: DirectoryUiState,
    onTitleTap: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onLockManagementMode: () -> Unit,
    onBackupReminderDaysChange: (Int) -> Unit,
    onAddEmployeeClick: () -> Unit,
    onExportZipClick: () -> Unit,
    onImportZipClick: () -> Unit,
    onExportJsonClick: () -> Unit,
    onImportJsonClick: () -> Unit,
    onExportCsvClick: () -> Unit,
    onImportCsvClick: () -> Unit,
    onPasteRosterClick: () -> Unit,
    onClearAllRecords: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sabColors = SabTheme.colors
    var showClearDatabaseConfirm by remember { mutableStateOf(false) }

    LiquidGlassBackdrop(
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            BrandHeader(
                subtitle = if (uiState.isManagementMode) {
                    "Settings • Management & Complete Backups"
                } else {
                    "Settings • Appearance & Local Exports"
                },
                isManagementMode = uiState.isManagementMode,
                onTitleTap = onTitleTap
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Appearance / Theme Selector
                item(key = "appearance") {
                    LiquidGlassCard(
                        shape = MaterialTheme.shapes.large,
                        elevated = true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Palette,
                                    contentDescription = "Appearance",
                                    tint = sabColors.accentSoft,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Appearance & Theme",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Choose AMOLED Dark, Clean Light, or follow your device",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    Triple(ThemeMode.LIGHT, "Light", Icons.Outlined.LightMode),
                                    Triple(ThemeMode.DARK, "Dark", Icons.Outlined.DarkMode),
                                    Triple(ThemeMode.SYSTEM, "System Default", Icons.Outlined.BrightnessAuto)
                                ).forEach { (mode, label, icon) ->
                                    val selected = uiState.themeMode == mode
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onThemeModeChange(mode) },
                                        shape = RoundedCornerShape(50),
                                        leadingIcon = {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = label,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        label = { Text(label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = sabColors.accentContainer,
                                            selectedLabelColor = sabColors.accentSoft,
                                            selectedLeadingIconColor = sabColors.accentSoft
                                        ),
                                        modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                }

                // Active Management Mode Controls (ONLY shown when unlocked via hidden gesture)
                if (uiState.isManagementMode) {
                    item(key = "management") {
                        LiquidGlassCard(
                            shape = MaterialTheme.shapes.large,
                            elevated = true,
                            accentBorderColor = sabColors.accent,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.AdminPanelSettings,
                                            contentDescription = "Management Mode Active",
                                            tint = sabColors.accentSoft,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                text = "Management Mode Active",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = sabColors.accentSoft
                                            )
                                            Text(
                                                text = "Editing, roster import, and photo controls unlocked.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    OutlinedButton(
                                        onClick = onLockManagementMode,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("settings_lock_management_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Lock,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Lock")
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                Button(
                                    onClick = onAddEmployeeClick,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("settings_add_employee_button")
                                ) {
                                    Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Add New Employee")
                                }

                                OutlinedButton(
                                    onClick = onPasteRosterClick,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("settings_paste_roster_button")
                                ) {
                                    Icon(Icons.Outlined.ContentPasteGo, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Paste CSV / JSON Employee Roster")
                                }
                            }
                        }
                    }
                }

                // Backup & Data Export
                item(key = "backup") {
                    LiquidGlassCard(
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Backup & Data Export",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            val lastBackupLabel = remember(uiState.lastBackupTimestamp) {
                                if (uiState.lastBackupTimestamp == 0L) {
                                    "Last backup: Never"
                                } else {
                                    val fmt = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
                                    "Last backup: ${fmt.format(Date(uiState.lastBackupTimestamp))}"
                                }
                            }
                            Text(
                                text = lastBackupLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = sabColors.accentSoft
                            )

                            Button(
                                onClick = onExportZipClick,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("export_zip_button")
                            ) {
                                Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Export Complete Backup (ZIP + Photos)")
                            }

                            OutlinedButton(
                                onClick = onExportJsonClick,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("export_json_button")
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Export Database Only (JSON)")
                            }

                            OutlinedButton(
                                onClick = onExportCsvClick,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("export_csv_button")
                            ) {
                                Icon(Icons.Outlined.TableView, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Export Employee List (CSV)")
                            }

                            if (uiState.isManagementMode) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )

                                Text(
                                    text = "Restore & Import (Management Mode)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = sabColors.accentSoft
                                )

                                OutlinedButton(
                                    onClick = onImportZipClick,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("import_zip_button")
                                ) {
                                    Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Restore Complete Backup (ZIP + Photos)")
                                }

                                OutlinedButton(
                                    onClick = onImportJsonClick,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("import_json_button")
                                ) {
                                    Icon(Icons.Outlined.RestorePage, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Import & Restore Backup (JSON)")
                                }

                                OutlinedButton(
                                    onClick = onImportCsvClick,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("import_csv_button")
                                ) {
                                    Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Import Employee Roster (CSV)")
                                }
                            }

                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )

                            Text(
                                text = "Backup Reminder Frequency",
                                style = MaterialTheme.typography.titleSmall
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    3 to "3 Days",
                                    7 to "7 Days",
                                    30 to "30 Days",
                                    0 to "Off"
                                ).forEach { (days, label) ->
                                    FilterChip(
                                        selected = uiState.backupReminderDays == days,
                                        onClick = { onBackupReminderDaysChange(days) },
                                        shape = RoundedCornerShape(50),
                                        label = { Text(label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = sabColors.accentContainer,
                                            selectedLabelColor = sabColors.accentSoft
                                        ),
                                        modifier = Modifier.testTag("reminder_chip_$days")
                                    )
                                }
                            }
                        }
                    }
                }

                // Danger Zone (Management Mode only)
                item(key = "danger") {
                    AnimatedVisibility(visible = uiState.isManagementMode && uiState.totalCount > 0) {
                        LiquidGlassCard(
                            shape = MaterialTheme.shapes.large,
                            accentBorderColor = sabColors.statusTerminated,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Danger Zone",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = sabColors.statusTerminated
                                )
                                Text(
                                    text = "Export a complete ZIP backup before clearing local records.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = { showClearDatabaseConfirm = true },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = sabColors.statusTerminated),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("clear_database_button")
                                ) {
                                    Icon(Icons.Outlined.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Clear All Employee Records")
                                }
                            }
                        }
                    }
                }

                // About App Section
                item(key = "about") {
                    LiquidGlassCard(
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = "About App",
                                    tint = sabColors.accentSoft,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "About SAB ELECTROPLATERS Directory",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Text(
                                text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) • Native Offline-First Android Build",
                                style = MaterialTheme.typography.labelMedium,
                                color = sabColors.accentSoft
                            )
                            Text(
                                text = "All employee profiles, photos, status history, and statistics are stored locally on this device. No cloud login, no internet connection, and no external servers required.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = "Records Stored: ${uiState.totalCount} (${uiState.activeCount} Active • ${uiState.resignedCount} Resigned • ${uiState.terminatedCount} Terminated)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearDatabaseConfirm) {
        ConfirmationDialog(
            title = "Clear Entire Database?",
            message = "This will permanently remove all ${uiState.totalCount} employee records, status history, and local photos from this device. This action cannot be undone unless you have a backup.",
            confirmText = "Clear All",
            isDestructive = true,
            onConfirm = {
                showClearDatabaseConfirm = false
                onClearAllRecords()
            },
            onDismiss = { showClearDatabaseConfirm = false }
        )
    }
}
