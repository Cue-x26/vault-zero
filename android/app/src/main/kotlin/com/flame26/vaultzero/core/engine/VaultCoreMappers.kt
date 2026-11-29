package com.flame26.vaultzero.core.engine

import com.flame26.vaultzero.domain.model.BackupSummary
import com.flame26.vaultzero.domain.model.ChoiceConfig
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.domain.model.FieldValue
import com.flame26.vaultzero.domain.model.Record
import com.flame26.vaultzero.domain.model.RecordCursor
import com.flame26.vaultzero.domain.model.RecordPage
import uniffi.vault_core.CoreBackupSummary
import uniffi.vault_core.CoreDatabaseDefinition
import uniffi.vault_core.CoreFieldDefinition
import uniffi.vault_core.CoreFieldType
import uniffi.vault_core.CoreFieldValue
import uniffi.vault_core.CoreRecord
import uniffi.vault_core.CoreRecordCursor
import uniffi.vault_core.CoreRecordPage
import uniffi.vault_core.CoreRecordValueEntry

fun FieldType.toCoreFieldType(): CoreFieldType = when (this) {
    FieldType.TEXT -> CoreFieldType.TEXT
    FieldType.LONG_TEXT -> CoreFieldType.LONG_TEXT
    FieldType.INTEGER -> CoreFieldType.INTEGER
    FieldType.DECIMAL -> CoreFieldType.DECIMAL
    FieldType.BOOLEAN -> CoreFieldType.BOOLEAN
    FieldType.DATE -> CoreFieldType.DATE
    FieldType.DATE_TIME -> CoreFieldType.DATE_TIME
    FieldType.CHOICE -> CoreFieldType.CHOICE
}

fun CoreFieldType.toDomainFieldType(): FieldType = when (this) {
    CoreFieldType.TEXT -> FieldType.TEXT
    CoreFieldType.LONG_TEXT -> FieldType.LONG_TEXT
    CoreFieldType.INTEGER -> FieldType.INTEGER
    CoreFieldType.DECIMAL -> FieldType.DECIMAL
    CoreFieldType.BOOLEAN -> FieldType.BOOLEAN
    CoreFieldType.DATE -> FieldType.DATE
    CoreFieldType.DATE_TIME -> FieldType.DATE_TIME
    CoreFieldType.CHOICE -> FieldType.CHOICE
}

fun FieldDefinition.toCoreFieldDefinition(): CoreFieldDefinition {
    val choiceOptions = (configuration as? ChoiceConfig)?.options ?: emptyList()
    return CoreFieldDefinition(
        id = id,
        databaseId = databaseId,
        name = name,
        fieldType = type.toCoreFieldType(),
        position = position.toUInt(),
        isRequired = isRequired,
        choiceOptions = choiceOptions,
        createdAtEpochMillis = createdAtEpochMillis,
        updatedAtEpochMillis = updatedAtEpochMillis
    )
}

fun CoreFieldDefinition.toDomainFieldDefinition(): FieldDefinition {
    val config = if (choiceOptions.isNotEmpty()) ChoiceConfig(choiceOptions) else null
    return FieldDefinition(
        id = id,
        databaseId = databaseId,
        name = name,
        type = fieldType.toDomainFieldType(),
        position = position.toInt(),
        isRequired = isRequired,
        configuration = config,
        createdAtEpochMillis = createdAtEpochMillis,
        updatedAtEpochMillis = updatedAtEpochMillis
    )
}

fun DatabaseDefinition.toCoreDatabaseDefinition(): CoreDatabaseDefinition = CoreDatabaseDefinition(
    id = id,
    name = name,
    description = description,
    fields = fields.map { it.toCoreFieldDefinition() },
    createdAtEpochMillis = createdAtEpochMillis,
    updatedAtEpochMillis = updatedAtEpochMillis
)

