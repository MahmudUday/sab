package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.model.EmploymentStatus
import com.example.data.model.StatusHistoryEntity
import com.example.ui.components.BrandHeader
import com.example.ui.components.EmployeeRowCard
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.SabNumericBadgeStyle
import com.example.ui.theme.SabTheme
import com.example.ui.viewmodel.DirectoryUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ActivityScreen(
    uiState: DirectoryUiState,
    onEmployeeClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val employees = remember(uiState.allEmployees) { uiState.allEmployees.associateBy { it.employeeId } }
    LiquidGlassBackdrop(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                BrandHeader(
                    subtitle = "ADMIN • STAFF RECORD TIMELINE",
                    isManagementMode = true,
                    onTitleTap = {}
                )
            }
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("SAB • PEOPLE OPERATIONS", style = SabNumericBadgeStyle, color = SabTheme.colors.accent)
                    Text("Recent Activity", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
                    Text("Employee status changes and recent record updates.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (uiState.recentStatusChanges.isNotEmpty()) {
                item { ActivitySectionTitle("Status history", uiState.recentStatusChanges.size) }
                item {
                    LiquidGlassCard(shape = RoundedCornerShape(24.dp), accentBorderColor = SabTheme.colors.accent.copy(alpha = 0.24f), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Column(modifier = Modifier.padding(vertical = 5.dp)) {
                            uiState.recentStatusChanges.forEachIndexed { index, entry ->
                                ActivityHistoryRow(entry, employees[entry.employeeId]?.fullName, onEmployeeClick)
                                if (index < uiState.recentStatusChanges.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), modifier = Modifier.padding(horizontal = 14.dp))
                                }
                            }
                        }
                    }
                }
            }
            item { ActivitySectionTitle("Recently added / updated", uiState.recentlyAddedEmployees.size) }
            if (uiState.recentlyAddedEmployees.isEmpty()) {
                item {
                    Text("No recent employee records.", modifier = Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                items(uiState.recentlyAddedEmployees, key = { "activity_recent_" + it.employeeId }) { employee ->
                    EmployeeRowCard(
                        employee = employee,
                        onClick = { onEmployeeClick(employee.employeeId) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivitySectionTitle(title: String, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        Text(count.toString().padStart(2, '0') + " RECORDS", style = SabNumericBadgeStyle, color = SabTheme.colors.silver)
    }
}

@Composable
private fun ActivityHistoryRow(
    entry: StatusHistoryEntity,
    employeeName: String?,
    onEmployeeClick: (String) -> Unit
) {
    val colors = SabTheme.colors
    val tint = when (entry.newStatus) {
        EmploymentStatus.ACTIVE -> colors.statusActive
        EmploymentStatus.RESIGNED -> colors.statusResigned
        EmploymentStatus.TERMINATED -> colors.statusTerminated
    }
    val date = remember(entry.changedAt, entry.effectiveDate) {
        if (entry.effectiveDate.isNotBlank()) entry.effectiveDate
        else SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(entry.changedAt))
    }
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onEmployeeClick(entry.employeeId) }.padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Outlined.History, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                employeeName?.takeIf { it.isNotBlank() }?.let { it + " (" + entry.employeeId + ")" } ?: ("ID " + entry.employeeId),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            val detail = listOfNotNull(
                entry.previousStatus?.let { it.label + " → " + entry.newStatus.label } ?: entry.newStatus.label,
                entry.remarks.takeIf { it.isNotBlank() }
            ).joinToString(" • ")
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(date, style = SabNumericBadgeStyle, color = tint)
    }
}
