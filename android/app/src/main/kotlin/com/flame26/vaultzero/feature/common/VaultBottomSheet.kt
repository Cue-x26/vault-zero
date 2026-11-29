package com.flame26.vaultzero.feature.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.flame26.vaultzero.core.designsystem.AppConstraints
import com.flame26.vaultzero.core.designsystem.AppRadius
import com.flame26.vaultzero.core.designsystem.AppSpacing

/**
 * Standard adaptive modal bottom sheet wrapper for Vault Zero.
 * Mirrors Flutter's VaultBottomSheet: 28dp top radius, constrained max width (560dp),
 * surfaceContainerLow background, and calibrated padding.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    maxWidth: Dp = AppConstraints.maxModalWidth,
    showDragHandle: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = AppRadius.sheetTop,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = if (showDragHandle) {
            { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outlineVariant) }
        } else null
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = maxWidth)
                    .padding(
                        start = AppSpacing.xl,
                        top = 0.dp,
                        end = AppSpacing.xl,
                        bottom = AppSpacing.xl
                    ),
                content = content
            )
        }
    }
}
