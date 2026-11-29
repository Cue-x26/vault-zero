@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flame26.vaultzero.feature.records

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.unit.dp
import com.flame26.vaultzero.core.designsystem.AppRadius
import com.flame26.vaultzero.core.designsystem.AppSpacing
import com.flame26.vaultzero.feature.common.VaultAppBar
import com.flame26.vaultzero.feature.common.VaultDiscardDialog
import com.flame26.vaultzero.feature.common.VaultErrorView
import kotlinx.coroutines.launch

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.ui.text.font.FontWeight
import com.flame26.vaultzero.feature.common.VaultCard
import com.flame26.vaultzero.feature.common.VaultIconBadge

@Composable
fun RecordFormScreen(
    viewModel: RecordFormViewModel,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showDiscardDialog by remember { mutableStateOf(false) }

    fun handleBack() {
        if (viewModel.isDirty()) {
            showDiscardDialog = true
        } else {
            onNavigateBack()
        }
    }

    BackHandler {
        handleBack()
    }

    fun submit() {
        viewModel.saveRecord(
            onSuccess = onNavigateBack,
            onError = { err ->
                scope.launch { snackbarHostState.showSnackbar(err) }
            }
        )
    }

    val isEditing = uiState.initialRecord != null
    val fieldCount = uiState.fields.size
    val subtitleText = "$fieldCount ${if (fieldCount == 1) "field" else "fields"}"

    Scaffold(
        topBar = {
            VaultAppBar(
                title = if (isEditing) "Edit Record" else "New Record",
                subtitle = subtitleText,
                onNavigateBack = { handleBack() },
                actions = {
                    TextButton(
                        onClick = { handleBack() },
                        shape = AppRadius.sm
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { submit() },
                        enabled = !uiState.isSaving,
                        shape = AppRadius.md,
                        modifier = Modifier
                            .padding(end = AppSpacing.sm)
                            .defaultMinSize(minWidth = 72.dp, minHeight = 36.dp)
                    ) {
                        if (uiState.isSaving) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Text("Save")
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

                uiState.errorMessage != null -> {
                    VaultErrorView(
                        message = uiState.errorMessage ?: "Unknown error",
                        onRetry = onNavigateBack
                    )
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(AppSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
                    ) {
                        // Guidance header card matching Flutter original
                        VaultCard(
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(AppSpacing.md)
                        ) {
                            androidx.compose.foundation.layout.Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                VaultIconBadge(
                                    icon = if (isEditing) Icons.Outlined.EditNote else Icons.Outlined.AddCircleOutline,
                                    backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                    iconColor = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(AppSpacing.md))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isEditing) "Editing Record" else "New Record Entry",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(AppSpacing.xxs))
                                    Text(
                                        text = if (isEditing) {
                                            "Update values below. Changes are saved upon confirmation."
                                        } else {
                                            "Complete the fields below. Required fields are clearly marked."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        val submitAction = remember(viewModel) { { submit() } }

                        uiState.fields.forEachIndexed { index, field ->
                            androidx.compose.runtime.key(field.id) {
                                val onValueChanged = remember(field.id, viewModel) {
                                    { newValue: Any? -> viewModel.onFieldValueChange(field.id, newValue) }
                                }
                                DynamicFieldInput(
                                    field = field,
                                    value = uiState.currentValues[field.id],
                                    onValueChanged = onValueChanged,
                                    isLastField = index == uiState.fields.size - 1,
                                    onDone = submitAction
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(AppSpacing.xxl))
                    }
                }
            }
        }
    }

    if (showDiscardDialog) {
        VaultDiscardDialog(
            onConfirmDiscard = {
                showDiscardDialog = false
                onNavigateBack()
            },
            onDismissRequest = { showDiscardDialog = false }
        )
    }
}