fun CoreDatabaseDefinition.toDomainDatabaseDefinition(): DatabaseDefinition = DatabaseDefinition(
    id = id,
    name = name,
    description = description,
    fields = fields.map { it.toDomainFieldDefinition() },
    createdAtEpochMillis = createdAtEpochMillis,
    updatedAtEpochMillis = updatedAtEpochMillis
)

fun FieldValue.toCoreFieldValue(): CoreFieldValue = when (this) {
    is FieldValue.Text -> CoreFieldValue.Text(textValue)
    is FieldValue.LongText -> CoreFieldValue.LongText(textValue)
    is FieldValue.Integer -> CoreFieldValue.Integer(intValue)
    is FieldValue.Decimal -> CoreFieldValue.Decimal(decValue)
    is FieldValue.BooleanVal -> CoreFieldValue.Boolean(boolValue)
    is FieldValue.DateVal -> CoreFieldValue.Date(epochMillis)
    is FieldValue.DateTimeVal -> CoreFieldValue.DateTime(epochMillis)
    is FieldValue.Choice -> CoreFieldValue.Choice(choiceValue)
}

fun CoreFieldValue.toDomainFieldValue(
    id: String,
    recordId: String,
    fieldId: String
): FieldValue = when (this) {
    is CoreFieldValue.Text -> FieldValue.Text(id, recordId, fieldId, textValue)
    is CoreFieldValue.LongText -> FieldValue.LongText(id, recordId, fieldId, textValue)
    is CoreFieldValue.Integer -> FieldValue.Integer(id, recordId, fieldId, intValue)
    is CoreFieldValue.Decimal -> FieldValue.Decimal(id, recordId, fieldId, decValue)
    is CoreFieldValue.Boolean -> FieldValue.BooleanVal(id, recordId, fieldId, boolValue)
    is CoreFieldValue.Date -> FieldValue.DateVal(id, recordId, fieldId, epochMillis)
    is CoreFieldValue.DateTime -> FieldValue.DateTimeVal(id, recordId, fieldId, epochMillis)
    is CoreFieldValue.Choice -> FieldValue.Choice(id, recordId, fieldId, choiceValue)
}

fun Record.toCoreRecord(): CoreRecord = CoreRecord(
    id = id,
    databaseId = databaseId,
    values = values.map { (fieldId, fVal) ->
        CoreRecordValueEntry(
            fieldId = fieldId,
            value = fVal.toCoreFieldValue()
        )
    },
    createdAtEpochMillis = createdAtEpochMillis,
    updatedAtEpochMillis = updatedAtEpochMillis
)

fun CoreRecord.toDomainRecord(): Record {
    val map = values.associate { entry ->
        val valueId = "${id}_${entry.fieldId}"
        entry.fieldId to entry.value.toDomainFieldValue(valueId, id, entry.fieldId)
    }
    return Record(
        id = id,
        databaseId = databaseId,
        values = map,
        createdAtEpochMillis = createdAtEpochMillis,
        updatedAtEpochMillis = updatedAtEpochMillis
    )
}

fun RecordCursor.toCoreRecordCursor(): CoreRecordCursor = CoreRecordCursor(
    createdAtEpochMillis = createdAtEpochMillis,
    id = id
)

fun CoreRecordCursor.toDomainCursor(): RecordCursor = RecordCursor(
    createdAtEpochMillis = createdAtEpochMillis,
    id = id
)

fun CoreRecordPage.toDomainPage(): RecordPage = RecordPage(
    records = records.map { it.toDomainRecord() },
    nextCursor = nextCursor?.toDomainCursor(),
    hasMore = hasMore
)

fun CoreBackupSummary.toDomainBackupSummary(): BackupSummary = BackupSummary(
    backupFormatVersion = backupFormatVersion.toInt(),
    appVersion = appVersion,
    exportDate = exportDate,
    databaseCount = databaseCount.toInt(),
    fieldCount = fieldCount.toInt(),
    recordCount = recordCount.toInt()
)
