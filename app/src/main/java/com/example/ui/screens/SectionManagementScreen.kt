package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Apartment
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.SectionProfileEntity
import com.example.data.model.SectionSlot
import com.example.ui.components.BrandHeader
import com.example.ui.components.EmployeeAvatar
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.SabGlassDialog
import com.example.ui.theme.SabNumericBadgeStyle
import com.example.ui.theme.SabTheme
import com.example.ui.viewmodel.DirectoryUiState
import java.io.File

@Composable
fun SectionManagementScreen(
    uiState: DirectoryUiState,
    onTitleTap: () -> Unit,
    onOpenOwnerSignIn: () -> Unit,
    onUnlockManagementMode: () -> Unit,
    onSaveSectionProfile: (
        slot: SectionSlot,
        fullName: String,
        designation: String,
        department: String,
        contactInfo: String,
        remarks: String,
        pendingPhotoUri: Uri?,
        removeExistingPhoto: Boolean
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    val sabColors = SabTheme.colors
    val context = LocalContext.current

    val profiles = remember(uiState.sectionProfiles) {
        val base = if (uiState.sectionProfiles.isEmpty()) {
            SectionSlot.defaultEmptyProfiles()
        } else {
            uiState.sectionProfiles
        }
        base.sortedBy { it.displayOrder }
    }
    val assignedCount = remember(profiles) { profiles.count { it.isAssigned } }
    var editingProfile by remember { mutableStateOf<SectionProfileEntity?>(null) }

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
                subtitle = "Section Management • $assignedCount of ${profiles.size} leadership slots set",
                isManagementMode = uiState.isManagementMode,
                onTitleTap = onTitleTap
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (uiState.isOwnerSignedIn || uiState.isAdminLoginRevealed) {
                    item(key = "section_access_banner", contentType = "banner") {
                        SectionAccessBanner(
                            isOwnerSignedIn = uiState.isOwnerSignedIn,
                            isManagementMode = uiState.isManagementMode,
                            onOpenOwnerSignIn = onOpenOwnerSignIn,
                            onUnlockManagementMode = onUnlockManagementMode
                        )
                    }
                }

                items(
                    items = profiles,
                    key = { it.slotKey },
                    contentType = { "section_profile_card" }
                ) { profile ->
                    SectionProfileCard(
                        profile = profile,
                        canEdit = uiState.isManagementMode,
                        onEditClick = { editingProfile = profile },
                        onCallClick = { phone ->
                            val cleanDigits = phone.filter { it.isDigit() || it == '+' }
                            if (cleanDigits.isNotBlank()) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleanDigits"))
                                    )
                                }
                            }
                        },
                        sabColorsAccent = sabColors.accent,
                        sabColorsSilver = sabColors.silver,
                        sabColorsAccentContainer = sabColors.accentContainer
                    )
                }
            }
        }
    }

    editingProfile?.let { target ->
        val targetSlot = SectionSlot.fromKey(target.slotKey) ?: SectionSlot.CHINESE_BOSS_01
        SectionProfileEditDialog(
            profile = target,
            slot = targetSlot,
            onDismiss = { editingProfile = null },
            onSave = { name, designation, department, contact, remarks, photoUri, removePhoto ->
                onSaveSectionProfile(
                    targetSlot,
                    name,
                    designation,
                    department,
                    contact,
                    remarks,
                    photoUri,
                    removePhoto
                )
                editingProfile = null
            }
        )
    }
}

