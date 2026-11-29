package com.flame26.vaultzero.core.designsystem

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

object VaultZeroColors {
    // 1. Royal Purple
    val RoyalPurpleLight = lightColorScheme(
        primary = Color(0xFF5E2BB8),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFEFE8FC),
        onPrimaryContainer = Color(0xFF250262),
        secondary = Color(0xFF605A6F),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE6E0F8),
        onSecondaryContainer = Color(0xFF1D172A),
        tertiary = Color(0xFF7C5263),
        onTertiary = Color(0xFFFFFFFF),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        surface = Color(0xFFF9F9FC),
        onSurface = Color(0xFF191B21),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF2F2F7),
        surfaceContainer = Color(0xFFEAEAF0),
        surfaceContainerHigh = Color(0xFFE2E2E8),
        surfaceContainerHighest = Color(0xFFDCDCE2),
        onSurfaceVariant = Color(0xFF565863),
        outline = Color(0xFF787985),
        outlineVariant = Color(0xFFD2D3DC),
        inverseSurface = Color(0xFF2E3036),
        inverseOnSurface = Color(0xFFF1F1F5),
        inversePrimary = Color(0xFFA77DFF)
    )

    val RoyalPurpleDark = darkColorScheme(
        primary = Color(0xFFA77DFF),
        onPrimary = Color(0xFF260058),
        primaryContainer = Color(0xFF431D80),
        onPrimaryContainer = Color(0xFFEDDEFF),
        secondary = Color(0xFFCCC2DC),
        onSecondary = Color(0xFF332D41),
        secondaryContainer = Color(0xFF4A4458),
        onSecondaryContainer = Color(0xFFE8DEF8),
        tertiary = Color(0xFFEFB8C8),
        onTertiary = Color(0xFF492532),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        surface = Color(0xFF131318),
        onSurface = Color(0xFFE5E5EB),
        surfaceContainerLowest = Color(0xFF0E0E12),
        surfaceContainerLow = Color(0xFF1A1A22),
        surfaceContainer = Color(0xFF22222C),
        surfaceContainerHigh = Color(0xFF2B2B36),
        surfaceContainerHighest = Color(0xFF353542),
        onSurfaceVariant = Color(0xFFA3A3B2),
        outline = Color(0xFF757585),
        outlineVariant = Color(0xFF383845),
        inverseSurface = Color(0xFFE5E5EB),
        inverseOnSurface = Color(0xFF1E1E24),
        inversePrimary = Color(0xFF642EC3)
    )

    // 2. Ocean Blue
    val OceanBlueLight = lightColorScheme(
        primary = Color(0xFF0B63A4),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE2F0FF),
        onPrimaryContainer = Color(0xFF001D36),
        secondary = Color(0xFF526070),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD5E4F7),
        onSecondaryContainer = Color(0xFF0F1D2B),
        tertiary = Color(0xFF6B5778),
        onTertiary = Color(0xFFFFFFFF),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        surface = Color(0xFFF8FAFC),
        onSurface = Color(0xFF181C20),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF0F3F7),
        surfaceContainer = Color(0xFFE7EBF0),
        surfaceContainerHigh = Color(0xFFDFE4EA),
        surfaceContainerHighest = Color(0xFFD7DCE3),
        onSurfaceVariant = Color(0xFF505763),
        outline = Color(0xFF737A86),
        outlineVariant = Color(0xFFCFD5DF),
        inverseSurface = Color(0xFF2C3036),
        inverseOnSurface = Color(0xFFEFF1F6),
        inversePrimary = Color(0xFF58B0FF)
    )

    val OceanBlueDark = darkColorScheme(
        primary = Color(0xFF58B0FF),
        onPrimary = Color(0xFF003258),
        primaryContainer = Color(0xFF00497D),
        onPrimaryContainer = Color(0xFFD1E4FF),
        secondary = Color(0xFFBBC7DB),
        onSecondary = Color(0xFF253140),
        secondaryContainer = Color(0xFF3B4858),
        onSecondaryContainer = Color(0xFFD7E3F7),
        tertiary = Color(0xFFD6BEE4),
        onTertiary = Color(0xFF3B2948),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        surface = Color(0xFF111418),
        onSurface = Color(0xFFE1E5EB),
        surfaceContainerLowest = Color(0xFF0B0E12),
        surfaceContainerLow = Color(0xFF171B20),
        surfaceContainer = Color(0xFF1E232A),
        surfaceContainerHigh = Color(0xFF272D35),
        surfaceContainerHighest = Color(0xFF313842),
        onSurfaceVariant = Color(0xFF9EABB8),
        outline = Color(0xFF727E8C),
        outlineVariant = Color(0xFF353C47),
        inverseSurface = Color(0xFFE1E5EB),
        inverseOnSurface = Color(0xFF1B2026),
        inversePrimary = Color(0xFF0B63A4)
    )

    // 3. Emerald Green
    val EmeraldGreenLight = lightColorScheme(
        primary = Color(0xFF0F7A53),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE2F8EE),
        onPrimaryContainer = Color(0xFF002113),
        secondary = Color(0xFF4F6355),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD2E8D7),
        onSecondaryContainer = Color(0xFF0D1F14),
        tertiary = Color(0xFF3C6473),
        onTertiary = Color(0xFFFFFFFF),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        surface = Color(0xFFF7FAF8),
        onSurface = Color(0xFF181D1A),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFEEF3F0),
        surfaceContainer = Color(0xFFE5ECE8),
        surfaceContainerHigh = Color(0xFFDDE4E0),
        surfaceContainerHighest = Color(0xFFD4DCD8),
        onSurfaceVariant = Color(0xFF4E5851),
        outline = Color(0xFF717C75),
        outlineVariant = Color(0xFFCDD6D0),
        inverseSurface = Color(0xFF2C322E),
        inverseOnSurface = Color(0xFFEEF3EE),
        inversePrimary = Color(0xFF4FD6A0)
    )

    val EmeraldGreenDark = darkColorScheme(
        primary = Color(0xFF4FD6A0),
        onPrimary = Color(0xFF003823),
        primaryContainer = Color(0xFF005235),
        onPrimaryContainer = Color(0xFF71F5BC),
        secondary = Color(0xFFB5CCBA),
        onSecondary = Color(0xFF213528),
        secondaryContainer = Color(0xFF374B3E),
        onSecondaryContainer = Color(0xFFD1E8D6),
        tertiary = Color(0xFFA4CDDD),
        onTertiary = Color(0xFF063542),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        surface = Color(0xFF111513),
        onSurface = Color(0xFFE1E5E2),
        surfaceContainerLowest = Color(0xFF0C100E),
        surfaceContainerLow = Color(0xFF171D1A),
        surfaceContainer = Color(0xFF1E2521),
        surfaceContainerHigh = Color(0xFF27302B),
        surfaceContainerHighest = Color(0xFF313B35),
        onSurfaceVariant = Color(0xFF9EA9A1),
        outline = Color(0xFF737D76),
        outlineVariant = Color(0xFF353D38),
        inverseSurface = Color(0xFFE1E5E2),
        inverseOnSurface = Color(0xFF1B221E),
        inversePrimary = Color(0xFF0F7A53)
    )

    // 4. Sunset Orange
    val SunsetOrangeLight = lightColorScheme(
        primary = Color(0xFFB33E0B),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFECE5),
        onPrimaryContainer = Color(0xFF3B0F00),
        secondary = Color(0xFF77574B),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFDBCE),
        onSecondaryContainer = Color(0xFF2C160D),
        tertiary = Color(0xFF6B5D2F),
        onTertiary = Color(0xFFFFFFFF),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        surface = Color(0xFFFCFAF9),
        onSurface = Color(0xFF201B18),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF5F1EF),
        surfaceContainer = Color(0xFFEBE6E3),
        surfaceContainerHigh = Color(0xFFE3DDD9),
        surfaceContainerHighest = Color(0xFFDBD5D1),
        onSurfaceVariant = Color(0xFF5B524D),
        outline = Color(0xFF7E746F),
        outlineVariant = Color(0xFFD7CFCA),
        inverseSurface = Color(0xFF342E2B),
        inverseOnSurface = Color(0xFFF7F2EF),
        inversePrimary = Color(0xFFFF956B)
    )

    val SunsetOrangeDark = darkColorScheme(
        primary = Color(0xFFFF956B),
        onPrimary = Color(0xFF551C00),
        primaryContainer = Color(0xFF792900),
        onPrimaryContainer = Color(0xFFFFDBCE),
        secondary = Color(0xFFE7BEAF),
        onSecondary = Color(0xFF442B21),
        secondaryContainer = Color(0xFF5D4035),
        onSecondaryContainer = Color(0xFFFFDBCE),
        tertiary = Color(0xFFD6C68E),
        onTertiary = Color(0xFF3A3005),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        surface = Color(0xFF161311),
        onSurface = Color(0xFFE8E2DF),
        surfaceContainerLowest = Color(0xFF110E0C),
        surfaceContainerLow = Color(0xFF1E1A17),
        surfaceContainer = Color(0xFF26211E),
        surfaceContainerHigh = Color(0xFF312C28),
        surfaceContainerHighest = Color(0xFF3D3732),
        onSurfaceVariant = Color(0xFFAFA29C),
        outline = Color(0xFF837772),
        outlineVariant = Color(0xFF423B36),
        inverseSurface = Color(0xFFE8E2DF),
        inverseOnSurface = Color(0xFF221E1C),
        inversePrimary = Color(0xFFB33E0B)
    )

    // 5. Rose Pink
    val RosePinkLight = lightColorScheme(
        primary = Color(0xFFA52467),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFEBF2),
        onPrimaryContainer = Color(0xFF3E0022),
        secondary = Color(0xFF745663),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFD9E7),
        onSecondaryContainer = Color(0xFF2B1520),
        tertiary = Color(0xFF7B524B),
        onTertiary = Color(0xFFFFFFFF),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        surface = Color(0xFFFCF9FA),
        onSurface = Color(0xFF201B1D),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF5EFF2),
        surfaceContainer = Color(0xFFEBE4E7),
        surfaceContainerHigh = Color(0xFFE3DCE0),
        surfaceContainerHighest = Color(0xFFDBD3D8),
        onSurfaceVariant = Color(0xFF5A5155),
        outline = Color(0xFF7E7378),
        outlineVariant = Color(0xFFD6CED3),
        inverseSurface = Color(0xFF342E31),
        inverseOnSurface = Color(0xFFF7F0F3),
        inversePrimary = Color(0xFFFF7DB7)
    )

    val RosePinkDark = darkColorScheme(
        primary = Color(0xFFFF7DB7),
        onPrimary = Color(0xFF580034),
        primaryContainer = Color(0xFF7D004B),
        onPrimaryContainer = Color(0xFFFFD8E7),
        secondary = Color(0xFFE2BDCC),
        onSecondary = Color(0xFF422935),
        secondaryContainer = Color(0xFF5B3F4C),
        onSecondaryContainer = Color(0xFFFFD9E7),
        tertiary = Color(0xFFEBB8B0),
        onTertiary = Color(0xFF462520),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        surface = Color(0xFF161214),
        onSurface = Color(0xFFE7E1E3),
        surfaceContainerLowest = Color(0xFF110E10),
        surfaceContainerLow = Color(0xFF1E191B),
        surfaceContainer = Color(0xFF262023),
        surfaceContainerHigh = Color(0xFF312A2E),
        surfaceContainerHighest = Color(0xFF3D3439),
        onSurfaceVariant = Color(0xFFAEA1A7),
        outline = Color(0xFF82767C),
        outlineVariant = Color(0xFF42393E),
        inverseSurface = Color(0xFFE7E1E3),
        inverseOnSurface = Color(0xFF221E20),
        inversePrimary = Color(0xFFA52467)
    )

    fun getColorScheme(preset: ThemePreset, dark: Boolean): ColorScheme {
        return when (preset) {
            ThemePreset.ROYAL_PURPLE -> if (dark) RoyalPurpleDark else RoyalPurpleLight
            ThemePreset.OCEAN_BLUE -> if (dark) OceanBlueDark else OceanBlueLight
            ThemePreset.EMERALD_GREEN -> if (dark) EmeraldGreenDark else EmeraldGreenLight
            ThemePreset.SUNSET_ORANGE -> if (dark) SunsetOrangeDark else SunsetOrangeLight
            ThemePreset.ROSE_PINK -> if (dark) RosePinkDark else RosePinkLight
        }
    }
}

val VaultZeroTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        letterSpacing = (-0.25).sp,
        lineHeight = 35.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        letterSpacing = (-0.15).sp,
        lineHeight = 31.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        letterSpacing = 0.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        letterSpacing = 0.1.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        letterSpacing = 0.1.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        letterSpacing = 0.15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        letterSpacing = 0.25.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        letterSpacing = 0.4.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        letterSpacing = 0.1.sp,
        lineHeight = 19.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.5.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.5.sp,
        lineHeight = 14.sp
    )
)

val VaultZeroShapes = androidx.compose.material3.Shapes(
    extraSmall = AppRadius.xs,
    small = AppRadius.sm,
    medium = AppRadius.md,
    large = AppRadius.card,
    extraLarge = AppRadius.sheetTop
)

object VaultButtonDefaults {
    val buttonShape = AppRadius.md
    val filledShape = AppRadius.md
    val outlinedShape = AppRadius.md
    val textShape = AppRadius.sm
    val fabShape = AppRadius.card
}

object VaultTextFieldDefaults {
    val shape = AppRadius.md

    @Composable
    fun colors(
        containerColor: Color? = null,
        unfocusedBorderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        focusedBorderColor: Color = MaterialTheme.colorScheme.primary,
        errorBorderColor: Color = MaterialTheme.colorScheme.error
    ): androidx.compose.material3.TextFieldColors {
        val surface = MaterialTheme.colorScheme.surface
        val isDark = (surface.red * 0.2126f + surface.green * 0.7152f + surface.blue * 0.0722f) < 0.5f
        val resolvedContainerColor = containerColor ?: if (isDark) {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        }

        return androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedContainerColor = resolvedContainerColor,
            unfocusedContainerColor = resolvedContainerColor,
            disabledContainerColor = resolvedContainerColor,
            errorContainerColor = resolvedContainerColor,
            focusedBorderColor = focusedBorderColor,
            unfocusedBorderColor = unfocusedBorderColor,
            errorBorderColor = errorBorderColor,
            focusedLabelColor = MaterialTheme.colorScheme.primary,
            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            cursorColor = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
fun VaultZeroTheme(
    preset: ThemePreset = ThemePreset.ROYAL_PURPLE,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val colorScheme = VaultZeroColors.getColorScheme(preset, isDark)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !isDark
                insetsController.isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = VaultZeroTypography,
        shapes = VaultZeroShapes,
        content = content
    )
}
