package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.ExitToApp
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.model.StatusHistoryEntity
import com.example.ui.components.ConfirmationDialog
import com.example.ui.components.DepartureStatusDialog
import com.example.ui.components.EmployeeAvatar
import com.example.ui.components.StatusBadge
import com.example.ui.theme.SabTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeProfileScreen(
    employee: EmployeeEntity?,
    statusHistory: List<StatusHistoryEntity> = emptyList(),
    isManagementMode: Boolean,
    onBack: () -> Unit,
    onEditClick: (EmployeeEntity) -> Unit,
    onPhotoSelected: (EmployeeEntity, Uri) -> Unit,
    onRemovePhoto: (EmployeeEntity) -> Unit,
    onStatusChange: (EmployeeEntity, EmploymentStatus, String?, String?) -> Unit,
    onDeleteEmployee: (EmployeeEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val sabColors = SabTheme.colors
    val context = LocalContext.current
    var pendingDepartureStatus by remember { mutableStateOf<EmploymentStatus?>(null) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && employee != null) {
            onPhotoSelected(employee, uri)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TopAppBar(
            title = {
                Text(
                    text = "Employee Profile",
                    style = MaterialTheme.typography.titleLarge
                )
            },
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("profile_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back"
                    )
                }
            },
            actions = {
                if (isManagementMode && employee != null) {
                    IconButton(
                        onClick = { onEditClick(employee) },
                        modifier = Modifier.testTag("profile_top_edit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Edit employee",
                            tint = sabColors.accentSoft
                        )
                    }
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.testTag("profile_top_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete employee",
                            tint = sabColors.statusTerminated
                        )
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground
            )
        )

        if (employee == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Employee record not found.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "hero") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        EmployeeAvatar(
                            fullName = employee.fullName,
                            photoPath = employee.photoPath,
                            size = 88.dp,
                            needsVerification = employee.needsVerification
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = "ID ${employee.employeeId}",
                            style = MaterialTheme.typography.labelMedium,
                            color = sabColors.accentSoft
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = employee.fullName,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = employee.designation,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        StatusBadge(status = employee.status)

                        if (isManagementMode) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier.testTag("profile_change_photo_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AddAPhoto,
                                        contentDescription = "Change photo",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (employee.photoPath == null) "Upload Photo" else "Change Photo")
                                }
                                if (employee.photoPath != null) {
                                    OutlinedButton(
                                        onClick = { onRemovePhoto(employee) },
                                        modifier = Modifier.testTag("profile_remove_photo_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.HideImage,
                                            contentDescription = "Remove photo",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (employee.needsVerification) {
                item(key = "verification") {
                    Surface(
                        color = sabColors.verificationAmberContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, sabColors.verificationAmber.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = "Needs verification",
                                tint = sabColors.verificationAmber
                            )
                            Text(
                                text = "Flagged for manual verification. Confirm original ID and spelling in Management Mode.",
                                style = MaterialTheme.typography.bodySmall,
                                color = sabColors.verificationAmber
                            )
                        }
                    }
                }
            }

            item(key = "details") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Employment Information",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        ProfileDetailRow(
                            icon = Icons.Outlined.Badge,
                            label = "Employee ID",
                            value = employee.employeeId
                        )
                        ProfileDetailRow(
                            icon = Icons.Outlined.WorkOutline,
                            label = "Designation",
                            value = employee.designation.ifBlank { "Not specified" }
                        )
                        ProfileDetailRow(
                            icon = Icons.Outlined.Storefront,
                            label = "Department",
                            value = employee.department.ifBlank { "Not specified" }
                        )
                        ProfileDetailRow(
                            icon = Icons.Outlined.Event,
                            label = "Joining Date",
                            value = employee.joiningDate.ifBlank { "Not recorded" }
                        )
                        ProfileDetailRow(
                            icon = Icons.Outlined.Call,
                            label = "Contact Number",
                            value = employee.contactNumber.ifBlank { "Not provided" },
                            trailing = if (employee.contactNumber.isNotBlank()) {
                                {
                                    OutlinedButton(
                                        onClick = {
                                            val dialIntent = Intent(
                                                Intent.ACTION_DIAL,
                                                Uri.parse("tel:${employee.contactNumber}")
                                            )
                                            runCatching { context.startActivity(dialIntent) }
                                        },
                                        modifier = Modifier.testTag("profile_call_button")
                                    ) {
                                        Text("Call")
                                    }
                                }
                            } else null
                        )
                        ProfileDetailRow(
                            icon = Icons.Outlined.Notes,
                            label = "Remarks",
                            value = employee.remarks.ifBlank { "No remarks" }
                        )
                    }
                }
            }

            if (employee.status != EmploymentStatus.ACTIVE) {
                val statusTint = if (employee.status == EmploymentStatus.RESIGNED) {
                    sabColors.statusResigned
                } else {
                    sabColors.statusTerminated
                }
                item(key = "departure") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, statusTint.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Departure Record (${employee.status.label})",
                                style = MaterialTheme.typography.titleMedium,
                                color = statusTint
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            ProfileDetailRow(
                                icon = Icons.Outlined.Event,
                                label = "Leaving Date",
                                value = employee.leavingDate ?: "Not recorded"
                            )
                            ProfileDetailRow(
                                icon = Icons.Outlined.Notes,
                                label = "Departure Remarks",
                                value = employee.departureRemarks ?: "No departure remarks"
                            )
                        }
                    }
                }
            }

            if (statusHistory.isNotEmpty()) {
                item(key = "status_history") {
                    StatusHistoryCard(
                        history = statusHistory,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item(key = "management") {
                AnimatedVisibility(visible = isManagementMode) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, sabColors.accent.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Management Controls",
                                style = MaterialTheme.typography.titleMedium,
                                color = sabColors.accentSoft
                            )

                            Button(
                                onClick = { onEditClick(employee) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("profile_edit_info_button")
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Edit Info, Designation & Remarks")
                            }

                            if (employee.status == EmploymentStatus.ACTIVE) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { pendingDepartureStatus = EmploymentStatus.RESIGNED },
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = sabColors.statusResigned),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("profile_mark_resigned_button")
                                    ) {
                                        Icon(Icons.Outlined.ExitToApp, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Resigned")
                                    }
                                    OutlinedButton(
                                        onClick = { pendingDepartureStatus = EmploymentStatus.TERMINATED },
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = sabColors.statusTerminated),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("profile_mark_terminated_button")
                                    ) {
                                        Icon(Icons.Outlined.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Terminated")
                                    }
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { showRestoreConfirm = true },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = sabColors.statusActive),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("profile_restore_active_button")
                                ) {
                                    Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Restore to Active Status")
                                }
                            }

                            OutlinedButton(
                                onClick = { showDeleteConfirm = true },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = sabColors.statusTerminated),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("profile_delete_button")
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Delete Record Permanently")
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDepartureStatus?.let { targetStatus ->
        if (employee != null) {
            DepartureStatusDialog(
                employeeName = employee.fullName,
                targetStatus = targetStatus,
                onConfirm = { leavingDate, departureRemarks ->
                    onStatusChange(employee, targetStatus, leavingDate, departureRemarks)
                    pendingDepartureStatus = null
                },
                onDismiss = { pendingDepartureStatus = null }
            )
        }
    }

    if (showRestoreConfirm && employee != null) {
        ConfirmationDialog(
            title = "Restore to Active",
            message = "Restore ${employee.fullName} (${employee.employeeId}) to Active status?",
            confirmText = "Restore",
            onConfirm = {
                onStatusChange(employee, EmploymentStatus.ACTIVE, null, null)
                showRestoreConfirm = false
            },
            onDismiss = { showRestoreConfirm = false }
        )
    }

    if (showDeleteConfirm && employee != null) {
        ConfirmationDialog(
            title = "Delete Employee Record",
            message = "Permanently delete ${employee.fullName} (${employee.employeeId})? If they left the company, consider marking them Resigned or Terminated instead to preserve their record.",
            confirmText = "Delete",
            isDestructive = true,
            onConfirm = {
                showDeleteConfirm = false
                onDeleteEmployee(employee)
                onBack()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

@Composable
private fun ProfileDetailRow(
    icon: ImageVector,
    label: String,
    value: String,
    trailing: (@Composable () -> Unit)? = null
) {
    val sabColors = SabTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = sabColors.accentSoft,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
private fun StatusHistoryCard(
    history: List<StatusHistoryEntity>,
    modifier: Modifier = Modifier
) {
    val sabColors = SabTheme.colors
    val timestampFormat = remember {
        SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.testTag("profile_status_history_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = "Status History",
                    tint = sabColors.accentSoft,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Status History",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            history.forEachIndexed { index, entry ->
                val transitionLabel = if (entry.previousStatus == null) {
                    "Registered as ${entry.newStatus.label}"
                } else {
                    "${entry.previousStatus.label} -> ${entry.newStatus.label}"
                }
                val badgeTint = when (entry.newStatus) {
                    EmploymentStatus.ACTIVE -> sabColors.statusActive
                    EmploymentStatus.RESIGNED -> sabColors.statusResigned
                    EmploymentStatus.TERMINATED -> sabColors.statusTerminated
                }
                val formattedTime = remember(entry.changedAt) {
                    timestampFormat.format(Date(entry.changedAt))
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = transitionLabel,
                            style = MaterialTheme.typography.titleSmall,
                            color = badgeTint
                        )
                        Text(
                            text = formattedTime,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (entry.effectiveDate.isNotBlank()) {
                        Text(
                            text = "Effective: ${entry.effectiveDate}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (entry.remarks.isNotBlank()) {
                        Text(
                            text = entry.remarks,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (index < history.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
        }
    }
}

