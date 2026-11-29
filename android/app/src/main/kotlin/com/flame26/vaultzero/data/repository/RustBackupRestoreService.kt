package com.flame26.vaultzero.data.repository

import com.flame26.vaultzero.BuildConfig
import com.flame26.vaultzero.core.engine.RustEngine
import com.flame26.vaultzero.domain.model.BackupSummary
import com.flame26.vaultzero.domain.repository.BackupRestoreService
import com.flame26.vaultzero.domain.repository.RecordChangeEvent
import com.flame26.vaultzero.domain.repository.RecordRepository
import com.flame26.vaultzero.domain.repository.SchemaChangeEvent
import com.flame26.vaultzero.domain.repository.SchemaRepository

/**
 * Rust-backed implementation of [BackupRestoreService] utilizing the native VaultCore engine
 * through [RustEngine] via UniFFI.
 */
class RustBackupRestoreService(
    private val rustEngine: RustEngine,
    private val dbPathProvider: () -> String,
    private val appVersion: String = BuildConfig.VERSION_NAME,
    private val schemaRepository: SchemaRepository? = null,
    private val recordRepository: RecordRepository? = null
) : BackupRestoreService {

    private val dbPath: String
        get() = dbPathProvider()

    override suspend fun exportVault(): String {
        return rustEngine.backupExportJson(dbPath, appVersion).getOrThrow()
    }

    override suspend fun validateBackupSummary(jsonContent: String): BackupSummary {
        return rustEngine.backupValidateJson(jsonContent).getOrThrow()
    }

    override suspend fun restoreVault(jsonContent: String) {
        rustEngine.backupRestoreJson(dbPath, jsonContent).getOrThrow()
        schemaRepository?.notifyChange(SchemaChangeEvent.AllDatabasesInvalidated)
        recordRepository?.notifyChange(RecordChangeEvent.AllRecordsInvalidated())
    }
}
