package com.flame26.vaultzero.feature.databases

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.flame26.vaultzero.core.error.ErrorSanitizer
import com.flame26.vaultzero.domain.model.DatabaseDefinition
import com.flame26.vaultzero.domain.repository.SchemaChangeEvent
import com.flame26.vaultzero.domain.repository.SchemaRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.UUID

@Immutable
data class DatabaseListUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val databases: List<DatabaseDefinition> = emptyList(),
    val errorMessage: String? = null,
    val searchQuery: String = "",
    val actionMessage: String? = null
) {
    val filteredDatabases: List<DatabaseDefinition>
        get() {
            if (searchQuery.isBlank()) return databases
            val query = searchQuery.trim().lowercase()
            return databases.filter {
                it.name.lowercase().contains(query) ||
                        it.description.lowercase().contains(query)
            }
        }
}

class DatabaseListViewModel(
    private val schemaRepository: SchemaRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DatabaseListUiState())
    val uiState: StateFlow<DatabaseListUiState> = _uiState.asStateFlow()

    init {
        loadDatabases()
        observeSchemaChanges()
    }

    private fun observeSchemaChanges() {
        viewModelScope.launch {
            schemaRepository.schemaChanges.collect { event ->
                when (event) {
                    is SchemaChangeEvent.DatabaseCreated -> {
                        val current = _uiState.value.databases
                        if (current.none { it.id == event.database.id }) {
                            val updated = (current + event.database).sortedWith(
                                compareBy<DatabaseDefinition> { it.createdAtEpochMillis }.thenBy { it.id }
                            )
                            _uiState.update { it.copy(databases = updated) }
                        }
                    }
                    is SchemaChangeEvent.DatabaseUpdated -> {
                        val current = _uiState.value.databases
                        val idx = current.indexOfFirst { it.id == event.database.id }
                        if (idx >= 0) {
                            val updated = current.toMutableList()
                            updated[idx] = event.database
                            _uiState.update { it.copy(databases = updated) }
                        }
                    }
                    is SchemaChangeEvent.DatabaseDeleted -> {
                        val current = _uiState.value.databases
                        val updated = current.filter { it.id != event.databaseId }
                        _uiState.update { it.copy(databases = updated) }
                    }
                    is SchemaChangeEvent.AllDatabasesInvalidated -> {
                        loadDatabases()
                    }
                    else -> Unit
                }
            }
        }
    }

    fun loadDatabases() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, isRefreshing = false, errorMessage = null) }
            try {
                val list = schemaRepository.getAllDatabases()
                _uiState.update { it.copy(isLoading = false, databases = list) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = ErrorSanitizer.sanitize(e.message ?: "Failed to load databases")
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
                val list = schemaRepository.getAllDatabases()
                _uiState.update { it.copy(databases = list) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        errorMessage = ErrorSanitizer.sanitize(e.message ?: "Failed to refresh databases")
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

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun clearActionMessage() {
        _uiState.update { it.copy(actionMessage = null) }
    }

    fun createDatabase(name: String, description: String, onSuccess: () -> Unit = {}) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val db = DatabaseDefinition(
                    id = UUID.randomUUID().toString(),
                    name = trimmed,
                    description = description.trim(),
                    fields = emptyList(),
                    createdAtEpochMillis = now,
                    updatedAtEpochMillis = now
                )
                schemaRepository.createDatabase(db)
                val list = schemaRepository.getAllDatabases()
                _uiState.update {
                    it.copy(databases = list, actionMessage = "Database created")
                }
                onSuccess()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        actionMessage = "Failed to create database: ${ErrorSanitizer.sanitize(e.message ?: "Unknown error")}"
                    )
                }
            }
        }
    }

    fun updateDatabase(
        database: DatabaseDefinition,
        name: String,
        description: String,
        onSuccess: () -> Unit = {}
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            try {
                val updated = database.copy(
                    name = trimmed,
                    description = description.trim(),
                    updatedAtEpochMillis = System.currentTimeMillis()
                )
                schemaRepository.updateDatabase(updated)
                val list = schemaRepository.getAllDatabases()
                _uiState.update {
                    it.copy(databases = list, actionMessage = "Database updated")
                }
                onSuccess()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        actionMessage = "Failed to update database: ${ErrorSanitizer.sanitize(e.message ?: "Unknown error")}"
                    )
                }
            }
        }
    }

    fun deleteDatabase(id: String) {
        viewModelScope.launch {
            try {
                schemaRepository.deleteDatabase(id)
                val list = schemaRepository.getAllDatabases()
                _uiState.update {
                    it.copy(databases = list, actionMessage = "Database deleted")
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        actionMessage = "Failed to delete database: ${ErrorSanitizer.sanitize(e.message ?: "Unknown error")}"
                    )
                }
            }
        }
    }

    class Factory(private val schemaRepository: SchemaRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DatabaseListViewModel(schemaRepository) as T
        }
    }
}
