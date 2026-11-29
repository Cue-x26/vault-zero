package com.flame26.vaultzero.domain.model

import androidx.compose.runtime.Immutable
import java.util.Date

@Immutable
data class DatabaseDefinition(
    val id: String,
    val name: String,
    val description: String = "",
    val fields: List<FieldDefinition> = emptyList(),
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val updatedAtEpochMillis: Long = System.currentTimeMillis()
) {
    val createdAt: Date get() = Date(createdAtEpochMillis)
    val updatedAt: Date get() = Date(updatedAtEpochMillis)
}
