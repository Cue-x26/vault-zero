package com.flame26.vaultzero.domain.model

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class BackupSummary(
    val backupFormatVersion: Int,
    val appVersion: String,
    val exportDate: String,
    val databaseCount: Int,
    val fieldCount: Int,
    val recordCount: Int
)

data class VaultBackup(
    val backupFormatVersion: Int = currentFormatVersion,
    val appVersion: String = "1.1.0",
    val exportDate: String,
    val databases: List<DatabaseDefinition>,
    val fields: List<FieldDefinition>,
    val records: List<Record>
) {
    companion object {
        const val currentFormatVersion = 1

        private fun getIsoDateFormat(): SimpleDateFormat {
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
            format.timeZone = TimeZone.getTimeZone("UTC")
            return format
        }

        fun fromJson(jsonString: String): VaultBackup {
            val root = try {
                JSONObject(jsonString)
            } catch (e: Exception) {
                throw IllegalArgumentException("Invalid backup file: Not valid JSON.", e)
            }

            if (!root.has("backupFormatVersion")) {
                throw IllegalArgumentException("Missing or invalid backupFormatVersion in backup file.")
            }
            val version = root.getInt("backupFormatVersion")
            if (version < 1 || version > currentFormatVersion) {
                throw IllegalArgumentException("Unsupported backup version: $version. Please update your app.")
            }

            if (!root.has("exportDate") || root.isNull("exportDate")) {
                throw IllegalArgumentException("Missing or invalid exportDate in backup file.")
            }
            val exportDate = root.getString("exportDate").trim()
            if (exportDate.isBlank()) {
                throw IllegalArgumentException("Missing or invalid exportDate in backup file.")
            }
            parseRequiredTimestamp(exportDate, "exportDate")
            val appVersion = root.optString("appVersion", "Unknown")

            if (!root.has("databases") || !root.has("fields") || !root.has("records")) {
                throw IllegalArgumentException("Backup file is missing required structures.")
            }

            val dbsArray = root.getJSONArray("databases")
            val fieldsArray = root.getJSONArray("fields")
            val recordsArray = root.getJSONArray("records")

            val databases = mutableListOf<DatabaseDefinition>()
            val dbIds = mutableSetOf<String>()

            for (i in 0 until dbsArray.length()) {
                val dbObj = dbsArray.getJSONObject(i)
                val id = dbObj.getString("id")
                if (id.isBlank()) {
                    throw IllegalArgumentException("Database ID cannot be blank in backup.")
                }
                if (!dbIds.add(id)) {
                    throw IllegalArgumentException("Duplicate database ID in backup: $id")
                }
                val name = dbObj.getString("name")
                if (name.isBlank()) {
                    throw IllegalArgumentException("Database name cannot be blank in backup.")
                }
                val description = dbObj.optString("description", "")
                val createdAt = parseRequiredTimestamp(dbObj.opt("createdAt"), "database $id createdAt")
                val updatedAt = parseRequiredTimestamp(dbObj.opt("updatedAt"), "database $id updatedAt")

                databases.add(
                    DatabaseDefinition(
                        id = id,
                        name = name,
                        description = description,
                        createdAtEpochMillis = createdAt,
                        updatedAtEpochMillis = updatedAt
                    )
                )
            }

            val fields = mutableListOf<FieldDefinition>()
            val fieldMap = mutableMapOf<String, FieldDefinition>()

            for (i in 0 until fieldsArray.length()) {
                val fObj = fieldsArray.getJSONObject(i)
                val id = fObj.getString("id")
                if (id.isBlank()) {
                    throw IllegalArgumentException("Field ID cannot be blank in backup.")
                }
                if (fieldMap.containsKey(id)) {
                    throw IllegalArgumentException("Duplicate field ID in backup: $id")
                }
                val dbId = fObj.getString("databaseId")
                if (dbId.isBlank()) {
                    throw IllegalArgumentException("Field databaseId cannot be blank in backup.")
                }
                val name = fObj.getString("name")
                if (name.isBlank()) {
                    throw IllegalArgumentException("Field name cannot be blank in backup.")
                }
                val type = FieldType.fromSerializedName(fObj.getString("type"))
                val position = fObj.getInt("position")
                val isRequired = fObj.optBoolean("isRequired", false)

                var config: FieldConfig? = null
                if (fObj.has("configuration") && !fObj.isNull("configuration")) {
                    val cfgObj = fObj.getJSONObject("configuration")
                    if (cfgObj.optString("type") == "choice" && cfgObj.has("options")) {
                        val optsArray = cfgObj.getJSONArray("options")
                        val opts = (0 until optsArray.length()).map { optsArray.getString(it) }
                        config = ChoiceConfig(opts)
                    }
                }

                val createdAt = parseRequiredTimestamp(fObj.opt("createdAt"), "field $id createdAt")
                val updatedAt = parseRequiredTimestamp(fObj.opt("updatedAt"), "field $id updatedAt")

                val field = FieldDefinition(
                    id = id,
                    databaseId = dbId,
                    name = name,
                    type = type,
                    position = position,
                    isRequired = isRequired,
                    configuration = config,
                    createdAtEpochMillis = createdAt,
                    updatedAtEpochMillis = updatedAt
                )
                fieldMap[id] = field
                fields.add(field)
            }

            val records = mutableListOf<Record>()
            val recordIds = mutableSetOf<String>()
            val valueIds = mutableSetOf<String>()

            for (i in 0 until recordsArray.length()) {
                val rObj = recordsArray.getJSONObject(i)
                val id = rObj.getString("id")
                if (id.isBlank()) {
                    throw IllegalArgumentException("Record ID cannot be blank in backup.")
                }
                if (!recordIds.add(id)) {
                    throw IllegalArgumentException("Duplicate record ID in backup: $id")
                }
                val dbId = rObj.getString("databaseId")
                if (dbId.isBlank()) {
                    throw IllegalArgumentException("Record databaseId cannot be blank in backup.")
                }
                val createdAt = parseRequiredTimestamp(rObj.opt("createdAt"), "record $id createdAt")
                val updatedAt = parseRequiredTimestamp(rObj.opt("updatedAt"), "record $id updatedAt")

                val valuesMap = mutableMapOf<String, FieldValue>()
                val referencedValueFields = mutableListOf<Triple<String, String, FieldType>>()
                if (rObj.has("values")) {
                    val vObj = rObj.getJSONObject("values")
                    val keys = vObj.keys()
                    while (keys.hasNext()) {
                        val fieldId = keys.next()
                        val valObj = vObj.getJSONObject(fieldId)
                        val valId = valObj.getString("id")
                        val valRecordId = valObj.getString("recordId")
                        val valFieldId = valObj.getString("fieldId")
                        if (valId.isBlank()) {
                            throw IllegalArgumentException("Value ID cannot be blank in backup.")
                        }
                        if (valRecordId.isBlank()) {
                            throw IllegalArgumentException("Value recordId cannot be blank in backup.")
                        }
                        if (valFieldId.isBlank()) {
                            throw IllegalArgumentException("Value fieldId cannot be blank in backup.")
                        }
                        if (fieldId != valFieldId) {
                            throw IllegalArgumentException("Invalid backup: JSON map key '$fieldId' does not match inner fieldId '$valFieldId'")
                        }
                        if (!valueIds.add(valId)) {
                            throw IllegalArgumentException("Duplicate value ID in backup: $valId")
                        }
                        val valType = FieldType.fromSerializedName(valObj.getString("type"))
                        referencedValueFields.add(Triple(valRecordId, valFieldId, valType))

                        val rawVal = valObj.opt("value")
                        if (rawVal == null || rawVal === JSONObject.NULL) {
                            continue
                        }
                        val fVal: FieldValue = when (valType) {
                            FieldType.TEXT -> FieldValue.Text(valId, valRecordId, valFieldId, valObj.optString("value", ""))
                            FieldType.LONG_TEXT -> FieldValue.LongText(valId, valRecordId, valFieldId, valObj.optString("value", ""))
                            FieldType.INTEGER -> {
                                val intVal = parseStrictInteger(rawVal, fieldId)
                                FieldValue.Integer(valId, valRecordId, valFieldId, intVal)
                            }
                            FieldType.DECIMAL -> {
                                val decVal = parseStrictDecimal(rawVal, fieldId)
                                FieldValue.Decimal(valId, valRecordId, valFieldId, decVal)
                            }
                            FieldType.BOOLEAN -> {
                                val boolVal = rawVal as? Boolean
                                    ?: throw IllegalArgumentException("Invalid boolean value for field $fieldId in backup.")
                                FieldValue.BooleanVal(valId, valRecordId, valFieldId, boolVal)
                            }
                            FieldType.DATE -> FieldValue.DateVal(valId, valRecordId, valFieldId, parseRequiredTimestamp(rawVal, "field $fieldId"))
                            FieldType.DATE_TIME -> FieldValue.DateTimeVal(valId, valRecordId, valFieldId, parseRequiredTimestamp(rawVal, "field $fieldId"))
                            FieldType.CHOICE -> FieldValue.Choice(valId, valRecordId, valFieldId, valObj.optString("value", ""))
                        }
                        valuesMap[fieldId] = fVal
                    }
                }

                for ((valRecordId, valFieldId, valType) in referencedValueFields) {
                    val fieldDef = fieldMap[valFieldId]
                        ?: throw IllegalArgumentException("Invalid backup: A record value references a missing field.")
                    if (fieldDef.databaseId != dbId) {
                        throw IllegalArgumentException("Invalid backup: Record $id in database $dbId references field ${fieldDef.id} belonging to database ${fieldDef.databaseId}.")
                    }
                    if (valRecordId != id) {
                        throw IllegalArgumentException("Invalid backup: A record value has mismatched recordId.")
                    }
                    if (valType != fieldDef.type) {
                        throw IllegalArgumentException("Invalid backup: Value type ${valType.serializedName} does not match field type ${fieldDef.type.serializedName} for field ${fieldDef.name}.")
                    }
                }

                records.add(
                    Record(
                        id = id,
                        databaseId = dbId,
                        values = valuesMap,
                        createdAtEpochMillis = createdAt,
                        updatedAtEpochMillis = updatedAt
                    )
                )
            }

            // In-memory Foreign Key and Integrity Validation
            for (field in fields) {
                if (!dbIds.contains(field.databaseId)) {
                    throw IllegalArgumentException("Invalid backup: Field ${field.name} references missing database.")
                }
            }

            for (record in records) {
                if (!dbIds.contains(record.databaseId)) {
                    throw IllegalArgumentException("Invalid backup: A record references a missing database.")
                }
                for (value in record.values.values) {
                    val fieldDef = fieldMap[value.fieldId]
                        ?: throw IllegalArgumentException("Invalid backup: A record value references a missing field.")
                    if (fieldDef.databaseId != record.databaseId) {
                        throw IllegalArgumentException("Invalid backup: Record ${record.id} in database ${record.databaseId} references field ${fieldDef.id} belonging to database ${fieldDef.databaseId}.")
                    }
                    if (value.recordId != record.id) {
                        throw IllegalArgumentException("Invalid backup: A record value has mismatched recordId.")
                    }
                    if (value.fieldType != fieldDef.type) {
                        throw IllegalArgumentException("Invalid backup: Value type ${value.fieldType.serializedName} does not match field type ${fieldDef.type.serializedName} for field ${fieldDef.name}.")
                    }
                }
            }

            return VaultBackup(
                backupFormatVersion = version,
                appVersion = appVersion,
                exportDate = exportDate,
                databases = databases,
                fields = fields,
                records = records
            )
        }

        private fun parseRequiredTimestamp(raw: Any?, label: String): Long {
            if (raw is Number) {
                return raw.toLong()
            }
            val dateStr = (raw as? String)?.trim()
            if (dateStr.isNullOrEmpty()) {
                throw IllegalArgumentException("Missing or invalid timestamp for $label in backup.")
            }
            dateStr.toLongOrNull()?.let { return it }

            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd"
            )
            for (pattern in patterns) {
                try {
                    val fmt = SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                        isLenient = false
                    }
                    fmt.parse(dateStr)?.time?.let { return it }
                } catch (_: Exception) {}
            }
            throw IllegalArgumentException("Invalid timestamp format for $label: '$dateStr'")
        }

        private fun parseStrictInteger(raw: Any?, fieldId: String): Long {
            return when (raw) {
                is Int -> raw.toLong()
                is Long -> raw
                is Number -> {
                    val d = raw.toDouble()
                    if (d.isFinite() && d % 1.0 == 0.0 && d >= Long.MIN_VALUE.toDouble() && d <= Long.MAX_VALUE.toDouble()) {
                        d.toLong()
                    } else {
                        throw IllegalArgumentException("Invalid integer value for field $fieldId in backup.")
                    }
                }
                else -> throw IllegalArgumentException("Invalid integer value for field $fieldId in backup.")
            }
        }

        private fun parseStrictDecimal(raw: Any?, fieldId: String): Double {
            val d = (raw as? Number)?.toDouble()
                ?: throw IllegalArgumentException("Invalid decimal value for field $fieldId in backup.")
            if (!d.isFinite()) {
                throw IllegalArgumentException("Non-finite decimal value for field $fieldId in backup.")
            }
            return d
        }

        private fun formatEpochToIso(epochMillis: Long): String {
            return getIsoDateFormat().format(Date(epochMillis))
        }
    }

    fun toJson(): String {
        val root = JSONObject()
        root.put("backupFormatVersion", backupFormatVersion)
        root.put("appVersion", appVersion)
        root.put("exportDate", exportDate)

        val dbsArray = JSONArray()
        for (db in databases) {
            val dbObj = JSONObject()
            dbObj.put("id", db.id)
            dbObj.put("name", db.name)
            dbObj.put("description", db.description)
            dbObj.put("createdAt", formatEpochToIso(db.createdAtEpochMillis))
            dbObj.put("updatedAt", formatEpochToIso(db.updatedAtEpochMillis))
            dbsArray.put(dbObj)
        }
        root.put("databases", dbsArray)

        val fieldsArray = JSONArray()
        for (field in fields) {
            val fObj = JSONObject()
            fObj.put("id", field.id)
            fObj.put("databaseId", field.databaseId)
            fObj.put("name", field.name)
            fObj.put("type", field.type.serializedName)
            fObj.put("position", field.position)
            fObj.put("isRequired", field.isRequired)
            if (field.configuration is ChoiceConfig) {
                val cfgObj = JSONObject()
                cfgObj.put("type", "choice")
                cfgObj.put("options", JSONArray(field.configuration.options))
                fObj.put("configuration", cfgObj)
            }
            fObj.put("createdAt", formatEpochToIso(field.createdAtEpochMillis))
            fObj.put("updatedAt", formatEpochToIso(field.updatedAtEpochMillis))
            fieldsArray.put(fObj)
        }
        root.put("fields", fieldsArray)

        val recordsArray = JSONArray()
        for (record in records) {
            val rObj = JSONObject()
            rObj.put("id", record.id)
            rObj.put("databaseId", record.databaseId)
            rObj.put("createdAt", formatEpochToIso(record.createdAtEpochMillis))
            rObj.put("updatedAt", formatEpochToIso(record.updatedAtEpochMillis))

            val vObj = JSONObject()
            for ((fieldId, fVal) in record.values) {
                val valObj = JSONObject()
                valObj.put("id", fVal.id)
                valObj.put("recordId", fVal.recordId)
                valObj.put("fieldId", fVal.fieldId)
                valObj.put("type", fVal.fieldType.serializedName)

                when (fVal) {
                    is FieldValue.Text -> valObj.put("value", fVal.textValue)
                    is FieldValue.LongText -> valObj.put("value", fVal.textValue)
                    is FieldValue.Integer -> valObj.put("value", fVal.intValue)
                    is FieldValue.Decimal -> valObj.put("value", fVal.decValue)
                    is FieldValue.BooleanVal -> valObj.put("value", fVal.boolValue)
                    is FieldValue.DateVal -> valObj.put("value", formatEpochToIso(fVal.epochMillis))
                    is FieldValue.DateTimeVal -> valObj.put("value", formatEpochToIso(fVal.epochMillis))
                    is FieldValue.Choice -> valObj.put("value", fVal.choiceValue)
                }
                vObj.put(fieldId, valObj)
            }
            rObj.put("values", vObj)
            recordsArray.put(rObj)
        }
        root.put("records", recordsArray)

        return root.toString(2)
    }
}
