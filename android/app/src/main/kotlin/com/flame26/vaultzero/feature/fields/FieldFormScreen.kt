@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.flame26.vaultzero.feature.fields

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.Schema
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flame26.vaultzero.core.designsystem.AppRadius
import com.flame26.vaultzero.core.designsystem.AppSpacing
import com.flame26.vaultzero.core.designsystem.VaultTextFieldDefaults
import com.flame26.vaultzero.domain.model.ChoiceConfig
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.feature.common.VaultAppBar
import com.flame26.vaultzero.feature.common.VaultCard
import com.flame26.vaultzero.feature.common.VaultDiscardDialog
import com.flame26.vaultzero.feature.common.VaultIconBadge
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FieldFormScreen(
    viewModel: FieldListViewModel,
    fieldId: String?,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val initialField = remember(fieldId, uiState.fields) {
        fieldId?.let { id -> uiState.fields.find { it.id == id } }
    }
    val isEditing = initialField != null

    var name by remember(initialField) { mutableStateOf(initialField?.name ?: "") }
    var selectedType by remember(initialField) { mutableStateOf(initialField?.type ?: FieldType.TEXT) }
    var isRequired by remember(initialField) { mutableStateOf(initialField?.isRequired ?: false) }

    val choiceOptions = remember(initialField) {
        mutableStateListOf<String>().apply {
            if (initialField?.configuration is ChoiceConfig) {
                addAll((initialField.configuration as ChoiceConfig).options)
            }
        }
    }
    var newOptionText by remember { mutableStateOf("") }
    var optionError by remember { mutableStateOf<String?>(null) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    val isDirty: Boolean = run {
        if (!isEditing) {
            name.isNotBlank() || isRequired || choiceOptions.isNotEmpty() || newOptionText.isNotBlank()
        } else {
            val initialOpt = (initialField?.configuration as? ChoiceConfig)?.options ?: emptyList()
            name != initialField?.name ||
                    isRequired != initialField.isRequired ||
                    choiceOptions.toList() != initialOpt ||
                    newOptionText.isNotBlank()
        }
    }

    fun handleBack() {
        if (isDirty) {
            showDiscardDialog = true
        } else {
            onNavigateBack()
        }
    }

    BackHandler {
        handleBack()
    }

    val isNameValid = name.trim().isNotEmpty() && name.trim().length <= 60 && viewModel.isNameUnique(name, initialField?.id)
    val isChoiceValid = selectedType != FieldType.CHOICE || choiceOptions.isNotEmpty()
    val canSave = isNameValid && isChoiceValid

    Scaffold(
        topBar = {
            VaultAppBar(
                title = if (isEditing) "Edit Field" else "New Field",
                subtitle = if (isEditing) "Modify field definition" else "Add field to database",
                onNavigateBack = { handleBack() },
                actions = {
                    TextButton(onClick = { handleBack() }) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            if (!canSave) return@Button
                            val config = if (selectedType == FieldType.CHOICE) {
                                ChoiceConfig(options = choiceOptions.toList())
                            } else null

                            if (initialField != null) {
                                viewModel.updateField(
                                    field = initialField,
                                    name = name.trim(),
                                    isRequired = isRequired,
                                    configuration = config,
                                    onSuccess = onNavigateBack,
                                    onError = { err ->
                                        scope.launch { snackbarHostState.showSnackbar(err) }
                                    }
                                )
                            } else {
                                viewModel.createField(
                                    name = name.trim(),
                                    type = selectedType,
                                    isRequired = isRequired,
                                    configuration = config,
                                    onSuccess = onNavigateBack,
                                    onError = { err ->
                                        scope.launch { snackbarHostState.showSnackbar(err) }
                                    }
                                )
                            }
                        },
                        enabled = canSave,
                        shape = AppRadius.md,
                        modifier = Modifier
                            .defaultMinSize(minWidth = 72.dp, minHeight = 36.dp)
                            .padding(end = AppSpacing.sm)
                    ) {
                        Text(if (isEditing) "Save" else "Save")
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(AppSpacing.lg)
            ) {
                // Header Guidance Card
                VaultCard(
                    contentPadding = PaddingValues(AppSpacing.md),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        VaultIconBadge(
                            icon = if (isEditing) Icons.Outlined.EditNote else Icons.Outlined.Schema,
                            iconColor = MaterialTheme.colorScheme.primary,
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        )
                        Spacer(modifier = Modifier.width(AppSpacing.md))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isEditing) "Editing Field Schema" else "New Field Definition",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(AppSpacing.xxs))
                            Text(
                                text = if (isEditing) "Update field configuration. The field type cannot be modified once created."
                                else "Configure the field name, data type, and validation rules for this database.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(AppSpacing.lg))

                // Field Name Input
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        if (it.length <= 60) name = it
                    },
                    label = { Text("Field Name") },
                    placeholder = { Text("e.g. Status") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Label,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    trailingIcon = {
                        if (name.isNotEmpty()) {
                            IconButton(onClick = { name = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    isError = name.isNotEmpty() && !viewModel.isNameUnique(name, initialField?.id),
                    supportingText = {
                        if (name.isNotEmpty() && !viewModel.isNameUnique(name, initialField?.id)) {
                            Text("A field with this name already exists", color = MaterialTheme.colorScheme.error)
                        } else {
                            Text("${name.length}/60")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = VaultTextFieldDefaults.shape,
                    colors = VaultTextFieldDefaults.colors()
                )

                Spacer(modifier = Modifier.height(AppSpacing.lg))

                // Field Type Selector
                if (isEditing) {
                    val typeIcon = when (selectedType) {
                        FieldType.TEXT, FieldType.LONG_TEXT -> Icons.Outlined.TextFields
                        FieldType.BOOLEAN -> Icons.Outlined.CheckBox
                        FieldType.CHOICE -> Icons.AutoMirrored.Outlined.ListAlt
                        FieldType.INTEGER, FieldType.DECIMAL -> Icons.Outlined.Pin
                        FieldType.DATE -> Icons.Outlined.CalendarToday
                        FieldType.DATE_TIME -> Icons.Outlined.AccessTime
                    }
                    val typeLabel = when (selectedType) {
                        FieldType.TEXT -> "Text"
                        FieldType.LONG_TEXT -> "Long Text"
                        FieldType.BOOLEAN -> "Boolean (Yes/No)"
                        FieldType.CHOICE -> "Choice"
                        FieldType.INTEGER -> "Integer"
                        FieldType.DECIMAL -> "Decimal"
                        FieldType.DATE -> "Date"
                        FieldType.DATE_TIME -> "Date & Time"
                    }

                    VaultCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.4f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = typeIcon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(AppSpacing.md))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Field Type: $typeLabel",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                )
                                Text(
                                    text = "Field type cannot be changed after creation",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = "Locked",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Field Type",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(AppSpacing.sm))
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            val items = listOf(
                                Triple(FieldType.TEXT, "Text", Icons.Outlined.TextFields),
                                Triple(FieldType.BOOLEAN, "Yes/No", Icons.Outlined.CheckBox),
                                Triple(FieldType.CHOICE, "Choice", Icons.AutoMirrored.Outlined.ListAlt)
                            )
                            items.forEachIndexed { index, (type, label, icon) ->
                                SegmentedButton(
                                    selected = selectedType == type,
                                    onClick = { selectedType = type },
                                    shape = SegmentedButtonDefaults.itemShape(index = index, count = items.size),
                                    icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }

                // Choice Options Management if Type == Choice
                if (selectedType == FieldType.CHOICE) {
                    Spacer(modifier = Modifier.height(AppSpacing.lg))
                    VaultCard {
                        Column(modifier = Modifier.padding(AppSpacing.lg)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Choice Options",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                )
                                Spacer(modifier = Modifier.width(AppSpacing.sm))
                                Box(
                                    modifier = Modifier
                                        .background(
                                            color = if (choiceOptions.isEmpty()) {
                                                MaterialTheme.colorScheme.surfaceContainerHighest
                                            } else {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            },
                                            shape = AppRadius.sm
                                        )
                                        .padding(horizontal = AppSpacing.sm, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "${choiceOptions.size} ${if (choiceOptions.size == 1) "option" else "options"}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (choiceOptions.isEmpty()) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.colorScheme.onSecondaryContainer
                                            }
                                        )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(AppSpacing.xs))
                            Text(
                                text = "Define the selectable options for this choice field.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(AppSpacing.md))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = newOptionText,
                                    onValueChange = {
                                        newOptionText = it
                                        optionError = null
                                    },
                                    placeholder = { Text("Add option...") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.RadioButtonChecked,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    },
                                    trailingIcon = {
                                        if (newOptionText.isNotEmpty()) {
                                            IconButton(onClick = { newOptionText = "" }) {
                                                Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    isError = optionError != null,
                                    supportingText = optionError?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
                                    modifier = Modifier.weight(1f),
                                    shape = VaultTextFieldDefaults.shape,
                                    colors = VaultTextFieldDefaults.colors()
                                )
                                Spacer(modifier = Modifier.width(AppSpacing.sm))
                                Button(
                                    onClick = {
                                        val opt = newOptionText.trim()
                                        if (opt.isBlank()) return@Button
                                        if (choiceOptions.any { it.equals(opt, ignoreCase = true) }) {
                                            optionError = "Option already exists"
                                            return@Button
                                        }
                                        choiceOptions.add(opt)
                                        newOptionText = ""
                                        optionError = null
                                    },
                                    enabled = newOptionText.isNotBlank(),
                                    shape = AppRadius.md,
                                    modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Add option")
                                    Spacer(modifier = Modifier.width(AppSpacing.xs))
                                    Text("Add")
                                }
                            }

                            if (choiceOptions.isEmpty()) {
                                Spacer(modifier = Modifier.height(AppSpacing.sm))
                                Text(
                                    text = "Add at least one choice option.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            } else {
                                Spacer(modifier = Modifier.height(AppSpacing.md))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs),
                                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)
                                ) {
                                    choiceOptions.forEach { opt ->
                                        InputChip(
                                            selected = false,
                                            onClick = {},
                                            label = { Text(opt) },
                                            trailingIcon = {
                                                IconButton(
                                                    onClick = { choiceOptions.remove(opt) },
                                                    modifier = Modifier.size(18.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.Close,
                                                        contentDescription = "Remove $opt",
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            },
                                            shape = AppRadius.sm,
                                            colors = InputChipDefaults.inputChipColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(AppSpacing.lg))

                // Required Toggle Card
                VaultCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { isRequired = !isRequired }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(
                                    color = if (isRequired) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                    shape = AppRadius.sm
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Star,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = if (isRequired) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(AppSpacing.md))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Required Field",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
                            )
                            Text(
                                text = "Must be filled out for every record",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isRequired,
                            onCheckedChange = { isRequired = it }
                        )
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
