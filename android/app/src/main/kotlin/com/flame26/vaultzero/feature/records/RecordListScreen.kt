@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flame26.vaultzero.feature.records

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Schema
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.flame26.vaultzero.core.designsystem.AppRadius
import com.flame26.vaultzero.core.designsystem.AppSpacing
import com.flame26.vaultzero.domain.model.Record
import com.flame26.vaultzero.feature.common.VaultAppBar
import com.flame26.vaultzero.feature.common.VaultBadge
import com.flame26.vaultzero.feature.common.VaultBadgeVariant
import com.flame26.vaultzero.feature.common.VaultDestructiveDialog
import com.flame26.vaultzero.feature.common.VaultEmptyState
import com.flame26.vaultzero.feature.common.VaultErrorView
import com.flame26.vaultzero.feature.common.VaultSectionHeader
import java.io.File

@Composable
fun RecordListScreen(
    viewModel: RecordListViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToCreateRecord: () -> Unit,
    onNavigateToEditRecord: (recordId: String) -> Unit,
    onNavigateToManageFields: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    var isSearching by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var exportMenuExpanded by remember { mutableStateOf(false) }
    var deletingRecord by remember { mutableStateOf<Record?>(null) }
    val handleDeleteRecord = remember<(Record) -> Unit> { { deletingRecord = it } }

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    val shouldLoadMoreFromList by remember(uiState.hasMore, uiState.isFetchingMore) {
        derivedStateOf {
            if (!uiState.hasMore || uiState.isFetchingMore) return@derivedStateOf false
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastVisible >= total - 5
        }
    }
    LaunchedEffect(shouldLoadMoreFromList) {
        if (shouldLoadMoreFromList) {
            viewModel.loadMore()
        }
    }

    val shouldLoadMoreFromGrid by remember(uiState.hasMore, uiState.isFetchingMore) {
        derivedStateOf {
            if (!uiState.hasMore || uiState.isFetchingMore) return@derivedStateOf false
            val layoutInfo = gridState.layoutInfo
            val total = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastVisible >= total - 6
        }
    }
    LaunchedEffect(shouldLoadMoreFromGrid) {
        if (shouldLoadMoreFromGrid) {
            viewModel.loadMore()
        }
    }

    fun shareExportedFile(file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Vault Zero Export: ${uiState.database?.name ?: ""}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Export"))
    }

    LaunchedEffect(uiState.actionMessage) {
        uiState.actionMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearActionMessage()
        }
    }

    val dbName = uiState.database?.name ?: "Records"
    val recordCount = uiState.records.size
    val subtitle = when {
        recordCount == 0 -> null
        uiState.hasMore -> "$recordCount+ records"
        else -> "$recordCount ${if (recordCount == 1) "record" else "records"}"
    }

    Scaffold(
        topBar = {
            if (isSearching) {
                VaultAppBar(
                    titleWidget = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                                    shape = AppRadius.card
                                )
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    shape = AppRadius.card
                                )
                                .padding(horizontal = AppSpacing.md),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(AppSpacing.sm))
                                BasicTextField(
                                    value = uiState.searchQuery,
                                    onValueChange = { viewModel.setSearchQuery(it) },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.weight(1f),
                                    decorationBox = { innerTextField ->
                                        if (uiState.searchQuery.isEmpty()) {
                                            Text(
                                                text = "Search records...",
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                            )
                                        }
                                        innerTextField()
                                    }
                                )
                            }
                        }
                    },
                    onNavigateBack = {
                        isSearching = false
                        viewModel.setSearchQuery("")
                    },
                    actions = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear search")
                            }
                        }
                    }
                )
            } else {
                VaultAppBar(
                    title = dbName,
                    subtitle = subtitle,
                    onNavigateBack = onNavigateBack,
                    actions = {
                        if (uiState.records.isNotEmpty()) {
                            IconButton(onClick = { isSearching = true }) {
                                Icon(Icons.Default.Search, contentDescription = "Search")
                            }

                            // View mode toggle: Cards vs Spreadsheet
                            IconButton(onClick = { viewModel.toggleViewMode() }) {
                                Icon(
                                    imageVector = if (uiState.viewMode == RecordViewMode.SPREADSHEET) {
                                        Icons.AutoMirrored.Outlined.ListAlt
                                    } else {
                                        Icons.Outlined.TableChart
                                    },
                                    contentDescription = if (uiState.viewMode == RecordViewMode.SPREADSHEET) {
                                        "Switch to Cards View"
                                    } else {
                                        "Switch to Spreadsheet View"
                                    }
                                )
                            }

                            // Sort menu
                            Box {
                                IconButton(onClick = { sortMenuExpanded = true }) {
                                    Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Sort records")
                                }
                                DropdownMenu(
                                    expanded = sortMenuExpanded,
                                    onDismissRequest = { sortMenuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Newest First") },
                                        onClick = {
                                            viewModel.setSortOrder(RecordSortOrder.NewestFirst)
                                            sortMenuExpanded = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Oldest First") },
                                        onClick = {
                                            viewModel.setSortOrder(RecordSortOrder.OldestFirst)
                                            sortMenuExpanded = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Primary Field (A-Z)") },
                                        onClick = {
                                            viewModel.setSortOrder(RecordSortOrder.PrimaryAscending)
                                            sortMenuExpanded = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Primary Field (Z-A)") },
                                        onClick = {
                                            viewModel.setSortOrder(RecordSortOrder.PrimaryDescending)
                                            sortMenuExpanded = false
                                        }
                                    )
                                }
                            }

                            // Export menu
                            Box {
                                IconButton(onClick = { exportMenuExpanded = true }) {
                                    Icon(Icons.Outlined.FileDownload, contentDescription = "Export records")
                                }
                                DropdownMenu(
                                    expanded = exportMenuExpanded,
                                    onDismissRequest = { exportMenuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Export as Excel (.xlsx)") },
                                        onClick = {
                                            exportMenuExpanded = false
                                            viewModel.exportToExcel { file ->
                                                shareExportedFile(
                                                    file,
                                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                                                )
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Export as CSV (.csv)") },
                                        onClick = {
                                            exportMenuExpanded = false
                                            viewModel.exportToCsv { file ->
                                                shareExportedFile(file, "text/csv")
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        IconButton(onClick = onNavigateToManageFields) {
                            Icon(Icons.Outlined.Schema, contentDescription = "Manage Fields")
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (!uiState.isLoading && uiState.fields.isNotEmpty() && !isSearching) {
                ExtendedFloatingActionButton(
                    onClick = onNavigateToCreateRecord,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("New Record") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = AppRadius.card
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        val pullToRefreshState = rememberPullToRefreshState()

        LaunchedEffect(uiState.isRefreshing) {
            if (!uiState.isRefreshing) {
                pullToRefreshState.animateToHidden()
            }
        }

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { viewModel.refresh() },
            state = pullToRefreshState,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }

                uiState.errorMessage != null -> {
                    VaultErrorView(
                        message = uiState.errorMessage ?: "Unknown error",
                        onRetry = { viewModel.loadInitial() }
                    )
                }

                uiState.fields.isEmpty() -> {
                    VaultEmptyState(
                        icon = Icons.Outlined.Schema,
                        title = "No fields defined yet",
                        message = "Define fields first to establish what data to record in this database.",
                        actionLabel = "Add Fields",
                        onAction = onNavigateToManageFields
                    )
                }

                uiState.records.isEmpty() -> {
                    VaultEmptyState(
                        icon = Icons.Default.Description,
                        title = "No records yet",
                        message = "Add your first record to begin populating this database.",
                        actionLabel = "Add Record",
                        onAction = onNavigateToCreateRecord
                    )
                }

                uiState.filteredRecords.isEmpty() && uiState.searchQuery.isNotEmpty() -> {
                    if (uiState.hasMore) {
                        VaultEmptyState(
                            icon = Icons.Default.Search,
                            title = "No matches in loaded records",
                            message = "Searched ${uiState.records.size} loaded records for \"${uiState.searchQuery}\". Load more records to search older entries.",
                            actionLabel = if (uiState.isFetchingMore) "Loading..." else "Load More Records",
                            actionIcon = Icons.Default.Search,
                            onAction = {
                                if (!uiState.isFetchingMore) {
                                    viewModel.loadMore()
                                }
                            },
                            secondaryActionLabel = "Clear Search",
                            onSecondaryAction = { viewModel.setSearchQuery("") },
                            secondaryActionIcon = Icons.Default.Clear
                        )
                    } else {
                        VaultEmptyState(
                            icon = Icons.Default.Search,
                            title = "No results found",
                            message = "No records match \"${uiState.searchQuery}\".",
                            actionLabel = "Clear Search",
                            actionIcon = Icons.Default.Clear,
                            onAction = { viewModel.setSearchQuery("") }
                        )
                    }
                }

                else -> {
                    val headerTitle = when {
                        uiState.searchQuery.isNotEmpty() && uiState.hasMore -> "Search Results (${uiState.records.size}+ loaded)"
                        uiState.searchQuery.isNotEmpty() -> "Search Results"
                        uiState.hasMore -> "Loaded Records"
                        else -> "All Records"
                    }
                    val countLabel = if (uiState.hasMore && uiState.searchQuery.isEmpty()) {
                        "${uiState.filteredRecords.size}+"
                    } else {
                        "${uiState.filteredRecords.size}"
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        VaultSectionHeader(
                            title = headerTitle,
                            padding = PaddingValues(
                                start = AppSpacing.lg,
                                top = AppSpacing.md,
                                end = AppSpacing.lg,
                                bottom = AppSpacing.xs
                            ),
                            trailing = {
                                VaultBadge(
                                    label = countLabel,
                                    variant = VaultBadgeVariant.Tonal
                                )
                            }
                        )

                        if (uiState.hasMore && (uiState.searchQuery.isNotEmpty() || uiState.sortOrder != RecordSortOrder.NewestFirst)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.xs),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Search and sort apply to the ${uiState.records.size} loaded records.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { viewModel.loadMore() },
                                    enabled = !uiState.isFetchingMore
                                ) {
                                    Text(if (uiState.isFetchingMore) "Loading..." else "Load more")
                                }
                            }
                        }

                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val isWide = maxWidth >= 600.dp

                            when (uiState.viewMode) {
                                RecordViewMode.SPREADSHEET -> {
                                    RecordSpreadsheetView(
                                        records = uiState.filteredRecords,
                                        fields = uiState.fields,
                                        listState = listState,
                                        isFetchingMore = uiState.isFetchingMore,
                                        onCellEdit = { recordId, field, newValue ->
                                            viewModel.updateRecordCell(recordId, field.id, newValue)
                                        },
                                        onRowClick = { recordId ->
                                            onNavigateToEditRecord(recordId)
                                        }
                                    )
                                }

                                RecordViewMode.CARDS -> {
                                    if (isWide) {
                                        LazyVerticalGrid(
                                            state = gridState,
                                            columns = GridCells.Adaptive(minSize = 340.dp),
                                            contentPadding = PaddingValues(AppSpacing.lg),
                                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.md),
                                            verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            items(
                                                items = uiState.filteredRecords,
                                                key = { it.id },
                                                contentType = { "record_card" }
                                            ) { rec ->
                                                RecordCard(
                                                    record = rec,
                                                    fields = uiState.fields,
                                                    onTap = onNavigateToEditRecord,
                                                    onDelete = handleDeleteRecord
                                                )
                                            }
                                            if (uiState.isFetchingMore) {
                                                item(key = "grid_loading_indicator", contentType = "loading") {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(AppSpacing.md),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        LazyColumn(
                                            state = listState,
                                            contentPadding = PaddingValues(AppSpacing.lg),
                                            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            items(
                                                items = uiState.filteredRecords,
                                                key = { it.id },
                                                contentType = { "record_card" }
                                            ) { rec ->
                                                RecordCard(
                                                    record = rec,
                                                    fields = uiState.fields,
                                                    onTap = onNavigateToEditRecord,
                                                    onDelete = handleDeleteRecord
                                                )
                                            }
                                            if (uiState.isFetchingMore) {
                                                item(key = "list_loading_indicator", contentType = "loading") {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(AppSpacing.md),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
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
            }
        }
    }

    deletingRecord?.let { rec ->
        VaultDestructiveDialog(
            title = "Delete Record",
            message = "Are you sure you want to delete this record? All its values will be permanently removed.",
            warningMessage = "This action cannot be undone.",
            confirmText = "Delete",
            onConfirm = {
                val r = deletingRecord
                deletingRecord = null
                if (r != null) {
                    viewModel.deleteRecord(r.id)
                }
            },
            onDismissRequest = { deletingRecord = null }
        )
    }
}
