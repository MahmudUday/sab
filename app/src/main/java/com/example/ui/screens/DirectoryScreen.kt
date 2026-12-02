package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.FilterListOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.EmploymentStatus
import com.example.ui.components.BrandHeader
import com.example.ui.components.EmployeeRowCard
import com.example.ui.components.EmptyDirectoryNotice
import com.example.ui.theme.SabTheme
import com.example.ui.viewmodel.DirectoryUiState

@Composable
fun DirectoryScreen(
    uiState: DirectoryUiState,
    onTitleTap: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onStatusFilterChange: (EmploymentStatus?) -> Unit,
    onDesignationFilterChange: (String?) -> Unit,
    onClearFilters: () -> Unit,
    onEmployeeClick: (String) -> Unit,
    onAddEmployeeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sabColors = SabTheme.colors

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            BrandHeader(
                subtitle = "Employee Directory • ${uiState.filteredEmployees.size} of ${uiState.totalCount} shown",
                isManagementMode = uiState.isManagementMode,
                onTitleTap = onTitleTap
            )

            // Instant Offline Search Field
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Search ID, name, or designation...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Search",
                        tint = sabColors.accentSoft
                    )
                },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChange("") },
                            modifier = Modifier.testTag("clear_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Clear,
                                contentDescription = "Clear search"
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = sabColors.accent,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("directory_search_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Status Filter Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "status_all") {
                    StatusFilterChip(
                        label = "All (${uiState.totalCount})",
                        selected = uiState.selectedStatusFilter == null,
                        onClick = { onStatusFilterChange(null) },
                        testTag = "filter_status_all"
                    )
                }
                item(key = "status_active") {
                    StatusFilterChip(
                        label = "Active (${uiState.activeCount})",
                        selected = uiState.selectedStatusFilter == EmploymentStatus.ACTIVE,
                        onClick = { onStatusFilterChange(EmploymentStatus.ACTIVE) },
                        testTag = "filter_status_active"
                    )
                }
                item(key = "status_resigned") {
                    StatusFilterChip(
                        label = "Resigned (${uiState.resignedCount})",
                        selected = uiState.selectedStatusFilter == EmploymentStatus.RESIGNED,
                        onClick = { onStatusFilterChange(EmploymentStatus.RESIGNED) },
                        testTag = "filter_status_resigned"
                    )
                }
                item(key = "status_terminated") {
                    StatusFilterChip(
                        label = "Terminated (${uiState.terminatedCount})",
                        selected = uiState.selectedStatusFilter == EmploymentStatus.TERMINATED,
                        onClick = { onStatusFilterChange(EmploymentStatus.TERMINATED) },
                        testTag = "filter_status_terminated"
                    )
                }
            }

            // Designation Filter Chips
            if (uiState.availableDesignations.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "role_all") {
                        FilterChip(
                            selected = uiState.selectedDesignationFilter == null,
                            onClick = { onDesignationFilterChange(null) },
                            label = { Text("All Roles") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = sabColors.accentContainer,
                                selectedLabelColor = sabColors.accentSoft
                            ),
                            modifier = Modifier.testTag("filter_designation_all")
                        )
                    }
                    items(
                        items = uiState.availableDesignations,
                        key = { "role_$it" }
                    ) { designation ->
                        val isSelected = uiState.selectedDesignationFilter.equals(designation, ignoreCase = true)
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                onDesignationFilterChange(if (isSelected) null else designation)
                            },
                            label = { Text(designation) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = sabColors.accentContainer,
                                selectedLabelColor = sabColors.accentSoft
                            ),
                            modifier = Modifier.testTag("filter_designation_$designation")
                        )
                    }
                }
            }

            val hasActiveFilters = uiState.searchQuery.isNotBlank() ||
                uiState.selectedStatusFilter != null ||
                uiState.selectedDesignationFilter != null

            if (hasActiveFilters) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${uiState.filteredEmployees.size} matching result(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = onClearFilters,
                        modifier = Modifier.testTag("clear_all_filters_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FilterListOff,
                            contentDescription = "Reset filters",
                            modifier = Modifier.padding(end = 4.dp)
                        )
                        Text("Reset")
                    }
                }
            }

            if (uiState.isLoading) {
                LinearProgressIndicator(
                    color = sabColors.accent,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = if (uiState.isManagementMode) 92.dp else 20.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!uiState.isLoading && uiState.filteredEmployees.isEmpty()) {
                    item(key = "empty_directory", contentType = "empty") {
                        EmptyDirectoryNotice(
                            icon = Icons.Outlined.SearchOff,
                            title = if (uiState.totalCount == 0) "No Employees Yet" else "No Matching Employees",
                            description = if (uiState.totalCount == 0) {
                                "Import your roster from Settings or unlock Management Mode to add employees."
                            } else {
                                "Try adjusting your search query, status filter, or designation filter."
                            },
                            actionLabel = if (hasActiveFilters) "Reset Filters" else null,
                            onActionClick = if (hasActiveFilters) onClearFilters else null
                        )
                    }
                } else {
                    items(
                        items = uiState.filteredEmployees,
                        key = { it.employeeId },
                        contentType = { "employee_card" }
                    ) { employee ->
                        EmployeeRowCard(
                            employee = employee,
                            onClick = { onEmployeeClick(employee.employeeId) }
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = uiState.isManagementMode,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            ExtendedFloatingActionButton(
                onClick = onAddEmployeeClick,
                containerColor = sabColors.accent,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = { Icon(Icons.Outlined.Add, contentDescription = "Add Employee") },
                text = { Text("Add Employee") },
                modifier = Modifier.testTag("fab_add_employee")
            )
        }
    }
}

@Composable
private fun StatusFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val sabColors = SabTheme.colors
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = sabColors.accentContainer,
            selectedLabelColor = sabColors.accentSoft
        ),
        modifier = Modifier.testTag(testTag)
    )
}
