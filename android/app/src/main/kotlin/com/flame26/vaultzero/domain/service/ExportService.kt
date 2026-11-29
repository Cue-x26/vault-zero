package com.flame26.vaultzero.domain.service

import com.flame26.vaultzero.core.engine.RustEngine
import com.flame26.vaultzero.core.storage.TempStorageService
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.repository.RecordRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ExportService(
    private val recordRepository: RecordRepository,
    private val tempStorageService: TempStorageService,
    private val rustEngine: RustEngine,
    private val dbPathProvider: () -> String
) {
    private fun getTimestamp(): String {
        val format = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
        return format.format(Date())
    }

    private suspend fun prepareExportTargetFile(
        database: DatabaseDefinition,
        extension: String,
        outputDirectory: File?
    ): File {
        if (!rustEngine.isLoaded) {
            throw IllegalStateException("VaultCore native engine is required for export operations but is not loaded.")
        }

        val firstPage = recordRepository.getRecordsPage(database.id, limit = 1)
        if (firstPage.records.isEmpty()) {
            throw IllegalStateException("Cannot export a database with no records.")
        }

        val targetDir = outputDirectory ?: tempStorageService.getTempDir()
        if (!targetDir.exists()) {
            targetDir.mkdirs()
        }
        if (outputDirectory == null) {
            tempStorageService.pruneStaleExportFiles()
        }

        val safeDbName = rustEngine.sanitizeFileName(database.name)
        val fileName = "vault_zero_${safeDbName}_${getTimestamp()}.$extension"
        return File(targetDir, fileName)
    }

    suspend fun exportToCsv(
        database: DatabaseDefinition,
        fields: List<FieldDefinition>,
        outputDirectory: File? = null
    ): File = withContext(Dispatchers.IO) {
        val file = prepareExportTargetFile(database, "csv", outputDirectory)
        try {
            val dbPath = dbPathProvider.invoke()
            val exportedPath = rustEngine.csvExport(dbPath, database.id, file.absolutePath).getOrThrow()
            File(exportedPath)
        } catch (e: Exception) {
            if (file.exists()) {
                file.delete()
            }
            throw e
        }
    }

    suspend fun exportToExcel(
        database: DatabaseDefinition,
        fields: List<FieldDefinition>,
        outputDirectory: File? = null
    ): File = withContext(Dispatchers.IO) {
        val file = prepareExportTargetFile(database, "xlsx", outputDirectory)
        try {
            val dbPath = dbPathProvider.invoke()
            val exportedPath = rustEngine.excelExport(dbPath, database.id, file.absolutePath).getOrThrow()
            File(exportedPath)
        } catch (e: Exception) {
            if (file.exists()) {
                file.delete()
            }
            throw e
        }
    }
}
