package com.flame26.vaultzero.core.engine

import android.util.Log
import com.flame26.vaultzero.core.error.ErrorSanitizer
import com.flame26.vaultzero.domain.model.BackupSummary
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.Record
import com.flame26.vaultzero.domain.model.RecordPage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uniffi.vault_core.CoreBackupSummary
import uniffi.vault_core.CoreDatabaseDefinition
import uniffi.vault_core.CoreFieldDefinition
import uniffi.vault_core.CoreRecord
import uniffi.vault_core.CoreRecordPage
import uniffi.vault_core.VaultCoreException
import uniffi.vault_core.VaultCoreHealth as UniFFIVaultCoreHealth

/**
 * Abstraction for loading native shared libraries, enabling testability and fallback handling.
 */
fun interface NativeLibraryLoader {
    fun loadLibrary(libraryName: String): Result<Unit>
}

/**
 * Default loader delegating to [System.loadLibrary].
 */
class SystemNativeLibraryLoader : NativeLibraryLoader {
    override fun loadLibrary(libraryName: String): Result<Unit> {
        return runCatching {
            System.loadLibrary(libraryName)
        }
    }
}

/**
 * Bridge interface wrapping raw UniFFI calls for testability and decoupling.
 */
interface VaultCoreBridge {
    fun version(): String
    fun healthCheck(): UniFFIVaultCoreHealth

    // Domain
    fun validateDatabaseName(name: String): String
    fun validateFieldDefinition(field: CoreFieldDefinition)
    fun validateRecord(fields: List<CoreFieldDefinition>, record: CoreRecord)
    fun normalizeHeaders(headers: List<String>): List<String>
    fun sanitizeCsvCell(cell: String): String
    fun sanitizeFileName(name: String): String
    fun sanitizeSheetName(name: String): String

    // SQLite
    fun dbInit(dbPath: String)
    fun dbClose(dbPath: String)
    fun dbCreateDatabase(dbPath: String, database: CoreDatabaseDefinition)
    fun dbUpdateDatabase(dbPath: String, database: CoreDatabaseDefinition)
    fun dbDeleteDatabase(dbPath: String, id: String)
    fun dbGetDatabase(dbPath: String, id: String): CoreDatabaseDefinition?
    fun dbGetAllDatabases(dbPath: String): List<CoreDatabaseDefinition>
    fun dbGetFieldsForDatabase(dbPath: String, databaseId: String): List<CoreFieldDefinition>
    fun dbCreateField(dbPath: String, field: CoreFieldDefinition)
    fun dbUpdateField(dbPath: String, field: CoreFieldDefinition)
    fun dbUpdateFields(dbPath: String, fields: List<CoreFieldDefinition>)
    fun dbDeleteField(dbPath: String, id: String): String
    fun dbSaveRecord(dbPath: String, record: CoreRecord)
    fun dbSaveRecordsBatch(dbPath: String, records: List<CoreRecord>)
    fun dbGetRecord(dbPath: String, id: String): CoreRecord?
    fun dbGetRecordsPage(
        dbPath: String,
        databaseId: String,
        limit: UInt,
        afterCreatedAt: Long?,
        afterId: String?
    ): CoreRecordPage
    fun dbDeleteRecord(dbPath: String, id: String)

    // Data IO
    fun csvParseHeaders(filePath: String): List<String>
    fun csvParsePreviewRows(filePath: String, limit: UInt): List<List<String>>
    fun csvImport(dbPath: String, filePath: String, targetDatabaseName: String): CoreDatabaseDefinition
    fun csvExport(dbPath: String, databaseId: String, outputFilePath: String): String

    fun excelGetSheets(filePath: String): List<String>
    fun excelParseHeaders(filePath: String, sheetName: String?): List<String>
    fun excelParsePreviewRows(filePath: String, sheetName: String?, limit: UInt): List<List<String>>
    fun excelImport(
        dbPath: String,
        filePath: String,
        sheetName: String?,
        targetDatabaseName: String
    ): CoreDatabaseDefinition
    fun excelExport(dbPath: String, databaseId: String, outputFilePath: String): String

    fun backupExportJson(dbPath: String, appVersion: String): String
    fun backupValidateJson(jsonContent: String): CoreBackupSummary
    fun backupRestoreJson(dbPath: String, jsonContent: String)
}

/**
 * Default bridge invoking UniFFI generated functions.
 */
