package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.ContentPasteGo
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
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
import androidx.compose.material3.Switch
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
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueBright
import com.example.ui.theme.ElectricBlueContainer
import com.example.ui.theme.StatusTerminatedColor
import com.example.ui.viewmodel.DirectoryUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: DirectoryUiState,
    onTitleTap: () -> Unit,
    onToggleManagementMode: (Boolean) -> Unit,
    onBackupReminderDaysChange: (Int) -> Unit,
    onAddEmployeeClick: () -> Unit,
    onExportJsonClick: () -> Unit,
    onImportJsonClick: () -> Unit,
    onExportCsvClick: () -> Unit,
    onImportCsvClick: () -> Unit,
    onPasteRosterClick: () -> Unit,
    onClearAllRecords: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearDatabaseConfirm by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            BrandHeader(
                subtitle = "Settings • Management, Backup & About",
                isManagementMode = uiState.isManagementMode,
                onTitleTap = onTitleTap
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Hidden Management Mode Control
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(
                            1.dp,
                            if (uiState.isManagementMode) ElectricBlue else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                        contentDescription = "Management Mode",
                                        tint = ElectricBlueBright,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "Management Mode",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = "Tip: Tap 'SAB ELECTROPLATERS' header 7× anywhere to toggle discreetly.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = uiState.isManagementMode,
                                    onCheckedChange = onToggleManagementMode,
                                    modifier = Modifier.testTag("settings_management_switch")
                                )
                            }

                            AnimatedVisibility(visible = uiState.isManagementMode) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Button(
                                        onClick = onAddEmployeeClick,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("settings_add_employee_button")
                                    ) {
                                        Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Add New Employee")
                                    }
                                    OutlinedButton(
                                        onClick = onPasteRosterClick,
                                        modifier = Modifier
                                            .fillMaxWidth()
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
                }

                // Backup & Data Management
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Backup & Data Management",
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
                                color = ElectricBlueBright
                            )

                            Button(
                                onClick = onExportJsonClick,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("export_json_button")
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Export Complete Database (JSON)")
                            }

                            OutlinedButton(
                                onClick = onImportJsonClick,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("import_json_button")
                            ) {
                                Icon(Icons.Outlined.RestorePage, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Import & Restore Backup (JSON)")
                            }

                            OutlinedButton(
                                onClick = onExportCsvClick,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("export_csv_button")
                            ) {
                                Icon(Icons.Outlined.TableView, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Export Employee List (CSV)")
                            }

                            OutlinedButton(
                                onClick = onImportCsvClick,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("import_csv_button")
                            ) {
                                Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Import Employee Roster (CSV)")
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
                                        label = { Text(label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ElectricBlueContainer,
                                            selectedLabelColor = ElectricBlueBright
                                        ),
                                        modifier = Modifier.testTag("reminder_chip_$days")
                                    )
                                }
                            }
                        }
                    }
                }

                // Danger Zone (only when Management Mode is ON & records exist)
                item {
                    AnimatedVisibility(visible = uiState.isManagementMode && uiState.totalCount > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = MaterialTheme.shapes.large,
                            border = BorderStroke(1.dp, StatusTerminatedColor.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Danger Zone",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StatusTerminatedColor
                                )
                                Text(
                                    text = "Export a JSON backup before clearing local records.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = { showClearDatabaseConfirm = true },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusTerminatedColor),
                                    modifier = Modifier
                                        .fillMaxWidth()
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
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                                    tint = ElectricBlueBright,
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
                                color = ElectricBlueBright
                            )
                            Text(
                                text = "All employee profiles, photos, departure archives, and statistics are stored locally in an encrypted-sandbox SQLite database on this device. No cloud login, no internet connection, and no external servers required.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(8.dp)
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
            message = "This will permanently remove all ${uiState.totalCount} employee records and local photos from this device. This action cannot be undone unless you have a JSON backup.",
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
