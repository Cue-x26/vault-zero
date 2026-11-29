package com.flame26.vaultzero.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.unit.dp

object AppBorders {
    /** Standard subtle border for cards and containers: outlineVariant with alpha 0.35, 1dp width */
    fun subtle(colorScheme: ColorScheme): BorderStroke {
        return BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f))
    }

    /** Focused border for active or selected items: primary color, 2dp width */
    fun focused(colorScheme: ColorScheme): BorderStroke {
        return BorderStroke(2.dp, colorScheme.primary)
    }

    /** Error border: error color, 1.5dp width */
    fun error(colorScheme: ColorScheme): BorderStroke {
        return BorderStroke(1.5.dp, colorScheme.error)
    }
}
