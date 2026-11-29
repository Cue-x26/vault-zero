package com.flame26.vaultzero.feature.fields

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.flame26.vaultzero.core.error.ErrorSanitizer
import com.flame26.vaultzero.domain.model.ChoiceConfig
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldConfig
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldType
import com.flame26.vaultzero.domain.repository.SchemaChangeEvent
import com.flame26.vaultzero.domain.repository.SchemaRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Date
import java.util.UUID

@Immutable
data class FieldListUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val database: DatabaseDefinition? = null,
    val fields: List<FieldDefinition> = emptyList(),
    val errorMessage: String? = null,
    val actionMessage: String? = null
)

class FieldListViewModel(
    private val databaseId: String,
    private val schemaRepository: SchemaRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(FieldListUiState())
    val uiState: StateFlow<FieldListUiState> = _uiState.asStateFlow()

    init {
        loadFields()
        observeSchemaChanges()
    }

    private fun observeSchemaChanges() {
        viewModelScope.launch {
            schemaRepository.schemaChanges.collect { event ->
                when (event) {
                    is SchemaChangeEvent.FieldCreated -> {
                        if (event.field.databaseId == databaseId) {
                            val current = _uiState.value.fields.toMutableList()
                            val idx = current.indexOfFirst { it.id == event.field.id }
                            if (idx >= 0) {
                                current[idx] = event.field
                            } else {
                                current.add(event.field)
                            }
                            _uiState.update { it.copy(fields = current.sortedBy { f -> f.position }) }
                        }
                    }
                    is SchemaChangeEvent.FieldUpdated -> {
                        if (event.field.databaseId == databaseId) {
                            val current = _uiState.value.fields.toMutableList()
                            val idx = current.indexOfFirst { it.id == event.field.id }
                            if (idx >= 0) {
                                current[idx] = event.field
                                _uiState.update { it.copy(fields = current.sortedBy { f -> f.position }) }
                            }
                        }
                    }
                    is SchemaChangeEvent.FieldsUpdated -> {
                        if (event.databaseId == databaseId || (event.databaseId.isEmpty() && event.fields.any { it.databaseId == databaseId })) {
                            val matching = if (event.databaseId.isNotEmpty()) event.fields else event.fields.filter { it.databaseId == databaseId }
                            _uiState.update { it.copy(fields = matching.sortedBy { f -> f.position }) }
                        }
                    }
                    is SchemaChangeEvent.FieldDeleted -> {
                        if (event.databaseId.isEmpty() || event.databaseId == databaseId) {
                            val current = _uiState.value.fields
                            if (current.any { it.id == event.fieldId }) {
                                val updated = current.filter { it.id != event.fieldId }
                                _uiState.update { it.copy(fields = updated) }
                            }
                        }
                    }
                    is SchemaChangeEvent.DatabaseUpdated -> {
                        if (event.database.id == databaseId) {
                            _uiState.update { it.copy(database = event.database) }
                        }
                    }
                    is SchemaChangeEvent.AllDatabasesInvalidated -> {
                        loadFields()
                    }
                    else -> Unit
                }
            }
        }
    }

    fun loadFields() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, isRefreshing = false, errorMessage = null) }
            try {
                val db = schemaRepository.getDatabase(databaseId)
                val fields = schemaRepository.getFieldsForDatabase(databaseId)
                    .sortedBy { it.position }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        database = db,
                        fields = fields
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = ErrorSanitizer.sanitize(e.message ?: "Failed to load fields")
                    )
                }
            }
        }
    }

    fun refresh(): Job {
        if (_uiState.value.isRefreshing) return Job().apply { complete() }
        return viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }
            val startTime = System.currentTimeMillis()
            try {
                val db = schemaRepository.getDatabase(databaseId)
                val fields = schemaRepository.getFieldsForDatabase(databaseId)
                    .sortedBy { it.position }
                _uiState.update {
                    it.copy(
                        database = db,
                        fields = fields
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        errorMessage = ErrorSanitizer.sanitize(e.message ?: "Failed to refresh fields")
                    )
                }
            } finally {
                if (currentCoroutineContext().isActive) {
                    val elapsed = System.currentTimeMillis() - startTime
                    if (elapsed < 350L) {
                        delay(350L - elapsed)
                    }
                }
                withContext(NonCancellable) {
                    _uiState.update { it.copy(isRefreshing = false) }
                }
            }
        }
    }

    fun clearActionMessage() {
        _uiState.update { it.copy(actionMessage = null) }
    }

    fun isNameUnique(name: String, excludeFieldId: String? = null): Boolean {
        val trimmed = name.trim().lowercase()
        return _uiState.value.fields.none {
            it.id != excludeFieldId && it.name.trim().lowercase() == trimmed
        }
    }

    fun createField(
        name: String,
        type: FieldType,
        isRequired: Boolean,
        configuration: FieldConfig?,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            onError("Field name cannot be empty.")
            return
        }
        if (!isNameUnique(trimmed)) {
            onError("A field with the name \"$trimmed\" already exists.")
            return
        }

        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val newField = FieldDefinition(
                    id = UUID.randomUUID().toString(),
                    databaseId = databaseId,
                    name = trimmed,
                    type = type,
                    position = _uiState.value.fields.size,
                    isRequired = isRequired,
                    configuration = configuration,
                    createdAtEpochMillis = now,
                    updatedAtEpochMillis = now
                )
                schemaRepository.createField(newField)
                val updated = schemaRepository.getFieldsForDatabase(databaseId).sortedBy { it.position }
                _uiState.update {
                    it.copy(fields = updated, actionMessage = "Field \"$trimmed\" created")
                }
                onSuccess()
            } catch (e: Exception) {
                onError(ErrorSanitizer.sanitize(e.message ?: "Failed to create field"))
            }
        }
    }

    fun updateField(
        field: FieldDefinition,
        name: String,
        isRequired: Boolean,
        configuration: FieldConfig?,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            onError("Field name cannot be empty.")
            return
        }
        if (!isNameUnique(trimmed, excludeFieldId = field.id)) {
            onError("A field with the name \"$trimmed\" already exists.")
            return
        }

        viewModelScope.launch {
            try {
                val updated = field.copy(
                    name = trimmed,
                    isRequired = isRequired,
                    configuration = configuration,
                    updatedAtEpochMillis = System.currentTimeMillis()
                )
                schemaRepository.updateField(updated)
                val list = schemaRepository.getFieldsForDatabase(databaseId).sortedBy { it.position }
                _uiState.update {
                    it.copy(fields = list, actionMessage = "Field updated")
                }
                onSuccess()
            } catch (e: Exception) {
                onError(ErrorSanitizer.sanitize(e.message ?: "Failed to update field"))
            }
        }
    }

    fun deleteField(field: FieldDefinition) {
        viewModelScope.launch {
            try {
                schemaRepository.deleteField(field.id)
                val list = schemaRepository.getFieldsForDatabase(databaseId).sortedBy { it.position }
                val reindexed = list.mapIndexed { index, f -> f.copy(position = index) }
                schemaRepository.updateFields(reindexed)
                _uiState.update {
                    it.copy(fields = reindexed, actionMessage = "Field \"${field.name}\" deleted")
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(actionMessage = "Failed to delete field: ${ErrorSanitizer.sanitize(e.message ?: "Unknown error")}")
                }
            }
        }
    }

    fun reorderFieldInMemory(fromIndex: Int, toIndex: Int): Boolean {
        if (fromIndex == toIndex) return false
        val currentList = _uiState.value.fields.toMutableList()
        if (fromIndex !in currentList.indices || toIndex !in currentList.indices) return false

        val item = currentList.removeAt(fromIndex)
        currentList.add(toIndex, item)
        val reordered = currentList.mapIndexed { idx, f -> f.copy(position = idx) }
        _uiState.update { it.copy(fields = reordered) }
        return true
    }

    fun saveFieldOrder() {
        val reordered = _uiState.value.fields
        viewModelScope.launch {
            try {
                schemaRepository.updateFields(reordered)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(errorMessage = ErrorSanitizer.sanitize(e.message ?: "Failed to save field order"))
                }
                loadFields()
            }
        }
    }

    fun moveField(fromIndex: Int, toIndex: Int) {
        if (reorderFieldInMemory(fromIndex, toIndex)) {
            saveFieldOrder()
        }
    }

    class Factory(
        private val databaseId: String,
        private val schemaRepository: SchemaRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FieldListViewModel(databaseId, schemaRepository) as T
        }
    }
}