class DefaultVaultCoreBridge : VaultCoreBridge {
    override fun version(): String = uniffi.vault_core.vaultCoreVersion()
    override fun healthCheck(): UniFFIVaultCoreHealth = uniffi.vault_core.vaultCoreHealthCheck()

    override fun validateDatabaseName(name: String): String =
        uniffi.vault_core.vaultCoreValidateDatabaseName(name)

    override fun validateFieldDefinition(field: CoreFieldDefinition) =
        uniffi.vault_core.vaultCoreValidateFieldDefinition(field)

    override fun validateRecord(fields: List<CoreFieldDefinition>, record: CoreRecord) =
        uniffi.vault_core.vaultCoreValidateRecord(fields, record)

    override fun normalizeHeaders(headers: List<String>): List<String> =
        uniffi.vault_core.vaultCoreNormalizeHeaders(headers)

    override fun sanitizeCsvCell(cell: String): String =
        uniffi.vault_core.vaultCoreSanitizeCsvCell(cell)

    override fun sanitizeFileName(name: String): String =
        uniffi.vault_core.vaultCoreSanitizeFileName(name)

    override fun sanitizeSheetName(name: String): String =
        uniffi.vault_core.vaultCoreSanitizeSheetName(name)

    override fun dbInit(dbPath: String) =
        uniffi.vault_core.vaultCoreDbInit(dbPath)

    override fun dbClose(dbPath: String) =
        uniffi.vault_core.vaultCoreDbClose(dbPath)

    override fun dbCreateDatabase(dbPath: String, database: CoreDatabaseDefinition) =
        uniffi.vault_core.vaultCoreDbCreateDatabase(dbPath, database)

    override fun dbUpdateDatabase(dbPath: String, database: CoreDatabaseDefinition) =
        uniffi.vault_core.vaultCoreDbUpdateDatabase(dbPath, database)

    override fun dbDeleteDatabase(dbPath: String, id: String) =
        uniffi.vault_core.vaultCoreDbDeleteDatabase(dbPath, id)

    override fun dbGetDatabase(dbPath: String, id: String): CoreDatabaseDefinition? =
        uniffi.vault_core.vaultCoreDbGetDatabase(dbPath, id)

    override fun dbGetAllDatabases(dbPath: String): List<CoreDatabaseDefinition> =
        uniffi.vault_core.vaultCoreDbGetAllDatabases(dbPath)

    override fun dbGetFieldsForDatabase(dbPath: String, databaseId: String): List<CoreFieldDefinition> =
        uniffi.vault_core.vaultCoreDbGetFieldsForDatabase(dbPath, databaseId)

    override fun dbCreateField(dbPath: String, field: CoreFieldDefinition) =
        uniffi.vault_core.vaultCoreDbCreateField(dbPath, field)

    override fun dbUpdateField(dbPath: String, field: CoreFieldDefinition) =
        uniffi.vault_core.vaultCoreDbUpdateField(dbPath, field)

    override fun dbUpdateFields(dbPath: String, fields: List<CoreFieldDefinition>) =
        uniffi.vault_core.vaultCoreDbUpdateFields(dbPath, fields)

    override fun dbDeleteField(dbPath: String, id: String): String =
        uniffi.vault_core.vaultCoreDbDeleteField(dbPath, id)

    override fun dbSaveRecord(dbPath: String, record: CoreRecord) =
        uniffi.vault_core.vaultCoreDbSaveRecord(dbPath, record)

    override fun dbSaveRecordsBatch(dbPath: String, records: List<CoreRecord>) =
        uniffi.vault_core.vaultCoreDbSaveRecordsBatch(dbPath, records)

    override fun dbGetRecord(dbPath: String, id: String): CoreRecord? =
        uniffi.vault_core.vaultCoreDbGetRecord(dbPath, id)

    override fun dbGetRecordsPage(
        dbPath: String,
        databaseId: String,
        limit: UInt,
        afterCreatedAt: Long?,
        afterId: String?
    ): CoreRecordPage =
        uniffi.vault_core.vaultCoreDbGetRecordsPage(dbPath, databaseId, limit, afterCreatedAt, afterId)

    override fun dbDeleteRecord(dbPath: String, id: String) =
        uniffi.vault_core.vaultCoreDbDeleteRecord(dbPath, id)

    override fun csvParseHeaders(filePath: String): List<String> =
        uniffi.vault_core.vaultCoreCsvParseHeaders(filePath)

