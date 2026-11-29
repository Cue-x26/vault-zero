//! VaultZero native core engine
//!
//! Provides the core Rust business logic, offline SQLite persistence,
//! streaming CSV/Excel import/export, and UniFFI bindings.

pub mod domain;
pub mod io;
pub mod storage;

pub use domain::*;
pub use io::*;
pub use storage::*;

use rusqlite::Connection;

uniffi::setup_scaffolding!();

/// Health and status descriptor for the native VaultCore engine.
#[derive(uniffi::Record, Debug, Clone, PartialEq, Eq)]
pub struct VaultCoreHealth {
    pub is_healthy: bool,
    pub version: String,
    pub storage_engine: String,
    pub message: String,
}

/// Returns the semantic version of the compiled native VaultCore engine.
#[uniffi::export]
pub fn vault_core_version() -> String {
    env!("CARGO_PKG_VERSION").to_string()
}

/// Performs a diagnostic health check of the native VaultCore engine.
#[uniffi::export]
pub fn vault_core_health_check() -> Result<VaultCoreHealth, VaultCoreError> {
    Ok(VaultCoreHealth {
        is_healthy: true,
        version: vault_core_version(),
        storage_engine: "sqlite-offline".to_string(),
        message: "VaultCore native engine operational (offline-first)".to_string(),
    })
}

// ==========================================
// Domain Validation & Normalization Exports
// ==========================================

#[uniffi::export]
pub fn vault_core_validate_database_name(name: String) -> Result<String, VaultCoreError> {
    domain::validation::validate_database_name(&name)
}

#[uniffi::export]
pub fn vault_core_validate_field_definition(
    field: CoreFieldDefinition,
) -> Result<(), VaultCoreError> {
    domain::validation::validate_field_definition(&field)
}

#[uniffi::export]
pub fn vault_core_validate_record(
    fields: Vec<CoreFieldDefinition>,
    record: CoreRecord,
) -> Result<(), VaultCoreError> {
    domain::validation::validate_record(&fields, &record)
}

#[uniffi::export]
pub fn vault_core_normalize_headers(headers: Vec<String>) -> Vec<String> {
    domain::validation::normalize_headers(headers)
}

#[uniffi::export]
pub fn vault_core_sanitize_file_name(name: String) -> String {
    domain::validation::sanitize_file_name(&name)
}

#[uniffi::export]
pub fn vault_core_sanitize_sheet_name(name: String) -> String {
    domain::validation::sanitize_sheet_name(&name)
}

#[uniffi::export]
pub fn vault_core_sanitize_csv_cell(cell: String) -> String {
    domain::validation::sanitize_csv_cell(&cell)
}

// ==========================================
// SQLite Persistence Exports
// ==========================================

use std::collections::HashMap;
use std::sync::{LazyLock, Mutex};

/// Maximum number of active cached SQLite database connections retained in native memory.
/// Mobile memory budget: each connection holds 2MB page cache + 32MB mmap address space.
/// Limiting to 4 keeps memory strictly bounded (~8MB heap + 128MB virtual address space max),
/// preventing memory accumulation and connection leaks across dynamic database paths.
pub const MAX_CACHED_CONNECTIONS: usize = 4;

struct ConnectionEntry {
    conn: Connection,
    last_accessed: u64,
}

struct ConnectionCache {
    connections: HashMap<String, ConnectionEntry>,
    access_counter: u64,
}

impl ConnectionCache {
    fn new() -> Self {
        Self {
            connections: HashMap::new(),
            access_counter: 0,
        }
    }

    fn get_or_open(&mut self, db_path: &str) -> Result<&mut Connection, VaultCoreError> {
        self.access_counter = self.access_counter.wrapping_add(1);
        let counter = self.access_counter;

        if !self.connections.contains_key(db_path) {
            // If cache reaches capacity, evict the least recently used connection
            if self.connections.len() >= MAX_CACHED_CONNECTIONS {
                if let Some(oldest_path) = self
                    .connections
                    .iter()
                    .filter(|(k, _)| k.as_str() != db_path)
                    .min_by_key(|(_, entry)| entry.last_accessed)
                    .map(|(k, _)| k.clone())
                {
                    self.connections.remove(&oldest_path);
                }
            }

            let mut conn = Connection::open(db_path)?;
            storage::initialize_database(&mut conn)?;
            self.connections.insert(
                db_path.to_string(),
                ConnectionEntry {
                    conn,
                    last_accessed: counter,
                },
            );
        }

        let entry = self.connections.get_mut(db_path).unwrap();
        entry.last_accessed = counter;
        Ok(&mut entry.conn)
    }

    fn remove(&mut self, db_path: &str) {
        if let Some(entry) = self.connections.remove(db_path) {
            let _ = entry.conn.execute_batch("PRAGMA wal_checkpoint(TRUNCATE);");
        }
    }

    #[cfg(test)]
    fn len(&self) -> usize {
        self.connections.len()
    }

    #[cfg(test)]
    fn contains(&self, db_path: &str) -> bool {
        self.connections.contains_key(db_path)
    }
}

static CONNECTION_CACHE: LazyLock<Mutex<ConnectionCache>> =
    LazyLock::new(|| Mutex::new(ConnectionCache::new()));

fn with_connection<T, F>(db_path: &str, f: F) -> Result<T, VaultCoreError>
where
    F: FnOnce(&mut Connection) -> Result<T, VaultCoreError>,
{
    let mut cache = match CONNECTION_CACHE.lock() {
        Ok(guard) => guard,
        Err(poisoned) => poisoned.into_inner(),
    };

    let conn = cache.get_or_open(db_path)?;
    f(conn)
}

#[uniffi::export]
pub fn vault_core_db_close(db_path: String) -> Result<(), VaultCoreError> {
    let mut cache = match CONNECTION_CACHE.lock() {
        Ok(guard) => guard,
        Err(poisoned) => poisoned.into_inner(),
    };
    cache.remove(&db_path);
    Ok(())
}

#[uniffi::export]
pub fn vault_core_db_init(db_path: String) -> Result<(), VaultCoreError> {
    with_connection(&db_path, |_| Ok(()))
}

#[uniffi::export]
pub fn vault_core_db_create_database(
    db_path: String,
    database: CoreDatabaseDefinition,
) -> Result<(), VaultCoreError> {
    with_connection(&db_path, |conn| storage::create_database(conn, &database))
}

#[uniffi::export]
pub fn vault_core_db_update_database(
    db_path: String,
    database: CoreDatabaseDefinition,
) -> Result<(), VaultCoreError> {
    with_connection(&db_path, |conn| storage::update_database(conn, &database))
}

#[uniffi::export]
pub fn vault_core_db_delete_database(db_path: String, id: String) -> Result<(), VaultCoreError> {
    with_connection(&db_path, |conn| storage::delete_database(conn, &id))
}

#[uniffi::export]
pub fn vault_core_db_get_database(
    db_path: String,
    id: String,
) -> Result<Option<CoreDatabaseDefinition>, VaultCoreError> {
    with_connection(&db_path, |conn| storage::get_database(conn, &id))
}

#[uniffi::export]
pub fn vault_core_db_get_all_databases(
    db_path: String,
) -> Result<Vec<CoreDatabaseDefinition>, VaultCoreError> {
    with_connection(&db_path, |conn| storage::get_all_databases(conn))
}

#[uniffi::export]
pub fn vault_core_db_get_fields_for_database(
    db_path: String,
    database_id: String,
) -> Result<Vec<CoreFieldDefinition>, VaultCoreError> {
    with_connection(&db_path, |conn| {
        storage::get_fields_for_database(conn, &database_id)
    })
}

