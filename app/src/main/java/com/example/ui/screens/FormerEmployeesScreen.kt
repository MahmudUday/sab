package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Restore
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
import androidx.compose.ui.unit.dp
import com.example.data.model.EmployeeEntity
import com.example.ui.components.BrandHeader
import com.example.ui.components.ConfirmationDialog
import com.example.ui.components.EmployeeRowCard
import com.example.ui.components.EmptyDirectoryNotice
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.theme.SabNumericBadgeStyle
import com.example.ui.theme.SabTheme
import com.example.ui.viewmodel.DirectoryUiState

@Composable
fun FormerEmployeesScreen(
    uiState: DirectoryUiState,
    onTitleTap: () -> Unit,
    onEmployeeClick: (String) -> Unit,
    onQuickEditEmployee: (EmployeeEntity) -> Unit,
    onRestoreEmployee: (EmployeeEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val sabColors = SabTheme.colors
    var employeeToRestore by remember { mutableStateOf<EmployeeEntity?>(null) }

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
                subtitle = "Former Employees • ${uiState.formerEmployees.size} archived profiles",
                isManagementMode = uiState.isManagementMode,
                onTitleTap = onTitleTap
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "former_archive_intro", contentType = "header") {
                    Surface(
                        color = sabColors.accentContainer.copy(alpha = 0.34f),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(0.8.dp, sabColors.accent.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                color = sabColors.accent.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(13.dp)
                            ) {
                                Icon(Icons.Outlined.History, contentDescription = null, tint = sabColors.accent,
                                    modifier = Modifier.padding(10.dp).size(21.dp))
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("EMPLOYEE ARCHIVE", style = SabNumericBadgeStyle, color = sabColors.accent)
                                Text("${uiState.formerEmployees.size} preserved profiles", style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface)
                                Text("Resigned and terminated records remain available here.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (uiState.formerEmployees.isEmpty()) {
                    item(key = "empty_former", contentType = "empty") {
                        EmptyDirectoryNotice(
                            icon = Icons.Outlined.History,
                            title = "No Former Employees",
                            description = "Employees marked as Resigned or Terminated are preserved here with their leaving date and departure remarks."
                        )
                    }
                } else {
                    items(
                        items = uiState.formerEmployees,
                        key = { "former_${it.employeeId}" },
                        contentType = { "former_employee_card" }
                    ) { employee ->
                        EmployeeRowCard(
                            employee = employee,
                            onClick = { onEmployeeClick(employee.employeeId) },
                            onQuickEditClick = if (uiState.isManagementMode) {
                                { onQuickEditEmployee(employee) }
                            } else null,
                            trailingAction = {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(0.8.dp, sabColors.accent.copy(alpha = 0.18f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "LEAVING DATE: ${employee.leavingDate ?: "NOT RECORDED"}",
                                                style = SabNumericBadgeStyle,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (!employee.departureRemarks.isNullOrBlank()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = employee.departureRemarks,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        if (uiState.isManagementMode) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            OutlinedButton(
                                                onClick = { employeeToRestore = employee },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .defaultMinSize(minHeight = 48.dp)
                                                    .testTag("restore_employee_${employee.employeeId}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Restore,
                                                    contentDescription = "Restore to Active",
                                                    tint = sabColors.statusActive,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Restore to Active",
                                                    color = sabColors.statusActive
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    employeeToRestore?.let { target ->
        ConfirmationDialog(
            title = "Restore to Active",
            message = "Restore ${target.fullName} (${target.employeeId}) back to Active employment status?",
            confirmText = "Restore Active",
            onConfirm = {
                onRestoreEmployee(target)
                employeeToRestore = null
            },
            onDismiss = { employeeToRestore = null }
        )
    }
}