    override fun csvParsePreviewRows(filePath: String, limit: UInt): List<List<String>> =
        uniffi.vault_core.vaultCoreCsvParsePreviewRows(filePath, limit)

    override fun csvImport(
        dbPath: String,
        filePath: String,
        targetDatabaseName: String
    ): CoreDatabaseDefinition =
        uniffi.vault_core.vaultCoreCsvImport(dbPath, filePath, targetDatabaseName)

    override fun csvExport(dbPath: String, databaseId: String, outputFilePath: String): String =
        uniffi.vault_core.vaultCoreCsvExport(dbPath, databaseId, outputFilePath)

    override fun excelGetSheets(filePath: String): List<String> =
        uniffi.vault_core.vaultCoreExcelGetSheets(filePath)

    override fun excelParseHeaders(filePath: String, sheetName: String?): List<String> =
        uniffi.vault_core.vaultCoreExcelParseHeaders(filePath, sheetName)

    override fun excelParsePreviewRows(
        filePath: String,
        sheetName: String?,
        limit: UInt
    ): List<List<String>> =
        uniffi.vault_core.vaultCoreExcelParsePreviewRows(filePath, sheetName, limit)

    override fun excelImport(
        dbPath: String,
        filePath: String,
        sheetName: String?,
        targetDatabaseName: String
    ): CoreDatabaseDefinition =
        uniffi.vault_core.vaultCoreExcelImport(dbPath, filePath, sheetName, targetDatabaseName)

    override fun excelExport(dbPath: String, databaseId: String, outputFilePath: String): String =
        uniffi.vault_core.vaultCoreExcelExport(dbPath, databaseId, outputFilePath)

    override fun backupExportJson(dbPath: String, appVersion: String): String =
        uniffi.vault_core.vaultCoreBackupExportJson(dbPath, appVersion)

    override fun backupValidateJson(jsonContent: String): CoreBackupSummary =
        uniffi.vault_core.vaultCoreBackupValidateJson(jsonContent)

    override fun backupRestoreJson(dbPath: String, jsonContent: String) =
        uniffi.vault_core.vaultCoreBackupRestoreJson(dbPath, jsonContent)
}

/**
 * Default implementation of [RustEngine] with safe native library loading,
 * error sanitization, and structured type mapping.
 */
