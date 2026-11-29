package com.flame26.vaultzero.feature.records

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.flame26.vaultzero.core.error.ErrorSanitizer
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldValue
import com.flame26.vaultzero.domain.model.Record
import com.flame26.vaultzero.domain.repository.RecordRepository
import com.flame26.vaultzero.domain.repository.SchemaChangeEvent
import com.flame26.vaultzero.domain.repository.SchemaRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Date
import java.util.UUID

data class RecordFormUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val fields: List<FieldDefinition> = emptyList(),
    val initialRecord: Record? = null,
    val currentValues: Map<String, Any?> = emptyMap(),
    val errorMessage: String? = null
)

class RecordFormViewModel(
    private val databaseId: String,
    private val recordId: String?,
    private val schemaRepository: SchemaRepository,
    private val recordRepository: RecordRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(RecordFormUiState())
    val uiState: StateFlow<RecordFormUiState> = _uiState.asStateFlow()

    private var initialValues: Map<String, Any?> = emptyMap()

    init {
        loadData()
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
                    else -> Unit
                }
            }
        }
    }

    private fun loadData() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val fields = schemaRepository.getFieldsForDatabase(databaseId).sortedBy { it.position }
                val record = recordId?.let { id -> recordRepository.getRecord(id) }

                val values = mutableMapOf<String, Any?>()
                for (field in fields) {
                    val fv = record?.values?.get(field.id)
                    values[field.id] = fv?.value
                }
                initialValues = values.toMap()

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        fields = fields,
                        initialRecord = record,
                        currentValues = values
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = ErrorSanitizer.sanitize(e.message ?: "Failed to load form")
                    )
                }
            }
        }
    }

    fun onFieldValueChange(fieldId: String, value: Any?) {
        _uiState.update { state ->
            val updated = state.currentValues.toMutableMap()
            updated[fieldId] = value
            state.copy(currentValues = updated)
        }
    }

    fun isDirty(): Boolean {
        val current = _uiState.value.currentValues
        for ((k, v) in current) {
            val init = initialValues[k]
            if (init == null && v == null) continue
            if (init == null && (v is String && v.isBlank())) continue
            if (v == null && (init is String && init.isBlank())) continue
            if (init != v) return true
        }
        return false
    }

    fun saveRecord(onSuccess: () -> Unit, onError: (String) -> Unit) {
        val state = _uiState.value
        val fields = state.fields
        val values = state.currentValues
        val recId = state.initialRecord?.id ?: UUID.randomUUID().toString()
        val fieldValuesMap = mutableMapOf<String, FieldValue>()

        try {
            for (field in fields) {
                val raw = values[field.id]
                val valueId = state.initialRecord?.values?.get(field.id)?.id ?: UUID.randomUUID().toString()
                val fv = FieldValue.fromUserInput(valueId, recId, field, raw)
                if (fv != null) {
                    fieldValuesMap[field.id] = fv
                }
            }
        } catch (e: IllegalArgumentException) {
            onError(e.message ?: "Invalid field value.")
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            try {
                val nowEpoch = System.currentTimeMillis()
                val record = Record(
                    id = recId,
                    databaseId = databaseId,
                    values = fieldValuesMap,
                    createdAtEpochMillis = state.initialRecord?.createdAtEpochMillis ?: nowEpoch,
                    updatedAtEpochMillis = nowEpoch
                )

                recordRepository.saveRecord(record)
                _uiState.update { it.copy(isSaving = false) }
                onSuccess()
            } catch (e: Exception) {
                _uiState.update { it.copy(isSaving = false) }
                onError(ErrorSanitizer.sanitize(e.message ?: "Failed to save record"))
            }
        }
    }

    class Factory(
        private val databaseId: String,
        private val recordId: String?,
        private val schemaRepository: SchemaRepository,
        private val recordRepository: RecordRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RecordFormViewModel(databaseId, recordId, schemaRepository, recordRepository) as T
        }
    }
}
