package com.flame26.vaultzero.domain.repository

import com.flame26.vaultzero.domain.model.Record
import com.flame26.vaultzero.domain.model.RecordCursor
import com.flame26.vaultzero.domain.model.RecordPage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

sealed interface RecordChangeEvent {
    data class RecordSaved(val record: Record) : RecordChangeEvent
    data class RecordDeleted(val recordId: String, val databaseId: String? = null) : RecordChangeEvent
    data class RecordsBatchSaved(val databaseId: String, val records: List<Record>) : RecordChangeEvent
    data class AllRecordsInvalidated(val databaseId: String? = null) : RecordChangeEvent
}

interface RecordRepository {
    val recordChanges: Flow<RecordChangeEvent>
        get() = emptyFlow()

    fun notifyChange(event: RecordChangeEvent) {}

    suspend fun saveRecord(record: Record)
    suspend fun saveRecordsBatch(records: List<Record>)
    suspend fun deleteRecord(id: String)
    suspend fun getRecord(id: String): Record?
    suspend fun getRecordsForDatabase(databaseId: String): List<Record>
    suspend fun getRecordsPage(databaseId: String, limit: Int = 50, after: RecordCursor? = null): RecordPage
}
