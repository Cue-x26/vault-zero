package com.flame26.vaultzero.domain.model

import androidx.compose.runtime.Immutable

enum class FieldType(val serializedName: String) {
    TEXT("text"),
    LONG_TEXT("longText"),
    INTEGER("integer"),
    DECIMAL("decimal"),
    BOOLEAN("boolean"),
    DATE("date"),
    DATE_TIME("dateTime"),
    CHOICE("choice");

    companion object {
        val Text = TEXT
        val LongText = LONG_TEXT
        val Integer = INTEGER
        val Decimal = DECIMAL
        val Boolean = BOOLEAN
        val Date = DATE
        val DateTime = DATE_TIME
        val Choice = CHOICE

        fun fromSerializedName(name: String?): FieldType {
            return entries.firstOrNull { it.serializedName.equals(name, ignoreCase = true) }
                ?: throw IllegalArgumentException("Unknown field type: $name")
        }

        fun fromSerializedNameOrNull(name: String?): FieldType? {
            return entries.firstOrNull { it.serializedName.equals(name, ignoreCase = true) }
        }
    }
}

@Immutable
sealed interface FieldConfig

@Immutable
data class ChoiceConfig(val options: List<String>) : FieldConfig
