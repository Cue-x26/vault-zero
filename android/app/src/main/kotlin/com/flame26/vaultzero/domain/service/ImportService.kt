package com.flame26.vaultzero.domain.service

import com.flame26.vaultzero.core.engine.RustEngine
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.repository.RecordChangeEvent
import com.flame26.vaultzero.domain.repository.RecordRepository
import com.flame26.vaultzero.domain.repository.SchemaChangeEvent
import com.flame26.vaultzero.domain.repository.SchemaRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class ImportService(
    private val schemaRepository: SchemaRepository,
    private val recordRepository: RecordRepository,
    private val rustEngine: RustEngine,
    private val dbPathProvider: () -> String,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private fun requireRustEngineLoaded() {
        if (!rustEngine.isLoaded) {
            throw IllegalStateException("VaultCore native engine is required for import operations but is not loaded.")
        }
    }

    suspend fun getExcelSheets(file: File): List<String> = withContext(ioDispatcher) {
        requireRustEngineLoaded()
        rustEngine.excelGetSheets(file.absolutePath).getOrThrow()
    }

    suspend fun parseHeaders(
        file: File,
        isExcel: Boolean,
        sheetName: String? = null
    ): List<String> = withContext(ioDispatcher) {
        requireRustEngineLoaded()
        val rawHeaders = if (isExcel) {
            rustEngine.excelParseHeaders(file.absolutePath, sheetName).getOrThrow()
        } else {
            rustEngine.csvParseHeaders(file.absolutePath).getOrThrow()
        }
        rustEngine.normalizeHeaders(rawHeaders)
    }

    suspend fun parsePreviewRows(
        file: File,
        isExcel: Boolean,
        sheetName: String? = null,
        limit: Int = 5
    ): List<List<String>> = withContext(ioDispatcher) {
        requireRustEngineLoaded()
        if (isExcel) {
            rustEngine.excelParsePreviewRows(file.absolutePath, sheetName, limit).getOrThrow()
        } else {
            rustEngine.csvParsePreviewRows(file.absolutePath, limit).getOrThrow()
        }
    }

    suspend fun importDatabase(
        databaseName: String,
        file: File,
        isExcel: Boolean,
        sheetName: String? = null
    ): DatabaseDefinition = withContext(ioDispatcher) {
        requireRustEngineLoaded()
        val dbPath = dbPathProvider.invoke()
        val createdDb = if (isExcel) {
            rustEngine.excelImport(dbPath, file.absolutePath, sheetName, databaseName).getOrThrow()
        } else {
            rustEngine.csvImport(dbPath, file.absolutePath, databaseName).getOrThrow()
        }
        schemaRepository.notifyChange(SchemaChangeEvent.DatabaseCreated(createdDb))
        recordRepository.notifyChange(RecordChangeEvent.AllRecordsInvalidated(createdDb.id))
        createdDb
    }
}
