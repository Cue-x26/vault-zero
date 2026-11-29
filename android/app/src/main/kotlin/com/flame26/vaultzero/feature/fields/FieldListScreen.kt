@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flame26.vaultzero.feature.fields

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Schema
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.flame26.vaultzero.core.designsystem.AppRadius
import com.flame26.vaultzero.core.designsystem.AppSpacing
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.feature.common.VaultAppBar
import com.flame26.vaultzero.feature.common.VaultDestructiveDialog
import com.flame26.vaultzero.feature.common.VaultEmptyState
import com.flame26.vaultzero.feature.common.VaultErrorView

@Composable
fun FieldListScreen(
    viewModel: FieldListViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToCreateField: () -> Unit,
    onNavigateToEditField: (fieldId: String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var deletingField by remember { mutableStateOf<FieldDefinition?>(null) }
    val lazyListState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current

    val dragDropState = rememberDragDropState(
        lazyListState = lazyListState,
        onMoveItem = { fromIndex, toIndex ->
            viewModel.reorderFieldInMemory(fromIndex, toIndex)
        },
        onDragFinished = {
            viewModel.saveFieldOrder()
        },
        onSwapOccurred = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    )

    val pullToRefreshState = rememberPullToRefreshState()

    LaunchedEffect(uiState.isRefreshing) {
        if (!uiState.isRefreshing) {
            pullToRefreshState.animateToHidden()
        }
    }

    LaunchedEffect(uiState.actionMessage) {
        uiState.actionMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearActionMessage()
        }
    }

    val dbName = uiState.database?.name ?: "Database"
    val subtitleText = if (uiState.fields.isNotEmpty()) {
        "${uiState.fields.size} ${if (uiState.fields.size == 1) "field" else "fields"} defined"
    } else {
        "Database Schema Definition"
    }

    Scaffold(
        topBar = {
            VaultAppBar(
                title = "$dbName Fields",
                subtitle = subtitleText,
                onNavigateBack = onNavigateBack
            )
        },
        floatingActionButton = {
            if (!uiState.isLoading && uiState.fields.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = onNavigateToCreateField,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = AppRadius.card,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("New Field") }
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { viewModel.refresh() },
            state = pullToRefreshState,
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

                uiState.errorMessage != null -> {
                    VaultErrorView(
                        message = uiState.errorMessage ?: "Unknown error",
                        onRetry = { viewModel.loadFields() }
                    )
                }

                uiState.fields.isEmpty() -> {
                    VaultEmptyState(
                        icon = Icons.Outlined.Schema,
                        title = "Database Schema",
                        message = "This database has no fields.\nAdd fields to define what you want to track.",
                        actionLabel = "Add Field",
                        onAction = onNavigateToCreateField
                    )
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = AppSpacing.lg)
                            .padding(top = AppSpacing.md)
                    ) {
                        // Subdued schema guidance bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                                    shape = AppRadius.md
                                )
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                                    shape = AppRadius.md
                                )
                                .padding(horizontal = AppSpacing.md, vertical = AppSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(AppSpacing.sm))
                            Text(
                                text = "The top field serves as the title in record lists. Drag handles to reorder.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(AppSpacing.sm))

                        LazyColumn(
                            state = lazyListState,
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(uiState.fields, key = { _, field -> field.id }) { index, field ->
                                val isDragging = dragDropState.draggingItemKey == field.id

                                FieldCard(
                                    field = field,
                                    onEdit = { onNavigateToEditField(field.id) },
                                    onDelete = { deletingField = field },
                                    onMoveUp = if (index > 0) {
                                        { viewModel.moveField(index, index - 1) }
                                    } else null,
                                    onMoveDown = if (index < uiState.fields.size - 1) {
                                        { viewModel.moveField(index, index + 1) }
                                    } else null,
                                    isDragging = isDragging,
                                    dragHandleModifier = dragDropState.draggableHandle(
                                        key = field.id,
                                        indexProvider = { index },
                                        onDragStarted = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    ),
                                    cardDragModifier = dragDropState.draggableCard(
                                        key = field.id,
                                        indexProvider = { index },
                                        onDragStarted = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    ),
                                    modifier = Modifier
                                        .zIndex(if (isDragging) 10f else 0f)
                                        .graphicsLayer {
                                            this.translationY = if (isDragging) dragDropState.draggedDistance else 0f
                                            this.scaleX = if (isDragging) 1.02f else 1f
                                            this.scaleY = if (isDragging) 1.02f else 1f
                                            this.shadowElevation = if (isDragging) 24f else 0f
                                        }
                                        .then(if (isDragging) Modifier else Modifier.animateItem())
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    deletingField?.let { field ->
        VaultDestructiveDialog(
            title = "Delete Field",
            message = "Are you sure you want to delete \"${field.name}\"? All values stored under this field across all records will be permanently removed.",
            warningMessage = "This action cannot be undone.",
            confirmText = "Delete",
            onConfirm = {
                val f = deletingField
                deletingField = null
                if (f != null) {
                    viewModel.deleteField(f)
                }
            },
            onDismissRequest = { deletingField = null }
        )
    }
}
