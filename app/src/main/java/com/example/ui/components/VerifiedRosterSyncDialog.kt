package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.repository.VerifiedRosterSyncReport
import com.example.ui.theme.SabTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VerifiedRosterSyncDialog(
    report: VerifiedRosterSyncReport?,
    onReRunSync: (overwriteConflicts: Boolean) -> Unit,
    onExportPreSyncBackup: () -> Unit,
    onDismiss: () -> Unit
) {
    val sabColors = SabTheme.colors
    val timestampLabel = report?.executedAt?.takeIf { it > 0L }?.let { ts ->
        SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(ts))
    } ?: "Not yet synced"

    SabGlassDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Verified Excel Roster Report",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        content = {
            if (report == null) {
                Text(
                    text = "No sync report recorded yet. Run Verified Excel Roster Sync to validate and reconcile all 56 employee records safely.",
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "meta") {
                        Text(
                            text = "Last run: $timestampLabel • Excel records: ${report.sourceRecordCount} • DB total: ${report.totalRecordsInDatabase}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    item(key = "counts") {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("Updated: ${report.updatedCount}", style = MaterialTheme.typography.labelLarge, color = sabColors.accentSoft)
                                Text("Newly Added: ${report.newlyAddedCount} ${if (report.newlyAddedIds.isNotEmpty()) "(IDs: ${report.newlyAddedIds.joinToString()})" else ""}", style = MaterialTheme.typography.labelLarge, color = sabColors.statusActive)
                                Text("Already Up-to-Date: ${report.unchangedCount}", style = MaterialTheme.typography.bodySmall)
                                Text("Conflicts Preserved: ${report.conflictCount}", style = MaterialTheme.typography.labelLarge, color = if (report.conflictCount > 0) sabColors.verificationAmber else MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Unmatched Existing DB Records: ${report.unmatchedCount}", style = MaterialTheme.typography.bodySmall)
                                Text("Failed: ${report.failedCount}", style = MaterialTheme.typography.labelLarge, color = if (report.failedCount > 0) sabColors.statusTerminated else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    if (!report.backupFileName.isNullOrBlank()) {
                        item(key = "backup_info") {
                            Surface(
                                color = sabColors.accentContainer.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Pre-Update ZIP Backup Created: ${report.backupFileName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = sabColors.accentSoft
                                    )
                                    OutlinedButton(
                                        onClick = onExportPreSyncBackup,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("export_presync_backup_button")
                                    ) {
                                        Text("Save Pre-Update Backup Copy")
                                    }
                                }
                            }
                        }
                    }

                    if (report.warnings.isNotEmpty()) {
                        item(key = "warnings_header") {
                            Text(
                                text = "Data Warnings (${report.warnings.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = sabColors.verificationAmber
                            )
                        }
                        items(report.warnings) { warning ->
                            Surface(
                                color = sabColors.verificationAmberContainer,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = warning,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = sabColors.verificationAmber,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                    }

                    if (report.conflicts.isNotEmpty()) {
                        item(key = "conflicts_header") {
                            Text(
                                text = "Conflicts Not Silently Overwritten (${report.conflicts.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = sabColors.verificationAmber
                            )
                        }
                        items(report.conflicts, key = { "conflict_${it.employeeId}" }) { conflict ->
                            Surface(
                                color = sabColors.statusResignedContainer,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(
                                        text = "ID ${conflict.employeeId} — ${conflict.existingName}",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = conflict.summaryText(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (report.unmatchedExisting.isNotEmpty()) {
                        item(key = "unmatched_header") {
                            Text(
                                text = "Unmatched Existing DB Records Preserved (${report.unmatchedExisting.size})",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        items(report.unmatchedExisting, key = { "unmatched_${it.employeeId}" }) { item ->
                            Text(
                                text = "• ID ${item.employeeId}: ${item.fullName} (${item.designation}, ${item.status.label})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (report.failed.isNotEmpty()) {
                        item(key = "failed_header") {
                            Text(
                                text = "Failed Records (${report.failed.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = sabColors.statusTerminated
                            )
                        }
                        items(report.failed) { failure ->
                            Text(
                                text = "• ${failure.employeeId.ifBlank { "Batch" }}: ${failure.reason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = sabColors.statusTerminated
                            )
                        }
                    }

                    item(key = "divider_tail") {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Profile photos, employment statuses, remarks, and unrelated records are always preserved.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        actions = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("sync_report_close_button")
            ) {
                Text("Close")
            }
            if (report != null && report.conflictCount > 0) {
                OutlinedButton(
                    onClick = { onReRunSync(true) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = sabColors.verificationAmber),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("sync_overwrite_conflicts_button")
                ) {
                    Text("Apply Over Conflicts")
                }
            }
            Button(
                onClick = { onReRunSync(false) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("sync_rerun_safe_button")
            ) {
                Spacer(modifier = Modifier.width(2.dp))
                Text("Re-Verify & Sync")
            }
        }
    )
}
