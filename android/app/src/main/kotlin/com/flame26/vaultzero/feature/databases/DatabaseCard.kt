package com.flame26.vaultzero.feature.databases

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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Schema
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.flame26.vaultzero.core.designsystem.AppSpacing
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.feature.common.VaultBadge
import com.flame26.vaultzero.feature.common.VaultBadgeVariant
import com.flame26.vaultzero.feature.common.VaultCard
import com.flame26.vaultzero.feature.common.VaultIconBadge
import java.text.DateFormat

@Composable
fun DatabaseCard(
    database: DatabaseDefinition,
    onTap: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onManageFields: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val fieldCount = database.fields.size
    val fieldLabel = if (fieldCount == 0) "No fields" else "$fieldCount ${if (fieldCount == 1) "field" else "fields"}"
    val formattedDate = DateFormat.getDateInstance(DateFormat.MEDIUM).format(database.updatedAt)

    VaultCard(
        modifier = modifier,
        onClick = onTap
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
            verticalAlignment = Alignment.Top
        ) {
            VaultIconBadge(icon = Icons.Default.Storage)

            Spacer(modifier = Modifier.width(AppSpacing.md))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = database.name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (database.description.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(AppSpacing.xxs))
                    Text(
                        text = database.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(AppSpacing.xs))

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VaultBadge(
                        label = fieldLabel,
                        icon = Icons.Outlined.Schema,
                        variant = if (fieldCount == 0) VaultBadgeVariant.Warning else VaultBadgeVariant.Tonal
                    )

                    Spacer(modifier = Modifier.width(AppSpacing.xs))

                    VaultBadge(
                        label = formattedDate,
                        icon = Icons.Outlined.Schedule,
                        variant = VaultBadgeVariant.Tonal
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(com.flame26.vaultzero.core.designsystem.AppControlSizes.minTouchTarget)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Options for ${database.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Manage Fields") },
                        leadingIcon = {
                            Icon(Icons.Outlined.Schema, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onManageFields()
                        }
                    )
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
                    HorizontalDivider(modifier = Modifier.padding(vertical = AppSpacing.xs))
                    DropdownMenuItem(
                        text = {
                            Text(
                                "Delete",
                                color = MaterialTheme.colorScheme.error
                            )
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
