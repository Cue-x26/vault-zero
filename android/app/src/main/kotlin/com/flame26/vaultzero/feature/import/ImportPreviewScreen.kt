@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flame26.vaultzero.feature.import

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flame26.vaultzero.core.designsystem.AppRadius
import com.flame26.vaultzero.core.designsystem.AppSpacing
import com.flame26.vaultzero.core.designsystem.VaultButtonDefaults
import com.flame26.vaultzero.core.designsystem.VaultTextFieldDefaults
import com.flame26.vaultzero.feature.common.VaultAppBar
import com.flame26.vaultzero.feature.common.VaultBadge
import com.flame26.vaultzero.feature.common.VaultCard
import com.flame26.vaultzero.feature.common.VaultErrorView
import com.flame26.vaultzero.feature.common.VaultIconBadge
import com.flame26.vaultzero.feature.common.VaultSectionHeader
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImportPreviewScreen(
    viewModel: ImportViewModel,
    filePath: String,
    isExcel: Boolean,
    onNavigateBack: () -> Unit,
    onImportSuccess: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var sheetMenuExpanded by remember { mutableStateOf(false) }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        if (bytes < 1024 * 1024) return "%.1f KB".format(bytes / 1024.0)
        return "%.1f MB".format(bytes / (1024.0 * 1024.0))
    }

    val fileName = File(filePath).name

    Scaffold(
        topBar = {
            VaultAppBar(
                title = if (isExcel) "Excel Import" else "CSV Import",
                subtitle = "Verify schema before importing",
                onNavigateBack = onNavigateBack,
                actions = {
                    Button(
                        onClick = {
                            viewModel.executeImport(
                                onSuccess = onImportSuccess,
                                onError = { err ->
                                    scope.launch { snackbarHostState.showSnackbar(err) }
                                }
                            )
                        },
                        enabled = !uiState.isLoading && !uiState.isImporting && uiState.databaseName.isNotBlank(),
                        shape = VaultButtonDefaults.buttonShape,
                        modifier = Modifier.padding(end = AppSpacing.sm)
                    ) {
                        if (uiState.isImporting) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Text("Import")
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentAlignment = Alignment.TopCenter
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

                uiState.errorMessage != null && uiState.headers.isEmpty() -> {
                    VaultErrorView(
                        message = uiState.errorMessage ?: "Failed to parse tabular file",
                        onRetry = onNavigateBack
                    )
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 720.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(AppSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.lg)
                    ) {
                        // File Metadata Card
                        VaultCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(AppSpacing.lg),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                VaultIconBadge(
                                    icon = if (isExcel) Icons.Outlined.TableChart else Icons.Outlined.Description
                                )
                                Spacer(modifier = Modifier.width(AppSpacing.md))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = fileName,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(AppSpacing.xxs))
                                    Text(
                                        text = formatFileSize(uiState.fileSizeBytes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        // Target Database Name
                        OutlinedTextField(
                            value = uiState.databaseName,
                            onValueChange = { viewModel.setDatabaseName(it) },
                            label = { Text("Database Name") },
                            placeholder = { Text("Enter imported database name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = VaultTextFieldDefaults.shape,
                            colors = VaultTextFieldDefaults.colors()
                        )

                        // Excel Sheet Picker if multiple sheets exist
                        if (isExcel && uiState.sheetNames.isNotEmpty()) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = uiState.selectedSheet ?: "",
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Worksheet") },
                                    trailingIcon = {
                                        IconButton(onClick = { sheetMenuExpanded = true }) {
                                            Icon(Icons.Outlined.ArrowDropDown, contentDescription = "Select sheet")
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = VaultTextFieldDefaults.shape,
                                    colors = VaultTextFieldDefaults.colors()
                                )

                                DropdownMenu(
                                    expanded = sheetMenuExpanded,
                                    onDismissRequest = { sheetMenuExpanded = false }
                                ) {
                                    uiState.sheetNames.forEach { sheet ->
                                        DropdownMenuItem(
                                            text = { Text(sheet) },
                                            onClick = {
                                                sheetMenuExpanded = false
                                                viewModel.selectSheet(sheet)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Detected Headers
                        Column {
                            VaultSectionHeader(
                                title = "DETECTED COLUMNS",
                                count = uiState.headers.size
                            )

                            Spacer(modifier = Modifier.height(AppSpacing.sm))

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                                verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)
                            ) {
                                uiState.headers.forEach { header ->
                                    SuggestionChip(
                                        onClick = {},
                                        label = { Text(header, style = MaterialTheme.typography.bodySmall) },
                                        shape = AppRadius.sm
                                    )
                                }
                            }
                        }

                        // 5-Row Data Preview Table
                        if (uiState.sampleRows.isNotEmpty()) {
                            Column {
                                VaultSectionHeader(
                                    title = "SAMPLE PREVIEW (FIRST 5 ROWS)"
                                )
                                Spacer(modifier = Modifier.height(AppSpacing.sm))

                                VaultCard {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(AppSpacing.md)
                                    ) {
                                        Column {
                                            // Table Header Row
                                            Row {
                                                uiState.headers.forEach { header ->
                                                    Box(
                                                        modifier = Modifier
                                                            .width(140.dp)
                                                            .padding(AppSpacing.xs)
                                                    ) {
                                                        Text(
                                                            text = header,
                                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }

                                            // Sample Data Rows
                                            uiState.sampleRows.forEach { row ->
                                                Row {
                                                    uiState.headers.forEachIndexed { colIdx, _ ->
                                                        val cellVal = if (colIdx < row.size) row[colIdx] else ""
                                                        Box(
                                                            modifier = Modifier
                                                                .width(140.dp)
                                                                .padding(AppSpacing.xs)
                                                        ) {
                                                            Text(
                                                                text = cellVal,
                                                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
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

                        Spacer(modifier = Modifier.height(AppSpacing.xxl))
                    }
                }
            }
        }
    }
}