#[uniffi::export]
pub fn vault_core_db_create_field(
    db_path: String,
    field: CoreFieldDefinition,
) -> Result<(), VaultCoreError> {
    with_connection(&db_path, |conn| storage::create_field(conn, &field))
}

#[uniffi::export]
pub fn vault_core_db_update_field(
    db_path: String,
    field: CoreFieldDefinition,
) -> Result<(), VaultCoreError> {
    with_connection(&db_path, |conn| storage::update_field(conn, &field))
}

#[uniffi::export]
pub fn vault_core_db_update_fields(
    db_path: String,
    fields: Vec<CoreFieldDefinition>,
) -> Result<(), VaultCoreError> {
    with_connection(&db_path, |conn| storage::update_fields(conn, &fields))
}

#[uniffi::export]
pub fn vault_core_db_delete_field(db_path: String, id: String) -> Result<String, VaultCoreError> {
    with_connection(&db_path, |conn| storage::delete_field(conn, &id))
}

#[uniffi::export]
pub fn vault_core_db_save_record(
    db_path: String,
    record: CoreRecord,
) -> Result<(), VaultCoreError> {
    with_connection(&db_path, |conn| storage::save_record(conn, &record))
}

#[uniffi::export]
pub fn vault_core_db_save_records_batch(
    db_path: String,
    records: Vec<CoreRecord>,
) -> Result<(), VaultCoreError> {
    with_connection(&db_path, |conn| storage::save_records_batch(conn, &records))
}

#[uniffi::export]
pub fn vault_core_db_delete_record(db_path: String, id: String) -> Result<(), VaultCoreError> {
    with_connection(&db_path, |conn| storage::delete_record(conn, &id))
}

#[uniffi::export]
pub fn vault_core_db_get_record(
    db_path: String,
    id: String,
) -> Result<Option<CoreRecord>, VaultCoreError> {
    with_connection(&db_path, |conn| storage::get_record(conn, &id))
}

#[uniffi::export]
pub fn vault_core_db_get_records_page(
    db_path: String,
    database_id: String,
    limit: u32,
    after_created_at: Option<i64>,
    after_id: Option<String>,
) -> Result<CoreRecordPage, VaultCoreError> {
    let cursor = match (after_created_at, after_id) {
        (Some(c), Some(id)) => Some(CoreRecordCursor {
            created_at_epoch_millis: c,
            id,
        }),
        _ => None,
    };
    with_connection(&db_path, |conn| {
        storage::get_records_page(conn, &database_id, limit, cursor)
    })
}

// ==========================================
// IO: Import / Export & Backup Exports
// ==========================================

#[uniffi::export]
pub fn vault_core_csv_parse_headers(file_path: String) -> Result<Vec<String>, VaultCoreError> {
    io::parse_csv_headers(&file_path)
}

#[uniffi::export]
pub fn vault_core_csv_parse_preview_rows(
    file_path: String,
    limit: u32,
) -> Result<Vec<Vec<String>>, VaultCoreError> {
    io::parse_csv_preview_rows(&file_path, limit)
}

#[uniffi::export]
pub fn vault_core_csv_import(
    db_path: String,
    file_path: String,
    target_database_name: String,
) -> Result<CoreDatabaseDefinition, VaultCoreError> {
    with_connection(&db_path, |conn| {
        io::import_csv(conn, &file_path, &target_database_name)
    })
}

#[uniffi::export]
pub fn vault_core_csv_export(
    db_path: String,
    database_id: String,
    output_file_path: String,
) -> Result<String, VaultCoreError> {
    with_connection(&db_path, |conn| {
        io::export_csv(conn, &database_id, &output_file_path)
    })
}

#[uniffi::export]
pub fn vault_core_excel_get_sheets(file_path: String) -> Result<Vec<String>, VaultCoreError> {
    io::get_excel_sheets(&file_path)
}

#[uniffi::export]
pub fn vault_core_excel_parse_headers(
    file_path: String,
    sheet_name: Option<String>,
) -> Result<Vec<String>, VaultCoreError> {
    io::parse_excel_headers(&file_path, sheet_name.as_deref())
}

#[uniffi::export]
pub fn vault_core_excel_parse_preview_rows(
    file_path: String,
    sheet_name: Option<String>,
    limit: u32,
) -> Result<Vec<Vec<String>>, VaultCoreError> {
    io::parse_excel_preview_rows(&file_path, sheet_name.as_deref(), limit)
}

#[uniffi::export]
pub fn vault_core_excel_import(
    db_path: String,
    file_path: String,
    sheet_name: Option<String>,
    target_database_name: String,
) -> Result<CoreDatabaseDefinition, VaultCoreError> {
    with_connection(&db_path, |conn| {
        io::import_excel(
            conn,
            &file_path,
            sheet_name.as_deref(),
            &target_database_name,
        )
    })
}

#[uniffi::export]
pub fn vault_core_excel_export(
    db_path: String,
    database_id: String,
    output_file_path: String,
) -> Result<String, VaultCoreError> {
    with_connection(&db_path, |conn| {
        io::export_excel(conn, &database_id, &output_file_path)
    })
}

#[uniffi::export]
pub fn vault_core_backup_export_json(
    db_path: String,
    app_version: String,
) -> Result<String, VaultCoreError> {
    with_connection(&db_path, |conn| io::export_json_backup(conn, &app_version))
}

#[uniffi::export]
pub fn vault_core_backup_validate_json(
    json_content: String,
) -> Result<CoreBackupSummary, VaultCoreError> {
    io::validate_json_backup(&json_content)
}

