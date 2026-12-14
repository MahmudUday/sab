package com.example.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apartment
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.model.Department
import com.example.data.model.EmploymentStatus
import com.example.ui.components.BrandHeader
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.SabTheme
import com.example.ui.viewmodel.DirectoryUiState

@Composable
fun SectionBScreen(
    uiState: DirectoryUiState,
    onTitleTap: () -> Unit,
    onSelectDepartment: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenLeadership: () -> Unit,
    modifier: Modifier = Modifier
) {
    val counts = remember(uiState.allEmployees) {
        Department.entries.associateWith { department ->
            uiState.allEmployees.filter {
                Department.fromStorageOrAlias(it.department) == department
            }
        }
    }
    LiquidGlassBackdrop(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                BrandHeader(
                    subtitle = "SECTION B • DEPARTMENT DIRECTORY",
                    isManagementMode = uiState.isManagementMode,
                    onTitleTap = onTitleTap
                )
            }
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text("YOUR WORKFORCE", style = MaterialTheme.typography.labelSmall,
                        color = SabTheme.colors.accent)
                    Text("Departments", style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground)
                    Text("Explore teams, staff records and department activity.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "${Department.entries.size} Departments",
                            "${uiState.allEmployees.size} Employees"
                        ).forEach { label ->
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .border(0.7.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Text(label, style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }
            items(Department.entries.size) { index ->
                val department = Department.entries[index]
                val employees = counts[department].orEmpty()
                val active = employees.count { it.status == EmploymentStatus.ACTIVE }
                LiquidGlassCard(
                    shape = RoundedCornerShape(26.dp),
                    elevated = true,
                    accentBorderColor = SabTheme.colors.accent.copy(alpha = 0.36f),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).animateContentSize(tween(280, easing = FastOutSlowInEasing)).clickable {
                        onSelectDepartment(department.displayName)
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        SabTheme.colors.accent.copy(alpha = 0.07f),
                                        MaterialTheme.colorScheme.surface.copy(alpha = 0.02f)
                                    )
                                )
                            )
                             .padding(horizontal = 18.dp, vertical = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(17.dp))
                                .background(SabTheme.colors.accentContainer.copy(alpha = 0.72f))
                                .border(0.8.dp, SabTheme.colors.accent.copy(alpha = 0.28f), RoundedCornerShape(17.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Apartment, contentDescription = null, tint = SabTheme.colors.accent, modifier = Modifier.size(27.dp))
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(department.displayName, style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                            Text(department.description, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(SabTheme.colors.statusActive))
                                Text(
                                    "$active active  •  ${employees.size} total",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(employees.size.toString().padStart(2, '0'),
                                style = MaterialTheme.typography.headlineSmall,
                                color = SabTheme.colors.accent)
                            Text("EMPLOYEES", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Box(
                                modifier = Modifier.size(width = 42.dp, height = 3.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(SabTheme.colors.accent.copy(alpha = 0.5f))
                            )
                        }
                    }
                }
            }
            item {
                LiquidGlassCard(
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable(onClick = onOpenSearch)
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.Search, contentDescription = null, tint = SabTheme.colors.accent)
                        Column {
                            Text("Search All Employees", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text("Find by ID, name, phone or role", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item {
                androidx.compose.material3.TextButton(
                    onClick = onOpenLeadership,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                ) {
                    Text("Section Leadership & Contacts")
                }
            }
        }
    }
}
