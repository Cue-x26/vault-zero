package com.flame26.vaultzero.feature.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flame26.vaultzero.core.designsystem.AppRadius
import com.flame26.vaultzero.core.designsystem.AppSpacing

enum class VaultBadgeVariant {
    Tonal,
    Error,
    Success,
    Warning,
    Neutral
}

@Composable
fun VaultIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    backgroundColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
    iconColor: Color = MaterialTheme.colorScheme.primary,
    shape: Shape = AppRadius.md,
    border: BorderStroke? = null,
    contentDescription: String? = null
) {
    Box(
        modifier = modifier
            .size(size)
            .background(color = backgroundColor, shape = shape)
            .then(
                if (border != null) Modifier.border(border, shape) else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
            tint = iconColor
        )
    }
}

@Composable
fun VaultIconBadgeSmall(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    backgroundColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
    iconColor: Color = MaterialTheme.colorScheme.primary,
    shape: Shape = AppRadius.sm,
    border: BorderStroke? = null,
    contentDescription: String? = null
) {
    VaultIconBadge(
        icon = icon,
        modifier = modifier,
        size = 32.dp,
        iconSize = 16.dp,
        backgroundColor = backgroundColor,
        iconColor = iconColor,
        shape = shape,
        border = border,
        contentDescription = contentDescription
    )
}

@Composable
fun VaultBadge(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    variant: VaultBadgeVariant = VaultBadgeVariant.Tonal,
    backgroundColor: Color? = null,
    contentColor: Color? = null,
    borderColor: Color? = null
) {
    val (defaultBg, defaultFg, defaultBorder) = when (variant) {
        VaultBadgeVariant.Tonal -> Triple(
            MaterialTheme.colorScheme.surfaceContainer,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        )
        VaultBadgeVariant.Error -> Triple(
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
            MaterialTheme.colorScheme.onErrorContainer,
            MaterialTheme.colorScheme.error.copy(alpha = 0.3f)
        )
        VaultBadgeVariant.Success -> Triple(
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
            MaterialTheme.colorScheme.onSecondaryContainer,
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)
        )
        VaultBadgeVariant.Warning -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
            MaterialTheme.colorScheme.onTertiaryContainer,
            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.3f)
        )
        VaultBadgeVariant.Neutral -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
        )
    }

    val resolvedBg = backgroundColor ?: defaultBg
    val resolvedFg = contentColor ?: defaultFg
    val resolvedBorder = borderColor ?: defaultBorder

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 24.dp)
            .background(color = resolvedBg, shape = AppRadius.sm)
            .border(width = 0.5.dp, color = resolvedBorder, shape = AppRadius.sm)
            .padding(horizontal = AppSpacing.sm, vertical = AppSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = resolvedFg
            )
            Spacer(modifier = Modifier.width(AppSpacing.xs))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = if (variant == VaultBadgeVariant.Error) FontWeight.Bold else FontWeight.Medium
            ),
            color = resolvedFg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun VaultBadgeRequired(
    modifier: Modifier = Modifier,
    label: String = "Required"
) {
    VaultBadge(
        label = label,
        modifier = modifier,
        variant = VaultBadgeVariant.Error
    )
}
