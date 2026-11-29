package com.flame26.vaultzero.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.flame26.vaultzero.core.designsystem.AppThemeMode
import com.flame26.vaultzero.core.designsystem.ThemePreset
import com.flame26.vaultzero.core.error.ErrorSanitizer
import com.flame26.vaultzero.core.preferences.PreferencesRepository
import com.flame26.vaultzero.core.preferences.UserPreferences
import com.flame26.vaultzero.core.storage.TempStorageService
import com.flame26.vaultzero.domain.model.BackupSummary
import com.flame26.vaultzero.domain.repository.BackupRestoreService
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val isLoading: Boolean = false,
    val isRestoring: Boolean = false,
    val pendingRestoreSummary: BackupSummary? = null,
    val pendingRestoreJson: String? = null,
    val actionMessage: String? = null,
    val exportedBackupFile: File? = null
)

class SettingsViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val backupRestoreService: BackupRestoreService,
    private val tempStorageService: TempStorageService,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                _uiState.update { it.copy(preferences = prefs) }
            }
        }
    }

    fun setThemePreset(preset: ThemePreset) {
        viewModelScope.launch {
            val result = preferencesRepository.setThemePreset(preset)
            result.onFailure { e ->
                _uiState.update {
                    it.copy(actionMessage = "Failed to save theme: ${ErrorSanitizer.sanitize(e.message ?: "Storage error")}")
                }
            }
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            val result = preferencesRepository.setThemeMode(mode)
            result.onFailure { e ->
                _uiState.update {
                    it.copy(actionMessage = "Failed to save theme mode: ${ErrorSanitizer.sanitize(e.message ?: "Storage error")}")
                }
            }
        }
    }

    fun clearActionMessage() {
        _uiState.update { it.copy(actionMessage = null, exportedBackupFile = null) }
    }

    fun clearPendingRestore() {
        _uiState.update { it.copy(pendingRestoreSummary = null, pendingRestoreJson = null) }
    }

    fun exportBackup(onReady: (File) -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val json = backupRestoreService.exportVault()
                val file = withContext(ioDispatcher) {
                    val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    val fileName = "vault_backup_$dateStr.vzbackup"
                    tempStorageService.createTempFile(fileName).also {
                        it.writeText(json)
                    }
                }

                _uiState.update { it.copy(isLoading = false, exportedBackupFile = file) }
                onReady(file)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        actionMessage = "Backup failed: ${ErrorSanitizer.sanitize(e.message ?: "Unknown error")}"
                    )
                }
            }
        }
    }

    fun stageRestore(jsonContent: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val summary = withContext(ioDispatcher) {
                    backupRestoreService.validateBackupSummary(jsonContent)
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        pendingRestoreSummary = summary,
                        pendingRestoreJson = jsonContent
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        actionMessage = "Invalid backup file: ${ErrorSanitizer.sanitize(e.message ?: "Validation failed")}"
                    )
                }
            }
        }
    }

    fun confirmRestore(onSuccess: () -> Unit) {
        val json = _uiState.value.pendingRestoreJson ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isRestoring = true, pendingRestoreSummary = null, pendingRestoreJson = null) }
            try {
                backupRestoreService.restoreVault(json)
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        actionMessage = "Vault restored successfully!"
                    )
                }
                onSuccess()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        actionMessage = "Restore failed: ${ErrorSanitizer.sanitize(e.message ?: "Unknown error")}"
                    )
                }
            }
        }
    }

    class Factory(
        private val preferencesRepository: PreferencesRepository,
        private val backupRestoreService: BackupRestoreService,
        private val tempStorageService: TempStorageService
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(preferencesRepository, backupRestoreService, tempStorageService) as T
        }
    }
}
