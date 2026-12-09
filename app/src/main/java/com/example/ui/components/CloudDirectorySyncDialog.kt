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
import androidx.compose.material3.LinearProgressIndicator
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
import com.example.data.repository.CloudSyncProgress
import com.example.ui.theme.SabTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CloudDirectorySyncDialog(
    report: CloudDirectorySyncReport?,
    progress: CloudSyncProgress? = null,
    isSyncing: Boolean,
    pendingEmployeeCount: Int,
    pendingPhotoCount: Int,
    isOwnerSignedIn: Boolean = false,
    isAdminLoginRevealed: Boolean = false,
    onOpenOwnerSignIn: (() -> Unit)? = null,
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
                    .heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "status_meta") {
                    Text(
                        text = "Last audit: $timeLabel • Queued: $pendingEmployeeCount record(s), $pendingPhotoCount photo(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (isSyncing) {
                    item(key = "live_progress") {
                        Surface(
                            color = sabColors.accentContainer.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, sabColors.accent.copy(alpha = 0.45f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = progress?.stage ?: "Starting Full Cloud Sync...",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = sabColors.accentSoft
                                )
                                val detailText = progress?.detail
                                if (!detailText.isNullOrBlank()) {
                                    Text(
                                        text = detailText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                val fraction = progress?.fraction
                                if (fraction != null) {
                                    LinearProgressIndicator(
                                        progress = { fraction },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                }

                if (report == null) {
                    if (!isSyncing) {
                        item(key = "empty_prompt") {
                            Text(
                                text = "Tap One-Click Full Sync to check credentials, verify PostgreSQL tables & bucket 'employee-photos', upload all queued records & photos, and verify every cloud link.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                } else {
                    if (!report.isConfigured) {
                        item(key = "missing_secrets_banner") {
                            Surface(
                                color = sabColors.verificationAmberContainer,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, sabColors.verificationAmber.copy(alpha = 0.45f))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Supabase Credentials Missing in Secrets",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = sabColors.verificationAmber
                                    )
                                    Text(
                                        text = report.errorMessage
                                            ?: "Add SUPABASE_URL, SUPABASE_ANON_KEY, and SUPABASE_STORAGE_BUCKET=employee-photos in the Secrets panel (and GitHub Secrets for APK builds), then rebuild the APK.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    } else if (report.isOffline) {
                        item(key = "offline_banner") {
                            Surface(
                                color = sabColors.accentContainer.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, sabColors.accent.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = report.summaryMessage.ifBlank { "Offline: changes remain queued locally and will auto-sync when online." },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = sabColors.accentSoft,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    } else if (report.permissionDenied || (!report.schemaHealthy && report.missingTables.isNotEmpty())) {
                        item(key = "schema_or_rls_banner") {
                            val titleText = if (report.permissionDenied) {
                                "Supabase Key or RLS Permission Error"
                            } else {
                                "PostgreSQL Tables Not Found (PGRST205)"
                            }
                            val bodyText = if (report.permissionDenied) {
                                "${report.errorMessage.orEmpty()}\n\nCopy and run the SQL script in Supabase Dashboard -> SQL Editor to apply GRANTs & RLS policies."
                            } else {
                                "Missing in Supabase: ${report.missingTables.joinToString(", ")}. Copy the SQL setup script below, run it once in Supabase Dashboard -> SQL Editor, then tap Retry Full Sync."
                            }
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
                                        text = titleText,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = sabColors.verificationAmber
                                    )
                                    Text(
                                        text = bodyText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (isOwnerSignedIn || isAdminLoginRevealed) {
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

                    if (!report.bucketAccessible && !report.bucketError.isNullOrBlank()) {
                        item(key = "bucket_error_banner") {
                            Surface(
                                color = sabColors.statusTerminatedContainer,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = "Bucket '${report.targetBucket}' error: ${report.bucketError}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = sabColors.statusTerminated,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }

                    if (report.readOnlyMode && !report.isOffline && !report.permissionDenied && report.schemaHealthy && (isOwnerSignedIn || isAdminLoginRevealed)) {
                        item(key = "read_only_mode_banner") {
                            val hasPendingLocalUploads = pendingEmployeeCount > 0 ||
                                pendingPhotoCount > 0 ||
                                report.pendingEmployeeQueueRemaining > 0
                            Surface(
                                color = sabColors.accentContainer.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, sabColors.accent.copy(alpha = 0.45f))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Read-Only Cloud Sync Active",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = sabColors.accentSoft
                                    )
                                    Text(
                                        text = if (hasPendingLocalUploads) {
                                            "Cloud updates were pulled safely. Sign in as the Owner account to upload pending local changes or photos."
                                        } else {
                                            "Public users automatically receive updates from Supabase. Owner sign-in is required only to publish edits or photos."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (!isOwnerSignedIn && onOpenOwnerSignIn != null && hasPendingLocalUploads) {
                                        OutlinedButton(
                                            onClick = onOpenOwnerSignIn,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("cloud_sync_owner_signin_button")
                                        ) {
                                            Text("Sign In as Owner to Upload")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if ((report.isFullySynced || (report.readOnlyMode && report.schemaHealthy && !report.isOffline && !report.permissionDenied && report.errorMessage == null)) && report.verificationMessage.isNotBlank()) {
                        item(key = "verified_banner") {
                            Surface(
                                color = sabColors.statusActiveContainer,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, sabColors.statusActive.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = report.verificationMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = sabColors.statusActive,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    } else if (report.isConfigured && !report.isOffline && report.schemaHealthy && !report.errorMessage.isNullOrBlank()) {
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
                        val tableStatusLabel = when {
                            !report.isConfigured -> "Not Checked (Missing Secrets)"
                            report.isOffline -> "Waiting for Internet"
                            report.permissionDenied -> "Permission / Key Error"
                            report.schemaHealthy -> "Ready"
                            else -> "Setup Required (${report.missingTables.size} missing)"
                        }
                        val tableStatusColor = when {
                            report.schemaHealthy -> sabColors.statusActive
                            report.permissionDenied -> sabColors.statusTerminated
                            else -> sabColors.verificationAmber
                        }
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
                                    text = "PostgreSQL Tables: $tableStatusLabel",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = tableStatusColor
                                )
                                Text(
                                    text = "Supabase Records: ${report.remoteEmployeesAfter} (was ${report.remoteEmployeesBefore}) • Device Records: ${report.localEmployeesAfter}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Uploaded: ${report.migratedToCloudCount} • Updated: ${report.patchedRemoteFieldsCount} • Unchanged: ${report.unchangedCount} • Pulled: ${report.pulledToDeviceCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = sabColors.accentSoft
                                )
                                Text(
                                    text = "Status History Synced: ${report.historyMigratedCount + report.historyPulledCount} • Deletes Synced: ${report.pushedDeletesCount}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Bucket '${report.targetBucket}' Photos: ${report.storagePhotosFoundCount} • Uploaded: ${report.photoUploadedCount} • Cached: ${report.photoDownloadedCount}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Photos Linked in Cloud: ${report.photosLinkedInCloudCount} • Linked on Device: ${report.photosLinkedLocallyCount}" +
                                        if (report.photoFailedCount > 0) " • Failed: ${report.photoFailedCount}" else "",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (report.photoFailedCount > 0) sabColors.statusTerminated else sabColors.accentSoft
                                )
                            }
                        }
                    }

                    if (report.failedDetails.isNotEmpty()) {
                        item(key = "failed_items_header") {
                            Text(
                                text = "Sync Errors (${report.failedDetails.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = sabColors.statusTerminated
                            )
                        }
                        items(report.failedDetails.take(15)) { detail ->
                            Text(
                                text = "• $detail",
                                style = MaterialTheme.typography.bodySmall,
                                color = sabColors.statusTerminated
                            )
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
            val syncButtonLabel = when {
                isSyncing -> "Syncing..."
                report != null && (!report.isFullySynced && report.isConfigured) -> "Retry Full Sync"
                else -> "Sync Now"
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
                Text(syncButtonLabel)
            }
        }
    )
}
