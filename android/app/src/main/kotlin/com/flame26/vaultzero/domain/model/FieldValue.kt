package com.flame26.vaultzero.domain.model

import androidx.compose.runtime.Immutable
import java.util.Date

@Immutable
sealed class FieldValue {
    abstract val id: String
    abstract val recordId: String
    abstract val fieldId: String
    abstract val fieldType: FieldType
    abstract val rawValue: Any?

    val value: Any? get() = rawValue

    data class Text(
        override val id: String,
        override val recordId: String,
        override val fieldId: String,
        val textValue: String
    ) : FieldValue() {
        override val fieldType = FieldType.TEXT
        override val rawValue = textValue
    }

    data class LongText(
        override val id: String,
        override val recordId: String,
        override val fieldId: String,
        val textValue: String
    ) : FieldValue() {
        override val fieldType = FieldType.LONG_TEXT
        override val rawValue = textValue
    }

    data class Integer(
        override val id: String,
        override val recordId: String,
        override val fieldId: String,
        val intValue: Long
    ) : FieldValue() {
        override val fieldType = FieldType.INTEGER
        override val rawValue = intValue
    }

    data class Decimal(
        override val id: String,
        override val recordId: String,
        override val fieldId: String,
        val decValue: Double
    ) : FieldValue() {
        init {
            require(decValue.isFinite()) { "Decimal value must be finite." }
        }
        override val fieldType = FieldType.DECIMAL
        override val rawValue = decValue
    }

    data class BooleanVal(
        override val id: String,
        override val recordId: String,
        override val fieldId: String,
        val boolValue: Boolean
    ) : FieldValue() {
        override val fieldType = FieldType.BOOLEAN
        override val rawValue = boolValue
    }

    data class DateVal(
        override val id: String,
        override val recordId: String,
        override val fieldId: String,
        val epochMillis: Long
    ) : FieldValue() {
        constructor(id: String, recordId: String, fieldId: String, date: Date) : this(id, recordId, fieldId, date.time)
        val date: Date get() = Date(epochMillis)
        override val fieldType = FieldType.DATE
        override val rawValue = epochMillis
    }

    data class DateTimeVal(
        override val id: String,
        override val recordId: String,
        override val fieldId: String,
        val epochMillis: Long
    ) : FieldValue() {
        constructor(id: String, recordId: String, fieldId: String, date: Date) : this(id, recordId, fieldId, date.time)
        val date: Date get() = Date(epochMillis)
        override val fieldType = FieldType.DATE_TIME
        override val rawValue = epochMillis
    }

    data class Choice(
        override val id: String,
        override val recordId: String,
        override val fieldId: String,
        val choiceValue: String
    ) : FieldValue() {
        override val fieldType = FieldType.CHOICE
        override val rawValue = choiceValue
    }

    companion object {
        /**
         * Builds a typed [FieldValue] from form/cell input, returning `null` when an optional
         * numeric, date, or choice value is unset or cleared. Throws [IllegalArgumentException]
         * if a required value is missing or a non-blank numeric input is malformed.
         */
        fun fromUserInput(
            valueId: String,
            recordId: String,
            field: FieldDefinition,
            rawValue: Any?
        ): FieldValue? {
            val rawStr = rawValue?.toString()?.trim() ?: ""
            return when (field.type) {
                FieldType.TEXT -> {
                    if (field.isRequired && rawStr.isEmpty()) {
                        throw IllegalArgumentException("Field \"${field.name}\" is required.")
                    }
                    Text(valueId, recordId, field.id, rawStr)
                }
                FieldType.LONG_TEXT -> {
                    if (field.isRequired && rawStr.isEmpty()) {
                        throw IllegalArgumentException("Field \"${field.name}\" is required.")
                    }
                    LongText(valueId, recordId, field.id, rawStr)
                }
                FieldType.BOOLEAN -> BooleanVal(
                    valueId,
                    recordId,
                    field.id,
                    (rawValue as? Boolean) ?: (rawStr.equals("true", ignoreCase = true) || rawStr == "1")
                )
                FieldType.CHOICE -> {
                    if (rawStr.isEmpty()) {
                        if (field.isRequired) {
                            throw IllegalArgumentException("Field \"${field.name}\" is required.")
                        }
                        null
                    } else {
                        Choice(valueId, recordId, field.id, rawStr)
                    }
                }
                FieldType.INTEGER -> {
                    if (rawValue == null || rawStr.isEmpty()) {
                        if (field.isRequired) {
                            throw IllegalArgumentException("Field \"${field.name}\" is required.")
                        }
                        null
                    } else {
                        val parsed = (rawValue as? Long)
                            ?: (rawValue as? Int)?.toLong()
                            ?: rawStr.toLongOrNull()
                            ?: throw IllegalArgumentException("Invalid integer for \"${field.name}\".")
                        Integer(valueId, recordId, field.id, parsed)
                    }
                }
                FieldType.DECIMAL -> {
                    if (rawValue == null || rawStr.isEmpty()) {
                        if (field.isRequired) {
                            throw IllegalArgumentException("Field \"${field.name}\" is required.")
                        }
                        null
                    } else {
                        val parsed = (rawValue as? Double)
                            ?: (rawValue as? Float)?.toDouble()
                            ?: rawStr.toDoubleOrNull()
                        if (parsed == null || !parsed.isFinite()) {
                            throw IllegalArgumentException("Invalid decimal for \"${field.name}\".")
                        }
                        Decimal(valueId, recordId, field.id, parsed)
                    }
                }
                FieldType.DATE -> {
                    val epoch = parseEpochMillis(rawValue, rawStr, field.name)
                    if (epoch == null) {
                        if (field.isRequired) {
                            throw IllegalArgumentException("Field \"${field.name}\" is required.")
                        }
                        null
                    } else {
                        DateVal(valueId, recordId, field.id, epoch)
                    }
                }
                FieldType.DATE_TIME -> {
                    val epoch = parseEpochMillis(rawValue, rawStr, field.name)
                    if (epoch == null) {
                        if (field.isRequired) {
                            throw IllegalArgumentException("Field \"${field.name}\" is required.")
                        }
                        null
                    } else {
                        DateTimeVal(valueId, recordId, field.id, epoch)
                    }
                }
            }
        }

        private fun parseEpochMillis(rawValue: Any?, rawStr: String, fieldName: String): Long? {
            if (rawValue == null || rawStr.isEmpty()) return null
            return when (rawValue) {
                is Long -> rawValue
                is Number -> rawValue.toLong()
                is Date -> rawValue.time
                is String -> rawStr.toLongOrNull()
                    ?: throw IllegalArgumentException("Invalid date value for \"$fieldName\".")
                else -> throw IllegalArgumentException("Invalid date value for \"$fieldName\".")
            }
        }
    }
}

typealias TextFieldValue = FieldValue.Text
typealias LongTextFieldValue = FieldValue.LongText
typealias IntegerFieldValue = FieldValue.Integer
typealias DecimalFieldValue = FieldValue.Decimal
typealias BooleanFieldValue = FieldValue.BooleanVal
typealias DateFieldValue = FieldValue.DateVal
typealias DateTimeFieldValue = FieldValue.DateTimeVal
typealias ChoiceFieldValue = FieldValue.Choice
