package com.flame26.vaultzero.app

import android.content.Context
import com.flame26.vaultzero.BuildConfig
import com.flame26.vaultzero.core.engine.DefaultRustEngine
import com.flame26.vaultzero.core.engine.RustEngine
import com.flame26.vaultzero.core.preferences.PreferencesRepository
import com.flame26.vaultzero.core.storage.TempStorageService
import com.flame26.vaultzero.data.repository.RustBackupRestoreService
import com.flame26.vaultzero.data.repository.RustRecordRepository
import com.flame26.vaultzero.data.repository.RustSchemaRepository
import com.flame26.vaultzero.domain.repository.BackupRestoreService
import com.flame26.vaultzero.domain.repository.RecordRepository
import com.flame26.vaultzero.domain.repository.SchemaRepository
import com.flame26.vaultzero.domain.service.ExportService
import com.flame26.vaultzero.domain.service.ImportService

interface AppContainer {
    val schemaRepository: SchemaRepository
    val recordRepository: RecordRepository
    val backupRestoreService: BackupRestoreService
    val preferencesRepository: PreferencesRepository
    val tempStorageService: TempStorageService
    val importService: ImportService
    val exportService: ExportService
    val rustEngine: RustEngine
}

class DefaultAppContainer(private val context: Context) : AppContainer {
    companion object {
        const val VAULT_DATABASE_NAME = "characters.db"
    }

    override val rustEngine: RustEngine by lazy {
        DefaultRustEngine()
    }

    private val dbPathProvider: () -> String = {
        val file = context.getDatabasePath(VAULT_DATABASE_NAME)
        file.parentFile?.mkdirs()
        file.absolutePath
    }

    override val schemaRepository: SchemaRepository by lazy {
        RustSchemaRepository(rustEngine, dbPathProvider)
    }

    override val recordRepository: RecordRepository by lazy {
        RustRecordRepository(rustEngine, dbPathProvider)
    }

    override val backupRestoreService: BackupRestoreService by lazy {
        RustBackupRestoreService(
            rustEngine = rustEngine,
            dbPathProvider = dbPathProvider,
            appVersion = BuildConfig.VERSION_NAME,
            schemaRepository = schemaRepository,
            recordRepository = recordRepository
        )
    }

    override val preferencesRepository: PreferencesRepository by lazy {
        PreferencesRepository(context)
    }

    override val tempStorageService: TempStorageService by lazy {
        TempStorageService(context)
    }

    override val importService: ImportService by lazy {
        ImportService(schemaRepository, recordRepository, rustEngine, dbPathProvider)
    }

    override val exportService: ExportService by lazy {
        ExportService(recordRepository, tempStorageService, rustEngine, dbPathProvider)
    }
}
