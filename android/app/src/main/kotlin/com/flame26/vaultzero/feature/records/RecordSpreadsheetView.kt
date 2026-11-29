package com.flame26.vaultzero.feature.records

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flame26.vaultzero.core.designsystem.AppRadius
import com.flame26.vaultzero.core.designsystem.AppSpacing
import com.flame26.vaultzero.domain.model.BooleanFieldValue
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.domain.model.Record

private val INDEX_COL_WIDTH: Dp = 54.dp
private val CELL_WIDTH: Dp = 150.dp
private val ROW_HEIGHT: Dp = 48.dp
private val HEADER_HEIGHT: Dp = 44.dp

@Immutable
data class CellEditTarget(
    val recordId: String,
    val field: FieldDefinition,
    val currentValue: Any?
)

/**
 * High-performance spreadsheet-style table view.
 *
 * Implements two-dimensional scrolling with locked primary row-index column,
 * synchronized horizontal scroll across all rows and header, virtualized vertical
 * LazyColumn with stable keys, and isolated cell editing.
 */
@Composable
fun RecordSpreadsheetView(
    records: List<Record>,
    fields: List<FieldDefinition>,
    listState: LazyListState,
    isFetchingMore: Boolean,
    onCellEdit: (recordId: String, field: FieldDefinition, newValue: Any?) -> Unit,
    onRowClick: (recordId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val horizontalScrollState = rememberScrollState()
    var editingCell by remember { mutableStateOf<CellEditTarget?>(null) }
    val handleCellClick = remember<(String, FieldDefinition, Any?) -> Unit> {
        { recId, field, value -> editingCell = CellEditTarget(recId, field, value) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // Sticky Header Row
        SpreadsheetHeaderRow(
            fields = fields,
            horizontalScrollState = horizontalScrollState
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // Virtualized Data Rows
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            itemsIndexed(
                items = records,
                key = { _, rec -> rec.id },
                contentType = { _, _ -> "spreadsheet_row" }
            ) { index, record ->
                SpreadsheetDataRow(
                    rowIndex = index + 1,
                    record = record,
                    fields = fields,
                    horizontalScrollState = horizontalScrollState,
                    onCellClick = handleCellClick,
                    onRowClick = onRowClick
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
            }

            if (isFetchingMore) {
                item(key = "spreadsheet_loading", contentType = "loading") {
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

    // Isolated Cell Editing Dialog
    editingCell?.let { target ->
        SpreadsheetCellEditorDialog(
            target = target,
            onDismiss = { editingCell = null },
            onSave = { newValue ->
                onCellEdit(target.recordId, target.field, newValue)
                editingCell = null
            }
        )
    }
}

@Composable
private fun SpreadsheetHeaderRow(
    fields: List<FieldDefinition>,
    horizontalScrollState: androidx.compose.foundation.ScrollState,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(HEADER_HEIGHT)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Frozen index header cell
        Box(
            modifier = Modifier
                .width(INDEX_COL_WIDTH)
                .fillMaxHeight()
                .padding(horizontal = AppSpacing.xs),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "#",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

        // Horizontally scrolling column headers
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(horizontalScrollState),
            verticalAlignment = Alignment.CenterVertically
        ) {
            fields.forEach { field ->
                val icon = getFieldTypeIcon(field.type)
                Row(
                    modifier = Modifier
                        .width(CELL_WIDTH)
                        .fillMaxHeight()
                        .padding(horizontal = AppSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(AppSpacing.xs))
                    Text(
                        text = field.name,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            }
        }
    }
}

@Composable
private fun SpreadsheetDataRow(
    rowIndex: Int,
    record: Record,
    fields: List<FieldDefinition>,
    horizontalScrollState: androidx.compose.foundation.ScrollState,
    onCellClick: (recordId: String, field: FieldDefinition, value: Any?) -> Unit,
    onRowClick: (recordId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isEven = rowIndex % 2 == 0
    val rowBackground = if (isEven) {
        MaterialTheme.colorScheme.surfaceContainerLowest
    } else {
        MaterialTheme.colorScheme.surface
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .background(rowBackground),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Frozen index cell (anchored on the left)
        Box(
            modifier = Modifier
                .width(INDEX_COL_WIDTH)
                .fillMaxHeight()
                .clickable { onRowClick(record.id) }
                .padding(horizontal = AppSpacing.xs),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = rowIndex.toString(),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                textAlign = TextAlign.Center
            )
        }

        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

        // Horizontally scrolling data cells
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(horizontalScrollState),
            verticalAlignment = Alignment.CenterVertically
        ) {
            fields.forEach { field ->
                val fv = record.values[field.id]
                val displayText = remember(fv) { formatFieldValueFast(fv) }

                Box(
                    modifier = Modifier
                        .width(CELL_WIDTH)
                        .fillMaxHeight()
                        .clickable { onCellClick(record.id, field, fv?.value) }
                        .padding(horizontal = AppSpacing.sm),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (field.type == FieldType.BOOLEAN) {
                        val isTrue = (fv as? BooleanFieldValue)?.boolValue == true
                        Icon(
                            imageVector = if (isTrue) Icons.Outlined.Check else Icons.Outlined.Close,
                            contentDescription = if (isTrue) "Yes" else "No",
                            modifier = Modifier.size(16.dp),
                            tint = if (isTrue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    } else {
                        Text(
                            text = displayText.ifEmpty { "—" },
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = if (displayText.isEmpty()) {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
            }
        }
    }
}

@Composable
private fun SpreadsheetCellEditorDialog(
    target: CellEditTarget,
    onDismiss: () -> Unit,
    onSave: (Any?) -> Unit
) {
    var currentValue by remember(target) { mutableStateOf(target.currentValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = getFieldTypeIcon(target.field.type),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(AppSpacing.sm))
                Text(
                    text = "Edit ${target.field.name}",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                DynamicFieldInput(
                    field = target.field,
                    value = currentValue,
                    onValueChanged = { currentValue = it },
                    isLastField = true,
                    onDone = { onSave(currentValue) }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(currentValue) }
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        shape = AppRadius.dialog
    )
}

private fun getFieldTypeIcon(type: FieldType): ImageVector = when (type) {
    FieldType.TEXT -> Icons.Outlined.TextFields
    FieldType.LONG_TEXT -> Icons.AutoMirrored.Outlined.Notes
    FieldType.INTEGER, FieldType.DECIMAL -> Icons.Outlined.Pin
    FieldType.BOOLEAN -> Icons.Outlined.CheckBox
    FieldType.DATE -> Icons.Outlined.CalendarToday
    FieldType.DATE_TIME -> Icons.Outlined.AccessTime
    FieldType.CHOICE -> Icons.AutoMirrored.Outlined.ListAlt
}
