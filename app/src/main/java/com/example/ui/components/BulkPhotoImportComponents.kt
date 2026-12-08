package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.repository.BulkPhotoItemResult
import com.example.data.repository.BulkPhotoItemStatus
import com.example.data.repository.BulkPhotoPreview
import com.example.data.repository.DuplicatePhotoItem
import com.example.data.repository.InvalidPhotoItem
import com.example.data.repository.MatchedPhotoCandidate
import com.example.data.repository.UnmatchedPhotoItem
import com.example.ui.theme.SabNumericBadgeStyle
import com.example.ui.theme.SabTheme
import com.example.ui.viewmodel.BulkPhotoImportUiState

private enum class BulkPreviewTab(val label: String) {
    MATCHED("Matched"),
    UNMATCHED("Unmatched"),
    DUPLICATE("Duplicate"),
    INVALID("Invalid")
}

@Composable
fun BulkPhotoSourceChooserDialog(
    onPickMultipleImages: () -> Unit,
    onPickFolder: () -> Unit,
    onDismiss: () -> Unit
) {
    val sabColors = SabTheme.colors
    SabGlassDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.PhotoLibrary,
                    contentDescription = null,
                    tint = sabColors.accentSoft,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Import Employee Photos",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Image filenames are matched automatically with Employee IDs (for example: 237.jpg → ID 237). Supports JPG, JPEG, PNG, WEBP & device HEIC/HEIF.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                LiquidGlassCard(
                    shape = RoundedCornerShape(14.dp),
                    elevated = true,
                    accentBorderColor = sabColors.accent,
                    onClick = onPickMultipleImages,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bulk_photo_pick_multiple_button")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(sabColors.accentContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PhotoLibrary,
                                contentDescription = "Select multiple photos",
                                tint = sabColors.accentSoft
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Select Multiple Photos",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Pick JPG, PNG, WEBP, or HEIC/HEIF files",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                LiquidGlassCard(
                    shape = RoundedCornerShape(14.dp),
                    elevated = true,
                    onClick = onPickFolder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bulk_photo_pick_folder_button")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = "Select entire folder",
                                tint = sabColors.accentSoft
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Select Photo Folder",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Scan an entire folder and subfolders",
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
                    .testTag("bulk_photo_chooser_cancel")
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun BulkPhotoImportDialog(
    state: BulkPhotoImportUiState,
    onConfirmImport: (allowOverwriteExisting: Boolean) -> Unit,
    onRetryFailed: () -> Unit,
    onDismiss: () -> Unit
) {
    val sabColors = SabTheme.colors
    var allowOverwriteExisting by remember(state) { mutableStateOf(false) }

    when (state) {
        BulkPhotoImportUiState.Idle -> Unit

        is BulkPhotoImportUiState.Scanning -> {
            SabGlassDialog(
                onDismissRequest = {},
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                title = {
                    Text(
                        text = "Scanning Selected Photos",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                content = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(
                            color = sabColors.accent,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = state.sourceLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }

        is BulkPhotoImportUiState.Preview -> {
            BulkPhotoPreviewDialog(
                preview = state.preview,
                allowOverwriteExisting = allowOverwriteExisting,
                onAllowOverwriteChange = { allowOverwriteExisting = it },
                onConfirmImport = { onConfirmImport(allowOverwriteExisting) },
                onDismiss = onDismiss
            )
        }

        is BulkPhotoImportUiState.Importing -> {
            val fraction = if (state.total > 0) {
                (state.processed.toFloat() / state.total.toFloat()).coerceIn(0f, 1f)
            } else 0f

            SabGlassDialog(
                onDismissRequest = {},
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                title = {
                    Text(
                        text = "Importing Employee Photos",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Decoding, resizing & saving photo ${state.processed} of ${state.total}...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        LinearProgressIndicator(
                            progress = { fraction },
                            color = sabColors.accent,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                        )
                        Text(
                            text = "Employee records and existing unconfirmed photos remain untouched.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }

        is BulkPhotoImportUiState.Completed -> {
            val res = state.importResult
            val canRetryLocal = res.failedDecodeCount > 0
            val canRetrySync = !canRetryLocal && res.pendingSyncCount > 0

            SabGlassDialog(
                onDismissRequest = onDismiss,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (res.failedDecodeCount > 0 && res.importedCount == 0) {
                                Icons.Outlined.ErrorOutline
                            } else {
                                Icons.Outlined.CheckCircle
                            },
                            contentDescription = null,
                            tint = if (res.failedDecodeCount > 0 && res.importedCount == 0) {
                                sabColors.statusTerminated
                            } else {
                                sabColors.statusActive
                            },
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Photo Import Summary",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryStatLine("Photos Attached", "${res.importedCount}", sabColors.statusActive)
                        if (res.skippedExistingCount > 0) {
                            SummaryStatLine(
                                "Existing Photos Preserved",
                                "${res.skippedExistingCount}",
                                sabColors.verificationAmber
                            )
                        }
                        if (res.skippedIdenticalCount > 0) {
                            SummaryStatLine(
                                "Identical Already Synced",
                                "${res.skippedIdenticalCount}",
                                MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (res.failedDecodeCount > 0) {
                            SummaryStatLine(
                                "Failed to Import",
                                "${res.failedDecodeCount}",
                                sabColors.statusTerminated
                            )
                        }
                        SummaryStatLine("Queued for Cloud Sync", "${res.queuedSyncCount}", sabColors.accentSoft)

                        state.syncSummary?.let { sync ->
                            Surface(
                                color = if (sync.skippedOffline || sync.skippedUnconfigured || sync.failedCount > 0) {
                                    sabColors.verificationAmberContainer
                                } else {
                                    sabColors.accentContainer.copy(alpha = 0.72f)
                                },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (sync.skippedOffline || sync.skippedUnconfigured || sync.failedCount > 0) {
                                            Icons.Outlined.CloudQueue
                                        } else {
                                            Icons.Outlined.CloudDone
                                        },
                                        contentDescription = null,
                                        tint = if (sync.skippedOffline || sync.skippedUnconfigured || sync.failedCount > 0) {
                                            sabColors.verificationAmber
                                        } else {
                                            sabColors.accentSoft
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = sync.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        if (res.itemResults.isNotEmpty()) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                            Text(
                                text = "Individual File Results (${res.itemResults.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 80.dp, max = 210.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f))
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                            ) {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(8.dp)
                                ) {
                                    items(
                                        items = res.itemResults,
                                        key = { "${it.candidate.employee.employeeId}_${it.candidate.file.uriString}" }
                                    ) { itemResult ->
                                        BulkResultItemRow(itemResult)
                                    }
                                }
                            }
                        }
                    }
                },
                actions = {
                    if (canRetryLocal || canRetrySync) {
                        OutlinedButton(
                            onClick = onRetryFailed,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("bulk_photo_retry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (canRetryLocal) {
                                    "Retry Failed (${res.failedDecodeCount})"
                                } else {
                                    "Retry Sync (${res.pendingSyncCount})"
                                }
                            )
                        }
                    }
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("bulk_photo_done_button")
                    ) {
                        Text("Done")
                    }
                }
            )
        }

        is BulkPhotoImportUiState.Error -> {
            SabGlassDialog(
                onDismissRequest = onDismiss,
                accentBorderColor = sabColors.statusTerminated,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = sabColors.statusTerminated,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Photo Import Notice",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                content = {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                actions = {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("OK")
                    }
                }
            )
        }
    }
}

@Composable
private fun BulkResultItemRow(itemResult: BulkPhotoItemResult) {
    val sabColors = SabTheme.colors
    val (icon, tint) = when (itemResult.status) {
        BulkPhotoItemStatus.IMPORTED_AND_SYNCED -> Icons.Outlined.CloudDone to sabColors.statusActive
        BulkPhotoItemStatus.IMPORTED_PENDING_SYNC -> Icons.Outlined.CheckCircle to sabColors.accentSoft
        BulkPhotoItemStatus.SKIPPED_EXISTING -> Icons.Outlined.SkipNext to sabColors.verificationAmber
        BulkPhotoItemStatus.SKIPPED_IDENTICAL -> Icons.Outlined.SkipNext to MaterialTheme.colorScheme.onSurfaceVariant
        BulkPhotoItemStatus.FAILED -> Icons.Outlined.ErrorOutline to sabColors.statusTerminated
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = itemResult.status.name,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${itemResult.candidate.file.displayName} → ${itemResult.candidate.employee.fullName} (ID ${itemResult.candidate.employee.employeeId})",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = itemResult.detailMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (itemResult.status == BulkPhotoItemStatus.FAILED) {
                        sabColors.statusTerminated
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BulkPhotoPreviewDialog(
    preview: BulkPhotoPreview,
    allowOverwriteExisting: Boolean,
    onAllowOverwriteChange: (Boolean) -> Unit,
    onConfirmImport: () -> Unit,
    onDismiss: () -> Unit
) {
    val sabColors = SabTheme.colors
    var selectedTab by remember(preview) {
        mutableStateOf(
            when {
                preview.matched.isNotEmpty() -> BulkPreviewTab.MATCHED
                preview.unmatched.isNotEmpty() -> BulkPreviewTab.UNMATCHED
                preview.duplicates.isNotEmpty() -> BulkPreviewTab.DUPLICATE
                else -> BulkPreviewTab.INVALID
            }
        )
    }

    val targetImportCount = if (allowOverwriteExisting) preview.matched.size else preview.matchedNewCount

    SabGlassDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Bulk Photo Import Preview",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${preview.totalSelected} file(s) scanned • No data altered until applied",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val tabConfigs = listOf(
                        Triple(BulkPreviewTab.MATCHED, preview.matched.size, sabColors.statusActive),
                        Triple(BulkPreviewTab.UNMATCHED, preview.unmatched.size, sabColors.statusResigned),
                        Triple(BulkPreviewTab.DUPLICATE, preview.duplicates.size, sabColors.verificationAmber),
                        Triple(BulkPreviewTab.INVALID, preview.invalid.size, sabColors.statusTerminated)
                    )
                    tabConfigs.forEach { (tab, count, tint) ->
                        val isSelected = selectedTab == tab
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedTab = tab },
                            shape = RoundedCornerShape(10.dp),
                            label = { Text("${tab.label} ($count)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tint.copy(alpha = 0.20f),
                                selectedLabelColor = tint
                            ),
                            modifier = Modifier.testTag("bulk_tab_${tab.name.lowercase()}")
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 250.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                ) {
                    when (selectedTab) {
                        BulkPreviewTab.MATCHED -> {
                            if (preview.matched.isEmpty()) {
                                EmptyTabNotice("No filenames matched existing Employee IDs.")
                            } else {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(8.dp)
                                ) {
                                    items(
                                        items = preview.matched,
                                        key = { it.file.uriString }
                                    ) { candidate ->
                                        MatchedPreviewRow(candidate)
                                    }
                                }
                            }
                        }

                        BulkPreviewTab.UNMATCHED -> {
                            if (preview.unmatched.isEmpty()) {
                                EmptyTabNotice("No unmatched IDs.")
                            } else {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(8.dp)
                                ) {
                                    items(
                                        items = preview.unmatched,
                                        key = { it.file.uriString }
                                    ) { item ->
                                        UnmatchedPreviewRow(item)
                                    }
                                }
                            }
                        }

                        BulkPreviewTab.DUPLICATE -> {
                            if (preview.duplicates.isEmpty()) {
                                EmptyTabNotice("No duplicate ID filenames detected.")
                            } else {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(8.dp)
                                ) {
                                    items(
                                        items = preview.duplicates,
                                        key = { it.file.uriString }
                                    ) { item ->
                                        DuplicatePreviewRow(item)
                                    }
                                }
                            }
                        }

                        BulkPreviewTab.INVALID -> {
                            if (preview.invalid.isEmpty()) {
                                EmptyTabNotice("No invalid or unsupported filenames.")
                            } else {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(8.dp)
                                ) {
                                    items(
                                        items = preview.invalid,
                                        key = { it.file.uriString }
                                    ) { item ->
                                        InvalidPreviewRow(item)
                                    }
                                }
                            }
                        }
                    }
                }

                if (preview.matchedExistingCount > 0) {
                    Surface(
                        color = sabColors.verificationAmberContainer,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, sabColors.verificationAmber.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onAllowOverwriteChange(!allowOverwriteExisting) }
                            .testTag("bulk_overwrite_confirm_box")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = allowOverwriteExisting,
                                onCheckedChange = onAllowOverwriteChange,
                                colors = CheckboxDefaults.colors(checkedColor = sabColors.verificationAmber),
                                modifier = Modifier.testTag("bulk_overwrite_checkbox")
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Overwrite ${preview.matchedExistingCount} existing photo(s)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = sabColors.verificationAmber
                                )
                                Text(
                                    text = if (allowOverwriteExisting) {
                                        "Confirmed: existing photos for matched employees will be replaced."
                                    } else {
                                        "Unchecked: existing employee photos stay protected (${preview.matchedNewCount} new will be imported)."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        actions = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("bulk_photo_preview_cancel")
            ) {
                Text("Cancel")
            }
            Button(
                onClick = onConfirmImport,
                enabled = targetImportCount > 0,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("bulk_photo_apply_button")
            ) {
                Text(
                    if (targetImportCount > 0) {
                        "Apply $targetImportCount Photo(s)"
                    } else {
                        "Confirm Overwrite to Apply"
                    }
                )
            }
        }
    )
}

@Composable
private fun EmptyTabNotice(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MatchedPreviewRow(candidate: MatchedPhotoCandidate) {
    val sabColors = SabTheme.colors
    val context = LocalContext.current
    val request = remember(candidate.file.uriString) {
        ImageRequest.Builder(context)
            .data(candidate.file.uriString)
            .size(120)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AsyncImage(
                model = request,
                contentDescription = candidate.file.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${candidate.employee.fullName} (ID ${candidate.employee.employeeId})",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${candidate.file.displayName} • ${candidate.employee.designation}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                color = if (candidate.hasExistingPhoto) {
                    sabColors.verificationAmberContainer
                } else {
                    sabColors.statusActiveContainer
                },
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = if (candidate.hasExistingPhoto) "HAS PHOTO" else "NEW",
                    style = SabNumericBadgeStyle,
                    fontWeight = FontWeight.SemiBold,
                    color = if (candidate.hasExistingPhoto) {
                        sabColors.verificationAmber
                    } else {
                        sabColors.statusActive
                    },
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun UnmatchedPreviewRow(item: UnmatchedPhotoItem) {
    val sabColors = SabTheme.colors
    PreviewIssueRow(
        icon = Icons.Outlined.PersonOff,
        iconTint = sabColors.statusResigned,
        fileName = item.file.displayName,
        detail = item.reason
    )
}

@Composable
private fun DuplicatePreviewRow(item: DuplicatePhotoItem) {
    val sabColors = SabTheme.colors
    PreviewIssueRow(
        icon = Icons.Outlined.ContentCopy,
        iconTint = sabColors.verificationAmber,
        fileName = item.file.displayName,
        detail = item.reason
    )
}

@Composable
private fun InvalidPreviewRow(item: InvalidPhotoItem) {
    val sabColors = SabTheme.colors
    PreviewIssueRow(
        icon = Icons.Outlined.BrokenImage,
        iconTint = sabColors.statusTerminated,
        fileName = item.file.displayName,
        detail = item.reason
    )
}

@Composable
private fun PreviewIssueRow(
    icon: ImageVector,
    iconTint: Color,
    fileName: String,
    detail: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = fileName,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SummaryStatLine(
    label: String,
    value: String,
    valueColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = valueColor
        )
    }
}
