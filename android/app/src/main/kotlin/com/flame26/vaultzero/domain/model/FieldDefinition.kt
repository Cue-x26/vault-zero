package com.flame26.vaultzero.domain.model

import androidx.compose.runtime.Immutable

@Immutable
data class FieldDefinition(
    val id: String,
    val databaseId: String,
    val name: String,
    val type: FieldType,
    val position: Int,
    val isRequired: Boolean = false,
    val configuration: FieldConfig? = null,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val updatedAtEpochMillis: Long = System.currentTimeMillis()
)
