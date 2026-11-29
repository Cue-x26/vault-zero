package com.flame26.vaultzero.domain.model

import androidx.compose.runtime.Immutable
import java.util.Date

@Immutable
data class Record(
    val id: String,
    val databaseId: String,
    val values: Map<String, FieldValue> = emptyMap(),
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val updatedAtEpochMillis: Long = System.currentTimeMillis()
) {
    val createdAt: Date get() = Date(createdAtEpochMillis)
    val updatedAt: Date get() = Date(updatedAtEpochMillis)
}

@Immutable
data class RecordCursor(
    val createdAtEpochMillis: Long,
    val id: String
)

@Immutable
data class RecordPage(
    val records: List<Record>,
    val nextCursor: RecordCursor?,
    val hasMore: Boolean
)