#[uniffi::export]
pub fn vault_core_backup_restore_json(
    db_path: String,
    json_content: String,
) -> Result<(), VaultCoreError> {
    with_connection(&db_path, |conn| {
        io::restore_json_backup(conn, &json_content)
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_vault_core_version_and_health() {
        let version = vault_core_version();
        assert_eq!(version, "0.2.0");

        let health = vault_core_health_check().expect("health check must succeed");
        assert!(health.is_healthy);
        assert_eq!(health.version, "0.2.0");
        assert_eq!(health.storage_engine, "sqlite-offline");
    }

    #[test]
    fn test_domain_validation_rules() {
        assert!(vault_core_validate_database_name("  ".to_string()).is_err());
        assert_eq!(
            vault_core_validate_database_name("  My Database  ".to_string()).unwrap(),
            "My Database"
        );

        let valid_field = CoreFieldDefinition {
            id: "f1".to_string(),
            database_id: "db1".to_string(),
            name: "Title".to_string(),
            field_type: CoreFieldType::Text,
            position: 0,
            is_required: true,
            choice_options: Vec::new(),
            created_at_epoch_millis: 1000,
            updated_at_epoch_millis: 1000,
        };
        assert!(vault_core_validate_field_definition(valid_field.clone()).is_ok());

        let invalid_choice_field = CoreFieldDefinition {
            id: "f2".to_string(),
            database_id: "db1".to_string(),
            name: "Category".to_string(),
            field_type: CoreFieldType::Choice,
            position: 1,
            is_required: false,
            choice_options: vec!["   ".to_string()],
            created_at_epoch_millis: 1000,
            updated_at_epoch_millis: 1000,
        };
        assert!(vault_core_validate_field_definition(invalid_choice_field).is_err());
    }

    #[test]
    fn test_record_validation_and_required_fields() {
        let field = CoreFieldDefinition {
            id: "f1".to_string(),
            database_id: "db1".to_string(),
            name: "Title".to_string(),
            field_type: CoreFieldType::Text,
            position: 0,
            is_required: true,
            choice_options: Vec::new(),
            created_at_epoch_millis: 1000,
            updated_at_epoch_millis: 1000,
        };

        // Missing required field
        let empty_record = CoreRecord {
            id: "rec1".to_string(),
            database_id: "db1".to_string(),
            values: Vec::new(),
            created_at_epoch_millis: 1000,
            updated_at_epoch_millis: 1000,
        };
        assert!(vault_core_validate_record(vec![field.clone()], empty_record).is_err());

        // Valid record
        let valid_record = CoreRecord {
            id: "rec1".to_string(),
            database_id: "db1".to_string(),
            values: vec![CoreRecordValueEntry {
                field_id: "f1".to_string(),
                value: CoreFieldValue::Text {
                    text_value: "A valid title".to_string(),
                },
            }],
            created_at_epoch_millis: 1000,
            updated_at_epoch_millis: 1000,
        };
        assert!(vault_core_validate_record(vec![field], valid_record).is_ok());
    }

    #[test]
    fn test_sqlite_storage_crud_and_pagination() {
        let temp_dir = std::env::temp_dir();
        let db_path = temp_dir
            .join(format!("test_vault_{}.db", system_time_millis()))
            .to_string_lossy()
            .to_string();

        vault_core_db_init(db_path.clone()).expect("db init");

        let db_def = CoreDatabaseDefinition {
            id: "test_db_1".to_string(),
            name: "Test DB".to_string(),
            description: "A test database".to_string(),
            fields: vec![CoreFieldDefinition {
                id: "f_name".to_string(),
                database_id: "test_db_1".to_string(),
                name: "Name".to_string(),
                field_type: CoreFieldType::Text,
                position: 0,
                is_required: true,
                choice_options: Vec::new(),
                created_at_epoch_millis: 1000,
                updated_at_epoch_millis: 1000,
            }],
            created_at_epoch_millis: 1000,
            updated_at_epoch_millis: 1000,
        };

        vault_core_db_create_database(db_path.clone(), db_def.clone()).expect("create db");

        let fetched_db = vault_core_db_get_database(db_path.clone(), "test_db_1".to_string())
            .expect("get db")
            .expect("must exist");
        assert_eq!(fetched_db.name, "Test DB");
        assert_eq!(fetched_db.fields.len(), 1);

        // Save records and paginate
        for i in 0..15 {
            let record = CoreRecord {
                id: format!("rec_{}", i),
                database_id: "test_db_1".to_string(),
                values: vec![CoreRecordValueEntry {
                    field_id: "f_name".to_string(),
                    value: CoreFieldValue::Text {
                        text_value: format!("Item {}", i),
                    },
                }],
                created_at_epoch_millis: 1000 + i as i64,
                updated_at_epoch_millis: 1000 + i as i64,
            };
            vault_core_db_save_record(db_path.clone(), record).expect("save record");
        }

        // Keyset pagination page 1
        let p1 = vault_core_db_get_records_page(
            db_path.clone(),
            "test_db_1".to_string(),
            10,
            None,
            None,
        )
        .expect("page 1");
        assert_eq!(p1.records.len(), 10);
        assert!(p1.has_more);
        assert!(p1.next_cursor.is_some());

        // Keyset pagination page 2
        let cursor = p1.next_cursor.unwrap();
        let p2 = vault_core_db_get_records_page(
            db_path.clone(),
            "test_db_1".to_string(),
            10,
            Some(cursor.created_at_epoch_millis),
            Some(cursor.id),
        )
        .expect("page 2");
        assert_eq!(p2.records.len(), 5);
        assert!(!p2.has_more);
        assert!(p2.next_cursor.is_none());

        // Cleanup
        let _ = std::fs::remove_file(db_path);
    }

    #[test]
    fn test_csv_import_export_roundtrip() {
        let temp_dir = std::env::temp_dir();
        let timestamp = system_time_millis();
        let csv_path = temp_dir
            .join(format!("test_import_{}.csv", timestamp))
            .to_string_lossy()
            .to_string();
        let db_path = temp_dir
            .join(format!("test_csv_db_{}.db", timestamp))
            .to_string_lossy()
            .to_string();
        let export_csv_path = temp_dir
            .join(format!("test_export_{}.csv", timestamp))
            .to_string_lossy()
            .to_string();

        std::fs::write(
            &csv_path,
            "Name,Price,Notes\nWidget A,19.99,Good\nWidget B,29.99,Better\n",
        )
        .unwrap();

        vault_core_db_init(db_path.clone()).expect("init db");
        let imported_db = vault_core_csv_import(
            db_path.clone(),
            csv_path.clone(),
            "Imported Widgets".to_string(),
        )
        .expect("import csv");

        assert_eq!(imported_db.fields.len(), 3);

        vault_core_csv_export(
            db_path.clone(),
            imported_db.id.clone(),
            export_csv_path.clone(),
        )
        .expect("export csv");

        let exported_content = std::fs::read_to_string(&export_csv_path).unwrap();
        assert!(exported_content.contains("Widget A"));
        assert!(exported_content.contains("Widget B"));

        let _ = std::fs::remove_file(csv_path);
        let _ = std::fs::remove_file(db_path);
        let _ = std::fs::remove_file(export_csv_path);
    }

    #[test]
    fn test_excel_export_and_import_roundtrip() {
        let temp_dir = std::env::temp_dir();
        let timestamp = system_time_millis() + 10;
        let db1_path = temp_dir
            .join(format!("test_excel1_{}.db", timestamp))
            .to_string_lossy()
            .to_string();
        let db2_path = temp_dir
            .join(format!("test_excel2_{}.db", timestamp))
            .to_string_lossy()
            .to_string();
        let xlsx_path = temp_dir
            .join(format!("test_export_{}.xlsx", timestamp))
            .to_string_lossy()
            .to_string();

        vault_core_db_init(db1_path.clone()).expect("init db1");
        let db_def = CoreDatabaseDefinition {
            id: "excel_db".to_string(),
            name: "Excel DB".to_string(),
            description: "Excel roundtrip test".to_string(),
            fields: vec![
                CoreFieldDefinition {
                    id: "f_title".to_string(),
                    database_id: "excel_db".to_string(),
                    name: "Title".to_string(),
                    field_type: CoreFieldType::Text,
                    position: 0,
                    is_required: true,
                    choice_options: Vec::new(),
                    created_at_epoch_millis: 1000,
                    updated_at_epoch_millis: 1000,
                },
                CoreFieldDefinition {
                    id: "f_score".to_string(),
                    database_id: "excel_db".to_string(),
                    name: "Score".to_string(),
                    field_type: CoreFieldType::Integer,
                    position: 1,
                    is_required: false,
                    choice_options: Vec::new(),
                    created_at_epoch_millis: 1000,
                    updated_at_epoch_millis: 1000,
                },
            ],
            created_at_epoch_millis: 1000,
            updated_at_epoch_millis: 1000,
        };
        vault_core_db_create_database(db1_path.clone(), db_def).expect("create db");

        let record = CoreRecord {
            id: "rec_1".to_string(),
            database_id: "excel_db".to_string(),
            values: vec![
                CoreRecordValueEntry {
                    field_id: "f_title".to_string(),
                    value: CoreFieldValue::Text {
                        text_value: "Alpha Item".to_string(),
                    },
                },
                CoreRecordValueEntry {
                    field_id: "f_score".to_string(),
                    value: CoreFieldValue::Integer { int_value: 99 },
                },
            ],
            created_at_epoch_millis: 1000,
            updated_at_epoch_millis: 1000,
        };
        vault_core_db_save_record(db1_path.clone(), record).expect("save record");

        // Export to XLSX
        vault_core_excel_export(db1_path.clone(), "excel_db".to_string(), xlsx_path.clone())
            .expect("export excel");

        // Inspect sheets
        let sheets = vault_core_excel_get_sheets(xlsx_path.clone()).expect("get sheets");
        assert_eq!(sheets.len(), 1);
        assert_eq!(sheets[0], "Excel DB");

        // Inspect headers & preview rows (data rows only, skipping header row)
        let headers =
            vault_core_excel_parse_headers(xlsx_path.clone(), Some("Excel DB".to_string()))
                .expect("headers excel");
        assert_eq!(headers, vec!["Title".to_string(), "Score".to_string()]);

        let preview = vault_core_excel_parse_preview_rows(
            xlsx_path.clone(),
            Some("Excel DB".to_string()),
            10,
        )
        .expect("preview excel");
        assert_eq!(preview.len(), 1);
        assert_eq!(preview[0], vec!["Alpha Item".to_string(), "99".to_string()]);

        // Import into db2
        vault_core_db_init(db2_path.clone()).expect("init db2");
        let imported = vault_core_excel_import(
            db2_path.clone(),
            xlsx_path.clone(),
            Some("Excel DB".to_string()),
            "Imported Excel".to_string(),
        )
        .expect("import excel");
        assert_eq!(imported.fields.len(), 2);

        let records_page =
            vault_core_db_get_records_page(db2_path.clone(), imported.id.clone(), 10, None, None)
                .expect("get records");
        assert_eq!(records_page.records.len(), 1);

        let _ = std::fs::remove_file(db1_path);
        let _ = std::fs::remove_file(db2_path);
        let _ = std::fs::remove_file(xlsx_path);
    }

    #[test]
    fn test_backup_export_and_restore_cycle() {
        let temp_dir = std::env::temp_dir();
        let timestamp = system_time_millis() + 20;
        let db1_path = temp_dir
            .join(format!("test_backup1_{}.db", timestamp))
            .to_string_lossy()
            .to_string();
        let db2_path = temp_dir
            .join(format!("test_backup2_{}.db", timestamp))
            .to_string_lossy()
            .to_string();

        vault_core_db_init(db1_path.clone()).expect("init db1");
        let db_def = CoreDatabaseDefinition {
            id: "vault_db".to_string(),
            name: "Vault DB".to_string(),
            description: "Backup test".to_string(),
            fields: vec![CoreFieldDefinition {
                id: "f_key".to_string(),
                database_id: "vault_db".to_string(),
                name: "Key".to_string(),
                field_type: CoreFieldType::Text,
                position: 0,
                is_required: true,
                choice_options: Vec::new(),
                created_at_epoch_millis: 1000,
                updated_at_epoch_millis: 1000,
            }],
            created_at_epoch_millis: 1000,
            updated_at_epoch_millis: 1000,
        };
        vault_core_db_create_database(db1_path.clone(), db_def).expect("create db");

        let record = CoreRecord {
            id: "r1".to_string(),
            database_id: "vault_db".to_string(),
            values: vec![CoreRecordValueEntry {
                field_id: "f_key".to_string(),
                value: CoreFieldValue::Text {
                    text_value: "SecretValue".to_string(),
                },
            }],
            created_at_epoch_millis: 1000,
            updated_at_epoch_millis: 1000,
        };
        vault_core_db_save_record(db1_path.clone(), record).expect("save record");

        let backup_json = vault_core_backup_export_json(db1_path.clone(), "1.1.0".to_string())
            .expect("export backup");
        assert!(backup_json.contains("SecretValue"));
        assert!(backup_json.contains("\"backupFormatVersion\": 1"));

        // Restore into db2
        vault_core_db_init(db2_path.clone()).expect("init db2");
        vault_core_backup_restore_json(db2_path.clone(), backup_json).expect("restore backup");

        let restored_db = vault_core_db_get_database(db2_path.clone(), "vault_db".to_string())
            .expect("get restored db")
            .expect("must exist");
        assert_eq!(restored_db.name, "Vault DB");

        let restored_rec = vault_core_db_get_record(db2_path.clone(), "r1".to_string())
            .expect("get record")
            .expect("must exist");
        assert_eq!(
            restored_rec.values[0].value,
            CoreFieldValue::Text {
                text_value: "SecretValue".to_string()
            }
        );

        let _ = std::fs::remove_file(db1_path);
        let _ = std::fs::remove_file(db2_path);
    }

    #[test]
    fn test_connection_cache_bounded_size_and_eviction() {
        let temp_dir = std::env::temp_dir();
        let timestamp = system_time_millis() + 500;
        let mut db_paths = Vec::new();
        let mut local_cache = ConnectionCache::new();

        // Create 6 distinct database files (exceeding MAX_CACHED_CONNECTIONS = 4)
        for i in 0..6 {
            let p = temp_dir
                .join(format!("test_cache_lru_{}_{}.db", timestamp, i))
                .to_string_lossy()
                .to_string();
            let _ = local_cache.get_or_open(&p).expect("open connection");
            db_paths.push(p);
        }

        // Cache size must not exceed MAX_CACHED_CONNECTIONS
        assert_eq!(
            local_cache.len(),
            MAX_CACHED_CONNECTIONS,
            "Cache size must be exactly bounded to MAX_CACHED_CONNECTIONS"
        );
        // The earliest opened DBs (index 0 and 1) must have been evicted
        assert!(
            !local_cache.contains(&db_paths[0]),
            "db_paths[0] should have been evicted by LRU"
        );
        assert!(
            !local_cache.contains(&db_paths[1]),
            "db_paths[1] should have been evicted by LRU"
        );
        // The most recently opened DBs must be retained
        assert!(
            local_cache.contains(&db_paths[2]),
            "db_paths[2] should be in cache"
        );
        assert!(
            local_cache.contains(&db_paths[3]),
            "db_paths[3] should be in cache"
        );
        assert!(
            local_cache.contains(&db_paths[4]),
            "db_paths[4] should be in cache"
        );
        assert!(
            local_cache.contains(&db_paths[5]),
            "db_paths[5] should be in cache"
        );

        // Explicit removal
        local_cache.remove(&db_paths[5]);
        assert_eq!(local_cache.len(), MAX_CACHED_CONNECTIONS - 1);
        assert!(
            !local_cache.contains(&db_paths[5]),
            "db_paths[5] should be removed"
        );

        // Cleanup
        for p in db_paths {
            let _ = std::fs::remove_file(p);
        }
    }

    #[test]
    fn test_utf8_multibyte_sanitization_and_headers() {
        let emoji_header = "🔥".repeat(70);
        let headers = vault_core_normalize_headers(vec![
            emoji_header.clone(),
            emoji_header,
            "Café \u{202E}Crème".to_string(),
        ]);
        assert_eq!(headers[0].chars().count(), 60);
        assert_eq!(headers[1].chars().count(), 60);
        assert!(headers[1].ends_with(" (1)"));
        assert_eq!(headers[2], "Café Crème");

        let long_sheet = "日本語テスト🚀".repeat(10);
        let safe_sheet = vault_core_sanitize_sheet_name(long_sheet);
        assert_eq!(safe_sheet.chars().count(), 31);

        let long_name = "éàü_".repeat(30);
        assert_eq!(vault_core_sanitize_file_name(long_name), "database");

        let long_ascii = "ab_".repeat(30);
        let safe_ascii = vault_core_sanitize_file_name(long_ascii);
        assert_eq!(safe_ascii.chars().count(), 50);
        assert_eq!(
            vault_core_sanitize_file_name("Café 2026 🔥".to_string()),
            "Caf_2026"
        );
    }

    #[test]
    fn test_transactional_field_reorder_rollback_and_delete_returns_db_id() {
        let temp_dir = std::env::temp_dir();
        let db_path = temp_dir
            .join(format!("test_tx_fields_{}.db", system_time_millis() + 600))
            .to_string_lossy()
            .to_string();

        vault_core_db_init(db_path.clone()).expect("init");
        let f1 = CoreFieldDefinition {
            id: "tf1".to_string(),
            database_id: "tdb".to_string(),
            name: "First".to_string(),
            field_type: CoreFieldType::Text,
            position: 0,
            is_required: false,
            choice_options: vec![],
            created_at_epoch_millis: 100,
            updated_at_epoch_millis: 100,
        };
        let f2 = CoreFieldDefinition {
            id: "tf2".to_string(),
            database_id: "tdb".to_string(),
            name: "Second".to_string(),
            field_type: CoreFieldType::Text,
            position: 1,
            is_required: false,
            choice_options: vec![],
            created_at_epoch_millis: 100,
            updated_at_epoch_millis: 100,
        };
        vault_core_db_create_database(
            db_path.clone(),
            CoreDatabaseDefinition {
                id: "tdb".to_string(),
                name: "Reorder DB".to_string(),
                description: "".to_string(),
                fields: vec![f1.clone(), f2.clone()],
                created_at_epoch_millis: 100,
                updated_at_epoch_millis: 100,
            },
        )
        .expect("create db");

        // Atomic swap succeeds
        let mut swapped1 = f2.clone();
        swapped1.position = 0;
        let mut swapped2 = f1.clone();
        swapped2.position = 1;
        vault_core_db_update_fields(db_path.clone(), vec![swapped1, swapped2])
            .expect("atomic reorder");

        // Batch with one bad ID rolls back the entire update
        let mut attempt_rename = f1.clone();
        attempt_rename.name = "RolledBack".to_string();
        let missing_field = CoreFieldDefinition {
            id: "missing_id".to_string(),
            database_id: "tdb".to_string(),
            name: "Ghost".to_string(),
            field_type: CoreFieldType::Text,
            position: 2,
            is_required: false,
            choice_options: vec![],
            created_at_epoch_millis: 100,
            updated_at_epoch_millis: 100,
        };
        assert!(
            vault_core_db_update_fields(db_path.clone(), vec![attempt_rename, missing_field])
                .is_err()
        );
        let fields_after =
            vault_core_db_get_fields_for_database(db_path.clone(), "tdb".to_string())
                .expect("get fields");
        assert_eq!(fields_after.len(), 2);
        assert_eq!(fields_after[0].id, "tf2");
        assert_eq!(fields_after[1].name, "First");

        // Delete field returns owning database_id
        let returned_db_id =
            vault_core_db_delete_field(db_path.clone(), "tf2".to_string()).expect("delete field");
        assert_eq!(returned_db_id, "tdb");

        vault_core_db_close(db_path.clone()).expect("close");
        let _ = std::fs::remove_file(db_path);
    }

    #[test]
    fn test_rapid_consecutive_imports_produce_unique_ids() {
        let temp_dir = std::env::temp_dir();
        let suffix = system_time_millis() + 700;
        let db_path = temp_dir
            .join(format!("test_rapid_import_{}.db", suffix))
            .to_string_lossy()
            .to_string();
        let csv_path = temp_dir
            .join(format!("test_rapid_{}.csv", suffix))
            .to_string_lossy()
            .to_string();
        std::fs::write(&csv_path, "Col1,Col2\nA,B\n").expect("write csv");

        vault_core_db_init(db_path.clone()).expect("init");
        let d1 = vault_core_csv_import(db_path.clone(), csv_path.clone(), "Import One".to_string())
            .expect("import 1");
        let d2 = vault_core_csv_import(db_path.clone(), csv_path.clone(), "Import Two".to_string())
            .expect("import 2");
        assert_ne!(d1.id, d2.id);

        vault_core_db_close(db_path.clone()).expect("close");
        let _ = std::fs::remove_file(db_path);
        let _ = std::fs::remove_file(csv_path);
    }

    #[test]
    fn test_backup_validation_rejects_mismatched_types_and_bad_dates() {
        let bad_int_json = r#"{
            "backupFormatVersion": 1,
            "appVersion": "1.1.0",
            "exportDate": "2026-10-12T00:00:00.000Z",
            "databases": [{"id":"db1","name":"D1","createdAt":"2026-10-12T00:00:00.000Z","updatedAt":"2026-10-12T00:00:00.000Z"}],
            "fields": [{"id":"f1","databaseId":"db1","name":"Count","type":"integer","position":0,"createdAt":"2026-10-12T00:00:00.000Z","updatedAt":"2026-10-12T00:00:00.000Z"}],
            "records": [{
                "id":"r1","databaseId":"db1","createdAt":"2026-10-12T00:00:00.000Z","updatedAt":"2026-10-12T00:00:00.000Z",
                "values": {
                    "f1": {"id":"v1","recordId":"r1","fieldId":"f1","type":"integer","value":"not_an_int"}
                }
            }]
        }"#;
        assert!(vault_core_backup_validate_json(bad_int_json.to_string()).is_err());

        let bad_date_json = r#"{
            "backupFormatVersion": 1,
            "appVersion": "1.1.0",
            "exportDate": "2026-10-12T00:00:00.000Z",
            "databases": [{"id":"db1","name":"D1","createdAt":"2026-10-12T00:00:00.000Z","updatedAt":"2026-10-12T00:00:00.000Z"}],
            "fields": [{"id":"f1","databaseId":"db1","name":"Birthday","type":"date","position":0,"createdAt":"2026-10-12T00:00:00.000Z","updatedAt":"2026-10-12T00:00:00.000Z"}],
            "records": [{
                "id":"r1","databaseId":"db1","createdAt":"2026-10-12T00:00:00.000Z","updatedAt":"2026-10-12T00:00:00.000Z",
                "values": {
                    "f1": {"id":"v1","recordId":"r1","fieldId":"f1","type":"date","value":"invalid-date"}
                }
            }]
        }"#;
        assert!(vault_core_backup_validate_json(bad_date_json.to_string()).is_err());
    }

    #[test]
    fn test_keyset_pagination_newest_first_with_varied_and_duplicate_timestamps() {
        let temp_dir = std::env::temp_dir();
        let db_path = temp_dir
            .join(format!("test_pag_desc_{}.db", system_time_millis() + 800))
            .to_string_lossy()
            .to_string();

        vault_core_db_init(db_path.clone()).expect("init");
        vault_core_db_create_database(
            db_path.clone(),
            CoreDatabaseDefinition {
                id: "db_pag".to_string(),
                name: "Pagination DB".to_string(),
                description: String::new(),
                fields: vec![CoreFieldDefinition {
                    id: "f_title".to_string(),
                    database_id: "db_pag".to_string(),
                    name: "Title".to_string(),
                    field_type: CoreFieldType::Text,
                    position: 0,
                    is_required: false,
                    choice_options: Vec::new(),
                    created_at_epoch_millis: 1000,
                    updated_at_epoch_millis: 1000,
                }],
                created_at_epoch_millis: 1000,
                updated_at_epoch_millis: 1000,
            },
        )
        .expect("create db");

        // Build 260 records with varied and deliberately duplicated timestamps.
        let mut records = Vec::with_capacity(260);
        for i in 0..260 {
            let created_at = match i {
                0..=24 => 50_000,  // 25 duplicates at newest tier
                25..=49 => 30_000, // 25 duplicates at middle tier
                50..=59 => 10_000, // 10 duplicates at older tier
                _ => 1_000 + (i as i64 * 17) % 45_000,
            };
            records.push(CoreRecord {
                id: format!("rec_{:03}", i),
                database_id: "db_pag".to_string(),
                values: vec![CoreRecordValueEntry {
                    field_id: "f_title".to_string(),
                    value: CoreFieldValue::Text {
                        text_value: format!("Item {:03}", i),
                    },
                }],
                created_at_epoch_millis: created_at,
                updated_at_epoch_millis: created_at,
            });
        }
        vault_core_db_save_records_batch(db_path.clone(), records.clone()).expect("batch save");

        let mut expected_keys: Vec<(i64, String)> = records
            .iter()
            .map(|r| (r.created_at_epoch_millis, r.id.clone()))
            .collect();
        expected_keys.sort_by(|a, b| b.0.cmp(&a.0).then_with(|| b.1.cmp(&a.1)));

        let page1 =
            vault_core_db_get_records_page(db_path.clone(), "db_pag".to_string(), 200, None, None)
                .expect("page 1");
        assert_eq!(page1.records.len(), 200);
        assert!(page1.has_more);
        let cursor = page1.next_cursor.expect("cursor");

        let page2 = vault_core_db_get_records_page(
            db_path.clone(),
            "db_pag".to_string(),
            100,
            Some(cursor.created_at_epoch_millis),
            Some(cursor.id),
        )
        .expect("page 2");
        assert_eq!(page2.records.len(), 60);
        assert!(!page2.has_more);
        assert!(page2.next_cursor.is_none());

        let mut combined_keys: Vec<(i64, String)> = page1
            .records
            .into_iter()
            .chain(page2.records)
            .map(|r| (r.created_at_epoch_millis, r.id))
            .collect();
        assert_eq!(combined_keys.len(), 260);
        assert_eq!(combined_keys, expected_keys);

        let unique_ids: std::collections::HashSet<String> =
            combined_keys.drain(..).map(|(_, id)| id).collect();
        assert_eq!(unique_ids.len(), 260);

        let _ = vault_core_db_close(db_path.clone());
        let _ = std::fs::remove_file(db_path);
    }

    #[test]
    fn test_xlsx_1900_1904_dates_custom_formats_numbers_and_sparse_columns() {
        use std::io::Write;
        use zip::write::SimpleFileOptions;

        let build_fixture = |path: &std::path::Path, date_1904_attr: &str, serial: &str| {
            let f = std::fs::File::create(path).expect("create xlsx");
            let mut zip = zip::ZipWriter::new(f);
            let opts = SimpleFileOptions::default();

            let wb = format!(
                r#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
    <workbookPr {}/>
    <sheets><sheet name="Dates" sheetId="1" r:id="rId1"/></sheets>
</workbook>"#,
                date_1904_attr
            );
            zip.start_file("xl/workbook.xml", opts).unwrap();
            zip.write_all(wb.as_bytes()).unwrap();

            zip.start_file("xl/_rels/workbook.xml.rels", opts).unwrap();
            zip.write_all(
                br#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
    <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>"#,
            )
            .unwrap();

            zip.start_file("xl/styles.xml", opts).unwrap();
            zip.write_all(
                br#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
    <numFmts count="2">
        <numFmt numFmtId="164" formatCode="yyyy-mm-dd hh:mm"/>
        <numFmt numFmtId="165" formatCode="$#,##0.00"/>
    </numFmts>
    <cellXfs count="4">
        <xf numFmtId="0"/>
        <xf numFmtId="14"/>
        <xf numFmtId="164"/>
        <xf numFmtId="165"/>
    </cellXfs>
</styleSheet>"#,
            )
            .unwrap();

            let sheet = format!(
                r#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
    <sheetData>
        <row r="1">
            <c r="A1" t="inlineStr"><is><t>Event</t></is></c>
            <c r="B1" t="inlineStr"><is><t>DateOnly</t></is></c>
            <c r="C1" t="inlineStr"><is><t>DateTime</t></is></c>
        </row>
        <row r="2">
            <c r="A2" t="inlineStr"><is><t>Release</t></is></c>
            <c r="B2" s="1" t="n"><v>{serial}</v></c>
            <c r="C2" s="2" t="n"><v>{serial}.625</v></c>
            <c r="D2" s="3" t="n"><v>1234.5</v></c>
            <c r="F2" s="0" t="inlineStr"><is><t>Sparse Note</t></is></c>
        </row>
    </sheetData>
</worksheet>"#
            );
            zip.start_file("xl/worksheets/sheet1.xml", opts).unwrap();
            zip.write_all(sheet.as_bytes()).unwrap();
            zip.finish().unwrap();
        };

        let temp_dir = std::env::temp_dir();
        let suffix = system_time_millis() + 900;
        let xlsx_1900 = temp_dir.join(format!("test_dates_1900_{}.xlsx", suffix));
        let xlsx_1904 = temp_dir.join(format!("test_dates_1904_{}.xlsx", suffix));
        let db_path = temp_dir
            .join(format!("test_dates_db_{}.db", suffix))
            .to_string_lossy()
            .to_string();

        // 2024-01-15 in 1900 system = 45306; in 1904 system = 43844
        build_fixture(&xlsx_1900, r#"date1904="0""#, "45306");
        let serial_1904 =
            domain::time::days_from_civil(2024, 1, 15) - domain::time::days_from_civil(1904, 1, 1);
        build_fixture(&xlsx_1904, r#"date1904="1""#, &serial_1904.to_string());

        vault_core_db_init(db_path.clone()).expect("init");

        // 1900 verification: sparse headers A1..C1 expand to A1..F1 with synthetic Column A..C
        let p_1900 = xlsx_1900.to_string_lossy().to_string();
        let headers_1900 =
            vault_core_excel_parse_headers(p_1900.clone(), Some("Dates".to_string()))
                .expect("headers 1900");
        assert_eq!(
            headers_1900,
            vec!["Event", "DateOnly", "DateTime", "Column A", "Column B", "Column C",]
        );

        let preview_1900 =
            vault_core_excel_parse_preview_rows(p_1900.clone(), Some("Dates".to_string()), 5)
                .expect("preview 1900");
        assert_eq!(
            preview_1900[0],
            vec![
                "Release",
                "2024-01-15",
                "2024-01-15 15:00:00",
                "1234.5",
                "",
                "Sparse Note",
            ]
        );

        let imported_1900 = vault_core_excel_import(
            db_path.clone(),
            p_1900,
            Some("Dates".to_string()),
            "Imported 1900".to_string(),
        )
        .expect("import 1900");
        assert_eq!(imported_1900.fields.len(), 6);
        let page_1900 = vault_core_db_get_records_page(
            db_path.clone(),
            imported_1900.id.clone(),
            10,
            None,
            None,
        )
        .expect("records 1900");
        let sparse_field_id = &imported_1900.fields[5].id;
        assert_eq!(
            page_1900.records[0]
                .values
                .iter()
                .find(|v| &v.field_id == sparse_field_id)
                .unwrap()
                .value,
            CoreFieldValue::Text {
                text_value: "Sparse Note".to_string()
            }
        );

        // 1904 date system verification
        let p_1904 = xlsx_1904.to_string_lossy().to_string();
        let preview_1904 =
            vault_core_excel_parse_preview_rows(p_1904, Some("Dates".to_string()), 5)
                .expect("preview 1904");
        assert_eq!(preview_1904[0][1], "2024-01-15");
        assert_eq!(preview_1904[0][2], "2024-01-15 15:00:00");

        let _ = vault_core_db_close(db_path.clone());
        let _ = std::fs::remove_file(db_path);
        let _ = std::fs::remove_file(xlsx_1900);
        let _ = std::fs::remove_file(xlsx_1904);
    }

    #[test]
    fn test_backup_sql_null_preservation_and_roundtrip() {
        let temp_dir = std::env::temp_dir();
        let suffix = system_time_millis() + 950;
        let db1_path = temp_dir
            .join(format!("test_null1_{}.db", suffix))
            .to_string_lossy()
            .to_string();
        let db2_path = temp_dir
            .join(format!("test_null2_{}.db", suffix))
            .to_string_lossy()
            .to_string();

        vault_core_db_init(db1_path.clone()).expect("init db1");
        vault_core_db_init(db2_path.clone()).expect("init db2");

        let db_def = CoreDatabaseDefinition {
            id: "db_nulls".to_string(),
            name: "Optional Fields DB".to_string(),
            description: String::new(),
            fields: vec![
                CoreFieldDefinition {
                    id: "f_title".to_string(),
                    database_id: "db_nulls".to_string(),
                    name: "Title".to_string(),
                    field_type: CoreFieldType::Text,
                    position: 0,
                    is_required: true,
                    choice_options: Vec::new(),
                    created_at_epoch_millis: 1000,
                    updated_at_epoch_millis: 1000,
                },
                CoreFieldDefinition {
                    id: "f_int".to_string(),
                    database_id: "db_nulls".to_string(),
                    name: "Count".to_string(),
                    field_type: CoreFieldType::Integer,
                    position: 1,
                    is_required: false,
                    choice_options: Vec::new(),
                    created_at_epoch_millis: 1000,
                    updated_at_epoch_millis: 1000,
                },
                CoreFieldDefinition {
                    id: "f_tier".to_string(),
                    database_id: "db_nulls".to_string(),
                    name: "Tier".to_string(),
                    field_type: CoreFieldType::Choice,
                    position: 2,
                    is_required: false,
                    choice_options: vec!["Gold".to_string(), "Silver".to_string()],
                    created_at_epoch_millis: 1000,
                    updated_at_epoch_millis: 1000,
                },
            ],
            created_at_epoch_millis: 1000,
            updated_at_epoch_millis: 1000,
        };
        vault_core_db_create_database(db1_path.clone(), db_def).expect("create db");

        // Save record with optional f_int omitted and f_tier set
        vault_core_db_save_record(
            db1_path.clone(),
            CoreRecord {
                id: "rec_opt".to_string(),
                database_id: "db_nulls".to_string(),
                values: vec![
                    CoreRecordValueEntry {
                        field_id: "f_title".to_string(),
                        value: CoreFieldValue::Text {
                            text_value: "Partial".to_string(),
                        },
                    },
                    CoreRecordValueEntry {
                        field_id: "f_tier".to_string(),
                        value: CoreFieldValue::Choice {
                            choice_value: "Gold".to_string(),
                        },
                    },
                ],
                created_at_epoch_millis: 2000,
                updated_at_epoch_millis: 2000,
            },
        )
        .expect("save record");

        // Inject an explicit SQL NULL row for f_int in SQLite and verify it is NOT coerced to 0!
        with_connection(&db1_path, |conn| {
            conn.execute(
                "INSERT INTO field_values (id, record_id, field_id, integer_value) VALUES ('v_null', 'rec_opt', 'f_int', NULL)",
                [],
            )?;
            Ok(())
        })
        .expect("insert null row");

        let read_rec = vault_core_db_get_record(db1_path.clone(), "rec_opt".to_string())
            .expect("get record")
            .expect("exists");
        assert!(
            read_rec.values.iter().all(|v| v.field_id != "f_int"),
            "SQL NULL integer_value must not be coerced to 0"
        );

        let exported1 =
            vault_core_backup_export_json(db1_path.clone(), "1.1.0".to_string()).expect("export 1");
        vault_core_backup_restore_json(db2_path.clone(), exported1.clone()).expect("restore db2");

        // Verify configuration for non-choice field is SQL NULL in db2 (not literal "null")
        let raw_cfg: Option<String> = with_connection(&db2_path, |conn| {
            Ok(conn.query_row(
                "SELECT configuration FROM fields WHERE id = 'f_title'",
                [],
                |row| row.get(0),
            )?)
        })
        .expect("query configuration");
        assert!(
            raw_cfg.is_none(),
            "JSON null configuration must restore as SQL NULL, got {:?}",
            raw_cfg
        );

        let exported2 =
            vault_core_backup_export_json(db2_path.clone(), "1.1.0".to_string()).expect("export 2");
        let summary2 = vault_core_backup_validate_json(exported2.clone()).expect("validate 2");
        assert_eq!(summary2.database_count, 1);
        assert_eq!(summary2.field_count, 3);
        assert_eq!(summary2.record_count, 1);

        let restored_rec = vault_core_db_get_record(db2_path.clone(), "rec_opt".to_string())
            .expect("get restored")
            .expect("exists");
        assert_eq!(restored_rec.values.len(), 2);
        assert!(restored_rec.values.iter().all(|v| v.field_id != "f_int"));

        // Verify missing createdAt and binary NUL payloads are rejected
        let missing_ts = r#"{
            "backupFormatVersion": 1,
            "exportDate": "2026-10-12T00:00:00.000Z",
            "databases": [{"id":"db1","name":"D1"}],
            "fields": [],
            "records": []
        }"#;
        assert!(vault_core_backup_validate_json(missing_ts.to_string()).is_err());
        assert!(vault_core_backup_validate_json("{\0}".to_string()).is_err());

        let _ = vault_core_db_close(db1_path.clone());
        let _ = vault_core_db_close(db2_path.clone());
        let _ = std::fs::remove_file(db1_path);
        let _ = std::fs::remove_file(db2_path);
    }

    #[test]
    fn test_backup_rejects_non_string_text_longtext_choice_without_wiping_db() {
        let temp_dir = std::env::temp_dir();
        let suffix = system_time_millis() + 975;
        let db_path = temp_dir
            .join(format!("test_backup_invalid_str_{}.db", suffix))
            .to_string_lossy()
            .to_string();

        vault_core_db_init(db_path.clone()).expect("init db");
        let existing_db = CoreDatabaseDefinition {
            id: "existing_db".to_string(),
            name: "Protected Vault".to_string(),
            description: "Must stay intact".to_string(),
            fields: vec![CoreFieldDefinition {
                id: "existing_f".to_string(),
                database_id: "existing_db".to_string(),
                name: "Label".to_string(),
                field_type: CoreFieldType::Text,
                position: 0,
                is_required: true,
                choice_options: Vec::new(),
                created_at_epoch_millis: 1000,
                updated_at_epoch_millis: 1000,
            }],
            created_at_epoch_millis: 1000,
            updated_at_epoch_millis: 1000,
        };
        vault_core_db_create_database(db_path.clone(), existing_db).expect("create existing db");
        vault_core_db_save_record(
            db_path.clone(),
            CoreRecord {
                id: "existing_rec".to_string(),
                database_id: "existing_db".to_string(),
                values: vec![CoreRecordValueEntry {
                    field_id: "existing_f".to_string(),
                    value: CoreFieldValue::Text {
                        text_value: "Original Entry".to_string(),
                    },
                }],
                created_at_epoch_millis: 2000,
                updated_at_epoch_millis: 2000,
            },
        )
        .expect("save existing record");

        let make_payload = |value_entry: &str| {
            format!(
                r#"{{
                    "backupFormatVersion": 1,
                    "exportDate": "2026-10-12T00:00:00.000Z",
                    "databases": [{{
                        "id": "db_new",
                        "name": "New DB",
                        "description": "",
                        "createdAt": 1000,
                        "updatedAt": 1000
                    }}],
                    "fields": [
                        {{"id": "f_text", "databaseId": "db_new", "name": "Short", "type": "text", "position": 0, "isRequired": false, "createdAt": 1000, "updatedAt": 1000}},
                        {{"id": "f_long", "databaseId": "db_new", "name": "Notes", "type": "longText", "position": 1, "isRequired": false, "createdAt": 1000, "updatedAt": 1000}},
                        {{"id": "f_choice", "databaseId": "db_new", "name": "Tier", "type": "choice", "position": 2, "isRequired": false, "configuration": "{{\"options\":[\"Gold\"]}}", "createdAt": 1000, "updatedAt": 1000}}
                    ],
                    "records": [{{
                        "id": "rec_new",
                        "databaseId": "db_new",
                        "createdAt": 2000,
                        "updatedAt": 2000,
                        "values": {{
                            {value_entry}
                        }}
                    }}]
                }}"#
            )
        };

        let invalid_cases = [
            (
                r#""f_text": {"id": "v1", "type": "text", "value": 123}"#,
                "Invalid text value",
            ),
            (
                r#""f_long": {"id": "v1", "type": "longText", "value": true}"#,
                "Invalid longText value",
            ),
            (
                r#""f_choice": {"id": "v1", "type": "choice", "value": {"option": "Gold"}}"#,
                "Invalid choice value",
            ),
            (
                r#""f_choice": {"id": "v1", "type": "choice", "value": ["Gold"]}"#,
                "Invalid choice value",
            ),
        ];

        for (invalid, expected_msg) in invalid_cases {
            let payload = make_payload(invalid);
            let validate_err = vault_core_backup_validate_json(payload.clone())
                .expect_err("Expected validation failure");
            assert!(
                validate_err.to_string().contains(expected_msg),
                "Expected '{expected_msg}' in error, got: {validate_err}"
            );
            let restore_err = vault_core_backup_restore_json(db_path.clone(), payload)
                .expect_err("Expected restore rejection");
            assert!(
                restore_err.to_string().contains(expected_msg),
                "Expected '{expected_msg}' in restore error, got: {restore_err}"
            );

            // Existing database and record must remain completely untouched
            let intact_db = vault_core_db_get_database(db_path.clone(), "existing_db".to_string())
                .expect("query intact db")
                .expect("existing db must still exist");
            assert_eq!(intact_db.name, "Protected Vault");
            let intact_rec = vault_core_db_get_record(db_path.clone(), "existing_rec".to_string())
                .expect("query intact record")
                .expect("existing record must still exist");
            assert_eq!(
                intact_rec.values[0].value,
                CoreFieldValue::Text {
                    text_value: "Original Entry".to_string()
                }
            );
        }

        // Valid strings (including empty string), explicit JSON null, and omitted value keys remain valid
        let valid_payload = make_payload(
            r#""f_text": {"id": "v1", "type": "text", "value": ""}, "f_long": {"id": "v2", "type": "longText", "value": null}, "f_choice": {"id": "v3", "type": "choice", "value": "Gold"}"#,
        );
        let summary =
            vault_core_backup_validate_json(valid_payload.clone()).expect("valid payload");
        assert_eq!(summary.record_count, 1);
        vault_core_backup_restore_json(db_path.clone(), valid_payload)
            .expect("valid restore succeeds");

        let restored = vault_core_db_get_record(db_path.clone(), "rec_new".to_string())
            .expect("get restored")
            .expect("exists");
        assert_eq!(restored.values.len(), 2);

        let _ = vault_core_db_close(db_path.clone());
        let _ = std::fs::remove_file(db_path);
    }

    #[test]
    fn test_csv_export_sanitizes_formula_headers_and_roundtrips() {
        let temp_dir = std::env::temp_dir();
        let suffix = system_time_millis() + 990;
        let db1_path = temp_dir
            .join(format!("test_csv_hdr1_{}.db", suffix))
            .to_string_lossy()
            .to_string();
        let db2_path = temp_dir
            .join(format!("test_csv_hdr2_{}.db", suffix))
            .to_string_lossy()
            .to_string();
        let export_csv_path = temp_dir
            .join(format!("test_csv_hdr_{}.csv", suffix))
            .to_string_lossy()
            .to_string();

        vault_core_db_init(db1_path.clone()).expect("init db1");
        vault_core_db_init(db2_path.clone()).expect("init db2");

        let header_specs = vec![
            ("fh_eq", "=CMD()"),
            ("fh_plus", "+SUM(1,2)"),
            ("fh_minus", "-2+3"),
            ("fh_at", "@SUM(A1)"),
            ("fh_tab", "\t1+1"),
            ("fh_cr", "\r1+1"),
            ("fh_plain", "Title"),
            ("fh_comma", "Notes, Summary"),
        ];

        let fields: Vec<CoreFieldDefinition> = header_specs
            .iter()
            .enumerate()
            .map(|(idx, (fid, name))| CoreFieldDefinition {
                id: (*fid).to_string(),
                database_id: "db_csv_hdr".to_string(),
                name: (*name).to_string(),
                field_type: CoreFieldType::Text,
                position: idx as u32,
                is_required: false,
                choice_options: Vec::new(),
                created_at_epoch_millis: 1000,
                updated_at_epoch_millis: 1000,
            })
            .collect();

        vault_core_db_create_database(
            db1_path.clone(),
            CoreDatabaseDefinition {
                id: "db_csv_hdr".to_string(),
                name: "CSV Header Safety".to_string(),
                description: String::new(),
                fields,
                created_at_epoch_millis: 1000,
                updated_at_epoch_millis: 1000,
            },
        )
        .expect("create db");

        vault_core_db_save_record(
            db1_path.clone(),
            CoreRecord {
                id: "rec_csv_1".to_string(),
                database_id: "db_csv_hdr".to_string(),
                values: vec![
                    CoreRecordValueEntry {
                        field_id: "fh_eq".to_string(),
                        value: CoreFieldValue::Text {
                            text_value: "=1+1".to_string(),
                        },
                    },
                    CoreRecordValueEntry {
                        field_id: "fh_plain".to_string(),
                        value: CoreFieldValue::Text {
                            text_value: "Safe, Value".to_string(),
                        },
                    },
                    CoreRecordValueEntry {
                        field_id: "fh_comma".to_string(),
                        value: CoreFieldValue::Text {
                            text_value: "Quoted \"note\"".to_string(),
                        },
                    },
                ],
                created_at_epoch_millis: 2000,
                updated_at_epoch_millis: 2000,
            },
        )
        .expect("save record");

        vault_core_csv_export(
            db1_path.clone(),
            "db_csv_hdr".to_string(),
            export_csv_path.clone(),
        )
        .expect("export csv");

        let exported_bytes = std::fs::read(&export_csv_path).expect("read exported csv");
        let exported_text = String::from_utf8(exported_bytes).expect("utf8");
        assert!(exported_text.starts_with(
            "'=CMD(),\"'+SUM(1,2)\",'-2+3,'@SUM(A1),'\t1+1,\"'\r1+1\",Title,\"Notes, Summary\"\n"
        ));
        assert!(exported_text.contains("'=1+1"));
        assert!(exported_text.contains("\"Safe, Value\""));
        assert!(exported_text.contains("\"Quoted \"\"note\"\"\""));

        // Verify exported CSV parses and re-imports cleanly
        let parsed_headers =
            vault_core_csv_parse_headers(export_csv_path.clone()).expect("parse exported headers");
        assert_eq!(parsed_headers.len(), 8);
        assert_eq!(parsed_headers[0], "'=CMD()");
        assert_eq!(parsed_headers[6], "Title");
        assert_eq!(parsed_headers[7], "Notes, Summary");

        let reimported = vault_core_csv_import(
            db2_path.clone(),
            export_csv_path.clone(),
            "Reimported".to_string(),
        )
        .expect("reimport csv");
        assert_eq!(reimported.fields.len(), 8);
        let page = vault_core_db_get_records_page(db2_path.clone(), reimported.id, 10, None, None)
            .expect("get reimported records");
        assert_eq!(page.records.len(), 1);

        let _ = vault_core_db_close(db1_path.clone());
        let _ = vault_core_db_close(db2_path.clone());
        let _ = std::fs::remove_file(db1_path);
        let _ = std::fs::remove_file(db2_path);
        let _ = std::fs::remove_file(export_csv_path);
    }
}
