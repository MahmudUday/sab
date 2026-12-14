package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.Department
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.ui.theme.SabTheme
import com.example.ui.viewmodel.DirectoryViewModel.ImportPreview
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun todayIsoDate(): String {
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}

@Composable
private fun glassFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SabTheme.colors.accent,
    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
    focusedLabelColor = SabTheme.colors.accentSoft,
    cursorColor = SabTheme.colors.accentSoft
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun EmployeeFormDialog(
    initialEmployee: EmployeeEntity? = null,
    formError: String? = null,
    onDismiss: () -> Unit,
    onSave: (
        employeeId: String,
        fullName: String,
        designation: String,
        department: String,
        teamName: String,
        reportingPersonName: String,
        joiningDate: String,
        contactNumber: String,
        remarks: String,
        status: EmploymentStatus,
        leavingDate: String?,
        departureRemarks: String?,
        needsVerification: Boolean,
        pendingPhotoUri: Uri?,
        removeExistingPhoto: Boolean,
        customFieldsJson: String
    ) -> Unit
) {
    val sabColors = SabTheme.colors
    val isEdit = initialEmployee != null
    var employeeId by remember(initialEmployee) { mutableStateOf(initialEmployee?.employeeId.orEmpty()) }
    var fullName by remember(initialEmployee) { mutableStateOf(initialEmployee?.fullName.orEmpty()) }
    var designation by remember(initialEmployee) { mutableStateOf(initialEmployee?.designation.orEmpty()) }
    var selectedDepartment by remember(initialEmployee) {
        mutableStateOf(Department.fromStorageOrAlias(initialEmployee?.department))
    }
    var departmentMenuExpanded by remember { mutableStateOf(false) }
    val department = selectedDepartment.displayName
    var teamName by remember(initialEmployee) { mutableStateOf(initialEmployee?.teamName.orEmpty()) }
    var reportingPersonName by remember(initialEmployee) { mutableStateOf(initialEmployee?.reportingPersonName.orEmpty()) }
    var joiningDate by remember(initialEmployee) { mutableStateOf(initialEmployee?.joiningDate.orEmpty()) }
    var contactNumber by remember(initialEmployee) { mutableStateOf(initialEmployee?.contactNumber.orEmpty()) }
    var remarks by remember(initialEmployee) { mutableStateOf(initialEmployee?.remarks.orEmpty()) }
    val customFields = remember(initialEmployee) {
        mutableStateListOf<Pair<String, String>>().apply {
            runCatching {
                val json = JSONObject(initialEmployee?.customFieldsJson ?: "{}")
                json.keys().forEach { key -> add(key to json.optString(key)) }
            }
        }
    }
    var newFieldLabel by remember(initialEmployee) { mutableStateOf("") }
    var status by remember(initialEmployee) { mutableStateOf(initialEmployee?.status ?: EmploymentStatus.ACTIVE) }
    var leavingDate by remember(initialEmployee) { mutableStateOf(initialEmployee?.leavingDate.orEmpty()) }
    var departureRemarks by remember(initialEmployee) { mutableStateOf(initialEmployee?.departureRemarks.orEmpty()) }
    var needsVerification by remember(initialEmployee) { mutableStateOf(initialEmployee?.needsVerification ?: false) }

    var pendingPhotoUri by remember(initialEmployee) { mutableStateOf<Uri?>(null) }
    var removeExistingPhoto by remember(initialEmployee) { mutableStateOf(false) }

    val hasExistingPhoto = remember(initialEmployee?.photoPath, removeExistingPhoto) {
        !removeExistingPhoto && initialEmployee?.photoPath?.let { File(it).exists() } == true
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

    val fieldColors = glassFieldColors()

    SabGlassDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isEdit) "Edit Employee" else "Add New Employee",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!formError.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = formError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Photo Editor Row (available for BOTH Add & Edit)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                                contentDescription = "Selected employee photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                        } else {
                            EmployeeAvatar(
                                fullName = fullName.ifBlank { initialEmployee?.fullName ?: "ES" },
                                photoPath = if (removeExistingPhoto) null else initialEmployee?.photoPath,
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
                                    .testTag("form_pick_photo_button")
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
                                    modifier = Modifier.testTag("form_remove_photo_button")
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
                    value = employeeId,
                    onValueChange = { employeeId = it },
                    label = { Text("Employee ID *") },
                    placeholder = { Text("e.g. 5201") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_employee_id_input")
                )

                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Full Name *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_full_name_input")
                )

                OutlinedTextField(
                    value = designation,
                    onValueChange = { designation = it },
                    label = { Text("Designation *") },
                    placeholder = { Text("e.g. Operator") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_designation_input")
                )

                ExposedDropdownMenuBox(
                    expanded = departmentMenuExpanded,
                    onExpandedChange = { departmentMenuExpanded = !departmentMenuExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedDepartment.displayName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Department *") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = departmentMenuExpanded)
                        },
                        colors = fieldColors,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .testTag("form_department_input")
                    )
                    ExposedDropdownMenu(
                        expanded = departmentMenuExpanded,
                        onDismissRequest = { departmentMenuExpanded = false }
                    ) {
                        Department.entries.forEach { dept ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = dept.displayName,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            text = dept.description,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                onClick = {
                                    selectedDepartment = dept
                                    departmentMenuExpanded = false
                                },
                                modifier = Modifier.testTag("form_department_option_${dept.name.lowercase()}")
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = teamName,
                    onValueChange = { teamName = it },
                    label = { Text("Team / Line (Optional)") },
                    placeholder = { Text("e.g. Barrel Line A, Acid Line") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("form_team_input")
                )

                OutlinedTextField(
                    value = reportingPersonName,
                    onValueChange = { reportingPersonName = it },
                    label = { Text("Reporting Person (Optional)") },
                    placeholder = { Text("Supervisor / Team Leader name") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("form_reporting_person_input")
                )

                OutlinedTextField(
                    value = joiningDate,
                    onValueChange = { joiningDate = it },
                    label = { Text("Joining Date") },
                    placeholder = { Text("YYYY-MM-DD") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    trailingIcon = {
                        IconButton(onClick = { joiningDate = todayIsoDate() }) {
                            Icon(
                                imageVector = Icons.Outlined.Today,
                                contentDescription = "Set today's date"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_joining_date_input")
                )

                OutlinedTextField(
                    value = contactNumber,
                    onValueChange = { contactNumber = it },
                    label = { Text("Contact Number (Optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_contact_input")
                )

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Custom Information", style = MaterialTheme.typography.titleSmall)
                        Text("Add any field you need, such as Blood Group, Emergency Contact, NID or Skills.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        customFields.forEachIndexed { index, pair ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(value = pair.first, onValueChange = { value -> customFields[index] = value to pair.second }, label = { Text("Field name") }, singleLine = true, modifier = Modifier.weight(1f), colors = fieldColors, shape = RoundedCornerShape(10.dp))
                                OutlinedTextField(value = pair.second, onValueChange = { value -> customFields[index] = pair.first to value }, label = { Text("Value") }, singleLine = true, modifier = Modifier.weight(1f), colors = fieldColors, shape = RoundedCornerShape(10.dp))
                                TextButton(onClick = { customFields.removeAt(index) }) { Text("Remove") }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = newFieldLabel, onValueChange = { newFieldLabel = it }, label = { Text("New field name") }, placeholder = { Text("e.g. Blood Group") }, singleLine = true, modifier = Modifier.weight(1f), colors = fieldColors, shape = RoundedCornerShape(10.dp))
                            Button(onClick = {
                                val label = newFieldLabel.trim()
                                if (label.isNotBlank() && customFields.none { it.first.equals(label, true) }) {
                                    customFields.add(label to "")
                                    newFieldLabel = ""
                                }
                            }, enabled = newFieldLabel.isNotBlank()) { Text("Add") }
                        }
                    }
                }

                OutlinedTextField(
                    value = remarks,
                    onValueChange = { remarks = it },
                    label = { Text("Remarks") },
                    minLines = 2,
                    maxLines = 4,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_remarks_input")
                )

                if (isEdit) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Employment Status",
                            style = MaterialTheme.typography.titleSmall
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EmploymentStatus.entries.forEach { option ->
                                val selected = status == option
                                val tint = when (option) {
                                    EmploymentStatus.ACTIVE -> sabColors.statusActive
                                    EmploymentStatus.RESIGNED -> sabColors.statusResigned
                                    EmploymentStatus.TERMINATED -> sabColors.statusTerminated
                                }
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        status = option
                                        if (option != EmploymentStatus.ACTIVE && leavingDate.isBlank()) {
                                            leavingDate = todayIsoDate()
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    label = { Text(option.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = tint.copy(alpha = 0.2f),
                                        selectedLabelColor = tint
                                    ),
                                    modifier = Modifier.testTag("form_status_chip_${option.name.lowercase()}")
                                )
                            }
                        }
                    }

                    if (status != EmploymentStatus.ACTIVE) {
                        OutlinedTextField(
                            value = leavingDate,
                            onValueChange = { leavingDate = it },
                            label = { Text("Leaving Date") },
                            placeholder = { Text("YYYY-MM-DD") },
                            singleLine = true,
                            colors = fieldColors,
                            shape = RoundedCornerShape(12.dp),
                            trailingIcon = {
                                IconButton(onClick = { leavingDate = todayIsoDate() }) {
                                    Icon(Icons.Outlined.Today, contentDescription = "Set today's leaving date")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("form_leaving_date_input")
                        )

                        OutlinedTextField(
                            value = departureRemarks,
                            onValueChange = { departureRemarks = it },
                            label = { Text("Departure Remarks") },
                            minLines = 2,
                            maxLines = 3,
                            colors = fieldColors,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("form_departure_remarks_input")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Flag for Verification",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Mark if spelling or ID needs review",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = needsVerification,
                        onCheckedChange = { needsVerification = it },
                        modifier = Modifier.testTag("form_verify_switch")
                    )
                }
            }
        },
        actions = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("form_cancel_button")
            ) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    onSave(
                        employeeId,
                        fullName,
                        designation,
                        department,
                        teamName.trim(),
                        reportingPersonName.trim(),
                        joiningDate,
                        contactNumber,
                        remarks,
                        status,
                        leavingDate.takeIf { status != EmploymentStatus.ACTIVE },
                        departureRemarks.takeIf { status != EmploymentStatus.ACTIVE },
                        needsVerification,
                        pendingPhotoUri,
                        removeExistingPhoto,
                        JSONObject().apply { customFields.filter { it.first.isNotBlank() }.forEach { put(it.first.trim(), it.second.trim()) } }.toString()
                    )
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("form_save_button")
            ) {
                Text(if (isEdit) "Save Changes" else "Add Employee")
            }
        }
    )
}

@Composable
fun DepartureStatusDialog(
    employeeName: String,
    targetStatus: EmploymentStatus,
    onConfirm: (leavingDate: String, departureRemarks: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sabColors = SabTheme.colors
    var leavingDate by remember { mutableStateOf(todayIsoDate()) }
    var departureRemarks by remember { mutableStateOf("") }
    val statusColor = if (targetStatus == EmploymentStatus.RESIGNED) {
        sabColors.statusResigned
    } else {
        sabColors.statusTerminated
    }
    val fieldColors = glassFieldColors()

    SabGlassDialog(
        onDismissRequest = onDismiss,
        accentBorderColor = statusColor,
        title = {
            Text(
                text = "Mark as ${targetStatus.label}",
                style = MaterialTheme.typography.titleLarge,
                color = statusColor
            )
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "$employeeName's complete profile will be preserved and moved to Former Employees.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = leavingDate,
                    onValueChange = { leavingDate = it },
                    label = { Text("Leaving Date") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    trailingIcon = {
                        IconButton(onClick = { leavingDate = todayIsoDate() }) {
                            Icon(Icons.Outlined.Today, contentDescription = "Today")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("departure_date_input")
                )

                OutlinedTextField(
                    value = departureRemarks,
                    onValueChange = { departureRemarks = it },
                    label = { Text("Departure Remarks") },
                    placeholder = { Text("Reason or handover notes") },
                    minLines = 2,
                    maxLines = 4,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("departure_remarks_input")
                )
            }
        },
        actions = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
            Button(
                onClick = { onConfirm(leavingDate, departureRemarks) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = statusColor,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("departure_confirm_button")
            ) {
                Text("Confirm ${targetStatus.label}")
            }
        }
    )
}

@Composable
fun ImportPreviewDialog(
    preview: ImportPreview,
    onMergeSkipDuplicates: () -> Unit,
    onReplaceAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val sabColors = SabTheme.colors
    SabGlassDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Import ${preview.formatLabel}",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Validated ${preview.candidates.size} employee record(s)" +
                        if (preview.photoCount > 0) " with ${preview.photoCount} photo(s)." else ".",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (preview.invalidCount > 0) {
                    Text(
                        text = "${preview.invalidCount} invalid row(s) were skipped during validation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (preview.duplicateCount > 0) {
                    Surface(
                        color = sabColors.statusResignedContainer,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, sabColors.statusResigned.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "${preview.duplicateCount} record(s) match existing IDs and will be skipped in Merge mode to prevent duplicates.",
                            style = MaterialTheme.typography.bodySmall,
                            color = sabColors.statusResigned,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Choose Merge to add new employees safely, or Replace to atomically replace the current database (auto-rolled back on error).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        actions = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
            OutlinedButton(
                onClick = onReplaceAll,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = sabColors.statusTerminated),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("import_replace_button")
            ) {
                Text("Replace")
            }
            Button(
                onClick = onMergeSkipDuplicates,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("import_merge_button")
            ) {
                Text("Merge")
            }
        }
    )
}

@Composable
fun PasteRosterDialog(
    onImportText: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var rawText by remember { mutableStateOf("") }
    val fieldColors = glassFieldColors()

    SabGlassDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Paste CSV or JSON Roster",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Paste CSV lines (Employee ID, Full Name, Designation, Department) or a JSON array. Duplicate IDs are automatically prevented.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    label = { Text("Roster Data") },
                    placeholder = { Text("5201,John Doe,Operator,Electroplating") },
                    minLines = 5,
                    maxLines = 8,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paste_roster_input")
                )
            }
        },
        actions = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
            Button(
                onClick = { onImportText(rawText) },
                enabled = rawText.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("paste_roster_confirm_button")
            ) {
                Text("Preview Import")
            }
        }
    )
}
