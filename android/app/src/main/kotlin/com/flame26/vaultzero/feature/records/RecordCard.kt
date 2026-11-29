package com.flame26.vaultzero.feature.records

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flame26.vaultzero.core.designsystem.AppControlSizes
import com.flame26.vaultzero.core.designsystem.AppSpacing
import com.flame26.vaultzero.domain.model.BooleanFieldValue
import com.flame26.vaultzero.domain.model.DateFieldValue
import com.flame26.vaultzero.domain.model.DateTimeFieldValue
import com.flame26.vaultzero.domain.model.DecimalFieldValue
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.domain.model.FieldValue
import com.flame26.vaultzero.domain.model.Record
import com.flame26.vaultzero.feature.common.VaultBadge
import com.flame26.vaultzero.feature.common.VaultBadgeVariant
import com.flame26.vaultzero.feature.common.VaultCard
import com.flame26.vaultzero.feature.common.VaultIconBadge
import java.text.DateFormat
import java.util.Date

/**
 * Thread-safe formatters avoiding re-allocations on every composition and scroll frame.
 */
private val cachedMediumDateFormat = object : ThreadLocal<DateFormat>() {
    override fun initialValue(): DateFormat {
        return DateFormat.getDateInstance(DateFormat.MEDIUM)
    }
}

private val cachedShortDateTimeFormat = object : ThreadLocal<DateFormat>() {
    override fun initialValue(): DateFormat {
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
    }
}

internal fun formatFieldValueFast(fv: FieldValue?): String {
    if (fv == null) return ""
    return when (fv) {
        is BooleanFieldValue -> if (fv.boolValue) "Yes" else "No"
        is DateFieldValue -> cachedMediumDateFormat.get()?.format(fv.date) ?: ""
        is DateTimeFieldValue -> cachedShortDateTimeFormat.get()?.format(fv.date) ?: ""
        is DecimalFieldValue -> {
            val str = fv.decValue.toString()
            if (str.endsWith(".0")) str.dropLast(2) else str
        }
        else -> fv.rawValue?.toString() ?: ""
    }
}

private data class RecordCardDisplayInfo(
    val primaryText: String,
    val isUntitled: Boolean,
    val secondaryText: String?,
    val secondaryFieldName: String?,
    val icon: ImageVector
)

@Composable
fun RecordCard(
    record: Record,
    fields: List<FieldDefinition>,
    onTap: (recordId: String) -> Unit,
    onDelete: (record: Record) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    // Memoize display text and icon derivation so that recomposition avoids map lookups
    val displayInfo = remember(record.values, fields) {
        var primaryText = "Untitled Record"
        var isUntitled = true
        var secondaryText: String? = null
        var secondaryFieldName: String? = null
        var primaryFieldType: FieldType? = null

        if (fields.isNotEmpty()) {
            val primaryField = fields[0]
            primaryFieldType = primaryField.type
            val primaryVal = record.values[primaryField.id]
            val formatted = formatFieldValueFast(primaryVal)
            if (formatted.isNotBlank()) {
                primaryText = formatted
                isUntitled = false
            }

            if (fields.size > 1) {
                val secField = fields[1]
                val secVal = record.values[secField.id]
                val secFormatted = formatFieldValueFast(secVal)
                if (secFormatted.isNotBlank()) {
                    secondaryText = secFormatted
                    secondaryFieldName = secField.name
                }
            }
        }

        val icon: ImageVector = when (primaryFieldType) {
            FieldType.TEXT -> Icons.Outlined.TextFields
            FieldType.LONG_TEXT -> Icons.AutoMirrored.Outlined.Notes
            FieldType.INTEGER, FieldType.DECIMAL -> Icons.Outlined.Pin
            FieldType.BOOLEAN -> Icons.Outlined.CheckBox
            FieldType.DATE -> Icons.Outlined.CalendarToday
            FieldType.DATE_TIME -> Icons.Outlined.AccessTime
            FieldType.CHOICE -> Icons.AutoMirrored.Outlined.ListAlt
            null -> Icons.Outlined.Description
        }

        RecordCardDisplayInfo(
            primaryText = primaryText,
            isUntitled = isUntitled,
            secondaryText = secondaryText,
            secondaryFieldName = secondaryFieldName,
            icon = icon
        )
    }

    // Date formatting cached by epoch millis key
    val formattedDate = remember(record.updatedAtEpochMillis) {
        cachedMediumDateFormat.get()?.format(Date(record.updatedAtEpochMillis)) ?: ""
    }

    VaultCard(
        modifier = modifier,
        onClick = { onTap(record.id) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
            verticalAlignment = Alignment.Top
        ) {
            VaultIconBadge(
                icon = displayInfo.icon,
                backgroundColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                iconColor = if (displayInfo.isUntitled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )

            Spacer(modifier = Modifier.width(AppSpacing.md))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayInfo.primaryText,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontStyle = if (displayInfo.isUntitled) FontStyle.Italic else FontStyle.Normal
                    ),
                    color = if (displayInfo.isUntitled) {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (!displayInfo.secondaryText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(AppSpacing.xxs))
                    val annotatedSecondary = remember(displayInfo.secondaryFieldName, displayInfo.secondaryText) {
                        buildAnnotatedString {
                            if (displayInfo.secondaryFieldName != null) {
                                withStyle(
                                    SpanStyle(
                                        color = androidx.compose.ui.graphics.Color.Unspecified,
                                        fontSize = 12.sp
                                    )
                                ) {
                                    append("${displayInfo.secondaryFieldName}: ")
                                }
                            }
                            withStyle(
                                SpanStyle(
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp
                                )
                            ) {
                                append(displayInfo.secondaryText)
                            }
                        }
                    }
                    Text(
                        text = annotatedSecondary,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(AppSpacing.xs))

                VaultBadge(
                    label = formattedDate,
                    icon = Icons.Outlined.Schedule,
                    variant = VaultBadgeVariant.Tonal
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(AppControlSizes.minTouchTarget)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Record options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Edit") },
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onTap(record.id)
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = AppSpacing.xs))
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete(record)
                        }
                    )
                }
            }
        }
    }
}
