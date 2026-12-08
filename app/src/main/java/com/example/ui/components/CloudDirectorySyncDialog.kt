package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.data.remote.SupabaseSchemaSql
import com.example.data.repository.CloudDirectorySyncReport
import com.example.ui.theme.SabTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CloudDirectorySyncDialog(
    report: CloudDirectorySyncReport?,
    isSyncing: Boolean,
    pendingEmployeeCount: Int,
    pendingPhotoCount: Int,
    onSyncNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val sabColors = SabTheme.colors
    val clipboard = LocalClipboardManager.current
    var copiedSql by remember { mutableStateOf(false) }

    val timeLabel = report?.executedAt?.takeIf { it > 0L }?.let { ts ->
        SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(ts))
    } ?: "Not audited yet"

    SabGlassDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Supabase Cloud Sync & Audit",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        content = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "status_meta") {
                    Text(
                        text = "Last audit: $timeLabel • Queued changes: $pendingEmployeeCount record(s), $pendingPhotoCount photo(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (report == null) {
                    item(key = "empty_prompt") {
                        Text(
                            text = "Tap Sync Now to verify your Supabase PostgreSQL tables, migrate all 56 employee records, and link photos from bucket 'employee-photos'.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    if (!report.schemaHealthy && report.missingTables.isNotEmpty()) {
                        item(key = "missing_schema_banner") {
                            Surface(
                                color = sabColors.verificationAmberContainer,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, sabColors.verificationAmber.copy(alpha = 0.45f))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "PostgreSQL Tables Not Found (PGRST205)",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = sabColors.verificationAmber
                                    )
                                    Text(
                                        text = "Missing in Supabase: ${report.missingTables.joinToString(", ")}. Copy the SQL setup script below, run it once in Supabase Dashboard -> SQL Editor, then tap Sync Now.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(SupabaseSchemaSql.SCRIPT))
                                            copiedSql = true
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("copy_supabase_schema_sql_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (copiedSql) "SQL Setup Script Copied!" else "Copy Supabase SQL Setup Script")
                                    }
                                }
                            }
                        }
                    }

                    if (!report.bucketMismatchWarning.isNullOrBlank()) {
                        item(key = "bucket_warning") {
                            Surface(
                                color = sabColors.verificationAmberContainer.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = report.bucketMismatchWarning,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = sabColors.verificationAmber,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }

                    if (!report.errorMessage.isNullOrBlank() && report.schemaHealthy) {
                        item(key = "error_banner") {
                            Surface(
                                color = sabColors.statusTerminatedContainer,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = report.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = sabColors.statusTerminated,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }

                    item(key = "audit_counts") {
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
                                Text(
                                    text = "PostgreSQL Tables: ${if (report.schemaHealthy) "Ready" else "Setup Required"}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (report.schemaHealthy) sabColors.statusActive else sabColors.verificationAmber
                                )
                                Text(
                                    text = "Supabase Records: ${report.remoteEmployeesAfter} (was ${report.remoteEmployeesBefore}) • Device Records: ${report.localEmployeesAfter}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Migrated to Supabase: ${report.migratedToCloudCount} • Updated in Cloud: ${report.patchedRemoteFieldsCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = sabColors.accentSoft
                                )
                                Text(
                                    text = "Restored to Device: ${report.pulledToDeviceCount} • Status History Synced: ${report.historyMigratedCount + report.historyPulledCount}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Bucket '${report.targetBucket}' Photos Listed: ${report.storagePhotosFoundCount}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Photos Linked in Cloud: ${report.photosLinkedInCloudCount} • Linked on Device: ${report.photosLinkedLocallyCount}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = sabColors.accentSoft
                                )
                            }
                        }
                    }

                    if (report.unmatchedPhotoFiles.isNotEmpty()) {
                        item(key = "unmatched_photos_header") {
                            Text(
                                text = "Unmatched Storage Photos (${report.unmatchedPhotoFiles.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = sabColors.verificationAmber
                            )
                        }
                        items(report.unmatchedPhotoFiles) { item ->
                            Text(
                                text = "• $item",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        actions = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("cloud_sync_close_button")
            ) {
                Text("Close")
            }
            Button(
                onClick = onSyncNow,
                enabled = !isSyncing,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("cloud_sync_now_button")
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.CloudSync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isSyncing) "Syncing..." else "Sync Now")
            }
        }
    )
}
