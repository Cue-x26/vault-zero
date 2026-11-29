package com.flame26.vaultzero.feature.fields

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Pin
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
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.flame26.vaultzero.core.designsystem.AppControlSizes
import com.flame26.vaultzero.core.designsystem.AppSpacing
import com.flame26.vaultzero.domain.model.ChoiceConfig
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.feature.common.VaultBadgeRequired
import com.flame26.vaultzero.feature.common.VaultCard
import com.flame26.vaultzero.feature.common.VaultIconBadge

@Composable
fun FieldCard(
    field: FieldDefinition,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    isDragging: Boolean = false,
    dragHandleModifier: Modifier = Modifier,
    cardDragModifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val icon: ImageVector = when (field.type) {
        FieldType.TEXT -> Icons.Outlined.TextFields
        FieldType.LONG_TEXT -> Icons.AutoMirrored.Outlined.Notes
        FieldType.INTEGER, FieldType.DECIMAL -> Icons.Outlined.Pin
        FieldType.BOOLEAN -> Icons.Outlined.CheckBox
        FieldType.DATE -> Icons.Outlined.CalendarToday
        FieldType.DATE_TIME -> Icons.Outlined.AccessTime
        FieldType.CHOICE -> Icons.AutoMirrored.Outlined.ListAlt
    }

    val typeLabel = when (field.type) {
        FieldType.TEXT -> "Text"
        FieldType.LONG_TEXT -> "Long Text"
        FieldType.INTEGER -> "Integer"
        FieldType.DECIMAL -> "Decimal"
        FieldType.BOOLEAN -> "Boolean (Yes/No)"
        FieldType.DATE -> "Date"
        FieldType.DATE_TIME -> "Date & Time"
        FieldType.CHOICE -> "Choice"
    }

    val (badgeBgColor, badgeIconColor) = when (field.type) {
        FieldType.TEXT, FieldType.LONG_TEXT ->
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f) to MaterialTheme.colorScheme.onPrimaryContainer
        FieldType.INTEGER, FieldType.DECIMAL ->
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f) to MaterialTheme.colorScheme.onTertiaryContainer
        FieldType.BOOLEAN ->
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f) to MaterialTheme.colorScheme.onSecondaryContainer
        FieldType.DATE, FieldType.DATE_TIME ->
            MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.primary
        FieldType.CHOICE ->
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) to MaterialTheme.colorScheme.primary
    }

    val cardBorder = if (isDragging) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.8f))
    } else null

    val cardContainerColor = if (isDragging) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else null

    VaultCard(
        modifier = modifier.then(cardDragModifier),
        onClick = if (isDragging) null else onEdit,
        containerColor = cardContainerColor,
        border = cardBorder
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VaultIconBadge(
                icon = icon,
                backgroundColor = badgeBgColor,
                iconColor = badgeIconColor
            )

            Spacer(modifier = Modifier.width(AppSpacing.md))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = field.name,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    if (field.isRequired) {
                        Spacer(modifier = Modifier.width(AppSpacing.xs))
                        VaultBadgeRequired()
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                val choiceSubtitle = if (field.type == FieldType.CHOICE && field.configuration is ChoiceConfig) {
                    val count = (field.configuration as ChoiceConfig).options.size
                    " • $count ${if (count == 1) "option" else "options"}"
                } else ""

                Text(
                    text = "$typeLabel$choiceSubtitle",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Drag handle reorder control (accessible min 48dp touch target)
            Box(
                modifier = Modifier
                    .size(AppControlSizes.minTouchTarget)
                    .semantics {
                        contentDescription = "Reorder ${field.name}"
                        customActions = listOfNotNull(
                            if (onMoveUp != null) CustomAccessibilityAction("Move up") {
                                onMoveUp()
                                true
                            } else null,
                            if (onMoveDown != null) CustomAccessibilityAction("Move down") {
                                onMoveDown()
                                true
                            } else null
                        )
                    }
                    .then(dragHandleModifier),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.DragHandle,
                    contentDescription = null,
                    tint = if (isDragging) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(AppControlSizes.minTouchTarget)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Field options for ${field.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Edit") },
                        leadingIcon = {
                            Icon(Icons.Outlined.Edit, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        }
                    )
                    if (onMoveUp != null) {
                        DropdownMenuItem(
                            text = { Text("Move up") },
                            leadingIcon = {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onMoveUp()
                            }
                        )
                    }
                    if (onMoveDown != null) {
                        DropdownMenuItem(
                            text = { Text("Move down") },
                            leadingIcon = {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onMoveDown()
                            }
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = {
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}
