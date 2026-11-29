use serde::{Deserialize, Serialize};
use std::sync::atomic::{AtomicU64, Ordering};

static NEXT_ID_SEQ: AtomicU64 = AtomicU64::new(1);

/// Generates a collision-resistant unique identifier with a descriptive prefix.
pub fn next_unique_id(prefix: &str) -> String {
    let seq = NEXT_ID_SEQ.fetch_add(1, Ordering::Relaxed);
    format!("{}_{}_{}", prefix, system_time_millis(), seq)
}

/// Supported field types in Vault Zero.
#[derive(uniffi::Enum, Serialize, Deserialize, Debug, Clone, Copy, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub enum CoreFieldType {
    Text,
    LongText,
    Integer,
    Decimal,
    Boolean,
    Date,
    DateTime,
    Choice,
}

impl CoreFieldType {
    pub fn as_serialized_str(&self) -> &'static str {
        match self {
            CoreFieldType::Text => "text",
            CoreFieldType::LongText => "longText",
            CoreFieldType::Integer => "integer",
            CoreFieldType::Decimal => "decimal",
            CoreFieldType::Boolean => "boolean",
            CoreFieldType::Date => "date",
            CoreFieldType::DateTime => "dateTime",
            CoreFieldType::Choice => "choice",
        }
    }

    pub fn from_serialized_str(s: &str) -> Option<Self> {
        match s.to_lowercase().as_str() {
            "text" => Some(CoreFieldType::Text),
            "longtext" => Some(CoreFieldType::LongText),
            "integer" => Some(CoreFieldType::Integer),
            "decimal" => Some(CoreFieldType::Decimal),
            "boolean" => Some(CoreFieldType::Boolean),
            "date" => Some(CoreFieldType::Date),
            "datetime" | "date_time" => Some(CoreFieldType::DateTime),
            "choice" => Some(CoreFieldType::Choice),
            _ => None,
        }
    }
}

/// Typed values for dynamic fields.
#[derive(uniffi::Enum, Serialize, Deserialize, Debug, Clone, PartialEq)]
#[serde(tag = "type", content = "value", rename_all = "camelCase")]
pub enum CoreFieldValue {
    Text { text_value: String },
    LongText { text_value: String },
    Integer { int_value: i64 },
    Decimal { dec_value: f64 },
    Boolean { bool_value: bool },
    Date { epoch_millis: i64 },
    DateTime { epoch_millis: i64 },
    Choice { choice_value: String },
}

impl CoreFieldValue {
    pub fn field_type(&self) -> CoreFieldType {
        match self {
            CoreFieldValue::Text { .. } => CoreFieldType::Text,
            CoreFieldValue::LongText { .. } => CoreFieldType::LongText,
            CoreFieldValue::Integer { .. } => CoreFieldType::Integer,
            CoreFieldValue::Decimal { .. } => CoreFieldType::Decimal,
            CoreFieldValue::Boolean { .. } => CoreFieldType::Boolean,
            CoreFieldValue::Date { .. } => CoreFieldType::Date,
            CoreFieldValue::DateTime { .. } => CoreFieldType::DateTime,
            CoreFieldValue::Choice { .. } => CoreFieldType::Choice,
        }
    }

    pub fn is_empty_value(&self) -> bool {
        match self {
            CoreFieldValue::Text { text_value } => text_value.trim().is_empty(),
            CoreFieldValue::LongText { text_value } => text_value.trim().is_empty(),
            CoreFieldValue::Choice { choice_value } => choice_value.trim().is_empty(),
            _ => false,
        }
    }

    pub fn as_display_string(&self) -> String {
        match self {
            CoreFieldValue::Text { text_value } => text_value.clone(),
            CoreFieldValue::LongText { text_value } => text_value.clone(),
            CoreFieldValue::Integer { int_value } => int_value.to_string(),
            CoreFieldValue::Decimal { dec_value } => dec_value.to_string(),
            CoreFieldValue::Boolean { bool_value } => bool_value.to_string(),
            CoreFieldValue::Date { epoch_millis } => {
                crate::domain::time::epoch_millis_to_date_str(*epoch_millis)
            }
            CoreFieldValue::DateTime { epoch_millis } => {
                crate::domain::time::epoch_millis_to_datetime_str(*epoch_millis)
            }
            CoreFieldValue::Choice { choice_value } => choice_value.clone(),
        }
    }
}

/// Summary metadata produced by validating a `.vzbackup` JSON payload.
#[derive(uniffi::Record, Debug, Clone, PartialEq, Eq)]
pub struct CoreBackupSummary {
    pub backup_format_version: i64,
    pub app_version: String,
    pub export_date: String,
    pub database_count: u32,
    pub field_count: u32,
    pub record_count: u32,
}

/// Field definition schema within a database.
#[derive(uniffi::Record, Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
pub struct CoreFieldDefinition {
    pub id: String,
    pub database_id: String,
    pub name: String,
    pub field_type: CoreFieldType,
    pub position: u32,
    pub is_required: bool,
    pub choice_options: Vec<String>,
    pub created_at_epoch_millis: i64,
    pub updated_at_epoch_millis: i64,
}

/// Database schema definition.
#[derive(uniffi::Record, Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
pub struct CoreDatabaseDefinition {
    pub id: String,
    pub name: String,
    pub description: String,
    pub fields: Vec<CoreFieldDefinition>,
    pub created_at_epoch_millis: i64,
    pub updated_at_epoch_millis: i64,
}

/// Key-value entry in a record map.
#[derive(uniffi::Record, Serialize, Deserialize, Debug, Clone, PartialEq)]
pub struct CoreRecordValueEntry {
    pub field_id: String,
    pub value: CoreFieldValue,
}

/// Record row data.
#[derive(uniffi::Record, Serialize, Deserialize, Debug, Clone, PartialEq)]
pub struct CoreRecord {
    pub id: String,
    pub database_id: String,
    pub values: Vec<CoreRecordValueEntry>,
    pub created_at_epoch_millis: i64,
    pub updated_at_epoch_millis: i64,
}

/// Cursor pointer for keyset pagination: (created_at, id).
#[derive(uniffi::Record, Serialize, Deserialize, Debug, Clone, PartialEq, Eq)]
pub struct CoreRecordCursor {
    pub created_at_epoch_millis: i64,
    pub id: String,
}

/// Paginated page of records.
#[derive(uniffi::Record, Debug, Clone, PartialEq)]
pub struct CoreRecordPage {
    pub records: Vec<CoreRecord>,
    pub next_cursor: Option<CoreRecordCursor>,
    pub has_more: bool,
}

/// Helper to get current Unix epoch milliseconds.
pub fn system_time_millis() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis() as i64
}
