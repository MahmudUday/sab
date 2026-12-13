package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.Department
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.model.PhotoSyncStatus
import com.example.data.model.StatusHistoryEntity
import com.example.ui.components.ConfirmationDialog
import com.example.ui.components.DepartureStatusDialog
import com.example.ui.components.EmployeeAvatar
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.StatusBadge
import com.example.ui.components.liquidGlassSurface
import com.example.ui.theme.SabNumericBadgeStyle
import com.example.ui.theme.SabTheme
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun EmployeeProfileScreen(
    employeesInOrder: List<EmployeeEntity>,
    initialEmployeeId: String,
    fallbackEmployee: EmployeeEntity?,
    statusHistoryProvider: (String) -> StateFlow<List<StatusHistoryEntity>>,
    isManagementMode: Boolean,
    syncPendingEmployeeIds: Set<String> = emptySet(),
    syncFailedEmployeeIds: Set<String> = emptySet(),
    onBack: () -> Unit,
    onPrefetchAdjacent: (List<EmployeeEntity>) -> Unit,
    onEditClick: (EmployeeEntity) -> Unit,
    onPhotoSelected: (EmployeeEntity, Uri) -> Unit,
    onRemovePhoto: (EmployeeEntity) -> Unit,
    onStatusChange: (EmployeeEntity, EmploymentStatus, String?, String?) -> Unit,
    onDeleteEmployee: (EmployeeEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val sabColors = SabTheme.colors
    val effectiveList = remember(employeesInOrder, fallbackEmployee, initialEmployeeId) {
        when {
            employeesInOrder.any { it.employeeId == initialEmployeeId } -> employeesInOrder
            fallbackEmployee != null -> listOf(fallbackEmployee)
            employeesInOrder.isNotEmpty() -> employeesInOrder
            else -> emptyList()
        }
    }

    val initialPage = remember(effectiveList, initialEmployeeId) {
        effectiveList.indexOfFirst { it.employeeId == initialEmployeeId }.coerceAtLeast(0)
    }

    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { effectiveList.size.coerceAtLeast(1) }
    )

    // Re-anchor smoothly if an employee ID was edited while viewing their profile
    LaunchedEffect(initialEmployeeId, effectiveList.size) {
        val targetIndex = effectiveList.indexOfFirst { it.employeeId == initialEmployeeId }
        if (targetIndex >= 0 && pagerState.currentPage != targetIndex && effectiveList.getOrNull(pagerState.currentPage)?.employeeId != initialEmployeeId) {
            pagerState.scrollToPage(targetIndex)
        }
    }

    // Prefetch adjacent photos when resting on a page for butter-smooth swipes
    LaunchedEffect(pagerState.currentPage, effectiveList) {
        val idx = pagerState.currentPage
        val adjacent = buildList {
            effectiveList.getOrNull(idx - 1)?.let { add(it) }
            effectiveList.getOrNull(idx + 1)?.let { add(it) }
        }
        if (adjacent.isNotEmpty()) {
            onPrefetchAdjacent(adjacent)
        }
    }

    val currentEmployee = effectiveList.getOrNull(pagerState.currentPage) ?: fallbackEmployee
    var pendingDepartureStatus by remember { mutableStateOf<EmploymentStatus?>(null) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var activePhotoTarget by remember { mutableStateOf<EmployeeEntity?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val target = activePhotoTarget ?: currentEmployee
        if (uri != null && target != null) {
            onPhotoSelected(target, uri)
        }
        activePhotoTarget = null
    }

    LiquidGlassBackdrop(
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .liquidGlassSurface(
                        cornerRadius = 20.dp,
                        elevated = true,
                        accentBorder = if (isManagementMode) sabColors.accent else null
                    )
                    .defaultMinSize(minHeight = 56.dp)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("profile_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Employee Profile",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (effectiveList.size > 1) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = "${pagerState.currentPage + 1} / ${effectiveList.size}",
                                style = SabNumericBadgeStyle,
                                color = sabColors.silver,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                if (isManagementMode && currentEmployee != null) {
                    IconButton(
                        onClick = { onEditClick(currentEmployee) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("profile_top_edit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Edit employee",
                            tint = sabColors.accent
                        )
                    }
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("profile_top_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete employee",
                            tint = sabColors.statusTerminated
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(8.dp))
                }
            }

            if (effectiveList.isEmpty()) {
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
                return@LiquidGlassBackdrop
            }

            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                key = { page -> effectiveList[page].employeeId },
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .testTag("employee_profile_pager")
            ) { pageIndex ->
                val pageEmployee = effectiveList[pageIndex]
                val statusHistory by remember(pageEmployee.employeeId) {
                    statusHistoryProvider(pageEmployee.employeeId)
                }.collectAsStateWithLifecycle()

                EmployeeProfilePageContent(
                    employee = pageEmployee,
                    statusHistory = statusHistory,
                    isManagementMode = isManagementMode,
                    isSyncPending = pageEmployee.employeeId in syncPendingEmployeeIds,
                    isSyncFailed = pageEmployee.employeeId in syncFailedEmployeeIds,
                    onPickPhoto = { target ->
                        activePhotoTarget = target
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onRemovePhoto = onRemovePhoto,
                    onEditClick = onEditClick,
                    onRequestDeparture = { pendingDepartureStatus = it },
                    onRequestRestore = { showRestoreConfirm = true },
                    onRequestDelete = { showDeleteConfirm = true }
                )
            }
        }
    }

    pendingDepartureStatus?.let { targetStatus ->
        val emp = currentEmployee
        if (emp != null) {
            DepartureStatusDialog(
                employeeName = emp.fullName,
                targetStatus = targetStatus,
                onConfirm = { leavingDate, departureRemarks ->
                    onStatusChange(emp, targetStatus, leavingDate, departureRemarks)
                    pendingDepartureStatus = null
                },
                onDismiss = { pendingDepartureStatus = null }
            )
        }
    }

    if (showRestoreConfirm && currentEmployee != null) {
        val emp = currentEmployee
        ConfirmationDialog(
            title = "Restore to Active",
            message = "Restore ${emp.fullName} (${emp.employeeId}) to Active status?",
            confirmText = "Restore",
            onConfirm = {
                onStatusChange(emp, EmploymentStatus.ACTIVE, null, null)
                showRestoreConfirm = false
            },
            onDismiss = { showRestoreConfirm = false }
        )
    }

    if (showDeleteConfirm && currentEmployee != null) {
        val emp = currentEmployee
        ConfirmationDialog(
            title = "Delete Employee Record",
            message = "Permanently delete ${emp.fullName} (${emp.employeeId})? If they left the company, consider marking them Resigned or Terminated instead to preserve their record.",
            confirmText = "Delete",
            isDestructive = true,
            onConfirm = {
                showDeleteConfirm = false
                onDeleteEmployee(emp)
                onBack()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

@Composable
private fun EmployeeProfilePageContent(
    employee: EmployeeEntity,
    statusHistory: List<StatusHistoryEntity>,
    isManagementMode: Boolean,
    isSyncPending: Boolean,
    isSyncFailed: Boolean,
    onPickPhoto: (EmployeeEntity) -> Unit,
    onRemovePhoto: (EmployeeEntity) -> Unit,
    onEditClick: (EmployeeEntity) -> Unit,
    onRequestDeparture: (EmploymentStatus) -> Unit,
    onRequestRestore: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val sabColors = SabTheme.colors
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "hero") {
            LiquidGlassCard(
                shape = MaterialTheme.shapes.extraLarge,
                elevated = true,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    EmployeeAvatar(
                        fullName = employee.fullName,
                        photoPath = employee.photoPath,
                        remotePhotoUrl = employee.remotePhotoUrl,
                        size = 94.dp,
                        needsVerification = employee.needsVerification
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = "ID ${employee.employeeId}",
                            style = SabNumericBadgeStyle,
                            color = sabColors.silver,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = employee.fullName,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(modifier = Modifier.height(3.dp))

                    Text(
                        text = employee.designation,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    StatusBadge(status = employee.status)

                    if (isSyncFailed || isSyncPending) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val badgeTint = if (isSyncFailed) sabColors.statusTerminated else sabColors.verificationAmber
                        val badgeText = if (isSyncFailed) "CLOUD SYNC FAILED — WILL RETRY" else "CLOUD SYNC PENDING"
                        Surface(
                            color = badgeTint.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = badgeText,
                                style = SabNumericBadgeStyle,
                                color = badgeTint,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (isManagementMode && employee.photoSyncStatus != PhotoSyncStatus.NONE) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val (syncLabel, syncTint) = when (employee.photoSyncStatus) {
                            PhotoSyncStatus.SYNCED -> "PHOTO SYNCED TO CLOUD" to sabColors.silver
                            PhotoSyncStatus.PENDING_UPLOAD -> "PHOTO PENDING CLOUD SYNC" to sabColors.verificationAmber
                            PhotoSyncStatus.FAILED -> "PHOTO SYNC RETRY QUEUED" to sabColors.statusTerminated
                            PhotoSyncStatus.NONE -> "" to sabColors.silver
                        }
                        Surface(
                            color = syncTint.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = syncLabel,
                                style = SabNumericBadgeStyle,
                                color = syncTint,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (isManagementMode) {
                        Spacer(modifier = Modifier.height(14.dp))
                        val hasPhoto = !employee.photoPath.isNullOrBlank() || !employee.remotePhotoUrl.isNullOrBlank()
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onPickPhoto(employee) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("profile_change_photo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AddAPhoto,
                                    contentDescription = "Change photo",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (hasPhoto) "Change Photo" else "Upload Photo")
                            }
                            if (hasPhoto) {
                                OutlinedButton(
                                    onClick = { onRemovePhoto(employee) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("profile_remove_photo_button")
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

        if (isManagementMode && employee.needsVerification) {
            item(key = "verification") {
                LiquidGlassCard(
                    shape = MaterialTheme.shapes.medium,
                    accentBorderColor = sabColors.verificationAmber,
                    containerTint = sabColors.verificationAmberContainer.copy(alpha = 0.8f),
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
            LiquidGlassCard(
                shape = MaterialTheme.shapes.large,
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
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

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
                        value = Department.normalizeForDisplay(employee.department)
                    )
                    if (employee.teamName.isNotBlank()) {
                        ProfileDetailRow(
                            icon = Icons.Outlined.Groups,
                            label = "Team / Line",
                            value = employee.teamName
                        )
                    }
                    if (employee.reportingPersonName.isNotBlank()) {
                        ProfileDetailRow(
                            icon = Icons.Outlined.ManageAccounts,
                            label = "Reporting Person",
                            value = employee.reportingPersonName
                        )
                    }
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
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("profile_call_button")
                                ) {
                                    Text("Call")
                                }
                            }
                        } else null
                    )
                    ProfileDetailRow(
                        icon = Icons.AutoMirrored.Outlined.Notes,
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
                LiquidGlassCard(
                    shape = MaterialTheme.shapes.large,
                    accentBorderColor = statusTint,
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
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                        ProfileDetailRow(
                            icon = Icons.Outlined.Event,
                            label = "Leaving Date",
                            value = employee.leavingDate ?: "Not recorded"
                        )
                        ProfileDetailRow(
                            icon = Icons.AutoMirrored.Outlined.Notes,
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

        if (isManagementMode) {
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
                        Text(
                            text = "Management Controls",
                            style = MaterialTheme.typography.titleMedium,
                            color = sabColors.accent
                        )

                        Button(
                            onClick = { onEditClick(employee) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("profile_edit_info_button")
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Edit All Info, Photo & Remarks")
                        }

                        if (employee.status == EmploymentStatus.ACTIVE) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onRequestDeparture(EmploymentStatus.RESIGNED) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = sabColors.statusResigned),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("profile_mark_resigned_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.ExitToApp, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Resigned")
                                }
                                OutlinedButton(
                                    onClick = { onRequestDeparture(EmploymentStatus.TERMINATED) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = sabColors.statusTerminated),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("profile_mark_terminated_button")
                                ) {
                                    Icon(Icons.Outlined.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Terminated")
                                }
                            }
                        } else {
                            OutlinedButton(
                                onClick = onRequestRestore,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = sabColors.statusActive),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("profile_restore_active_button")
                            ) {
                                Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Restore to Active Status")
                            }
                        }

                        OutlinedButton(
                            onClick = onRequestDelete,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = sabColors.statusTerminated),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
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
            tint = sabColors.silver,
            modifier = Modifier.size(19.dp)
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
    val formattedEntries = remember(history) {
        val fmt = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
        history.map { entry ->
            entry to fmt.format(Date(entry.changedAt))
        }
    }

    LiquidGlassCard(
        shape = MaterialTheme.shapes.large,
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
                    tint = sabColors.silver,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Status History",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

            formattedEntries.forEachIndexed { index, (entry, formattedTime) ->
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
                            style = SabNumericBadgeStyle,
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

                if (index < formattedEntries.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                }
            }
        }
    }
}
