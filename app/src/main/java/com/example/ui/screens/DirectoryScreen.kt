package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.FilterListOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.Department
import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus
import com.example.ui.components.BrandHeader
import com.example.ui.components.EmployeeRowCard
import com.example.ui.components.EmptyDirectoryNotice
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.liquidGlassSurface
import com.example.ui.theme.SabNumericBadgeStyle
import com.example.ui.theme.SabTheme
import com.example.ui.viewmodel.DirectoryUiState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DirectoryScreen(
    uiState: DirectoryUiState,
    onTitleTap: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onStatusFilterChange: (EmploymentStatus?) -> Unit,
    onDesignationFilterChange: (String?) -> Unit,
    onDepartmentFilterChange: (String?) -> Unit,
    onClearFilters: () -> Unit,
    onEmployeeClick: (String) -> Unit,
    onQuickEditEmployee: (EmployeeEntity) -> Unit,
    onAddEmployeeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sabColors = SabTheme.colors
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val showScrollToTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 4 }
    }

    // Synchronous TextFieldState owns the IME edit buffer locally so Gboard / Bangla keyboards
    // never fight with async StateFlow filtering or Dispatchers.Default round-trips.
    val searchFieldState = rememberTextFieldState(initialText = uiState.searchQuery)
    val searchInteractionSource = remember { MutableInteractionSource() }
    val isSearchFocused by searchInteractionSource.collectIsFocusedAsState()
    var handledResetVersion by rememberSaveable { mutableIntStateOf(uiState.searchResetVersion) }

    LaunchedEffect(uiState.searchResetVersion) {
        if (uiState.searchResetVersion != handledResetVersion) {
            handledResetVersion = uiState.searchResetVersion
            if (searchFieldState.text.isNotEmpty()) {
                searchFieldState.clearText()
            }
        }
    }

    LaunchedEffect(searchFieldState) {
        snapshotFlow { searchFieldState.text.toString() }
            .distinctUntilChanged()
            .collect { typed ->
                onSearchQueryChange(typed)
            }
    }

    val currentSearchText = searchFieldState.text.toString()

    LiquidGlassBackdrop(
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            val activeDeptLabel = uiState.selectedDepartmentFilter
            BrandHeader(
                subtitle = if (activeDeptLabel != null) {
                    "$activeDeptLabel • ${uiState.filteredEmployees.size} staff member(s)"
                } else {
                    "Employee Directory • ${uiState.filteredEmployees.size} of ${uiState.totalCount} active roster"
                },
                isManagementMode = uiState.isManagementMode,
                onTitleTap = onTitleTap
            )

            // Premium directory hero
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                    .clip(RoundedCornerShape(21.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF0A0D15), Color(0xFF121B2B), Color(0xFF171326))
                        )
                    )
                    .border(
                        0.9.dp,
                        Brush.linearGradient(
                            listOf(sabColors.accent.copy(alpha = 0.48f),
                                Color(0xFFB8C4D8).copy(alpha = 0.12f),
                                Color(0xFF9666F5).copy(alpha = 0.30f))
                        ),
                        RoundedCornerShape(21.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("PEOPLE DIRECTORY", style = MaterialTheme.typography.labelSmall,
                        color = sabColors.accent)
                    Text("Find your people", style = MaterialTheme.typography.titleLarge,
                        color = Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    Text("Search, filter and open employee profiles",
                        style = MaterialTheme.typography.bodySmall, color = Color(0xFFADB8C9),
                        maxLines = 1)
                }
                Box(
                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(15.dp))
                        .background(sabColors.accent.copy(alpha = 0.15f))
                        .border(0.8.dp, sabColors.accent.copy(alpha = 0.32f), RoundedCornerShape(15.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Search, contentDescription = null,
                        tint = sabColors.accent, modifier = Modifier.size(23.dp))
                }
            }

            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                cursorColor = sabColors.accentSoft
            )
            val searchShape = remember { RoundedCornerShape(21.dp) }

            Text(
                "SEARCH EMPLOYEES",
                style = MaterialTheme.typography.labelSmall,
                color = sabColors.silver,
                modifier = Modifier.padding(start = 21.dp, top = 2.dp, bottom = 6.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .liquidGlassSurface(
                        cornerRadius = 21.dp,
                        elevated = true,
                        accentBorder = if (isSearchFocused) sabColors.accent else sabColors.accent.copy(alpha = 0.16f)
                    )
            ) {
                BasicTextField(
                    state = searchFieldState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(sabColors.accentSoft),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Search,
                        autoCorrectEnabled = false
                    ),
                    onKeyboardAction = { focusManager.clearFocus() },
                    interactionSource = searchInteractionSource,
                    decorator = { innerTextField ->
                        OutlinedTextFieldDefaults.DecorationBox(
                            value = currentSearchText,
                            innerTextField = innerTextField,
                            enabled = true,
                            singleLine = true,
                            visualTransformation = VisualTransformation.None,
                            interactionSource = searchInteractionSource,
                            placeholder = {
                                Text(
                                    text = "Search by ID, name, phone, or role...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = "Search",
                                    tint = if (isSearchFocused) sabColors.accentSoft else sabColors.silver,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = {
                                if (currentSearchText.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            searchFieldState.clearText()
                                            onSearchQueryChange("")
                                        },
                                        modifier = Modifier.testTag("clear_search_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Clear,
                                            contentDescription = "Clear search",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            },
                            colors = fieldColors,
                            container = {
                                OutlinedTextFieldDefaults.Container(
                                    enabled = true,
                                    isError = false,
                                    interactionSource = searchInteractionSource,
                                    colors = fieldColors,
                                    shape = searchShape
                                )
                            }
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 54.dp)
                        .testTag("directory_search_input")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Status Filter Chips
            Text(
                "EMPLOYMENT STATUS",
                style = MaterialTheme.typography.labelSmall,
                color = sabColors.silver,
                modifier = Modifier.padding(start = 19.dp, top = 5.dp, bottom = 3.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "status_all") {
                    DirectoryFilterChip(
                        label = "All ${uiState.totalCount}",
                        selected = uiState.selectedStatusFilter == null,
                        onClick = { onStatusFilterChange(null) },
                        testTag = "filter_status_all"
                    )
                }
                item(key = "status_active") {
                    DirectoryFilterChip(
                        label = "Active ${uiState.activeCount}",
                        selected = uiState.selectedStatusFilter == EmploymentStatus.ACTIVE,
                        onClick = { onStatusFilterChange(EmploymentStatus.ACTIVE) },
                        testTag = "filter_status_active"
                    )
                }
                item(key = "status_resigned") {
                    DirectoryFilterChip(
                        label = "Resigned ${uiState.resignedCount}",
                        selected = uiState.selectedStatusFilter == EmploymentStatus.RESIGNED,
                        onClick = { onStatusFilterChange(EmploymentStatus.RESIGNED) },
                        testTag = "filter_status_resigned"
                    )
                }
                item(key = "status_terminated") {
                    DirectoryFilterChip(
                        label = "Terminated ${uiState.terminatedCount}",
                        selected = uiState.selectedStatusFilter == EmploymentStatus.TERMINATED,
                        onClick = { onStatusFilterChange(EmploymentStatus.TERMINATED) },
                        testTag = "filter_status_terminated"
                    )
                }
            }

            // Department Pages / Filter Chips (All 7 Departments + Counts)
            val deptCountMap = remember(uiState.departmentStats) {
                uiState.departmentStats.associate { it.department to it.count }
            }
            Text(
                "DEPARTMENT",
                style = MaterialTheme.typography.labelSmall,
                color = sabColors.silver,
                modifier = Modifier.padding(start = 19.dp, top = 7.dp, bottom = 3.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "dept_all") {
                    DirectoryFilterChip(
                        label = "All Depts",
                        selected = uiState.selectedDepartmentFilter == null,
                        onClick = { onDepartmentFilterChange(null) },
                        testTag = "filter_department_all"
                    )
                }
                items(
                    items = Department.entries,
                    key = { "dept_${it.name}" }
                ) { dept ->
                    val isSelected = uiState.selectedDepartmentFilter.equals(dept.displayName, ignoreCase = true)
                    val count = deptCountMap[dept.displayName] ?: 0
                    DirectoryFilterChip(
                        label = "${dept.shortLabel} ($count)",
                        selected = isSelected,
                        onClick = {
                            onDepartmentFilterChange(if (isSelected) null else dept.displayName)
                        },
                        testTag = "filter_department_${dept.name.lowercase()}"
                    )
                }
            }

            // Designation Filter Chips
            if (uiState.availableDesignations.isNotEmpty()) {
                Text(
                    "DESIGNATION",
                    style = MaterialTheme.typography.labelSmall,
                    color = sabColors.silver,
                    modifier = Modifier.padding(start = 19.dp, top = 7.dp, bottom = 3.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "role_all") {
                        DirectoryFilterChip(
                            label = "All Roles",
                            selected = uiState.selectedDesignationFilter == null,
                            onClick = { onDesignationFilterChange(null) },
                            testTag = "filter_designation_all"
                        )
                    }
                    items(
                        items = uiState.availableDesignations,
                        key = { "role_$it" }
                    ) { designation ->
                        val isSelected = uiState.selectedDesignationFilter.equals(designation, ignoreCase = true)
                        DirectoryFilterChip(
                            label = designation,
                            selected = isSelected,
                            onClick = {
                                onDesignationFilterChange(if (isSelected) null else designation)
                            },
                            testTag = "filter_designation_$designation"
                        )
                    }
                }
            }

            val hasActiveFilters = currentSearchText.isNotBlank() ||
                uiState.selectedStatusFilter != null ||
                uiState.selectedDesignationFilter != null ||
                uiState.selectedDepartmentFilter != null

            if (hasActiveFilters) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${uiState.filteredEmployees.size} MATCHING RESULT(S)",
                        style = SabNumericBadgeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = {
                            searchFieldState.clearText()
                            onClearFilters()
                        },
                        modifier = Modifier.testTag("clear_all_filters_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FilterListOff,
                            contentDescription = "Reset filters",
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .size(16.dp)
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

            AnimatedVisibility(visible = uiState.backgroundSyncProgress != null) {
                uiState.backgroundSyncProgress?.let { progress ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .liquidGlassSurface(
                                cornerRadius = 12.dp,
                                elevated = false
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = progress.detail.ifBlank { progress.stage },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = sabColors.silver,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f)
                                )
                                if (progress.total > 0) {
                                    Text(
                                        text = "${progress.processed}/${progress.total}",
                                        style = SabNumericBadgeStyle,
                                        color = sabColors.accent
                                    )
                                }
                            }
                            val fraction = progress.fraction
                            if (fraction != null) {
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    color = sabColors.accent,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.5.dp)
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = sabColors.accent,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.5.dp)
                                )
                            }
                        }
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = if (uiState.isManagementMode || showScrollToTop) 92.dp else 20.dp
                ),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                if (!uiState.isLoading && uiState.filteredEmployees.isEmpty()) {
                    item(key = "empty_directory", contentType = "empty") {
                        EmptyDirectoryNotice(
                            icon = Icons.Outlined.SearchOff,
                            title = if (uiState.totalCount == 0) "No Employees Yet" else "No Matching Employees",
                            description = if (uiState.totalCount == 0) {
                                if (uiState.isManagementMode) {
                                    "Import your roster from Settings or add a new employee."
                                } else {
                                    "No employee records are stored locally on this device yet."
                                }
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
                            isSyncPending = employee.employeeId in uiState.syncPendingEmployeeIds,
                            isSyncFailed = employee.employeeId in uiState.syncFailedEmployeeIds,
                            onClick = { onEmployeeClick(employee.employeeId) },
                            onQuickEditClick = if (uiState.isManagementMode) {
                                { onQuickEditEmployee(employee) }
                            } else null
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AnimatedVisibility(
                visible = showScrollToTop,
                enter = fadeIn() + scaleIn(initialScale = 0.88f),
                exit = fadeOut() + scaleOut(targetScale = 0.88f)
            ) {
                SmallFloatingActionButton(
                    onClick = {
                        scope.launch { listState.animateScrollToItem(0) }
                    },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = sabColors.silver,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("directory_scroll_top_button")
                ) {
                    Icon(Icons.Outlined.ArrowUpward, contentDescription = "Scroll to top")
                }
            }

            AnimatedVisibility(
                visible = uiState.isManagementMode,
                enter = fadeIn() + scaleIn(initialScale = 0.9f),
                exit = fadeOut() + scaleOut(targetScale = 0.9f)
            ) {
                ExtendedFloatingActionButton(
                    onClick = onAddEmployeeClick,
                    containerColor = sabColors.accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                    icon = { Icon(Icons.Outlined.Add, contentDescription = "Add Employee") },
                    text = { Text("Add Employee") },
                    modifier = Modifier.testTag("fab_add_employee")
                )
            }
        }
    }
}

@Composable
private fun DirectoryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val sabColors = SabTheme.colors
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium
            )
        },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 0.75.dp,
            color = if (selected) {
                sabColors.accent.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
            }
        ),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.58f),
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = sabColors.accentContainer,
            selectedLabelColor = sabColors.accent
        ),
        modifier = Modifier.testTag(testTag)
    )
}
