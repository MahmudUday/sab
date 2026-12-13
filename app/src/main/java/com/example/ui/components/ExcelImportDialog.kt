package com.example.ui.components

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.TableView
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Department
import com.example.data.repository.ExcelImportRowDraft
import com.example.data.repository.ExcelImportRowStatus
import com.example.ui.theme.SabNumericBadgeStyle
import com.example.ui.theme.SabTheme
import com.example.ui.viewmodel.ExcelImportUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExcelImportDialog(
    state: ExcelImportUiState,
    onUpdateRow: (rowNumber: Int, updated: ExcelImportRowDraft) -> Unit,
    onRemoveRow: (rowNumber: Int) -> Unit,
    onConfirmImport: () -> Unit,
    onDismiss: () -> Unit
) {
    val sabColors = SabTheme.colors
    var editingRow by remember { mutableStateOf<ExcelImportRowDraft?>(null) }

    when (state) {
        ExcelImportUiState.Idle -> Unit

        is ExcelImportUiState.Parsing -> {
            SabGlassDialog(
                onDismissRequest = {},
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                title = {
                    Text(
                        text = "Reading Excel Workbook",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                content = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(
                            color = sabColors.accent,
                            modifier = Modifier.size(28.dp)
                        )
                        Column {
                            Text(
                                text = state.fileName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Parsing rows, dates, and validating against existing employee IDs...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            )
        }

        is ExcelImportUiState.Preview -> {
            val preview = state.data
            SabGlassDialog(
                onDismissRequest = onDismiss,
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.TableView,
                            contentDescription = "Excel Import Preview",
                            tint = sabColors.accentSoft,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Excel Import Preview",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${preview.fileName} • ${preview.detectedFormatLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                content = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ExcelSummaryChip(
                                label = "${preview.totalCount} ROWS",
                                tint = sabColors.silver
                            )
                            ExcelSummaryChip(
                                label = "${preview.validCount} VALID",
                                tint = sabColors.statusActive
                            )
                            if (preview.duplicateCount > 0) {
                                ExcelSummaryChip(
                                    label = "${preview.duplicateCount} DUPLICATE",
                                    tint = sabColors.verificationAmber
                                )
                            }
                            if (preview.errorCount > 0) {
                                ExcelSummaryChip(
                                    label = "${preview.errorCount} ERROR",
                                    tint = sabColors.statusTerminated
                                )
                            }
                        }

                        if (!preview.missingColumnsWarning.isNullOrBlank()) {
                            Surface(
                                color = sabColors.verificationAmberContainer,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.75.dp, sabColors.verificationAmber.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.WarningAmber,
                                        contentDescription = "Column mapping warning",
                                        tint = sabColors.verificationAmber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = preview.missingColumnsWarning,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = sabColors.verificationAmber
                                    )
                                }
                            }
                        }

                        if (preview.rows.isEmpty()) {
                            Text(
                                text = "All rows were removed from preview.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 360.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(
                                    items = preview.rows,
                                    key = { "excel_row_${it.rowNumber}" }
                                ) { row ->
                                    ExcelPreviewRowCard(
                                        row = row,
                                        onEditClick = { editingRow = row },
                                        onRemoveClick = { onRemoveRow(row.rowNumber) }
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
                            .testTag("excel_preview_cancel_button")
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = onConfirmImport,
                        enabled = preview.validCount > 0,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("excel_preview_confirm_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.UploadFile,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import ${preview.validCount} Valid")
                    }
                }
            )
        }

        is ExcelImportUiState.Importing -> {
            SabGlassDialog(
                onDismissRequest = {},
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                title = {
                    Text(
                        text = "Importing Employees",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                content = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(
                            color = sabColors.accent,
                            modifier = Modifier.size(28.dp)
                        )
                        Column {
                            Text(
                                text = "Saving ${state.validCount} employee record(s)...",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Updating local Room cache and queuing Supabase cloud sync.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            )
        }

        is ExcelImportUiState.Completed -> {
            val report = state.report
            SabGlassDialog(
                onDismissRequest = onDismiss,
                accentBorderColor = sabColors.statusActive,
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircleOutline,
                            contentDescription = "Excel Import Completed",
                            tint = sabColors.statusActive,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Excel Import Complete",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = report.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "FILE: ${report.fileName} (${report.totalFileRows} ROWS)",
                                    style = SabNumericBadgeStyle,
                                    color = sabColors.silver
                                )
                                Text(
                                    text = "IMPORTED: ${report.importedCount} • SKIPPED DUP: ${report.skippedDuplicateCount} • SKIPPED ERR: ${report.skippedErrorCount}",
                                    style = SabNumericBadgeStyle,
                                    color = sabColors.statusActive
                                )
                            }
                        }
                        if (report.departmentCounts.isNotEmpty()) {
                            Text(
                                text = "Imported by Department",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                report.departmentCounts.entries.forEach { (dept, count) ->
                                    ExcelSummaryChip(
                                        label = "${dept.displayName}: $count",
                                        tint = sabColors.accent
                                    )
                                }
                            }
                        }
                    }
                },
                actions = {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("excel_completed_done_button")
                    ) {
                        Text("Done")
                    }
                }
            )
        }

        is ExcelImportUiState.Error -> {
            SabGlassDialog(
                onDismissRequest = onDismiss,
                accentBorderColor = sabColors.statusTerminated,
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = "Excel Import Error",
                            tint = sabColors.statusTerminated,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Excel Import Issue",
                            style = MaterialTheme.typography.titleLarge,
                            color = sabColors.statusTerminated
                        )
                    }
                },
                content = {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                actions = {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("excel_error_close_button")
                    ) {
                        Text("Close")
                    }
                }
            )
        }
    }

    editingRow?.let { targetRow ->
        ExcelRowEditDialog(
            row = targetRow,
            onSave = { updated ->
                onUpdateRow(targetRow.rowNumber, updated)
                editingRow = null
            },
            onDismiss = { editingRow = null }
        )
    }
}