@Composable
private fun SectionAccessBanner(
    isOwnerSignedIn: Boolean,
    isManagementMode: Boolean,
    onOpenOwnerSignIn: () -> Unit,
    onUnlockManagementMode: () -> Unit
) {
    val sabColors = SabTheme.colors
    LiquidGlassCard(
        shape = RoundedCornerShape(20.dp),
        elevated = isManagementMode,
        accentBorderColor = if (isManagementMode) sabColors.accent.copy(alpha = 0.45f) else null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("section_access_banner")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = when {
                    isManagementMode -> Icons.Outlined.AdminPanelSettings
                    isOwnerSignedIn -> Icons.Outlined.Lock
                    else -> Icons.Outlined.ManageAccounts
                },
                contentDescription = "Section Management Access",
                tint = if (isManagementMode) sabColors.accent else sabColors.silver,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        isManagementMode -> "Owner Editing Unlocked"
                        isOwnerSignedIn -> "Owner Signed In (Locked)"
                        else -> "Leadership Directory"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = when {
                        isManagementMode ->
                            "Update leadership names, roles, contact numbers, or portraits. Saved changes sync automatically."
                        isOwnerSignedIn ->
                            "Unlock Management Mode to edit Chinese Boss 01, Chinese Boss 02, or Supervisor details."
                        else ->
                            "View-only leadership slots. Only the authorized Owner can edit section leadership."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!isOwnerSignedIn) {
                OutlinedButton(
                    onClick = onOpenOwnerSignIn,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("section_owner_signin_button")
                ) {
                    Text("Owner Sign In", maxLines = 1)
                }
            } else if (!isManagementMode) {
                OutlinedButton(
                    onClick = onUnlockManagementMode,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("section_unlock_editing_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LockOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Unlock", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SectionProfileCard(
    profile: SectionProfileEntity,
    canEdit: Boolean,
    onEditClick: () -> Unit,
    onCallClick: (String) -> Unit,
    sabColorsAccent: androidx.compose.ui.graphics.Color,
    sabColorsSilver: androidx.compose.ui.graphics.Color,
    sabColorsAccentContainer: androidx.compose.ui.graphics.Color
) {
    val dialDigits = remember(profile.contactInfo) {
        profile.contactInfo.filter { it.isDigit() }
    }

    LiquidGlassCard(
        shape = RoundedCornerShape(26.dp),
        elevated = profile.isAssigned,
        accentBorderColor = if (profile.isAssigned) sabColorsAccent.copy(alpha = 0.24f) else sabColorsSilver.copy(alpha = 0.12f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("section_card_${profile.slotKey}")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = sabColorsAccentContainer.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(0.8.dp, sabColorsAccent.copy(alpha = 0.26f))
                    ) {
                        Text(
                            text = profile.slotTitle.uppercase(),
                            style = SabNumericBadgeStyle,
                            color = sabColorsAccent,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    if (profile.pendingSync && canEdit) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = "QUEUED",
                                style = SabNumericBadgeStyle,
                                color = sabColorsSilver,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                if (canEdit) {
                    OutlinedButton(
                        onClick = onEditClick,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("section_edit_${profile.slotKey}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Edit ${profile.slotTitle}",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (profile.isAssigned) "Edit" else "Add Details")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val avatarDisplayTitle = profile.fullName.ifBlank { profile.slotTitle }
                EmployeeAvatar(
                    fullName = avatarDisplayTitle,
                    photoPath = profile.photoPath,
                    remotePhotoUrl = profile.remotePhotoUrl,
                    size = 68.dp
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!profile.isAssigned) {
                        Text(
                            text = "Position Open",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            color = sabColorsSilver
                        )
                        Text(
                            text = if (canEdit) {
                                "Tap Add Details to set name, role, contact, and photo."
                            } else {
                                "Position details have not been added yet."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = profile.fullName.ifBlank { profile.slotTitle },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val roleLabel = listOf(profile.designation, profile.department)
                            .filter { it.isNotBlank() }
                            .joinToString(" • ")
                        if (roleLabel.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Apartment,
                                    contentDescription = null,
                                    tint = sabColorsSilver,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = roleLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = sabColorsSilver,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (profile.contactInfo.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = profile.contactInfo,
                                    style = SabNumericBadgeStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (dialDigits.length >= 5) {
                                    OutlinedButton(
                                        onClick = { onCallClick(profile.contactInfo) },
                                        shape = RoundedCornerShape(9.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 40.dp)
                                            .testTag("section_call_${profile.slotKey}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Call,
                                            contentDescription = "Call ${profile.fullName}",
                                            tint = sabColorsAccent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Call", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (profile.remarks.isNotBlank()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Text(
                    text = profile.remarks,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SectionProfileEditDialog(
    profile: SectionProfileEntity,
    slot: SectionSlot,
    onDismiss: () -> Unit,
    onSave: (
        fullName: String,
        designation: String,
        department: String,
        contactInfo: String,
        remarks: String,
        pendingPhotoUri: Uri?,
        removeExistingPhoto: Boolean
    ) -> Unit
) {
    val sabColors = SabTheme.colors
    var fullName by remember(profile) { mutableStateOf(profile.fullName) }
    var designation by remember(profile) { mutableStateOf(profile.designation) }
    var department by remember(profile) { mutableStateOf(profile.department) }
    var contactInfo by remember(profile) { mutableStateOf(profile.contactInfo) }
    var remarks by remember(profile) { mutableStateOf(profile.remarks) }
    var pendingPhotoUri by remember(profile) { mutableStateOf<Uri?>(null) }
    var removeExistingPhoto by remember(profile) { mutableStateOf(false) }

    val hasExistingPhoto = remember(profile.photoPath, profile.remotePhotoUrl, removeExistingPhoto) {
        !removeExistingPhoto && (
            profile.photoPath?.let { File(it).exists() } == true ||
                !profile.remotePhotoUrl.isNullOrBlank()
            )
    }
    val hasAnyPhoto = pendingPhotoUri != null || hasExistingPhoto

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingPhotoUri = uri
            removeExistingPhoto = false
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = sabColors.accent,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedLabelColor = sabColors.accentSoft,
        cursorColor = sabColors.accentSoft
    )

    SabGlassDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "Edit ${slot.slotTitle}",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Saved locally and synced automatically for all directory users.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (pendingPhotoUri != null) {
                            AsyncImage(
                                model = pendingPhotoUri,
                                contentDescription = "Selected portrait",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                        } else {
                            EmployeeAvatar(
                                fullName = fullName.ifBlank { slot.slotTitle },
                                photoPath = if (removeExistingPhoto) null else profile.photoPath,
                                remotePhotoUrl = if (removeExistingPhoto) null else profile.remotePhotoUrl,
                                size = 56.dp
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("section_form_pick_photo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AddAPhoto,
                                    contentDescription = "Pick photo",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (hasAnyPhoto) "Change Photo" else "Upload Photo")
                            }
                            if (hasAnyPhoto) {
                                TextButton(
                                    onClick = {
                                        pendingPhotoUri = null
                                        removeExistingPhoto = true
                                    },
                                    colors = ButtonDefaults.textButtonColors(contentColor = sabColors.statusTerminated),
                                    modifier = Modifier.testTag("section_form_remove_photo_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.HideImage,
                                        contentDescription = "Remove photo",
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Remove Photo")
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Full Name") },
                    placeholder = { Text("Enter person's name") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("section_form_name_input")
                )

                OutlinedTextField(
                    value = designation,
                    onValueChange = { designation = it },
                    label = { Text("Role / Title") },
                    placeholder = { Text(slot.slotTitle) },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("section_form_designation_input")
                )

                OutlinedTextField(
                    value = department,
                    onValueChange = { department = it },
                    label = { Text("Department / Section") },
                    placeholder = { Text("e.g. Electroplating Section B") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("section_form_department_input")
                )

                OutlinedTextField(
                    value = contactInfo,
                    onValueChange = { contactInfo = it },
                    label = { Text("Contact Phone / Extension") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("section_form_contact_input")
                )

                OutlinedTextField(
                    value = remarks,
                    onValueChange = { remarks = it },
                    label = { Text("Notes / Responsibilities") },
                    minLines = 2,
                    maxLines = 4,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("section_form_remarks_input")
                )
            }
        },
        actions = {
            if (profile.isAssigned) {
                TextButton(
                    onClick = { onSave("", "", "", "", "", null, true) },
                    colors = ButtonDefaults.textButtonColors(contentColor = sabColors.statusTerminated),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("section_form_clear_button")
                ) {
                    Text("Clear")
                }
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("section_form_cancel_button")
            ) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    onSave(
                        fullName.trim(),
                        designation.trim(),
                        department.trim(),
                        contactInfo.trim(),
                        remarks.trim(),
                        pendingPhotoUri,
                        removeExistingPhoto
                    )
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("section_form_save_button")
            ) {
                Text("Save")
            }
        }
    )
}
