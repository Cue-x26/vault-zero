package com.flame26.vaultzero.feature.databases

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.flame26.vaultzero.core.designsystem.AppRadius
import com.flame26.vaultzero.core.designsystem.AppSpacing
import com.flame26.vaultzero.core.designsystem.VaultButtonDefaults
import com.flame26.vaultzero.core.designsystem.VaultTextFieldDefaults
import com.flame26.vaultzero.domain.model.DatabaseDefinition

@Composable
fun DatabaseFormDialog(
    initialDatabase: DatabaseDefinition? = null,
    onDismissRequest: () -> Unit,
    onConfirm: (name: String, description: String) -> Unit
) {
    var name by remember { mutableStateOf(initialDatabase?.name ?: "") }
    var description by remember { mutableStateOf(initialDatabase?.description ?: "") }
    val isEditing = initialDatabase != null

    val isNameValid = name.trim().isNotEmpty() && name.trim().length <= 60

    AlertDialog(
        onDismissRequest = onDismissRequest,
        shape = AppRadius.dialog,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        title = {
            Text(
                text = if (isEditing) "Edit Database" else "Create Database",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.SemiBold
                )
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (isEditing) {
                        "Update the database name and description."
                    } else {
                        "Create a new database to organize and manage your records."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(AppSpacing.lg))

                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 60) name = it },
                    label = { Text("Name") },
                    placeholder = { Text("e.g. Movies") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Storage,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    singleLine = true,
                    isError = name.isNotEmpty() && name.trim().isEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = VaultTextFieldDefaults.shape,
                    colors = VaultTextFieldDefaults.colors()
                )

                Spacer(modifier = Modifier.height(AppSpacing.md))

                OutlinedTextField(
                    value = description,
                    onValueChange = { if (it.length <= 255) description = it },
                    label = { Text("Description (Optional)") },
                    placeholder = { Text("e.g. My favorite films") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Notes,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                    shape = VaultTextFieldDefaults.shape,
                    colors = VaultTextFieldDefaults.colors()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isNameValid) {
                        onConfirm(name.trim(), description.trim())
                    }
                },
                enabled = isNameValid,
                shape = VaultButtonDefaults.buttonShape
            ) {
                Text(if (isEditing) "Save" else "Create")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                shape = VaultButtonDefaults.buttonShape
            ) {
                Text("Cancel")
            }
        }
    )
}
