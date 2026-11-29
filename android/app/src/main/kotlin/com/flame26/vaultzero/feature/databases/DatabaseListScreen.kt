@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flame26.vaultzero.feature.databases

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flame26.vaultzero.core.designsystem.AppRadius
import com.flame26.vaultzero.core.designsystem.AppSpacing
import com.flame26.vaultzero.core.storage.TempStorageService
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.feature.common.VaultAppBar
import com.flame26.vaultzero.feature.common.VaultBadge
import com.flame26.vaultzero.feature.common.VaultBadgeVariant
import com.flame26.vaultzero.feature.common.VaultBottomSheet
import com.flame26.vaultzero.feature.common.VaultCard
import com.flame26.vaultzero.feature.common.VaultDestructiveDialog
import com.flame26.vaultzero.feature.common.VaultEmptyState
import com.flame26.vaultzero.feature.common.VaultErrorView
import com.flame26.vaultzero.feature.common.VaultIconBadge
import com.flame26.vaultzero.feature.common.VaultSectionHeader
import kotlinx.coroutines.launch

@Composable
fun DatabaseListScreen(
    viewModel: DatabaseListViewModel,
    onNavigateToRecords: (databaseId: String) -> Unit,
    onNavigateToFields: (databaseId: String) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToImport: () -> Unit = {},
    onNavigateToImportPreview: ((filePath: String, isExcel: Boolean) -> Unit)? = null,
    tempStorageService: TempStorageService? = null
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val resolvedTempStorage = remember(context, tempStorageService) {
        tempStorageService ?: TempStorageService(context)
    }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var isSearching by remember { mutableStateOf(false) }
    var createDialogOpen by remember { mutableStateOf(false) }
    var importSheetOpen by remember { mutableStateOf(false) }
    var editingDatabase by remember { mutableStateOf<DatabaseDefinition?>(null) }
    var deletingDatabase by remember { mutableStateOf<DatabaseDefinition?>(null) }

    LaunchedEffect(uiState.actionMessage) {
        uiState.actionMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearActionMessage()
        }
    }

    val csvPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            scope.launch {
                val path = resolvedTempStorage.copyUriToImportTempFile(it, ".csv")?.absolutePath
                if (path != null && onNavigateToImportPreview != null) {
                    onNavigateToImportPreview(path, false)
                } else if (path != null) {
                    onNavigateToImport()
                } else {
                    snackbarHostState.showSnackbar("Failed to open CSV file")
                }
            }
        }
    }

    val excelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            scope.launch {
                val path = resolvedTempStorage.copyUriToImportTempFile(it, ".xlsx")?.absolutePath
                if (path != null && onNavigateToImportPreview != null) {
                    onNavigateToImportPreview(path, true)
                } else if (path != null) {
                    onNavigateToImport()
                } else {
                    snackbarHostState.showSnackbar("Failed to open Excel file")
                }
            }
        }
    }

    Scaffold(
        topBar = {
            if (isSearching) {
                VaultAppBar(
                    title = "",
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
                                                text = "Search databases...",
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
                val dbCount = uiState.databases.size
                val subtitle = if (dbCount == 0) null else "$dbCount ${if (dbCount == 1) "database" else "databases"}"
                VaultAppBar(
                    title = "Vault Zero",
                    subtitle = subtitle,
                    actions = {
                        if (uiState.databases.isNotEmpty()) {
                            IconButton(onClick = { isSearching = true }) {
                                Icon(Icons.Default.Search, contentDescription = "Search databases")
                            }
                        }
                        IconButton(onClick = { importSheetOpen = true }) {
                            Icon(Icons.Outlined.FileUpload, contentDescription = "Import Database")
                        }
                        IconButton(onClick = onNavigateToSettings) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings")
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (!uiState.isLoading && uiState.databases.isNotEmpty() && !isSearching) {
                ExtendedFloatingActionButton(
                    onClick = { createDialogOpen = true },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("New Database") },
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
                        onRetry = { viewModel.loadDatabases() }
                    )
                }

                uiState.databases.isEmpty() -> {
                    VaultEmptyState(
                        icon = Icons.Default.Storage,
                        title = "Your Databases",
                        message = "You haven't created any databases yet.\nCreate a database to get started.",
                        actionLabel = "Create Database",
                        onAction = { createDialogOpen = true },
                        secondaryActionLabel = "Import Spreadsheet",
                        onSecondaryAction = { importSheetOpen = true }
                    )
                }

                uiState.filteredDatabases.isEmpty() && uiState.searchQuery.isNotEmpty() -> {
                    VaultEmptyState(
                        icon = Icons.Default.Search,
                        title = "No results found",
                        message = "No databases match \"${uiState.searchQuery}\".",
                        actionLabel = "Clear Search",
                        onAction = { viewModel.setSearchQuery("") }
                    )
                }

                else -> {
                    val headerTitle = if (uiState.searchQuery.isNotEmpty()) "Search Results" else "All Databases"
                    val countLabel = "${uiState.filteredDatabases.size}"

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

                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val isWide = maxWidth >= 600.dp
                            if (isWide) {
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = 340.dp),
                                    contentPadding = PaddingValues(AppSpacing.lg),
                                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.md),
                                    verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(uiState.filteredDatabases, key = { it.id }) { db ->
                                        DatabaseCard(
                                            database = db,
                                            onTap = { onNavigateToRecords(db.id) },
                                            onEdit = { editingDatabase = db },
                                            onDelete = { deletingDatabase = db },
                                            onManageFields = { onNavigateToFields(db.id) }
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    contentPadding = PaddingValues(AppSpacing.lg),
                                    verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(uiState.filteredDatabases, key = { it.id }) { db ->
                                        DatabaseCard(
                                            database = db,
                                            onTap = { onNavigateToRecords(db.id) },
                                            onEdit = { editingDatabase = db },
                                            onDelete = { deletingDatabase = db },
                                            onManageFields = { onNavigateToFields(db.id) }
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

    if (importSheetOpen) {
        VaultBottomSheet(
            onDismissRequest = { importSheetOpen = false }
        ) {
            Text(
                text = "Import Database",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(AppSpacing.xs))
            Text(
                text = "Choose a file format to import into a new database.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(AppSpacing.lg))
            VaultCard(
                onClick = {
                    importSheetOpen = false
                    csvPicker.launch("*/*")
                }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VaultIconBadge(
                        icon = Icons.Outlined.TableChart,
                        backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                        iconColor = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(AppSpacing.md))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "CSV Document (.csv)",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Spacer(modifier = Modifier.height(AppSpacing.xxs))
                        Text(
                            text = "Comma-separated values with auto-detected headers",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(AppSpacing.sm))
            VaultCard(
                onClick = {
                    importSheetOpen = false
                    excelPicker.launch("*/*")
                }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VaultIconBadge(
                        icon = Icons.Outlined.Description,
                        backgroundColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconColor = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.width(AppSpacing.md))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Excel Spreadsheet (.xlsx)",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Spacer(modifier = Modifier.height(AppSpacing.xxs))
                        Text(
                            text = "Worksheet with typed columns and multiple sheets support",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (createDialogOpen) {
        DatabaseFormDialog(
            onDismissRequest = { createDialogOpen = false },
            onConfirm = { name, description ->
                createDialogOpen = false
                viewModel.createDatabase(name, description)
            }
        )
    }

    editingDatabase?.let { db ->
        DatabaseFormDialog(
            initialDatabase = db,
            onDismissRequest = { editingDatabase = null },
            onConfirm = { name, description ->
                editingDatabase = null
                viewModel.updateDatabase(db, name, description)
            }
        )
    }

    deletingDatabase?.let { db ->
        VaultDestructiveDialog(
            title = "Delete Database",
            message = "Are you sure you want to delete \"${db.name}\"? All records and fields in this database will be permanently removed.",
            warningMessage = "This action cannot be undone.",
            confirmText = "Delete",
            onConfirm = {
                deletingDatabase = null
                viewModel.deleteDatabase(db.id)
            },
            onDismissRequest = { deletingDatabase = null }
        )
    }
}
