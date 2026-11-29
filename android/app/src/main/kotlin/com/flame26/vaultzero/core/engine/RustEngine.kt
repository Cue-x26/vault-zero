package com.flame26.vaultzero.core.engine

import com.flame26.vaultzero.domain.model.BackupSummary
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.Record
import com.flame26.vaultzero.domain.model.RecordPage

/**
 * Health and status descriptor for the native VaultCore engine.
 */
data class VaultCoreHealth(
    val isHealthy: Boolean,
    val version: String,
    val storageEngine: String,
    val message: String
)

/**
 * Maps a UniFFI [uniffi.vault_core.VaultCoreHealth] record to the domain [VaultCoreHealth].
 */
fun uniffi.vault_core.VaultCoreHealth.toCoreHealth(): VaultCoreHealth = VaultCoreHealth(
    isHealthy = isHealthy,
    version = version,
    storageEngine = storageEngine,
    message = message
)

/**
 * Contract representing the native Rust engine for VaultZero.
 */
interface RustEngine {
    /**
     * Whether the native shared library was successfully loaded.
     */
    val isLoaded: Boolean

    /**
     * Returns the semantic version of the compiled native engine,
     * or a fallback string if the library is not loaded.
     */
    fun getVersion(): String

    /**
     * Performs a diagnostic health check of the native engine.
     */
    suspend fun performHealthCheck(): Result<VaultCoreHealth>

    // --- Domain Validation ---
    suspend fun validateDatabaseName(name: String): Result<String>
    suspend fun validateFieldDefinition(field: FieldDefinition): Result<Unit>
    suspend fun validateRecord(fields: List<FieldDefinition>, record: Record): Result<Unit>

    // --- SQLite Persistence ---
    suspend fun dbInit(dbPath: String): Result<Unit>
    suspend fun dbClose(dbPath: String): Result<Unit>
    suspend fun dbCreateDatabase(dbPath: String, database: DatabaseDefinition): Result<Unit>
    suspend fun dbUpdateDatabase(dbPath: String, database: DatabaseDefinition): Result<Unit>
    suspend fun dbDeleteDatabase(dbPath: String, id: String): Result<Unit>
    suspend fun dbGetDatabase(dbPath: String, id: String): Result<DatabaseDefinition?>
    suspend fun dbGetAllDatabases(dbPath: String): Result<List<DatabaseDefinition>>
    suspend fun dbGetFieldsForDatabase(dbPath: String, databaseId: String): Result<List<FieldDefinition>>
    suspend fun dbCreateField(dbPath: String, field: FieldDefinition): Result<Unit>
    suspend fun dbUpdateField(dbPath: String, field: FieldDefinition): Result<Unit>
    suspend fun dbUpdateFields(dbPath: String, fields: List<FieldDefinition>): Result<Unit>
    suspend fun dbDeleteField(dbPath: String, id: String): Result<String>
    suspend fun dbSaveRecord(dbPath: String, record: Record): Result<Unit>
    suspend fun dbSaveRecordsBatch(dbPath: String, records: List<Record>): Result<Unit>
    suspend fun dbGetRecord(dbPath: String, id: String): Result<Record?>
    suspend fun dbGetRecordsPage(
        dbPath: String,
        databaseId: String,
        limit: Int,
        afterCreatedAt: Long? = null,
        afterId: String? = null
    ): Result<RecordPage>
    suspend fun dbDeleteRecord(dbPath: String, id: String): Result<Unit>

    // --- Data IO (CSV, Excel, Backup) ---
    suspend fun csvParseHeaders(filePath: String): Result<List<String>>
    suspend fun csvParsePreviewRows(filePath: String, limit: Int = 10): Result<List<List<String>>>
    suspend fun csvImport(dbPath: String, filePath: String, targetDatabaseName: String): Result<DatabaseDefinition>
    suspend fun csvExport(dbPath: String, databaseId: String, outputFilePath: String): Result<String>

    suspend fun excelGetSheets(filePath: String): Result<List<String>>
    suspend fun excelParseHeaders(filePath: String, sheetName: String? = null): Result<List<String>>
    suspend fun excelParsePreviewRows(filePath: String, sheetName: String? = null, limit: Int = 10): Result<List<List<String>>>
    suspend fun excelImport(dbPath: String, filePath: String, sheetName: String? = null, targetDatabaseName: String): Result<DatabaseDefinition>
    suspend fun excelExport(dbPath: String, databaseId: String, outputFilePath: String): Result<String>

    suspend fun backupExportJson(dbPath: String, appVersion: String): Result<String>
    suspend fun backupValidateJson(jsonContent: String): Result<BackupSummary>
    suspend fun backupRestoreJson(dbPath: String, jsonContent: String): Result<Unit>

    // --- Sanitization & Normalization ---
    fun normalizeHeaders(headers: List<String>): List<String>
    fun sanitizeCsvCell(cell: String): String
    fun sanitizeFileName(name: String): String
    fun sanitizeSheetName(name: String): String
}

/**
 * Top-level convenience delegate for calling native `vault_core_version`.
 */
fun vault_core_version(): String = uniffi.vault_core.vaultCoreVersion()

/**
 * Top-level convenience delegate for calling native `vault_core_health_check`.
 */
fun vault_core_health_check(): uniffi.vault_core.VaultCoreHealth = uniffi.vault_core.vaultCoreHealthCheck()
