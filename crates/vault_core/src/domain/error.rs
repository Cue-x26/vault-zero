/// Unified errors that can occur across VaultCore (domain, storage, IO, and validation).
#[derive(uniffi::Error, thiserror::Error, Debug, PartialEq, Eq)]
pub enum VaultCoreError {
    #[error("Internal engine error: {detail}")]
    Internal { detail: String },

    #[error("Initialization failed: {detail}")]
    InitializationFailed { detail: String },

    #[error("Invalid argument: {field} - {reason}")]
    InvalidArgument { field: String, reason: String },

    #[error("Validation failed: {detail}")]
    Validation { detail: String },

    #[error("Database not found: {id}")]
    DatabaseNotFound { id: String },

    #[error("Field not found: {id}")]
    FieldNotFound { id: String },

    #[error("Record not found: {id}")]
    RecordNotFound { id: String },

    #[error("Type mismatch for field {field_id}: expected {expected}, got {actual}")]
    TypeMismatch {
        field_id: String,
        expected: String,
        actual: String,
    },

    #[error("Required field '{field_name}' ({field_id}) is missing or empty")]
    RequiredFieldMissing {
        field_id: String,
        field_name: String,
    },

    #[error("Cross-database constraint violation: {detail}")]
    CrossDatabaseViolation { detail: String },

    #[error("Storage error: {detail}")]
    Storage { detail: String },

    #[error("Import/Export error: {detail}")]
    ImportExport { detail: String },

    #[error("Backup error: {detail}")]
    Backup { detail: String },
}

impl From<rusqlite::Error> for VaultCoreError {
    fn from(err: rusqlite::Error) -> Self {
        VaultCoreError::Storage {
            detail: err.to_string(),
        }
    }
}

impl From<rusqlite::types::FromSqlError> for VaultCoreError {
    fn from(err: rusqlite::types::FromSqlError) -> Self {
        VaultCoreError::Storage {
            detail: err.to_string(),
        }
    }
}

impl From<serde_json::Error> for VaultCoreError {
    fn from(err: serde_json::Error) -> Self {
        VaultCoreError::Backup {
            detail: err.to_string(),
        }
    }
}

impl From<std::io::Error> for VaultCoreError {
    fn from(err: std::io::Error) -> Self {
        VaultCoreError::ImportExport {
            detail: err.to_string(),
        }
    }
}
