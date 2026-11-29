package com.flame26.vaultzero.feature.records

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.ToggleOff
import androidx.compose.material.icons.outlined.ToggleOn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.flame26.vaultzero.core.designsystem.AppRadius
import com.flame26.vaultzero.core.designsystem.AppSpacing
import com.flame26.vaultzero.core.designsystem.VaultTextFieldDefaults
import com.flame26.vaultzero.domain.model.ChoiceConfig
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.feature.common.VaultCard
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

@Composable
fun DynamicFieldInput(
    field: FieldDefinition,
    value: Any?,
    onValueChanged: (Any?) -> Unit,
    isLastField: Boolean = false,
    onDone: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val imeAction = if (isLastField) ImeAction.Done else ImeAction.Next
    val keyboardActions = KeyboardActions(
        onNext = { focusManager.moveFocus(FocusDirection.Down) },
        onDone = {
            focusManager.clearFocus()
            onDone?.invoke()
        }
    )

    when (field.type) {
        FieldType.TEXT, FieldType.LONG_TEXT -> {
            val textValue = value?.toString() ?: ""
            val isLong = field.type == FieldType.LONG_TEXT

            OutlinedTextField(
                value = textValue,
                onValueChange = { onValueChanged(it) },
                label = { Text(field.name) },
                placeholder = { Text("Enter ${field.name.lowercase()}") },
                leadingIcon = {
                    Icon(
                        imageVector = if (isLong) Icons.AutoMirrored.Outlined.Notes else Icons.Outlined.TextFields,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = {
                    if (textValue.isNotEmpty()) {
                        IconButton(onClick = { onValueChanged("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                supportingText = if (field.isRequired) {
                    { Text("Required", color = MaterialTheme.colorScheme.primary) }
                } else null,
                isError = field.isRequired && textValue.trim().isEmpty(),
                singleLine = !isLong,
                minLines = if (isLong) 3 else 1,
                maxLines = if (isLong) 6 else 1,
                keyboardOptions = KeyboardOptions(
                    imeAction = if (isLong) ImeAction.Default else imeAction
                ),
                keyboardActions = keyboardActions,
                modifier = modifier.fillMaxWidth(),
                shape = VaultTextFieldDefaults.shape,
                colors = VaultTextFieldDefaults.colors()
            )
        }

        FieldType.BOOLEAN -> {
            val boolValue = (value as? Boolean) ?: false
            VaultCard(
                modifier = modifier,
                onClick = { onValueChanged(!boolValue) }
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
                                color = if (boolValue) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                                shape = AppRadius.sm
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (boolValue) Icons.Outlined.ToggleOn else Icons.Outlined.ToggleOff,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = if (boolValue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(AppSpacing.md))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = field.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
                        )
                        if (field.isRequired) {
                            Text(
                                text = "Required",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Switch(
                        checked = boolValue,
                        onCheckedChange = { onValueChanged(it) }
                    )
                }
            }
        }

        FieldType.CHOICE -> {
            var expanded by remember { mutableStateOf(false) }
            val options = (field.configuration as? ChoiceConfig)?.options ?: emptyList()
            val selectedOption = value?.toString() ?: ""

            Box(modifier = modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = selectedOption,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(field.name) },
                    placeholder = { Text("Select option") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ListAlt,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!field.isRequired && selectedOption.isNotEmpty()) {
                                IconButton(onClick = { onValueChanged(null) }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                }
                            }
                            IconButton(onClick = { expanded = true }) {
                                Icon(Icons.Outlined.ArrowDropDown, contentDescription = "Expand")
                            }
                        }
                    },
                    supportingText = if (field.isRequired) {
                        { Text("Required", color = MaterialTheme.colorScheme.primary) }
                    } else null,
                    isError = field.isRequired && selectedOption.isEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = true },
                    shape = VaultTextFieldDefaults.shape,
                    colors = VaultTextFieldDefaults.colors()
                )

                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    if (!field.isRequired) {
                        DropdownMenuItem(
                            text = { Text("None") },
                            onClick = {
                                onValueChanged(null)
                                expanded = false
                            }
                        )
                    }
                    options.forEach { opt ->
                        DropdownMenuItem(
                            text = { Text(opt) },
                            onClick = {
                                onValueChanged(opt)
                                expanded = false
                            }
                        )
                    }
                }
            }
        }

        FieldType.INTEGER, FieldType.DECIMAL -> {
            val isDecimal = field.type == FieldType.DECIMAL
            val externalText = when (value) {
                null -> ""
                is Double -> value.toString().removeSuffix(".0")
                else -> value.toString()
            }
            var textBuffer by remember(field.id) { mutableStateOf(externalText) }
            if (value == null && textBuffer.isNotEmpty()) {
                textBuffer = ""
            } else if (value !is String && textBuffer.isEmpty() && externalText.isNotEmpty()) {
                textBuffer = externalText
            }

            OutlinedTextField(
                value = textBuffer,
                onValueChange = { input ->
                    val filtered = input.filter { ch ->
                        ch.isDigit() || ch == '-' || (isDecimal && ch == '.')
                    }
                    textBuffer = filtered
                    if (filtered.isEmpty()) {
                        onValueChanged(null)
                    } else {
                        onValueChanged(filtered)
                    }
                },
                label = { Text(field.name) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Pin,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = {
                    if (textBuffer.isNotEmpty()) {
                        IconButton(onClick = {
                            textBuffer = ""
                            onValueChanged(null)
                        }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                supportingText = if (field.isRequired) {
                    { Text("Required", color = MaterialTheme.colorScheme.primary) }
                } else null,
                isError = (field.isRequired && textBuffer.isEmpty()) ||
                    (textBuffer.isNotEmpty() && (if (isDecimal) textBuffer.toDoubleOrNull() == null else textBuffer.toLongOrNull() == null)),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (isDecimal) KeyboardType.Decimal else KeyboardType.Number,
                    imeAction = imeAction
                ),
                keyboardActions = keyboardActions,
                singleLine = true,
                modifier = modifier.fillMaxWidth(),
                shape = VaultTextFieldDefaults.shape,
                colors = VaultTextFieldDefaults.colors()
            )
        }

        FieldType.DATE, FieldType.DATE_TIME -> {
            val context = LocalContext.current
            val isDateTime = field.type == FieldType.DATE_TIME

            val epochMillis = when (value) {
                is Long -> value
                is Number -> value.toLong()
                is String -> value.toLongOrNull()
                is Date -> value.time
                else -> null
            }

            val displayValue = remember(epochMillis, isDateTime) {
                if (epochMillis != null && epochMillis > 0L) {
                    val date = Date(epochMillis)
                    if (isDateTime) {
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(date)
                    } else {
                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(date)
                    }
                } else {
                    ""
                }
            }

            val openPicker = {
                val calendar = Calendar.getInstance().apply {
                    if (epochMillis != null && epochMillis > 0L) {
                        timeInMillis = epochMillis
                    }
                }
                val datePickerDialog = DatePickerDialog(
                    context,
                    { _, year, month, dayOfMonth ->
                        val newCal = Calendar.getInstance().apply {
                            set(Calendar.YEAR, year)
                            set(Calendar.MONTH, month)
                            set(Calendar.DAY_OF_MONTH, dayOfMonth)
                        }
                        if (isDateTime) {
                            val timePickerDialog = TimePickerDialog(
                                context,
                                { _, hourOfDay, minute ->
                                    newCal.set(Calendar.HOUR_OF_DAY, hourOfDay)
                                    newCal.set(Calendar.MINUTE, minute)
                                    newCal.set(Calendar.SECOND, 0)
                                    newCal.set(Calendar.MILLISECOND, 0)
                                    onValueChanged(newCal.timeInMillis)
                                },
                                calendar.get(Calendar.HOUR_OF_DAY),
                                calendar.get(Calendar.MINUTE),
                                false
                            )
                            timePickerDialog.show()
                        } else {
                            newCal.set(Calendar.HOUR_OF_DAY, 0)
                            newCal.set(Calendar.MINUTE, 0)
                            newCal.set(Calendar.SECOND, 0)
                            newCal.set(Calendar.MILLISECOND, 0)
                            onValueChanged(newCal.timeInMillis)
                        }
                    },
                    calendar.get(Calendar.YEAR),
                    calendar.get(Calendar.MONTH),
                    calendar.get(Calendar.DAY_OF_MONTH)
                )
                datePickerDialog.show()
            }

            Box(modifier = modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = displayValue,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(field.name) },
                    placeholder = { Text(if (isDateTime) "Select date and time" else "Select date") },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isDateTime) Icons.Outlined.AccessTime else Icons.Outlined.CalendarToday,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    trailingIcon = {
                        if (displayValue.isNotEmpty()) {
                            IconButton(onClick = { onValueChanged(null) }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    supportingText = if (field.isRequired) {
                        { Text("Required", color = MaterialTheme.colorScheme.primary) }
                    } else null,
                    isError = field.isRequired && displayValue.isEmpty(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = openPicker),
                    shape = VaultTextFieldDefaults.shape,
                    colors = VaultTextFieldDefaults.colors()
                )
            }
        }
    }
}
