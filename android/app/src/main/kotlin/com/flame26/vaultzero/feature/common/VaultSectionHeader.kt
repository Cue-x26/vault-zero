package com.flame26.vaultzero.feature.common

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flame26.vaultzero.core.designsystem.AppSpacing

/**
 * Standard section header with uppercase tracked typography and consistent margins.
 * Matches Flutter's VaultSectionHeader.
 */
@Composable
fun VaultSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(
        start = AppSpacing.xs,
        top = AppSpacing.md,
        end = AppSpacing.xs,
        bottom = AppSpacing.sm
    ),
    color: Color = MaterialTheme.colorScheme.primary,
    count: Int? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(padding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.0.sp
            ),
            color = color,
            modifier = Modifier.weight(1f)
        )
        if (count != null) {
            VaultBadge(label = "$count")
        } else if (trailing != null) {
            trailing()
        }
    }
}
