package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CloudSyncStatus
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.data.model.StatusHistoryEntity
import com.example.data.remote.RealtimeConnectionState
import com.example.ui.components.BrandHeader
import com.example.ui.components.EmployeeRowCard
import com.example.ui.components.EmptyDirectoryNotice
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.SabNumericBadgeStyle
import com.example.ui.theme.SabTheme
import com.example.ui.viewmodel.DepartmentStat
import com.example.ui.viewmodel.DesignationStat
import com.example.ui.viewmodel.DirectoryUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    uiState: DirectoryUiState,
    onTitleTap: () -> Unit,
    onNavigateToDirectoryWithStatus: (EmploymentStatus?) -> Unit,
    onNavigateToDirectoryWithDesignation: (String) -> Unit,
    onNavigateToDirectoryWithDepartment: (String) -> Unit,
    onNavigateToSections: () -> Unit,
    onOpenCloudSync: () -> Unit,
    onEmployeeClick: (String) -> Unit,
    onQuickEditEmployee: (EmployeeEntity) -> Unit,
    onBackupNowClick: () -> Unit,
    onAddEmployeeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sabColors = SabTheme.colors
    LiquidGlassBackdrop(
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "header", contentType = "header") {
                BrandHeader(
                    subtitle = "Workforce Dashboard • ${uiState.totalCount} Staff Records",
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
                AnimatedVisibility(visible = uiState.isManagementMode && uiState.isBackupOverdue) {
                    LiquidGlassCard(
                        shape = RoundedCornerShape(20.dp),
                        elevated = true,
                        accentBorderColor = sabColors.accent.copy(alpha = 0.34f),
                        containerTint = sabColors.accent.copy(alpha = 0.035f),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                            .testTag("backup_reminder_banner")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(11.dp)
                        ) {
                            Box(
                                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(13.dp))
                                    .background(sabColors.accent.copy(alpha = 0.13f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.Backup, contentDescription = "Backup reminder",
                                    tint = sabColors.accent, modifier = Modifier.size(21.dp))
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("Local Backup Reminder", style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (uiState.lastBackupTimestamp == 0L) {
                                        "Create a ZIP backup of records and photos."
                                    } else {
                                        "Your last local backup is older than ${uiState.backupReminderDays} days."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = onBackupNowClick,
                                modifier = Modifier.testTag("backup_now_banner_button")
                            ) {
                                Text("BACK UP", color = sabColors.accent, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            item(key = "workforce_overview_title", contentType = "section_intro") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF090B12),
                                    Color(0xFF101827),
                                    Color(0xFF171326)
                                )
                            )
                        )
                        .border(
                            1.dp,
                            Brush.linearGradient(
                                colors = listOf(
                                    sabColors.accent.copy(alpha = 0.58f),
                                    Color(0xFFB8C4D8).copy(alpha = 0.16f),
                                    Color(0xFF9666F5).copy(alpha = 0.34f)
                                )
                            ),
                            RoundedCornerShape(26.dp)
                        )
                        .padding(19.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(sabColors.statusActive)
                                    )
                                    Text(
                                        "SAB  /  PEOPLE OPERATIONS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = sabColors.accent
                                    )
                                }
                                Text(
                                    "Your workforce,\nat a glance.",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    lineHeight = MaterialTheme.typography.headlineSmall.lineHeight,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "A clear view of people, teams and employee status.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB8C1D1),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(RoundedCornerShape(19.dp))
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                sabColors.accent.copy(alpha = 0.22f),
                                                Color(0xFF9666F5).copy(alpha = 0.16f)
                                            )
                                        )
                                    )
                                    .border(
                                        1.dp,
                                        sabColors.accent.copy(alpha = 0.38f),
                                        RoundedCornerShape(19.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Outlined.Groups,
                                    contentDescription = null,
                                    tint = Color(0xFFEAF3FF),
                                    modifier = Modifier.size(29.dp)
                                )
                            }
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "EMPLOYEE DIRECTORY",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF9DAABD)
                                )
                                Text(
                                    "All departments in one place",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White
                                )
                            }
                            Surface(
                                color = sabColors.accent.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(0.75.dp, sabColors.accent.copy(alpha = 0.30f))
                            ) {
                                Text(
                                    "OVERVIEW",
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = sabColors.accent
                                )
                            }
                        }
                    }
                }
            }

            // 2x2 Liquid Glass KPI Summary Grid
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
                            title = "Total Staff",
                            count = uiState.totalCount,
                            icon = Icons.Outlined.Groups,
                            iconTint = sabColors.accent,
                            onClick = { onNavigateToDirectoryWithStatus(null) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("kpi_total_card")
                        )
                        DashboardKpiCard(
                            title = "Active",
                            count = uiState.activeCount,
                            icon = Icons.Outlined.CheckCircleOutline,
                            iconTint = sabColors.statusActive,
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
                            icon = Icons.AutoMirrored.Outlined.ExitToApp,
                            iconTint = sabColors.statusResigned,
                            onClick = { onNavigateToDirectoryWithStatus(EmploymentStatus.RESIGNED) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("kpi_resigned_card")
                        )
                        DashboardKpiCard(
                            title = "Terminated",
                            count = uiState.terminatedCount,
                            icon = Icons.Outlined.Block,
                            iconTint = sabColors.statusTerminated,
                            onClick = { onNavigateToDirectoryWithStatus(EmploymentStatus.TERMINATED) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("kpi_terminated_card")
                        )
                    }
                }
            }

            // Premium quick actions
            item(key = "quick_actions", contentType = "actions") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "QUICK ACCESS",
                        style = MaterialTheme.typography.labelSmall,
                        color = sabColors.silver,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 2.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DashboardActionCard(
                            title = "Search Directory",
                            subtitle = "Find employee records",
                            icon = Icons.Outlined.Search,
                            tint = sabColors.accent,
                            modifier = Modifier.weight(1f).testTag("dashboard_browse_directory_button"),
                            onClick = { onNavigateToDirectoryWithStatus(null) }
                        )
                        DashboardActionCard(
                            title = "Leadership",
                            subtitle = "View management",
                            icon = Icons.Outlined.ManageAccounts,
                            tint = Color(0xFFB69BFF),
                            modifier = Modifier.weight(1f).testTag("dashboard_sections_button"),
                            onClick = onNavigateToSections
                        )
                    }
                    if (uiState.isManagementMode) {
                        DashboardActionCard(
                            title = "Add New Staff Member",
                            subtitle = "Create an employee profile",
                            icon = Icons.Outlined.PersonAdd,
                            tint = sabColors.statusActive,
                            modifier = Modifier.fillMaxWidth().testTag("dashboard_add_employee_button"),
                            onClick = onAddEmployeeClick,
                            compact = true
                        )
                    }
                }
            }

            if (uiState.isManagementMode && uiState.verificationFlaggedEmployees.isNotEmpty()) {
                item(key = "verification_banner", contentType = "banner") {
                    LiquidGlassCard(
                        shape = RoundedCornerShape(19.dp),
                        elevated = true,
                        accentBorderColor = sabColors.verificationAmber.copy(alpha = 0.48f),
                        containerTint = sabColors.verificationAmberContainer.copy(alpha = 0.34f),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(12.dp))
                                    .background(sabColors.verificationAmber.copy(alpha = 0.13f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = "Verification needed",
                                    tint = sabColors.verificationAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "Verification required",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${uiState.verificationFlaggedEmployees.size} record(s) flagged for manual review.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                "REVIEW",
                                style = SabNumericBadgeStyle,
                                color = sabColors.verificationAmber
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
                                "Management Mode is unlocked. Add employees manually or sync with Supabase in Settings."
                            } else {
                                "This device currently has no employee records stored locally."
                            },
                            actionLabel = if (uiState.isManagementMode) "Add First Employee" else null,
                            onActionClick = if (uiState.isManagementMode) onAddEmployeeClick else null
                        )
                    }
                }
            } else if (uiState.totalCount > 0) {
                if (uiState.recentlyViewedEmployees.isNotEmpty()) {
                    item(key = "recently_viewed", contentType = "recent") {
                        LiquidGlassCard(
                            shape = RoundedCornerShape(23.dp),
                            elevated = true,
                            accentBorderColor = sabColors.accent.copy(alpha = 0.24f),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(15.dp),
                                verticalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier.size(34.dp).clip(RoundedCornerShape(11.dp))
                                            .background(sabColors.accent.copy(alpha = 0.13f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Outlined.History, contentDescription = null,
                                            tint = sabColors.accent, modifier = Modifier.size(19.dp))
                                    }
                                    Column(modifier = Modifier.padding(start = 9.dp)) {
                                        Text("Recently Viewed", style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                        Text("Quickly reopen employee profiles", style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Text("LAST 8", style = SabNumericBadgeStyle, color = sabColors.accent)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                uiState.recentlyViewedEmployees.take(5).forEachIndexed { index, employee ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                            .background(Color.White.copy(alpha = 0.025f))
                                            .clickable { onEmployeeClick(employee.employeeId) }
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(11.dp))
                                                .background(
                                                    Brush.linearGradient(
                                                        listOf(sabColors.accent.copy(alpha = 0.20f), Color(0xFF9666F5).copy(alpha = 0.12f))
                                                    )
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text((index + 1).toString().padStart(2, '0'),
                                                style = SabNumericBadgeStyle, color = sabColors.accent)
                                        }
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(employee.fullName, style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${employee.employeeId} • ${employee.designation.ifBlank { "Staff" }}",
                                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Icon(Icons.Outlined.Badge, contentDescription = "Open profile",
                                            tint = sabColors.silver, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                if (uiState.isManagementMode) {
                    val qualityIssues = uiState.allEmployees.mapNotNull { employee ->
                        val missing = buildList {
                            if (employee.contactNumber.isBlank()) add("Phone missing")
                            if (employee.designation.isBlank()) add("Designation missing")
                            if (employee.department.isBlank()) add("Department missing")
                        }
                        if (missing.isEmpty()) null else employee to missing.joinToString(" • ")
                    }
                    if (qualityIssues.isNotEmpty()) {
                        item(key = "data_quality", contentType = "quality") {
                            LiquidGlassCard(
                                shape = RoundedCornerShape(23.dp),
                                elevated = true,
                                accentBorderColor = sabColors.verificationAmber.copy(alpha = 0.34f),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(15.dp),
                                    verticalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(11.dp))
                                                .background(sabColors.verificationAmber.copy(alpha = 0.13f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Outlined.WarningAmber, contentDescription = null,
                                                tint = sabColors.verificationAmber, modifier = Modifier.size(19.dp))
                                        }
                                        Column(modifier = Modifier.padding(start = 9.dp)) {
                                            Text("Data Quality Check", style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                            Text("Incomplete employee information", style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Spacer(Modifier.weight(1f))
                                        Text("${qualityIssues.size} REVIEW", style = SabNumericBadgeStyle,
                                            color = sabColors.verificationAmber)
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f))
                                    qualityIssues.take(5).forEach { (employee, reason) ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                                                .background(Color.White.copy(alpha = 0.025f))
                                                .clickable { onEmployeeClick(employee.employeeId) }
                                                .padding(horizontal = 10.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(employee.fullName, style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium,
                                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(reason, style = MaterialTheme.typography.bodySmall,
                                                    color = sabColors.verificationAmber, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text(employee.employeeId, style = SabNumericBadgeStyle,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
                                            }
                                        }
                                    }
                                    if (qualityIssues.size > 5) {
                                        Text("+${qualityIssues.size - 5} more records need review",
                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }

                // Department Breakdown
                if (uiState.departmentStats.isNotEmpty()) {
                    item(key = "department_header", contentType = "section_header") {
                        SectionHeader(
                            title = "Department Breakdown",
                            trailing = "${uiState.departmentStats.size} DEPARTMENTS • TAP TO VIEW",
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }

                    item(key = "department_card", contentType = "department_stats") {
                        LiquidGlassCard(
                            shape = RoundedCornerShape(23.dp),
                            elevated = true,
                            accentBorderColor = sabColors.accent.copy(alpha = 0.24f),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                uiState.departmentStats.forEachIndexed { index, deptStat ->
                                    val activeRatio = if (deptStat.count > 0) {
                                        (deptStat.activeCount.toFloat() / deptStat.count.toFloat()).coerceIn(0f, 1f)
                                    } else 0f
                                    Column(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                            .clickable { onNavigateToDirectoryWithDepartment(deptStat.department) }
                                            .padding(horizontal = 7.dp, vertical = 11.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = deptStat.department,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${deptStat.activeCount} active  •  ${deptStat.count} total",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Surface(
                                                color = sabColors.accent.copy(alpha = 0.11f),
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(0.7.dp, sabColors.accent.copy(alpha = 0.24f))
                                            ) {
                                                Text(
                                                    text = deptStat.count.toString(),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = sabColors.accent,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                        LinearProgressIndicator(
                                            progress = { activeRatio },
                                            color = sabColors.accent,
                                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                            strokeCap = StrokeCap.Round,
                                            modifier = Modifier.fillMaxWidth().height(4.dp)
                                        )
                                    }
                                    if (index < uiState.departmentStats.lastIndex) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f),
                                            modifier = Modifier.padding(horizontal = 7.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }


            }
        }
    }
}

@Composable
private fun DashboardActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(19.dp),
        color = Color.Transparent,
        border = BorderStroke(0.8.dp, tint.copy(alpha = 0.30f)),
        modifier = modifier.height(if (compact) 66.dp else 88.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            tint.copy(alpha = 0.15f),
                            Color(0xFF111521),
                            Color(0xFF0B0E15)
                        )
                    )
                )
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(tint.copy(alpha = 0.15f))
                    .border(0.8.dp, tint.copy(alpha = 0.28f), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF9BA7BA),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CloudStatusCard(
    uiState: DirectoryUiState,
    onOpenCloudSync: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sabColors = SabTheme.colors
    val pendingTotal = uiState.pendingEmployeeSyncCount + uiState.pendingPhotoSyncCount

    val lastSyncLabel = remember(uiState.lastCloudSyncTimestamp) {
        if (uiState.lastCloudSyncTimestamp > 0L) {
            SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())
                .format(Date(uiState.lastCloudSyncTimestamp))
        } else {
            "Not synced in session"
        }
    }
    val photoProgress = remember(uiState.syncedPhotoCount, uiState.totalCount) {
        if (uiState.totalCount <= 0) 0f
        else (uiState.syncedPhotoCount.toFloat() / uiState.totalCount.toFloat()).coerceIn(0f, 1f)
    }

    val badgeLabel = when {
        !uiState.isSupabaseConfigured -> "SETUP NEEDED"
        uiState.cloudSyncStatus == CloudSyncStatus.SYNCING -> "SYNCING"
        uiState.cloudSyncStatus == CloudSyncStatus.FAILED -> "FAILED"
        uiState.cloudSyncStatus == CloudSyncStatus.PENDING -> "PENDING ($pendingTotal)"
        else -> "SYNCED"
    }
    val badgeColor = when {
        !uiState.isSupabaseConfigured -> sabColors.verificationAmber
        uiState.cloudSyncStatus == CloudSyncStatus.SYNCING -> sabColors.accent
        uiState.cloudSyncStatus == CloudSyncStatus.FAILED -> sabColors.statusTerminated
        uiState.cloudSyncStatus == CloudSyncStatus.PENDING -> sabColors.verificationAmber
        else -> sabColors.statusActive
    }
    val statusIcon = when {
        !uiState.isSupabaseConfigured -> Icons.Outlined.CloudOff
        uiState.cloudSyncStatus == CloudSyncStatus.SYNCING -> Icons.Outlined.CloudSync
        uiState.cloudSyncStatus == CloudSyncStatus.FAILED -> Icons.Outlined.ErrorOutline
        uiState.cloudSyncStatus == CloudSyncStatus.PENDING -> Icons.Outlined.CloudQueue
        else -> Icons.Outlined.CloudDone
    }
    val realtimeLabel = when (uiState.realtimeConnectionState) {
        RealtimeConnectionState.CONNECTED -> "LIVE SYNC"
        RealtimeConnectionState.CONNECTING -> "CONNECTING"
        RealtimeConnectionState.DISCONNECTED -> if (uiState.autoCloudSyncEnabled) "STANDBY" else "PAUSED"
    }
    val realtimeColor = when (uiState.realtimeConnectionState) {
        RealtimeConnectionState.CONNECTED -> sabColors.statusActive
        RealtimeConnectionState.CONNECTING -> sabColors.accent
        RealtimeConnectionState.DISCONNECTED -> sabColors.silver
    }

    LiquidGlassCard(
        shape = RoundedCornerShape(23.dp),
        elevated = true,
        accentBorderColor = if (uiState.cloudSyncStatus == CloudSyncStatus.FAILED) {
            sabColors.statusTerminated.copy(alpha = 0.5f)
        } else {
            sabColors.accent.copy(alpha = 0.28f)
        },
        modifier = modifier.testTag("dashboard_cloud_sync_card")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(13.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(badgeColor.copy(alpha = 0.20f), sabColors.accent.copy(alpha = 0.08f))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(statusIcon, contentDescription = "Cloud Sync Status",
                        tint = badgeColor, modifier = Modifier.size(21.dp))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Cloud Sync & Photos", style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                    Text("Cloud connection and backup overview", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(
                    color = badgeColor.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(0.75.dp, badgeColor.copy(alpha = 0.45f))
                ) {
                    Text(badgeLabel, style = SabNumericBadgeStyle, color = badgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("LAST CHECK", style = SabNumericBadgeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(lastSyncLabel, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(realtimeLabel, style = SabNumericBadgeStyle, color = realtimeColor)
                    if (uiState.isOwnerSignedIn) {
                        Text("OWNER ACTIVE", style = SabNumericBadgeStyle, color = sabColors.silver)
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple("Employee Queue", uiState.pendingEmployeeSyncCount, sabColors.accent),
                    Triple("Photo Queue", uiState.pendingPhotoSyncCount, sabColors.silver),
                    Triple("Failed", uiState.failedEmployeeSyncCount + uiState.failedPhotoSyncCount, sabColors.statusTerminated)
                ).forEach { (label, count, tint) ->
                    Surface(
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.62f),
                        shape = RoundedCornerShape(13.dp),
                        border = BorderStroke(0.7.dp, tint.copy(alpha = 0.30f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(count.toString(), style = MaterialTheme.typography.titleMedium,
                                color = tint, fontWeight = FontWeight.Bold)
                            Text(label, style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            if (uiState.cloudSyncStatus == CloudSyncStatus.FAILED && !uiState.lastSyncErrorMessage.isNullOrBlank()) {
                Surface(
                    color = sabColors.statusTerminated.copy(alpha = 0.09f),
                    shape = RoundedCornerShape(11.dp),
                    border = BorderStroke(0.7.dp, sabColors.statusTerminated.copy(alpha = 0.28f))
                ) {
                    Text(uiState.lastSyncErrorMessage, style = MaterialTheme.typography.bodySmall,
                        color = sabColors.statusTerminated, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().padding(10.dp))
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("PROFILE PHOTO COVERAGE", style = SabNumericBadgeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${uiState.syncedPhotoCount} / ${uiState.totalCount}", style = SabNumericBadgeStyle,
                        color = sabColors.accent)
                }
                LinearProgressIndicator(
                    progress = { photoProgress },
                    color = sabColors.accent,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier.fillMaxWidth().height(5.dp)
                )
            }

            OutlinedButton(
                onClick = onOpenCloudSync,
                shape = RoundedCornerShape(13.dp),
                border = BorderStroke(1.dp, sabColors.accent.copy(alpha = 0.48f)),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 49.dp)
                    .testTag("dashboard_cloud_sync_button")
            ) {
                Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(7.dp))
                Text(if (uiState.isOwnerSignedIn) "One-Click Cloud Sync & Audit" else "Check Cloud Updates")
            }
        }
    }
}

@Composable
private fun DashboardKpiCard(
    title: String,
    count: Int,
    icon: ImageVector,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val animatedCount by animateIntAsState(
        targetValue = count,
        animationSpec = tween(durationMillis = 520),
        label = "dashboard_kpi_count"
    )
    val cardShape = RoundedCornerShape(22.dp)
    LiquidGlassCard(
        shape = cardShape,
        elevated = true,
        accentBorderColor = iconTint.copy(alpha = 0.48f),
        onClick = onClick,
        modifier = modifier
            .height(126.dp)
            .animateContentSize(animationSpec = tween(240, easing = FastOutSlowInEasing))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            iconTint.copy(alpha = 0.14f),
                            Color(0xFF10131D).copy(alpha = 0.42f),
                            Color.Transparent
                        )
                    )
                )
                .padding(horizontal = 14.dp, vertical = 13.dp)
        ) {
            Column(
                modifier = Modifier.align(Alignment.CenterStart),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title.uppercase(Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = animatedCount.toString(),
                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(42.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                iconTint.copy(alpha = 0.22f),
                                iconTint.copy(alpha = 0.08f)
                            )
                        )
                    )
                    .border(
                        0.8.dp,
                        iconTint.copy(alpha = 0.34f),
                        RoundedCornerShape(15.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconTint,
                    modifier = Modifier.size(21.dp)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(0.28f)
                    .height(2.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(iconTint.copy(alpha = 0.9f), iconTint.copy(alpha = 0.08f))
                        )
                    )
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
            .clip(RoundedCornerShape(10.dp))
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
                style = SabNumericBadgeStyle,
                color = sabColors.silver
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
                .height(4.dp)
        )
    }
}

@Composable
private fun DepartmentStatPill(
    stat: DepartmentStat,
    onClick: () -> Unit
) {
    val sabColors = SabTheme.colors
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.testTag("department_stat_${stat.department}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stat.department,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${stat.activeCount}/${stat.count}",
                style = SabNumericBadgeStyle,
                color = sabColors.silver
            )
        }
    }
}

@Composable
private fun RecentActivityRow(
    entry: StatusHistoryEntity,
    employeeName: String?,
    onClick: () -> Unit
) {
    val sabColors = SabTheme.colors
    val statusColor = when (entry.newStatus) {
        EmploymentStatus.ACTIVE -> sabColors.statusActive
        EmploymentStatus.RESIGNED -> sabColors.statusResigned
        EmploymentStatus.TERMINATED -> sabColors.statusTerminated
    }
    val dateLabel = remember(entry.changedAt, entry.effectiveDate) {
        if (entry.effectiveDate.isNotBlank()) {
            entry.effectiveDate
        } else {
            SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(entry.changedAt))
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.History,
            contentDescription = null,
            tint = statusColor,
            modifier = Modifier.size(17.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (!employeeName.isNullOrBlank()) {
                    "$employeeName (${entry.employeeId})"
                } else {
                    "ID ${entry.employeeId}"
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val detail = listOfNotNull(
                entry.previousStatus?.let { "${it.label} → ${entry.newStatus.label}" } ?: entry.newStatus.label,
                entry.remarks.takeIf { it.isNotBlank() }
            ).joinToString(" • ")
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = dateLabel,
            style = SabNumericBadgeStyle,
            color = statusColor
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
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = trailing,
            style = SabNumericBadgeStyle,
            color = SabTheme.colors.accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
