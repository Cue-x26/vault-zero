package com.flame26.vaultzero.feature.records

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.flame26.vaultzero.core.error.ErrorSanitizer
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.model.FieldDefinition
import com.flame26.vaultzero.domain.model.FieldValue
import com.flame26.vaultzero.domain.model.Record
import com.flame26.vaultzero.domain.model.RecordCursor
import com.flame26.vaultzero.domain.repository.RecordChangeEvent
import com.flame26.vaultzero.domain.repository.RecordRepository
import com.flame26.vaultzero.domain.repository.SchemaChangeEvent
import com.flame26.vaultzero.domain.repository.SchemaRepository
import com.flame26.vaultzero.domain.service.ExportService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class RecordSortOrder {
    NewestFirst,
    OldestFirst,
    PrimaryAscending,
    PrimaryDescending
}

enum class RecordViewMode {
    CARDS,
    SPREADSHEET
}

@Immutable
data class RecordListUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isFetchingMore: Boolean = false,
    val database: DatabaseDefinition? = null,
    val fields: List<FieldDefinition> = emptyList(),
    val records: List<Record> = emptyList(),
    val filteredRecords: List<Record> = emptyList(),
    val searchQuery: String = "",
    val sortOrder: RecordSortOrder = RecordSortOrder.NewestFirst,
    val viewMode: RecordViewMode = RecordViewMode.CARDS,
    val hasMore: Boolean = false,
    val errorMessage: String? = null,
    val actionMessage: String? = null,
    val isExporting: Boolean = false,
    val exportedFile: File? = null
) {
    /**
     * Backward-compatible alias returning the precomputed filtered and sorted records in O(1)
     * without performing any main-thread computation during Compose recomposition passes.
     */
    val filteredAndSortedRecords: List<Record>
        get() = filteredRecords
}