class DefaultRustEngine(
    private val loader: NativeLibraryLoader = SystemNativeLibraryLoader(),
    private val bridge: VaultCoreBridge = DefaultVaultCoreBridge(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : RustEngine {

    companion object {
        private const val TAG = "RustEngine"
        const val LIBRARY_NAME = "vault_core"
        const val FALLBACK_VERSION = "unavailable"
    }

    override var isLoaded: Boolean = false
        private set

    var loadError: String? = null
        private set

    init {
        loadNativeLibrary()
    }

    private fun loadNativeLibrary() {
        val result = loader.loadLibrary(LIBRARY_NAME)
        result.fold(
            onSuccess = {
                isLoaded = true
                loadError = null
                try {
                    Log.i(TAG, "Native library '$LIBRARY_NAME' loaded successfully")
                } catch (_: Throwable) {}
            },
            onFailure = { throwable ->
                isLoaded = false
                val sanitized = ErrorSanitizer.sanitize(throwable.message ?: throwable.toString())
                loadError = "Failed to load '$LIBRARY_NAME': $sanitized"
                try {
                    Log.w(TAG, loadError ?: "Unknown load error", throwable)
                } catch (_: Throwable) {}
            }
        )
    }

    private fun <T> runGuarded(block: () -> T): Result<T> {
        if (!isLoaded) {
            val errorMsg = loadError ?: "VaultCore native library '$LIBRARY_NAME' is not loaded"
            return Result.failure(IllegalStateException(errorMsg))
        }
        return try {
            Result.success(block())
        } catch (e: VaultCoreException) {
            val sanitized = ErrorSanitizer.sanitize(e.message ?: e.toString())
            Result.failure(IllegalStateException(sanitized, e))
        } catch (t: Throwable) {
            val sanitized = ErrorSanitizer.sanitize(t.message ?: t.toString())
            Result.failure(IllegalStateException(sanitized, t))
        }
    }

    override fun getVersion(): String {
        if (!isLoaded) return FALLBACK_VERSION
        return try {
            bridge.version()
        } catch (_: Throwable) {
            FALLBACK_VERSION
        }
    }

    override suspend fun performHealthCheck(): Result<VaultCoreHealth> = withContext(ioDispatcher) {
        runGuarded {
            bridge.healthCheck().toCoreHealth()
        }
    }

    override suspend fun validateDatabaseName(name: String): Result<String> = withContext(ioDispatcher) {
        runGuarded { bridge.validateDatabaseName(name) }
    }

    override suspend fun validateFieldDefinition(field: FieldDefinition): Result<Unit> = withContext(ioDispatcher) {
        runGuarded { bridge.validateFieldDefinition(field.toCoreFieldDefinition()) }
    }

    override suspend fun validateRecord(fields: List<FieldDefinition>, record: Record): Result<Unit> = withContext(ioDispatcher) {
        runGuarded {
            val coreFields = fields.map { it.toCoreFieldDefinition() }
            val coreRecord = record.toCoreRecord()
            bridge.validateRecord(coreFields, coreRecord)
        }
    }

    override suspend fun dbInit(dbPath: String): Result<Unit> = withContext(ioDispatcher) {
        runGuarded { bridge.dbInit(dbPath) }
    }

    override suspend fun dbClose(dbPath: String): Result<Unit> = withContext(ioDispatcher) {
        runGuarded { bridge.dbClose(dbPath) }
    }

    override suspend fun dbCreateDatabase(dbPath: String, database: DatabaseDefinition): Result<Unit> = withContext(ioDispatcher) {
        runGuarded { bridge.dbCreateDatabase(dbPath, database.toCoreDatabaseDefinition()) }
    }

    override suspend fun dbUpdateDatabase(dbPath: String, database: DatabaseDefinition): Result<Unit> = withContext(ioDispatcher) {
        runGuarded { bridge.dbUpdateDatabase(dbPath, database.toCoreDatabaseDefinition()) }
    }

    override suspend fun dbDeleteDatabase(dbPath: String, id: String): Result<Unit> = withContext(ioDispatcher) {
        runGuarded { bridge.dbDeleteDatabase(dbPath, id) }
    }

    override suspend fun dbGetDatabase(dbPath: String, id: String): Result<DatabaseDefinition?> = withContext(ioDispatcher) {
        runGuarded { bridge.dbGetDatabase(dbPath, id)?.toDomainDatabaseDefinition() }
    }

    override suspend fun dbGetAllDatabases(dbPath: String): Result<List<DatabaseDefinition>> = withContext(ioDispatcher) {
        runGuarded { bridge.dbGetAllDatabases(dbPath).map { it.toDomainDatabaseDefinition() } }
    }

    override suspend fun dbGetFieldsForDatabase(dbPath: String, databaseId: String): Result<List<FieldDefinition>> = withContext(ioDispatcher) {
        runGuarded { bridge.dbGetFieldsForDatabase(dbPath, databaseId).map { it.toDomainFieldDefinition() } }
    }

    override suspend fun dbCreateField(dbPath: String, field: FieldDefinition): Result<Unit> = withContext(ioDispatcher) {
        runGuarded { bridge.dbCreateField(dbPath, field.toCoreFieldDefinition()) }
    }

    override suspend fun dbUpdateField(dbPath: String, field: FieldDefinition): Result<Unit> = withContext(ioDispatcher) {
        runGuarded { bridge.dbUpdateField(dbPath, field.toCoreFieldDefinition()) }
    }

    override suspend fun dbUpdateFields(dbPath: String, fields: List<FieldDefinition>): Result<Unit> = withContext(ioDispatcher) {
        runGuarded { bridge.dbUpdateFields(dbPath, fields.map { it.toCoreFieldDefinition() }) }
    }

    override suspend fun dbDeleteField(dbPath: String, id: String): Result<String> = withContext(ioDispatcher) {
        runGuarded { bridge.dbDeleteField(dbPath, id) }
    }

    override suspend fun dbSaveRecord(dbPath: String, record: Record): Result<Unit> = withContext(ioDispatcher) {
        runGuarded { bridge.dbSaveRecord(dbPath, record.toCoreRecord()) }
    }

    override suspend fun dbSaveRecordsBatch(dbPath: String, records: List<Record>): Result<Unit> = withContext(ioDispatcher) {
        runGuarded { bridge.dbSaveRecordsBatch(dbPath, records.map { it.toCoreRecord() }) }
    }

    override suspend fun dbGetRecord(dbPath: String, id: String): Result<Record?> = withContext(ioDispatcher) {
        runGuarded { bridge.dbGetRecord(dbPath, id)?.toDomainRecord() }
    }

    override suspend fun dbGetRecordsPage(
        dbPath: String,
        databaseId: String,
        limit: Int,
        afterCreatedAt: Long?,
        afterId: String?
    ): Result<RecordPage> = withContext(ioDispatcher) {
        runGuarded {
            bridge.dbGetRecordsPage(
                dbPath,
                databaseId,
                limit.toUInt(),
                afterCreatedAt,
                afterId
            ).toDomainPage()
        }
    }

    override suspend fun dbDeleteRecord(dbPath: String, id: String): Result<Unit> = withContext(ioDispatcher) {
        runGuarded { bridge.dbDeleteRecord(dbPath, id) }
    }

    override suspend fun csvParseHeaders(filePath: String): Result<List<String>> = withContext(ioDispatcher) {
        runGuarded { bridge.csvParseHeaders(filePath) }
    }

    override suspend fun csvParsePreviewRows(filePath: String, limit: Int): Result<List<List<String>>> = withContext(ioDispatcher) {
        runGuarded { bridge.csvParsePreviewRows(filePath, limit.toUInt()) }
    }

    override suspend fun csvImport(
        dbPath: String,
        filePath: String,
        targetDatabaseName: String
    ): Result<DatabaseDefinition> = withContext(ioDispatcher) {
        runGuarded { bridge.csvImport(dbPath, filePath, targetDatabaseName).toDomainDatabaseDefinition() }
    }

    override suspend fun csvExport(
        dbPath: String,
        databaseId: String,
        outputFilePath: String
    ): Result<String> = withContext(ioDispatcher) {
        runGuarded { bridge.csvExport(dbPath, databaseId, outputFilePath) }
    }

    override suspend fun excelGetSheets(filePath: String): Result<List<String>> = withContext(ioDispatcher) {
        runGuarded { bridge.excelGetSheets(filePath) }
    }

    override suspend fun excelParseHeaders(filePath: String, sheetName: String?): Result<List<String>> = withContext(ioDispatcher) {
        runGuarded { bridge.excelParseHeaders(filePath, sheetName) }
    }

    override suspend fun excelParsePreviewRows(
        filePath: String,
        sheetName: String?,
        limit: Int
    ): Result<List<List<String>>> = withContext(ioDispatcher) {
        runGuarded { bridge.excelParsePreviewRows(filePath, sheetName, limit.toUInt()) }
    }

    override suspend fun excelImport(
        dbPath: String,
        filePath: String,
        sheetName: String?,
        targetDatabaseName: String
    ): Result<DatabaseDefinition> = withContext(ioDispatcher) {
        runGuarded { bridge.excelImport(dbPath, filePath, sheetName, targetDatabaseName).toDomainDatabaseDefinition() }
    }

    override suspend fun excelExport(
        dbPath: String,
        databaseId: String,
        outputFilePath: String
    ): Result<String> = withContext(ioDispatcher) {
        runGuarded { bridge.excelExport(dbPath, databaseId, outputFilePath) }
    }

    override suspend fun backupExportJson(dbPath: String, appVersion: String): Result<String> = withContext(ioDispatcher) {
        runGuarded { bridge.backupExportJson(dbPath, appVersion) }
    }

    override suspend fun backupValidateJson(jsonContent: String): Result<BackupSummary> = withContext(ioDispatcher) {
        runGuarded { bridge.backupValidateJson(jsonContent).toDomainBackupSummary() }
    }

    override suspend fun backupRestoreJson(dbPath: String, jsonContent: String): Result<Unit> = withContext(ioDispatcher) {
        runGuarded { bridge.backupRestoreJson(dbPath, jsonContent) }
    }

    override fun normalizeHeaders(headers: List<String>): List<String> =
        if (isLoaded) bridge.normalizeHeaders(headers) else headers.map { it.trim() }

    override fun sanitizeCsvCell(cell: String): String =
        if (isLoaded) bridge.sanitizeCsvCell(cell) else cell

    override fun sanitizeFileName(name: String): String =
        if (isLoaded) bridge.sanitizeFileName(name) else name.replace(Regex("[^a-zA-Z0-9._-]"), "_")

    override fun sanitizeSheetName(name: String): String =
        if (isLoaded) bridge.sanitizeSheetName(name) else name.take(31)
}
