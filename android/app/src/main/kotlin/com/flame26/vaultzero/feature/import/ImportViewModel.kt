package com.flame26.vaultzero.feature.import

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.flame26.vaultzero.core.error.ErrorSanitizer
import com.flame26.vaultzero.domain.service.ImportService
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ImportUiState(
    val isLoading: Boolean = true,
    val isImporting: Boolean = false,
    val fileSizeBytes: Long = 0L,
    val headers: List<String> = emptyList(),
    val sampleRows: List<List<String>> = emptyList(),
    val sheetNames: List<String> = emptyList(),
    val selectedSheet: String? = null,
    val databaseName: String = "",
    val errorMessage: String? = null,
    val isSuccess: Boolean = false
)

class ImportViewModel(
    private val filePath: String,
    private val isExcel: Boolean,
    private val importService: ImportService,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImportUiState())
    val uiState: StateFlow<ImportUiState> = _uiState.asStateFlow()

    init {
        loadPreview()
    }

    fun setDatabaseName(name: String) {
        _uiState.update { it.copy(databaseName = name) }
    }

    fun selectSheet(sheetName: String) {
        if (!isExcel || _uiState.value.selectedSheet == sheetName) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, selectedSheet = sheetName, errorMessage = null) }
            try {
                val file = File(filePath)
                val headers = importService.parseHeaders(file, isExcel = true, sheetName = sheetName)
                if (headers.isEmpty()) {
                    throw IllegalArgumentException("Worksheet has no columns or is empty.")
                }
                val sampleRows = importService.parsePreviewRows(file, isExcel = true, sheetName = sheetName, limit = 5)

                val baseName = file.nameWithoutExtension
                val defaultDbName = if (_uiState.value.sheetNames.size > 1) {
                    "$baseName - $sheetName"
                } else {
                    baseName
                }

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        headers = headers,
                        sampleRows = sampleRows,
                        databaseName = defaultDbName,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = ErrorSanitizer.sanitize(e.message ?: "Failed to load sheet")
                    )
                }
            }
        }
    }

    private fun loadPreview() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val file = File(filePath)
                val fileSize = withContext(ioDispatcher) {
                    if (file.exists()) file.length() else 0L
                }
                val baseName = file.nameWithoutExtension

                if (isExcel) {
                    val sheets = importService.getExcelSheets(file)
                    if (sheets.isEmpty()) {
                        throw IllegalArgumentException("Workbook contains no sheets.")
                    }
                    val initialSheet = sheets.first()
                    val headers = importService.parseHeaders(file, isExcel = true, sheetName = initialSheet)
                    if (headers.isEmpty()) {
                        throw IllegalArgumentException("Worksheet has no columns or is empty.")
                    }
                    val sampleRows = importService.parsePreviewRows(file, isExcel = true, sheetName = initialSheet, limit = 5)

                    val defaultDbName = if (sheets.size > 1) "$baseName - $initialSheet" else baseName

                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            fileSizeBytes = fileSize,
                            sheetNames = sheets,
                            selectedSheet = initialSheet,
                            headers = headers,
                            sampleRows = sampleRows,
                            databaseName = defaultDbName
                        )
                    }
                } else {
                    val headers = importService.parseHeaders(file, isExcel = false)
                    if (headers.isEmpty()) {
                        throw IllegalArgumentException("CSV file has no columns or is empty.")
                    }
                    val sampleRows = importService.parsePreviewRows(file, isExcel = false, limit = 5)

                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            fileSizeBytes = fileSize,
                            headers = headers,
                            sampleRows = sampleRows,
                            databaseName = baseName
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = ErrorSanitizer.sanitize(e.message ?: "Failed to load preview")
                    )
                }
            }
        }
    }

    fun executeImport(onSuccess: () -> Unit, onError: (String) -> Unit) {
        val name = _uiState.value.databaseName.trim()
        if (name.isEmpty()) {
            onError("Database name cannot be empty.")
            return
        }
        if (_uiState.value.headers.isEmpty()) {
            onError("No tabular data columns available to import.")
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true) }
            try {
                val file = File(filePath)
                importService.importDatabase(
                    databaseName = name,
                    file = file,
                    isExcel = isExcel,
                    sheetName = _uiState.value.selectedSheet
                )
                withContext(ioDispatcher) {
                    runCatching {
                        if (file.exists() && file.name.startsWith("import_")) {
                            file.delete()
                        }
                    }
                }
                _uiState.update { it.copy(isImporting = false, isSuccess = true) }
                onSuccess()
            } catch (e: Exception) {
                val sanitized = ErrorSanitizer.sanitize(e.message ?: "Import failed")
                _uiState.update { it.copy(isImporting = false, errorMessage = sanitized) }
                onError(sanitized)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        try {
            val tempFile = File(filePath)
            if (tempFile.exists() && tempFile.name.startsWith("import_")) {
                tempFile.delete()
            }
        } catch (_: Exception) {}
    }

    class Factory(
        private val filePath: String,
        private val isExcel: Boolean,
        private val importService: ImportService
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ImportViewModel(filePath, isExcel, importService) as T
        }
    }
}