class RecordListViewModel(
    private val databaseId: String,
    private val schemaRepository: SchemaRepository,
    private val recordRepository: RecordRepository,
    private val exportService: ExportService,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private val _records = MutableStateFlow<List<Record>>(emptyList())
    private val _searchQuery = MutableStateFlow("")
    private val _sortOrder = MutableStateFlow(RecordSortOrder.NewestFirst)
    private val _fields = MutableStateFlow<List<FieldDefinition>>(emptyList())

    private val _uiState = MutableStateFlow(RecordListUiState())
    val uiState: StateFlow<RecordListUiState> = _uiState.asStateFlow()

    private var nextCursor: RecordCursor? = null

    init {
        // Observe search query, sort order, records, and fields on background dispatcher
        viewModelScope.launch(defaultDispatcher) {
            combine(_records, _searchQuery, _sortOrder, _fields) { records, query, sortOrder, fields ->
                withContext(defaultDispatcher) {
                    computeFilteredAndSorted(records, query, sortOrder, fields)
                }
            }.collect { filtered ->
                _uiState.update { it.copy(filteredRecords = filtered) }
            }
        }
        loadInitial()
        observeSchemaChanges()
        observeRecordChanges()
    }

    private fun observeSchemaChanges() {
        viewModelScope.launch {
            schemaRepository.schemaChanges.collect { event ->
                when (event) {
                    is SchemaChangeEvent.FieldCreated -> {
                        if (event.field.databaseId == databaseId) {
                            val current = _fields.value.toMutableList()
                            val idx = current.indexOfFirst { it.id == event.field.id }
                            if (idx >= 0) {
                                current[idx] = event.field
                            } else {
                                current.add(event.field)
                            }
                            val sorted = current.sortedBy { it.position }
                            _fields.value = sorted
                            _uiState.update { it.copy(fields = sorted) }
                        }
                    }
                    is SchemaChangeEvent.FieldUpdated -> {
                        if (event.field.databaseId == databaseId) {
                            val current = _fields.value.toMutableList()
                            val idx = current.indexOfFirst { it.id == event.field.id }
                            if (idx >= 0) {
                                current[idx] = event.field
                                val sorted = current.sortedBy { it.position }
                                _fields.value = sorted
                                _uiState.update { it.copy(fields = sorted) }
                            }
                        }
                    }
                    is SchemaChangeEvent.FieldsUpdated -> {
                        if (event.databaseId == databaseId || (event.databaseId.isEmpty() && event.fields.any { it.databaseId == databaseId })) {
                            val matching = if (event.databaseId.isNotEmpty()) event.fields else event.fields.filter { it.databaseId == databaseId }
                            val sorted = matching.sortedBy { it.position }
                            _fields.value = sorted
                            _uiState.update { it.copy(fields = sorted) }
                        }
                    }
                    is SchemaChangeEvent.FieldDeleted -> {
                        if (event.databaseId.isEmpty() || event.databaseId == databaseId) {
                            val current = _fields.value
                            if (current.any { it.id == event.fieldId }) {
                                val updatedFields = current.filter { it.id != event.fieldId }
                                _fields.value = updatedFields
                                val updatedRecords = _records.value.map { rec ->
                                    if (rec.values.containsKey(event.fieldId)) {
                                        rec.copy(values = rec.values - event.fieldId)
                                    } else {
                                        rec
                                    }
                                }
                                _records.value = updatedRecords
                                _uiState.update { it.copy(fields = updatedFields, records = updatedRecords) }
                            }
                        }
                    }
                    is SchemaChangeEvent.DatabaseUpdated -> {
                        if (event.database.id == databaseId) {
                            _uiState.update { it.copy(database = event.database) }
                        }
                    }
                    is SchemaChangeEvent.AllDatabasesInvalidated -> {
                        loadInitial()
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun observeRecordChanges() {
        viewModelScope.launch {
            recordRepository.recordChanges.collect { event ->
                when (event) {
                    is RecordChangeEvent.RecordSaved -> {
                        if (event.record.databaseId == databaseId) {
                            val current = _records.value
                            val idx = current.indexOfFirst { it.id == event.record.id }
                            val updated = if (idx >= 0) {
                                if (current[idx] == event.record) {
                                    current
                                } else {
                                    current.toMutableList().apply { set(idx, event.record) }
                                }
                            } else {
                                listOf(event.record) + current
                            }
                            if (updated !== current) {
                                _records.value = updated
                                _uiState.update { it.copy(records = updated) }
                            }
                        }
                    }
                    is RecordChangeEvent.RecordDeleted -> {
                        if (event.databaseId == null || event.databaseId == databaseId) {
                            val current = _records.value
                            if (current.any { it.id == event.recordId }) {
                                val updated = current.filter { it.id != event.recordId }
                                _records.value = updated
                                _uiState.update { it.copy(records = updated) }
                            }
                        }
                    }
                    is RecordChangeEvent.RecordsBatchSaved -> {
                        if (event.databaseId == databaseId) {
                            if (event.records.size <= 5) {
                                var current = _records.value
                                for (rec in event.records) {
                                    val idx = current.indexOfFirst { it.id == rec.id }
                                    current = if (idx >= 0) {
                                        current.toMutableList().apply { set(idx, rec) }
                                    } else {
                                        listOf(rec) + current
                                    }
                                }
                                _records.value = current
                                _uiState.update { it.copy(records = current) }
                            } else {
                                loadInitial()
                            }
                        }
                    }
                    is RecordChangeEvent.AllRecordsInvalidated -> {
                        if (event.databaseId == null || event.databaseId == databaseId) {
                            loadInitial()
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val INITIAL_PAGE_SIZE = 200
        const val SUBSEQUENT_PAGE_SIZE = 100
    }

    fun loadInitial() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, isRefreshing = false, errorMessage = null) }
            try {
                val db = schemaRepository.getDatabase(databaseId)
                val fields = schemaRepository.getFieldsForDatabase(databaseId).sortedBy { it.position }
                val firstPage = recordRepository.getRecordsPage(
                    databaseId = databaseId,
                    limit = INITIAL_PAGE_SIZE,
                    after = null
                )
                nextCursor = firstPage.nextCursor

                _fields.value = fields
                _records.value = firstPage.records

                val initialFiltered = withContext(defaultDispatcher) {
                    computeFilteredAndSorted(firstPage.records, _searchQuery.value, _sortOrder.value, fields)
                }

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        database = db,
                        fields = fields,
                        records = firstPage.records,
                        filteredRecords = initialFiltered,
                        hasMore = firstPage.hasMore
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = ErrorSanitizer.sanitize(e.message ?: "Failed to load records")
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
                val fields = schemaRepository.getFieldsForDatabase(databaseId).sortedBy { it.position }
                val firstPage = recordRepository.getRecordsPage(
                    databaseId = databaseId,
                    limit = INITIAL_PAGE_SIZE,
                    after = null
                )
                nextCursor = firstPage.nextCursor

                _fields.value = fields
                _records.value = firstPage.records

                val initialFiltered = withContext(defaultDispatcher) {
                    computeFilteredAndSorted(firstPage.records, _searchQuery.value, _sortOrder.value, fields)
                }

                _uiState.update {
                    it.copy(
                        database = db,
                        fields = fields,
                        records = firstPage.records,
                        filteredRecords = initialFiltered,
                        hasMore = firstPage.hasMore
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        errorMessage = ErrorSanitizer.sanitize(e.message ?: "Failed to refresh records")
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

    fun loadMore() {
        if (!_uiState.value.hasMore || _uiState.value.isFetchingMore || nextCursor == null) return

        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingMore = true) }
            try {
                val page = recordRepository.getRecordsPage(
                    databaseId = databaseId,
                    limit = SUBSEQUENT_PAGE_SIZE,
                    after = nextCursor
                )
                nextCursor = page.nextCursor
                val current = _records.value
                val existingIds = current.asSequence().map { it.id }.toHashSet()
                val appended = page.records.filter { it.id !in existingIds }
                val combined = current + appended
                val combinedFiltered = withContext(defaultDispatcher) {
                    computeFilteredAndSorted(combined, _searchQuery.value, _sortOrder.value, _fields.value)
                }
                _records.value = combined

                _uiState.update {
                    it.copy(
                        isFetchingMore = false,
                        records = combined,
                        filteredRecords = combinedFiltered,
                        hasMore = page.hasMore
                    )
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    _uiState.update { it.copy(isFetchingMore = false) }
                }
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isFetchingMore = false,
                        actionMessage = ErrorSanitizer.sanitize(e.message ?: "Failed to load more records")
                    )
                }
            }
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setSortOrder(order: RecordSortOrder) {
        _sortOrder.value = order
        _uiState.update { it.copy(sortOrder = order) }
    }

    fun toggleViewMode() {
        _uiState.update {
            val next = if (it.viewMode == RecordViewMode.CARDS) RecordViewMode.SPREADSHEET else RecordViewMode.CARDS
            it.copy(viewMode = next)
        }
    }

    fun setViewMode(mode: RecordViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
    }

    fun clearActionMessage() {
        _uiState.update { it.copy(actionMessage = null, exportedFile = null) }
    }

    /**
     * Isolates cell editing: updates the target field in the database and updates only
     * the affected record in the in-memory list without triggering full list reloads.
     */
    fun updateRecordCell(recordId: String, fieldId: String, newValue: Any?) {
        viewModelScope.launch(ioDispatcher) {
            try {
                val currentRecords = _records.value
                val targetRecord = currentRecords.firstOrNull { it.id == recordId } ?: return@launch
                val field = _fields.value.firstOrNull { it.id == fieldId } ?: return@launch

                val existingValueId = targetRecord.values[fieldId]?.id ?: UUID.randomUUID().toString()
                val newFieldValue = FieldValue.fromUserInput(existingValueId, recordId, field, newValue)

                val updatedValues = targetRecord.values.toMutableMap()
                if (newFieldValue != null) {
                    updatedValues[fieldId] = newFieldValue
                } else {
                    updatedValues.remove(fieldId)
                }
                val now = System.currentTimeMillis()
                val updatedRecord = targetRecord.copy(
                    values = updatedValues,
                    updatedAtEpochMillis = now
                )

                recordRepository.saveRecord(updatedRecord)

                withContext(defaultDispatcher) {
                    val list = _records.value
                    val idx = list.indexOfFirst { it.id == recordId }
                    if (idx >= 0) {
                        val mutableList = list.toMutableList()
                        mutableList[idx] = updatedRecord
                        _records.value = mutableList
                        _uiState.update { it.copy(records = mutableList) }
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        actionMessage = "Failed to update cell: ${ErrorSanitizer.sanitize(e.message ?: "Unknown error")}"
                    )
                }
            }
        }
    }

    fun deleteRecord(recordId: String) {
        viewModelScope.launch {
            try {
                recordRepository.deleteRecord(recordId)
                val current = _records.value
                val updated = current.filter { it.id != recordId }
                _records.value = updated

                _uiState.update { state ->
                    state.copy(
                        records = updated,
                        actionMessage = "Record deleted"
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        actionMessage = "Failed to delete record: ${ErrorSanitizer.sanitize(e.message ?: "Unknown error")}"
                    )
                }
            }
        }
    }

    fun exportToCsv(onReady: (File) -> Unit) {
        val db = _uiState.value.database ?: return
        val fields = _uiState.value.fields
        if (_uiState.value.records.isEmpty()) {
            _uiState.update { it.copy(actionMessage = "Cannot export a database with no records.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            try {
                val file = exportService.exportToCsv(db, fields)
                _uiState.update { it.copy(isExporting = false, exportedFile = file) }
                onReady(file)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        actionMessage = "Export failed: ${ErrorSanitizer.sanitize(e.message ?: "Unknown error")}"
                    )
                }
            }
        }
    }

    fun exportToExcel(onReady: (File) -> Unit) {
        val db = _uiState.value.database ?: return
        val fields = _uiState.value.fields
        if (_uiState.value.records.isEmpty()) {
            _uiState.update { it.copy(actionMessage = "Cannot export a database with no records.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            try {
                val file = exportService.exportToExcel(db, fields)
                _uiState.update { it.copy(isExporting = false, exportedFile = file) }
                onReady(file)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        actionMessage = "Export failed: ${ErrorSanitizer.sanitize(e.message ?: "Unknown error")}"
                    )
                }
            }
        }
    }

    private fun computeFilteredAndSorted(
        records: List<Record>,
        searchQuery: String,
        sortOrder: RecordSortOrder,
        fields: List<FieldDefinition>
    ): List<Record> {
        val query = searchQuery.trim().lowercase()
        val filtered = if (query.isEmpty()) {
            records
        } else {
            records.filter { r ->
                r.values.values.any { v ->
                    v.rawValue?.toString()?.lowercase()?.contains(query) == true
                }
            }
        }

        val primaryFieldId = fields.firstOrNull()?.id
        return when (sortOrder) {
            RecordSortOrder.NewestFirst -> filtered.sortedWith(
                compareByDescending<Record> { it.createdAtEpochMillis }
                    .thenByDescending { it.id }
            )
            RecordSortOrder.OldestFirst -> filtered.sortedWith(
                compareBy<Record> { it.createdAtEpochMillis }
                    .thenBy { it.id }
            )
            RecordSortOrder.PrimaryAscending -> {
                if (primaryFieldId == null) {
                    filtered
                } else {
                    filtered.sortedWith(
                        compareBy<Record> {
                            it.values[primaryFieldId]?.rawValue?.toString()?.lowercase() ?: ""
                        }.thenBy { it.id }
                    )
                }
            }
            RecordSortOrder.PrimaryDescending -> {
                if (primaryFieldId == null) {
                    filtered
                } else {
                    filtered.sortedWith(
                        compareByDescending<Record> {
                            it.values[primaryFieldId]?.rawValue?.toString()?.lowercase() ?: ""
                        }.thenByDescending { it.id }
                    )
                }
            }
        }
    }

    class Factory(
        private val databaseId: String,
        private val schemaRepository: SchemaRepository,
        private val recordRepository: RecordRepository,
        private val exportService: ExportService
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RecordListViewModel(databaseId, schemaRepository, recordRepository, exportService) as T
        }
    }
}
