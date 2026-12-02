package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.EmploymentStatus
import com.example.ui.components.BrandHeader
import com.example.ui.components.EmployeeRowCard
import com.example.ui.components.EmptyDirectoryNotice
import com.example.ui.theme.SabTheme
import com.example.ui.viewmodel.DesignationStat
import com.example.ui.viewmodel.DirectoryUiState

@Composable
fun DashboardScreen(
    uiState: DirectoryUiState,
    onTitleTap: () -> Unit,
    onNavigateToDirectoryWithStatus: (EmploymentStatus?) -> Unit,
    onNavigateToDirectoryWithDesignation: (String) -> Unit,
    onEmployeeClick: (String) -> Unit,
    onBackupNowClick: () -> Unit,
    onAddEmployeeClick: () -> Unit,
    onOpenSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sabColors = SabTheme.colors

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "header", contentType = "header") {
                BrandHeader(
                    subtitle = "Workforce Operations • Offline Directory",
                    isManagementMode = uiState.isManagementMode,
                    onTitleTap = onTitleTap
                )
            }

            if (uiState.isLoading) {
                item(key = "loading_indicator", contentType = "loading") {
                    LinearProgressIndicator(
                        color = sabColors.accent,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    )
                }
            }

            item(key = "backup_banner", contentType = "banner") {
                AnimatedVisibility(visible = uiState.isBackupOverdue) {
                    Surface(
                        color = sabColors.accentContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, sabColors.accent.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag("backup_reminder_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Backup,
                                contentDescription = "Backup reminder",
                                tint = sabColors.accentSoft,
                                modifier = Modifier.size(24.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Local Backup Reminder",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (uiState.lastBackupTimestamp == 0L) {
                                        "No JSON backup exported yet. Save a copy to protect your offline records."
                                    } else {
                                        "Your last backup is older than ${uiState.backupReminderDays} days."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = onBackupNowClick,
                                colors = ButtonDefaults.textButtonColors(contentColor = sabColors.accentSoft),
                                modifier = Modifier.testTag("backup_now_banner_button")
                            ) {
                                Text("Backup")
                            }
                        }
                    }
                }
            }

            // 2x2 KPI Summary Cards
            item(key = "kpi_grid", contentType = "kpi") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DashboardKpiCard(
                            title = "Total Employees",
                            count = uiState.totalCount,
                            icon = Icons.Outlined.Groups,
                            accentColor = sabColors.accentSoft,
                            containerColor = sabColors.accentContainer,
                            onClick = { onNavigateToDirectoryWithStatus(null) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("kpi_total_card")
                        )
                        DashboardKpiCard(
                            title = "Active",
                            count = uiState.activeCount,
                            icon = Icons.Outlined.CheckCircleOutline,
                            accentColor = sabColors.statusActive,
                            containerColor = sabColors.statusActiveContainer,
                            onClick = { onNavigateToDirectoryWithStatus(EmploymentStatus.ACTIVE) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("kpi_active_card")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DashboardKpiCard(
                            title = "Resigned",
                            count = uiState.resignedCount,
                            icon = Icons.Outlined.ExitToApp,
                            accentColor = sabColors.statusResigned,
                            containerColor = sabColors.statusResignedContainer,
                            onClick = { onNavigateToDirectoryWithStatus(EmploymentStatus.RESIGNED) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("kpi_resigned_card")
                        )
                        DashboardKpiCard(
                            title = "Terminated",
                            count = uiState.terminatedCount,
                            icon = Icons.Outlined.Block,
                            accentColor = sabColors.statusTerminated,
                            containerColor = sabColors.statusTerminatedContainer,
                            onClick = { onNavigateToDirectoryWithStatus(EmploymentStatus.TERMINATED) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("kpi_terminated_card")
                        )
                    }
                }
            }

            if (uiState.verificationFlaggedEmployees.isNotEmpty()) {
                item(key = "verification_banner", contentType = "banner") {
                    Surface(
                        color = sabColors.verificationAmberContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, sabColors.verificationAmber.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = "Verification needed",
                                tint = sabColors.verificationAmber
                            )
                            Text(
                                text = "${uiState.verificationFlaggedEmployees.size} record(s) flagged for manual verification.",
                                style = MaterialTheme.typography.bodySmall,
                                color = sabColors.verificationAmber,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            if (!uiState.isLoading && uiState.totalCount == 0) {
                item(key = "empty_notice", contentType = "empty") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        EmptyDirectoryNotice(
                            icon = Icons.Outlined.Badge,
                            title = "Employee Directory is Empty",
                            description = if (uiState.isManagementMode) {
                                "Management Mode is active. Add employees manually or import your CSV/JSON roster in Settings."
                            } else {
                                "Import your employee roster or add personnel from Settings (or tap the SAB ELECTROPLATERS title 7 times to unlock Management Mode)."
                            },
                            actionLabel = if (uiState.isManagementMode) "Add First Employee" else "Open Settings",
                            onActionClick = if (uiState.isManagementMode) onAddEmployeeClick else onOpenSettingsClick
                        )
                    }
                }
            } else if (uiState.totalCount > 0) {
                item(key = "designation_header", contentType = "section_header") {
                    SectionHeader(
                        title = "Designation Breakdown",
                        trailing = "${uiState.designationStats.size} roles",
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }

                item(key = "designation_card", contentType = "designation_stats") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val maxCount = uiState.designationStats.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
                            uiState.designationStats.forEach { stat ->
                                DesignationStatRow(
                                    stat = stat,
                                    maxCount = maxCount,
                                    onClick = { onNavigateToDirectoryWithDesignation(stat.designation) }
                                )
                            }
                        }
                    }
                }

                item(key = "recent_header", contentType = "section_header") {
                    SectionHeader(
                        title = "Recently Added",
                        trailing = "Latest ${uiState.recentlyAddedEmployees.size}",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                    )
                }

                items(
                    items = uiState.recentlyAddedEmployees,
                    key = { "recent_${it.employeeId}" },
                    contentType = { "employee_card" }
                ) { employee ->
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
private fun DashboardKpiCard(
    title: String,
    count: Int,
    icon: ImageVector,
    accentColor: Color,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(containerColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DesignationStatRow(
    stat: DesignationStat,
    maxCount: Int,
    onClick: () -> Unit
) {
    val sabColors = SabTheme.colors
    val progress = stat.count.toFloat() / maxCount.toFloat()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag("designation_stat_${stat.designation}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stat.designation,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${stat.count} (${stat.activeCount} active)",
                style = MaterialTheme.typography.labelMedium,
                color = sabColors.accentSoft
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { progress },
            color = sabColors.accent,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            strokeCap = StrokeCap.Round,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    trailing: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = trailing,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