@Composable
private fun ExcelSummaryChip(
    label: String,
    tint: Color
) {
    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(0.75.dp, tint.copy(alpha = 0.45f))
    ) {
        Text(
            text = label,
            style = SabNumericBadgeStyle,
            color = tint,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ExcelPreviewRowCard(
    row: ExcelImportRowDraft,
    onEditClick: () -> Unit,
    onRemoveClick: () -> Unit
) {
    val sabColors = SabTheme.colors
    val (statusLabel, statusTint) = when (row.status) {
        ExcelImportRowStatus.VALID -> "READY" to sabColors.statusActive
        ExcelImportRowStatus.DUPLICATE_IN_FILE -> "DUP IN FILE" to sabColors.verificationAmber
        ExcelImportRowStatus.DUPLICATE_IN_DB -> "ALREADY IN DIR" to sabColors.verificationAmber
        ExcelImportRowStatus.ERROR -> "FIX NEEDED" to sabColors.statusTerminated
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.75.dp, statusTint.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("excel_preview_row_${row.rowNumber}")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "ROW ${row.rowNumber} • ID ${row.employeeId.ifBlank { "—" }}",
                        style = SabNumericBadgeStyle,
                        color = sabColors.silver,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        color = statusTint.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = statusLabel,
                            style = SabNumericBadgeStyle,
                            color = statusTint,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onEditClick,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("excel_edit_row_${row.rowNumber}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Edit row ${row.rowNumber}",
                            tint = sabColors.accentSoft,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onRemoveClick,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("excel_remove_row_${row.rowNumber}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Remove row ${row.rowNumber}",
                            tint = sabColors.statusTerminated,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Text(
                text = row.fullName.ifBlank { "(Missing Name)" },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val deptLabel = row.resolvedDepartment?.displayName
                ?: row.departmentInput.ifBlank { "Missing Department" }
            val metaParts = listOfNotNull(
                row.designation.ifBlank { "Missing Designation" },
                deptLabel,
                row.teamName.takeIf { it.isNotBlank() },
                row.reportingPersonName.takeIf { it.isNotBlank() }?.let { "Reports to $it" },
                row.phoneNumber.takeIf { it.isNotBlank() },
                row.joiningDate.takeIf { it.isNotBlank() }
            )
            Text(
                text = metaParts.joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (row.issues.isNotEmpty()) {
                row.issues.forEach { issue ->
                    Text(
                        text = "• $issue",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusTint
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExcelRowEditDialog(
    row: ExcelImportRowDraft,
    onSave: (ExcelImportRowDraft) -> Unit,
    onDismiss: () -> Unit
) {
    val sabColors = SabTheme.colors
    var employeeId by remember(row) { mutableStateOf(row.employeeId) }
    var fullName by remember(row) { mutableStateOf(row.fullName) }
    var phoneNumber by remember(row) { mutableStateOf(row.phoneNumber) }
    var designation by remember(row) { mutableStateOf(row.designation) }
    var joiningDate by remember(row) { mutableStateOf(row.joiningDate) }
    var teamName by remember(row) { mutableStateOf(row.teamName) }
    var reportingPersonName by remember(row) { mutableStateOf(row.reportingPersonName) }
    var selectedDepartment by remember(row) {
        mutableStateOf(
            row.resolvedDepartment ?: Department.parseStrictForExcel(row.departmentInput)
                ?: Department.ELECTROPLATERS
        )
    }
    var departmentExpanded by remember { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = sabColors.accent,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedLabelColor = sabColors.accentSoft,
        cursorColor = sabColors.accentSoft
    )

    SabGlassDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Edit Excel Row #${row.rowNumber}",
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
                OutlinedTextField(
                    value = employeeId,
                    onValueChange = { employeeId = it },
                    label = { Text("Employee ID *") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("excel_row_edit_id")
                )
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Full Name *") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("excel_row_edit_name")
                )
                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it },
                    label = { Text("Phone Number") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("excel_row_edit_phone")
                )
                OutlinedTextField(
                    value = designation,
                    onValueChange = { designation = it },
                    label = { Text("Designation *") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("excel_row_edit_designation")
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
                            Icon(Icons.Outlined.Today, contentDescription = "Set today's date")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("excel_row_edit_joining_date")
                )

                OutlinedTextField(
                    value = teamName,
                    onValueChange = { teamName = it },
                    label = { Text("Team / Line") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("excel_row_edit_team")
                )
                OutlinedTextField(
                    value = reportingPersonName,
                    onValueChange = { reportingPersonName = it },
                    label = { Text("Reporting Person") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("excel_row_edit_reporting")
                )

                ExposedDropdownMenuBox(
                    expanded = departmentExpanded,
                    onExpandedChange = { departmentExpanded = !departmentExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedDepartment.displayName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Department *") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = departmentExpanded)
                        },
                        colors = fieldColors,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .testTag("excel_row_edit_department")
                    )
                    ExposedDropdownMenu(
                        expanded = departmentExpanded,
                        onDismissRequest = { departmentExpanded = false }
                    ) {
                        Department.entries.forEach { dept ->
                            DropdownMenuItem(
                                text = { Text(dept.displayName) },
                                onClick = {
                                    selectedDepartment = dept
                                    departmentExpanded = false
                                }
                            )
                        }
                    }
                }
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
                onClick = {
                    onSave(
                        row.copy(
                            employeeId = employeeId,
                            fullName = fullName,
                            phoneNumber = phoneNumber,
                            designation = designation,
                            joiningDate = joiningDate,
                            departmentInput = selectedDepartment.displayName,
                            teamName = teamName.trim(),
                            reportingPersonName = reportingPersonName.trim(),
                            resolvedDepartment = selectedDepartment
                        )
                    )
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("excel_row_edit_save_button")
            ) {
                Text("Apply")
            }
        }
    )
}
