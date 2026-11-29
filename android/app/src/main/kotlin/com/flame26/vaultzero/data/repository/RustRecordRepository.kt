package com.flame26.vaultzero.data.repository

import com.flame26.vaultzero.core.engine.RustEngine
import com.flame26.vaultzero.domain.model.Record
import com.flame26.vaultzero.domain.model.RecordCursor
import com.flame26.vaultzero.domain.model.RecordPage
import com.flame26.vaultzero.domain.repository.RecordChangeEvent
import com.flame26.vaultzero.domain.repository.RecordRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Rust-backed implementation of [RecordRepository] utilizing the native VaultCore engine
 * through [RustEngine] via UniFFI.
 */
class RustRecordRepository(
    private val rustEngine: RustEngine,
    private val dbPathProvider: () -> String
) : RecordRepository {

    private val _recordChanges = MutableSharedFlow<RecordChangeEvent>(extraBufferCapacity = 64)
    override val recordChanges: Flow<RecordChangeEvent> = _recordChanges.asSharedFlow()

    override fun notifyChange(event: RecordChangeEvent) {
        _recordChanges.tryEmit(event)
    }

    private val dbPath: String
        get() = dbPathProvider()

    override suspend fun saveRecord(record: Record) {
        rustEngine.dbSaveRecord(dbPath, record).getOrThrow()
        _recordChanges.tryEmit(RecordChangeEvent.RecordSaved(record))
    }

    override suspend fun saveRecordsBatch(records: List<Record>) {
        rustEngine.dbSaveRecordsBatch(dbPath, records).getOrThrow()
        val dbId = records.firstOrNull()?.databaseId ?: ""
        _recordChanges.tryEmit(RecordChangeEvent.RecordsBatchSaved(dbId, records))
    }

    override suspend fun deleteRecord(id: String) {
        rustEngine.dbDeleteRecord(dbPath, id).getOrThrow()
        _recordChanges.tryEmit(RecordChangeEvent.RecordDeleted(recordId = id))
    }

    override suspend fun getRecord(id: String): Record? {
        return rustEngine.dbGetRecord(dbPath, id).getOrThrow()
    }

    override suspend fun getRecordsForDatabase(databaseId: String): List<Record> {
        val allRecords = mutableListOf<Record>()
        var cursor: RecordCursor? = null
        var hasMore = true
        while (hasMore) {
            val page = getRecordsPage(databaseId, limit = 500, after = cursor)
            allRecords.addAll(page.records)
            hasMore = page.hasMore
            cursor = page.nextCursor
        }
        return allRecords
    }

    override suspend fun getRecordsPage(
        databaseId: String,
        limit: Int,
        after: RecordCursor?
    ): RecordPage {
        return rustEngine.dbGetRecordsPage(
            dbPath = dbPath,
            databaseId = databaseId,
            limit = limit,
            afterCreatedAt = after?.createdAtEpochMillis,
            afterId = after?.id
        ).getOrThrow()
    }
}
