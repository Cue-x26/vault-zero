package com.flame26.vaultzero.domain.repository

import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

sealed interface SchemaChangeEvent {
    data class DatabaseCreated(val database: DatabaseDefinition) : SchemaChangeEvent
    data class DatabaseUpdated(val database: DatabaseDefinition) : SchemaChangeEvent
    data class DatabaseDeleted(val databaseId: String) : SchemaChangeEvent

    data class FieldCreated(val field: FieldDefinition) : SchemaChangeEvent
    data class FieldUpdated(val field: FieldDefinition) : SchemaChangeEvent
    data class FieldsUpdated(val databaseId: String, val fields: List<FieldDefinition>) : SchemaChangeEvent
    data class FieldDeleted(val databaseId: String, val fieldId: String) : SchemaChangeEvent

    data object AllDatabasesInvalidated : SchemaChangeEvent
}

interface SchemaRepository {
    val schemaChanges: Flow<SchemaChangeEvent>
        get() = emptyFlow()

    fun notifyChange(event: SchemaChangeEvent) {}

    suspend fun createDatabase(database: DatabaseDefinition)
    suspend fun updateDatabase(database: DatabaseDefinition)
    suspend fun deleteDatabase(id: String)
    suspend fun getDatabase(id: String): DatabaseDefinition?
    suspend fun getAllDatabases(): List<DatabaseDefinition>

    suspend fun createField(field: FieldDefinition)
    suspend fun updateField(field: FieldDefinition)
    suspend fun updateFields(fields: List<FieldDefinition>)
    suspend fun deleteField(id: String)
    suspend fun getFieldsForDatabase(databaseId: String): List<FieldDefinition>
}
