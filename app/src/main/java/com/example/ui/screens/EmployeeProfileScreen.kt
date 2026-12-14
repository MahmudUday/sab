package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Size
import java.io.File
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
import org.json.JSONObject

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
                EmployeeProfilePageContent(
                    employee = pageEmployee,
                    statusHistory = statusHistoryProvider(pageEmployee.employeeId),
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
    statusHistory: StateFlow<List<StatusHistoryEntity>>,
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
    var showPhotoPreview by remember(employee.employeeId) { mutableStateOf(false) }
    val previewImageModel: Any? = remember(employee.photoPath, employee.remotePhotoUrl) {
        val localFile = employee.photoPath
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?.takeIf { it.exists() }
        localFile ?: employee.remotePhotoUrl
            ?.trim()
            ?.takeIf { it.startsWith("https://") }
    }
    val historyEntries by statusHistory.collectAsStateWithLifecycle(initialValue = emptyList())
    val customInfoFields = remember(employee.customFieldsJson) {
        runCatching {
            val custom = JSONObject(employee.customFieldsJson)
            custom.keys().asSequence()
                .map { it to custom.optString(it).trim() }
                .filter { it.first.isNotBlank() && it.second.isNotBlank() }
                .sortedBy { it.first.lowercase() }
                .toList()
        }.getOrDefault(emptyList())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "hero") {
            LiquidGlassCard(
                shape = RoundedCornerShape(28.dp),
                elevated = true,
                accentBorderColor = sabColors.accent,
                containerTint = Color(0xFF101725),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "SAB • PEOPLE OPERATIONS",
                        style = MaterialTheme.typography.labelSmall,
                        color = sabColors.accent
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(25.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, sabColors.accent.copy(alpha = 0.42f)),
                            modifier = Modifier
                                .liquidGlassSurface(cornerRadius = 27.dp, elevated = true, accentBorder = sabColors.accent)
                                .padding(4.dp)
                                .clickable(enabled = previewImageModel != null) { showPhotoPreview = true }
                        ) {
                            EmployeeAvatar(
                                fullName = employee.fullName,
                                photoPath = employee.photoPath,
                                remotePhotoUrl = employee.remotePhotoUrl,
                                size = 112.dp,
                                needsVerification = employee.needsVerification
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(
                                text = "EMPLOYEE PROFILE",
                                style = MaterialTheme.typography.labelSmall,
                                color = sabColors.accent
                            )
                            Text(
                                text = employee.fullName,
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = employee.designation.ifBlank { "Designation not specified" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = Department.normalizeForDisplay(employee.department),
                                style = MaterialTheme.typography.labelMedium,
                                color = sabColors.silver,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                                shape = RoundedCornerShape(9.dp),
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Text(
                                    text = "ID  ${employee.employeeId}",
                                    style = SabNumericBadgeStyle,
                                    color = sabColors.accent,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                )
                            }
                            StatusBadge(status = employee.status)
                        }
                    }
                    if (isSyncFailed || isSyncPending) {
                        val badgeTint = if (isSyncFailed) sabColors.statusTerminated else sabColors.verificationAmber
                        val badgeText = if (isSyncFailed) "CLOUD SYNC FAILED — WILL RETRY" else "CLOUD SYNC PENDING"
                        Surface(color = badgeTint.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                            Text(
                                text = badgeText,
                                style = SabNumericBadgeStyle,
                                color = badgeTint,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                    if (isManagementMode && employee.photoSyncStatus != PhotoSyncStatus.NONE) {
                        val (syncLabel, syncTint) = when (employee.photoSyncStatus) {
                            PhotoSyncStatus.SYNCED -> "PHOTO SYNCED TO CLOUD" to sabColors.silver
                            PhotoSyncStatus.PENDING_UPLOAD -> "PHOTO PENDING CLOUD SYNC" to sabColors.verificationAmber
                            PhotoSyncStatus.FAILED -> "PHOTO SYNC RETRY QUEUED" to sabColors.statusTerminated
                            PhotoSyncStatus.NONE -> "" to sabColors.silver
                        }
                        Surface(color = syncTint.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                            Text(
                                text = syncLabel,
                                style = SabNumericBadgeStyle,
                                color = syncTint,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp)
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
                    shape = RoundedCornerShape(20.dp),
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
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "EMPLOYMENT INFORMATION",
                        style = MaterialTheme.typography.labelLarge,
                        color = sabColors.accent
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
                                IconButton(
                                    onClick = {
                                        val dialIntent = Intent(
                                            Intent.ACTION_DIAL,
                                            Uri.parse("tel:${employee.contactNumber}")
                                        )
                                        runCatching { context.startActivity(dialIntent) }
                                    },
                                    modifier = Modifier.testTag("profile_call_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Call,
                                        contentDescription = "Call ${employee.fullName}",
                                        tint = sabColors.accent,
                                        modifier = Modifier.size(23.dp)
                                    )
                                }
                            }
                        } else null
                    )
                    ProfileDetailRow(
                        icon = Icons.AutoMirrored.Outlined.Notes,
                        label = "Remarks",
                        value = employee.remarks.ifBlank { "No remarks" }
                    )
                    customInfoFields.forEach { (label, value) ->
                        ProfileDetailRow(
                            icon = Icons.Outlined.Badge,
                            label = label,
                            value = value
                        )
                    }
                }
            }
        }

        item(key = "employment_timeline") {
            LiquidGlassCard(
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "EMPLOYMENT TIMELINE",
                        style = MaterialTheme.typography.labelLarge,
                        color = sabColors.accent
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                    if (employee.joiningDate.isNotBlank()) {
                        Text(
                            text = "Joined • ${employee.joiningDate}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SabTheme.colors.statusActive
                        )
                    }
                    historyEntries.sortedByDescending { it.changedAt }.forEach { entry ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "${entry.previousStatus?.label ?: "Record created"} → ${entry.newStatus.label}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = entry.effectiveDate.ifBlank { "Date not recorded" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (entry.remarks.isNotBlank()) {
                                Text(
                                    text = entry.remarks,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (employee.joiningDate.isBlank() && historyEntries.isEmpty()) {
                        Text(
                            text = "No employment history has been recorded yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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
                    shape = RoundedCornerShape(24.dp),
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

        if (isManagementMode) {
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

    if (showPhotoPreview && previewImageModel != null) {
        val previewRequest = remember(previewImageModel) {
            ImageRequest.Builder(context)
                .data(previewImageModel)
                .size(Size.ORIGINAL)
                .precision(Precision.EXACT)
                .crossfade(true)
                .build()
        }
        Dialog(
            onDismissRequest = { showPhotoPreview = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xF5080A10))
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            employee.fullName,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "HD PHOTO PREVIEW",
                            style = MaterialTheme.typography.labelSmall,
                            color = sabColors.accent
                        )
                    }
                    IconButton(onClick = { showPhotoPreview = false }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Close photo preview",
                            tint = Color.White
                        )
                    }
                }
                AsyncImage(
                    model = previewRequest,
                    contentDescription = "Full resolution photo of ${employee.fullName}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(vertical = 10.dp)
                )
                Text(
                    "Tap outside or press back to close",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFB8C1D1),
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp)
                )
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
            tint = sabColors.accent.copy(alpha = 0.88f),
            modifier = Modifier.size(20.dp)
        )
        Column(
            modifier = Modifier.weight(1f).padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label.uppercase(),
                style = SabNumericBadgeStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (trailing != null) {
            trailing()
        }
    }
}

