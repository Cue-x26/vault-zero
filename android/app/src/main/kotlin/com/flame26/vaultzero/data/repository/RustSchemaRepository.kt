package com.flame26.vaultzero.data.repository

import com.flame26.vaultzero.core.engine.RustEngine
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.repository.SchemaChangeEvent
import com.flame26.vaultzero.domain.repository.SchemaRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Rust-backed implementation of [SchemaRepository] utilizing the native VaultCore engine
 * through [RustEngine] via UniFFI.
 */
class RustSchemaRepository(
    private val rustEngine: RustEngine,
    private val dbPathProvider: () -> String
) : SchemaRepository {

    private val _schemaChanges = MutableSharedFlow<SchemaChangeEvent>(extraBufferCapacity = 64)
    override val schemaChanges: Flow<SchemaChangeEvent> = _schemaChanges.asSharedFlow()

    override fun notifyChange(event: SchemaChangeEvent) {
        _schemaChanges.tryEmit(event)
    }

    private val dbPath: String
        get() = dbPathProvider()

    override suspend fun createDatabase(database: DatabaseDefinition) {
        rustEngine.dbCreateDatabase(dbPath, database).getOrThrow()
        _schemaChanges.tryEmit(SchemaChangeEvent.DatabaseCreated(database))
    }

    override suspend fun updateDatabase(database: DatabaseDefinition) {
        rustEngine.dbUpdateDatabase(dbPath, database).getOrThrow()
        _schemaChanges.tryEmit(SchemaChangeEvent.DatabaseUpdated(database))
    }

    override suspend fun deleteDatabase(id: String) {
        rustEngine.dbDeleteDatabase(dbPath, id).getOrThrow()
        _schemaChanges.tryEmit(SchemaChangeEvent.DatabaseDeleted(id))
    }

    override suspend fun getDatabase(id: String): DatabaseDefinition? {
        return rustEngine.dbGetDatabase(dbPath, id).getOrThrow()
    }

    override suspend fun getAllDatabases(): List<DatabaseDefinition> {
        return rustEngine.dbGetAllDatabases(dbPath).getOrThrow()
    }

    override suspend fun createField(field: FieldDefinition) {
        rustEngine.dbCreateField(dbPath, field).getOrThrow()
        _schemaChanges.tryEmit(SchemaChangeEvent.FieldCreated(field))
    }

    override suspend fun updateField(field: FieldDefinition) {
        rustEngine.dbUpdateField(dbPath, field).getOrThrow()
        _schemaChanges.tryEmit(SchemaChangeEvent.FieldUpdated(field))
    }

    override suspend fun updateFields(fields: List<FieldDefinition>) {
        if (fields.isEmpty()) return
        rustEngine.dbUpdateFields(dbPath, fields).getOrThrow()
        val dbId = fields.first().databaseId
        _schemaChanges.tryEmit(SchemaChangeEvent.FieldsUpdated(dbId, fields))
    }

    override suspend fun deleteField(id: String) {
        val databaseId = rustEngine.dbDeleteField(dbPath, id).getOrThrow()
        _schemaChanges.tryEmit(SchemaChangeEvent.FieldDeleted(databaseId = databaseId, fieldId = id))
    }

    override suspend fun getFieldsForDatabase(databaseId: String): List<FieldDefinition> {
        return rustEngine.dbGetFieldsForDatabase(dbPath, databaseId).getOrThrow()
    }
}
