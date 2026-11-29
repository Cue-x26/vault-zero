package com.flame26.vaultzero.core.designsystem

import androidx.compose.ui.graphics.Color

enum class ThemePreset(
    val label: String,
    val description: String,
    val seedColor: Color
) {
    ROYAL_PURPLE(
        label = "Royal Purple",
        description = "The original Vault Zero look",
        seedColor = Color(0xFF6F35D3)
    ),
    OCEAN_BLUE(
        label = "Ocean Blue",
        description = "Cool, clear, and focused",
        seedColor = Color(0xFF1769AA)
    ),
    EMERALD_GREEN(
        label = "Emerald Green",
        description = "Calm, natural, and balanced",
        seedColor = Color(0xFF16835B)
    ),
    SUNSET_ORANGE(
        label = "Sunset Orange",
        description = "Warm, energetic, and bold",
        seedColor = Color(0xFFD85B24)
    ),
    ROSE_PINK(
        label = "Rose Pink",
        description = "Soft, expressive, and vivid",
        seedColor = Color(0xFFC13D75)
    );

    companion object {
        fun fromSerializedName(name: String?): ThemePreset {
            return when (name?.lowercase()) {
                "royalpurple", "royal_purple" -> ROYAL_PURPLE
                "oceanblue", "ocean_blue" -> OCEAN_BLUE
                "emeraldgreen", "emerald_green" -> EMERALD_GREEN
                "sunsetorange", "sunset_orange" -> SUNSET_ORANGE
                "rosepink", "rose_pink" -> ROSE_PINK
                else -> ROYAL_PURPLE
            }
        }
    }

    val serializedName: String
        get() = when (this) {
            ROYAL_PURPLE -> "royalPurple"
            OCEAN_BLUE -> "oceanBlue"
            EMERALD_GREEN -> "emeraldGreen"
            SUNSET_ORANGE -> "sunsetOrange"
            ROSE_PINK -> "rosePink"
        }
}

enum class AppThemeMode(val label: String, val serializedName: String) {
    SYSTEM("System", "system"),
    LIGHT("Light", "light"),
    DARK("Dark", "dark");

    companion object {
        fun fromSerializedName(name: String?): AppThemeMode {
            return when (name?.lowercase()) {
                "dark" -> DARK
                "light" -> LIGHT
                else -> SYSTEM
            }
        }
    }
}
