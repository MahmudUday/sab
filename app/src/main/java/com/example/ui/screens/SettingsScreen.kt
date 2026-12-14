package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentPasteGo
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RestorePage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TableView
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.model.CloudSyncStatus
import com.example.data.remote.RealtimeConnectionState
import com.example.ui.components.BrandHeader
import com.example.ui.screens.AppUpdateCard
import com.example.ui.components.ConfirmationDialog
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.SabNumericBadgeStyle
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
    onAutoSyncChange: (Boolean) -> Unit,
    onClearImageCache: () -> Unit,
    onCleanOrphanPhotos: () -> Unit,
    onOpenOwnerSignInClick: () -> Unit,
    onOwnerSignOutClick: () -> Unit,
    onUnlockManagementMode: () -> Unit,
    onLockManagementMode: () -> Unit,
    onBackupReminderDaysChange: (Int) -> Unit,
    onAddEmployeeClick: () -> Unit,
    onBulkImportPhotosClick: () -> Unit,
    onImportExcelClick: () -> Unit,
    onDownloadExcelTemplateClick: () -> Unit,
    onOpenVerifiedSyncReportClick: () -> Unit,
    onOpenCloudDirectorySyncClick: () -> Unit,
    onSyncPhotosClick: () -> Unit,
    onRecoverPhotosClick: () -> Unit,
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
                    "Settings • Management, Sync & Backups"
                } else {
                    "Settings • Appearance, Sync & Info"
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
                        shape = RoundedCornerShape(26.dp),
                        elevated = true,
                        accentBorderColor = sabColors.accent.copy(alpha = 0.18f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Palette,
                                    contentDescription = "Appearance",
                                    tint = sabColors.accentSoft,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Appearance & Theme",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Choose AMOLED Dark, Clean Light, or System Default",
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
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(
                                            0.75.dp,
                                            if (selected) sabColors.accent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        leadingIcon = {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = label,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        label = { Text(label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
                                            selectedContainerColor = sabColors.accentContainer,
                                            selectedLabelColor = sabColors.accent,
                                            selectedLeadingIconColor = sabColors.accent
                                        ),
                                        modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                }

                // Cloud Directory Sync & Status
                item(key = "cloud_directory_sync") {
                    val hasPendingCloud = uiState.pendingEmployeeSyncCount > 0 || uiState.pendingPhotoSyncCount > 0
                    val anyCloudRunning = uiState.cloudSyncStatus == CloudSyncStatus.SYNCING
                    val isFailed = uiState.cloudSyncStatus == CloudSyncStatus.FAILED
                    val lastSyncLabel = remember(uiState.lastCloudSyncTimestamp) {
                        if (uiState.lastCloudSyncTimestamp <= 0L) {
                            "NEVER"
                        } else {
                            SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())
                                .format(Date(uiState.lastCloudSyncTimestamp))
                                .uppercase(Locale.ROOT)
                        }
                    }
                    val statusBadgeText = when {
                        !uiState.isSupabaseConfigured -> "SETUP NEEDED"
                        uiState.cloudSyncStatus == CloudSyncStatus.SYNCING -> "SYNCING"
                        uiState.cloudSyncStatus == CloudSyncStatus.FAILED -> "FAILED"
                        uiState.cloudSyncStatus == CloudSyncStatus.PENDING ->
                            "PENDING (${uiState.pendingEmployeeSyncCount + uiState.pendingPhotoSyncCount})"
                        uiState.realtimeConnectionState == RealtimeConnectionState.CONNECTED -> "SYNCED • LIVE"
                        else -> "SYNCED"
                    }
                    val statusBadgeColor = when {
                        !uiState.isSupabaseConfigured -> sabColors.verificationAmber
                        uiState.cloudSyncStatus == CloudSyncStatus.SYNCING -> sabColors.accent
                        uiState.cloudSyncStatus == CloudSyncStatus.FAILED -> sabColors.statusTerminated
                        uiState.cloudSyncStatus == CloudSyncStatus.PENDING -> sabColors.verificationAmber
                        else -> sabColors.statusActive
                    }

                    LiquidGlassCard(
                        shape = RoundedCornerShape(24.dp),
                        accentBorderColor = if (isFailed) sabColors.statusTerminated.copy(alpha = 0.5f) else null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = when {
                                        isFailed -> Icons.Outlined.ErrorOutline
                                        hasPendingCloud -> Icons.Outlined.CloudQueue
                                        else -> Icons.Outlined.CloudDone
                                    },
                                    contentDescription = "Supabase Cloud Sync",
                                    tint = statusBadgeColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Cloud Sync & Status",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    val syncSubtitle = when {
                                        uiState.backgroundSyncProgress != null ->
                                            uiState.backgroundSyncProgress.detail.ifBlank { uiState.backgroundSyncProgress.stage }
                                        anyCloudRunning -> "Synchronizing directory & photos with Supabase..."
                                        !uiState.isSupabaseConfigured -> "Cloud sync unavailable in this build"
                                        isFailed && !uiState.lastSyncErrorMessage.isNullOrBlank() ->
                                            uiState.lastSyncErrorMessage
                                        !uiState.isOwnerSignedIn ->
                                            "Automatic live cloud sync and offline cache active"
                                        hasPendingCloud ->
                                            "${uiState.pendingEmployeeSyncCount} record(s), ${uiState.pendingPhotoSyncCount} photo(s) queued" +
                                                if (uiState.failedPhotoSyncCount > 0) {
                                                    " (${uiState.failedPhotoSyncCount} awaiting retry)"
                                                } else ""
                                        else -> "Cloud and offline Room cache are synchronized"
                                    }
                                    Text(
                                        text = syncSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isFailed) sabColors.statusTerminated else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(0.75.dp, statusBadgeColor.copy(alpha = 0.55f))
                                ) {
                                    Text(
                                        text = statusBadgeText,
                                        style = SabNumericBadgeStyle,
                                        color = statusBadgeColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            uiState.backgroundSyncProgress?.let { progress ->
                                val fraction = progress.fraction
                                if (fraction != null) {
                                    LinearProgressIndicator(
                                        progress = { fraction },
                                        color = sabColors.accent,
                                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp)
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        color = sabColors.accent,
                                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp)
                                    )
                                }
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "LAST SYNCED: $lastSyncLabel",
                                        style = SabNumericBadgeStyle,
                                        color = sabColors.silver
                                    )
                                    Text(
                                        text = "PHOTOS: ${uiState.syncedPhotoCount}/${uiState.totalCount}",
                                        style = SabNumericBadgeStyle,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Auto-Sync in Background",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "Keep directory & photos synced on app launch and network reconnect",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = uiState.autoCloudSyncEnabled,
                                    onCheckedChange = onAutoSyncChange,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                        checkedTrackColor = sabColors.accent
                                    ),
                                    modifier = Modifier.testTag("settings_auto_sync_switch")
                                )
                            }

                            if (!uiState.isSupabaseConfigured) {
                                Surface(
                                    color = sabColors.verificationAmberContainer,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = "Configure SUPABASE_URL, SUPABASE_ANON_KEY, and SUPABASE_STORAGE_BUCKET=employee-photos in Secrets to enable cloud sync.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = sabColors.verificationAmber,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }

                            Button(
                                onClick = onOpenCloudDirectorySyncClick,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("settings_cloud_directory_sync_button")
                            ) {
                                if (uiState.isDirectoryCloudSyncing) {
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
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    when {
                                        uiState.isDirectoryCloudSyncing -> "Syncing Cloud Directory..."
                                        uiState.isOwnerSignedIn -> "One-Click Full Cloud Sync"
                                        else -> "Sync & Refresh Cloud Directory"
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (uiState.isManagementMode) {
                                    OutlinedButton(
                                        onClick = onSyncPhotosClick,
                                        enabled = !anyCloudRunning && uiState.pendingPhotoSyncCount > 0,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("settings_sync_photos_button")
                                    ) {
                                        if (uiState.isPhotoSyncRunning) {
                                            CircularProgressIndicator(
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Outlined.CloudSync,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Sync Queue")
                                    }
                                }

                                OutlinedButton(
                                    onClick = onRecoverPhotosClick,
                                    enabled = !anyCloudRunning && uiState.isSupabaseConfigured,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("settings_recover_photos_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CloudDownload,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (uiState.isManagementMode) "Recover Photos" else "Cache Cloud Photos Offline")
                                }
                            }
                        }
                    }
                }

                // Cache & Photo Storage Management
                item(key = "storage_cache") {
                    val stats = uiState.storageStats
                    val coilSizeLabel = remember(stats.coilCacheBytes) { formatStorageBytes(stats.coilCacheBytes) }
                    val photoSizeLabel = remember(stats.offlinePhotoBytes) { formatStorageBytes(stats.offlinePhotoBytes) }

                    LiquidGlassCard(
                        shape = RoundedCornerShape(26.dp),
                        accentBorderColor = sabColors.silver.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Storage,
                                    contentDescription = "Cache & Photo Storage",
                                    tint = sabColors.accentSoft,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = "Cache & Image Storage",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Manage temporary image cache without removing saved employee records",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "IMAGE THUMBNAIL CACHE",
                                            style = SabNumericBadgeStyle,
                                            color = sabColors.silver
                                        )
                                        Text(
                                            text = coilSizeLabel,
                                            style = SabNumericBadgeStyle,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "OFFLINE PHOTO LIBRARY (${stats.offlinePhotoCount} FILES)",
                                            style = SabNumericBadgeStyle,
                                            color = sabColors.silver
                                        )
                                        Text(
                                            text = photoSizeLabel,
                                            style = SabNumericBadgeStyle,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onClearImageCache,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("settings_clear_image_cache_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteSweep,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Clear Cache")
                                }

                                if (uiState.isManagementMode) {
                                    OutlinedButton(
                                        onClick = onCleanOrphanPhotos,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("settings_prune_orphans_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.CleaningServices,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Clean Unused")
                                    }
                                }
                            }
                        }
                    }
                }

                // Owner Access & Management Lock Card (hidden until 7-tap reveal or Owner is signed in)
                if (uiState.isOwnerSignedIn || uiState.isAdminLoginRevealed) {
                    item(key = "owner_access") {
                        LiquidGlassCard(
                            shape = RoundedCornerShape(24.dp),
                            elevated = uiState.isOwnerSignedIn,
                            accentBorderColor = if (uiState.isManagementMode) sabColors.accent else null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AdminPanelSettings,
                                    contentDescription = "Owner Access",
                                    tint = if (uiState.isOwnerSignedIn) sabColors.accentSoft else sabColors.silver,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (uiState.isOwnerSignedIn) {
                                            "Owner Verified"
                                        } else {
                                            "Owner Access & Editing"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (uiState.isOwnerSignedIn) {
                                            sabColors.accentSoft
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    Text(
                                        text = if (uiState.isOwnerSignedIn) {
                                            val emailLabel = uiState.ownerEmail ?: "Authenticated Owner"
                                            val modeLabel = if (uiState.isManagementMode) "Management Mode unlocked" else "Management Mode locked"
                                            "$emailLabel • $modeLabel"
                                        } else {
                                            "Public users can search and view profiles. Sign in as the authorized Owner to add, edit, delete, or sync changes."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (!uiState.isOwnerSignedIn) {
                                OutlinedButton(
                                    onClick = onOpenOwnerSignInClick,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("settings_owner_signin_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.LockOpen,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Owner Sign In")
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (uiState.isManagementMode) {
                                        OutlinedButton(
                                            onClick = onLockManagementMode,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("settings_lock_management_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Lock,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Lock Editing")
                                        }
                                    } else {
                                        Button(
                                            onClick = onUnlockManagementMode,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("settings_unlock_management_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.LockOpen,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Unlock Editing")
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = onOwnerSignOutClick,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = sabColors.statusTerminated
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("settings_owner_signout_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.Logout,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Sign Out")
                                    }
                                }
                            }
                        }
                    }
                    }
                }

                // Active Management Mode Controls (ONLY shown when Owner is signed in and unlocked)
                if (uiState.isManagementMode) {
                    item(key = "management") {
                        LiquidGlassCard(
                            shape = RoundedCornerShape(24.dp),
                            elevated = true,
                            accentBorderColor = sabColors.accent,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Directory Management Tools",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = sabColors.accentSoft
                                )

                                Button(
                                    onClick = onAddEmployeeClick,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("settings_add_employee_button")
                                ) {
                                    Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Add New Employee")
                                }

                                Button(
                                    onClick = onBulkImportPhotosClick,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = sabColors.accentContainer,
                                        contentColor = sabColors.accent
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("settings_import_employee_photos_button")
                                ) {
                                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Import Employee Photos")
                                }

                                Button(
                                    onClick = onImportExcelClick,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = sabColors.accentContainer,
                                        contentColor = sabColors.accent
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("settings_import_excel_button")
                                ) {
                                    Icon(Icons.Outlined.TableView, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Import Excel Employees (.xlsx / .xls)")
                                }

                                OutlinedButton(
                                    onClick = onDownloadExcelTemplateClick,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("settings_download_excel_template_button")
                                ) {
                                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Download Sample Excel Template (.xlsx)")
                                }

                                OutlinedButton(
                                    onClick = onPasteRosterClick,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("settings_paste_roster_button")
                                ) {
                                    Icon(Icons.Outlined.ContentPasteGo, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Paste CSV / JSON Employee Roster")
                                }

                                OutlinedButton(
                                    onClick = onOpenVerifiedSyncReportClick,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("settings_verified_sync_report_button")
                                ) {
                                    Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Verified Excel Roster Report")
                                }
                            }
                        }
                    }
                }

                // Backup & Data Export (Management Mode only)
                if (uiState.isManagementMode) {
                    item(key = "backup") {
                        LiquidGlassCard(
                            shape = RoundedCornerShape(24.dp),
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
                                        "LAST BACKUP: NEVER"
                                    } else {
                                        val fmt = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
                                        "LAST BACKUP: ${fmt.format(Date(uiState.lastBackupTimestamp)).uppercase()}"
                                    }
                                }
                                Text(
                                    text = lastBackupLabel,
                                    style = SabNumericBadgeStyle,
                                    color = sabColors.silver
                                )

                                Button(
                                    onClick = onExportZipClick,
                                    shape = RoundedCornerShape(12.dp),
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
                                    shape = RoundedCornerShape(12.dp),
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
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("export_csv_button")
                                ) {
                                    Icon(Icons.Outlined.TableView, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Export Employee List (CSV)")
                                }

                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )

                                Text(
                                    text = "Restore & Import (Management Mode)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = sabColors.accentSoft
                                )

                                OutlinedButton(
                                    onClick = onImportZipClick,
                                    shape = RoundedCornerShape(12.dp),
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
                                    shape = RoundedCornerShape(12.dp),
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
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("import_csv_button")
                                ) {
                                    Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Import Employee Roster (CSV)")
                                }

                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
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
                                        val selected = uiState.backupReminderDays == days
                                        FilterChip(
                                            selected = selected,
                                            onClick = { onBackupReminderDaysChange(days) },
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(
                                                0.75.dp,
                                                if (selected) sabColors.accent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            label = { Text(label) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
                                                selectedContainerColor = sabColors.accentContainer,
                                                selectedLabelColor = sabColors.accent
                                            ),
                                            modifier = Modifier.testTag("reminder_chip_$days")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Danger Zone (Management Mode only)
                item(key = "danger") {
                    AnimatedVisibility(visible = uiState.isManagementMode && uiState.totalCount > 0) {
                        LiquidGlassCard(
                            shape = RoundedCornerShape(24.dp),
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
                                    shape = RoundedCornerShape(12.dp),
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

                // About App & Diagnostics Section (tapping 7 times also enables Admin Login)
                item(key = "about") {
                    val aboutTapInteraction = remember { MutableInteractionSource() }
                    LiquidGlassCard(
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = aboutTapInteraction,
                                indication = null,
                                onClick = onTitleTap
                            )
                            .testTag("settings_app_info_tap_target")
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
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "App Info & Diagnostics",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Text(
                                text = "VERSION ${BuildConfig.VERSION_NAME} (BUILD ${BuildConfig.VERSION_CODE}) • OFFLINE-FIRST + SUPABASE",
                                style = SabNumericBadgeStyle,
                                color = sabColors.silver
                            )
                            Text(
                                text = "Employee profiles, photos, and status history remain available offline in Room and synchronize seamlessly with Supabase.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "STORED RECORDS: ${uiState.totalCount} (${uiState.activeCount} ACTIVE • ${uiState.resignedCount} RESIGNED • ${uiState.terminatedCount} TERMINATED)",
                                        style = SabNumericBadgeStyle,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (uiState.isManagementMode) {
                                        Text(
                                            text = "BUCKET: employee-photos • AUTO-SYNC: ${if (uiState.autoCloudSyncEnabled) "ON" else "PAUSED"}",
                                            style = SabNumericBadgeStyle,
                                            color = sabColors.silver
                                        )
                                    } else {
                                        Text(
                                            text = "AUTO-SYNC: ${if (uiState.autoCloudSyncEnabled) "ON" else "PAUSED"}",
                                            style = SabNumericBadgeStyle,
                                            color = sabColors.silver
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "app_updates") {
                    AppUpdateCard()
                }

                // Developer Credit Footer Card
                item(key = "developer_credit") {
                    LiquidGlassCard(
                        shape = RoundedCornerShape(24.dp),
                        elevated = true,
                        accentBorderColor = sabColors.silver.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_credit_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Mahmud Uday",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Section B",
                                style = MaterialTheme.typography.bodyMedium,
                                color = sabColors.silver,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "ID: 4500",
                                style = SabNumericBadgeStyle,
                                color = sabColors.silver,
                                textAlign = TextAlign.Center
                            )
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                            Text(
                                text = "Build with \uD83E\uDE75",
                                style = MaterialTheme.typography.labelLarge,
                                color = sabColors.silver,
                                textAlign = TextAlign.Center
                            )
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

private fun formatStorageBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
