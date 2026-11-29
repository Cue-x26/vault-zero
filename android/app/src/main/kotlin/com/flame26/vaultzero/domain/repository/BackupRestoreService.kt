package com.flame26.vaultzero.domain.repository

import com.flame26.vaultzero.domain.model.BackupSummary
import com.flame26.vaultzero.domain.model.VaultBackup

interface BackupRestoreService {
    suspend fun exportVault(): String
    suspend fun restoreVault(jsonContent: String)
    fun validateBackup(jsonContent: String): VaultBackup = VaultBackup.fromJson(jsonContent)

    suspend fun validateBackupSummary(jsonContent: String): BackupSummary {
        val backup = validateBackup(jsonContent)
        return BackupSummary(
            backupFormatVersion = backup.backupFormatVersion,
            appVersion = backup.appVersion,
            exportDate = backup.exportDate,
            databaseCount = backup.databases.size,
            fieldCount = backup.fields.size,
            recordCount = backup.records.size
        )
    }
}
