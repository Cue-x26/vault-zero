use crate::domain::error::VaultCoreError;
use crate::domain::models::{CoreBackupSummary, CoreFieldType, CoreFieldValue};
use crate::domain::time::{epoch_millis_to_iso8601, parse_iso8601_or_millis};
use crate::storage::database_repo::{get_all_databases, get_fields_for_database};
use rusqlite::{params, Connection};
use serde_json::{json, Value};
use std::collections::{HashMap, HashSet};

/// Upper bound for `.vzbackup` JSON payloads (50 MiB). Protects mobile memory from
/// uncontrolled allocations on oversized or corrupted user-selected files.
pub const MAX_BACKUP_JSON_BYTES: usize = 50 * 1024 * 1024;

pub fn export_json_backup(conn: &Connection, app_version: &str) -> Result<String, VaultCoreError> {
    let databases = get_all_databases(conn)?;
    let mut all_fields = Vec::new();
    let mut records_json = Vec::new();

    for db in &databases {
        let fields = get_fields_for_database(conn, &db.id)?;
        all_fields.extend(fields);

        crate::storage::record_repo::stream_database_records(
            conn,
            &db.id,
            |rec_id, created_at, updated_at, val_map| {
                let mut vals_obj = serde_json::Map::new();
                for (field_id, value) in val_map {
                    let (type_str, val_obj) = match value {
                        CoreFieldValue::Text { text_value } => {
                            ("text", Value::String(text_value.clone()))
                        }
                        CoreFieldValue::LongText { text_value } => {
                            ("longText", Value::String(text_value.clone()))
                        }
                        CoreFieldValue::Integer { int_value } => ("integer", json!(int_value)),
                        CoreFieldValue::Decimal { dec_value } => ("decimal", json!(dec_value)),
                        CoreFieldValue::Boolean { bool_value } => ("boolean", json!(bool_value)),
                        CoreFieldValue::Date { epoch_millis } => (
                            "date",
                            Value::String(epoch_millis_to_iso8601(*epoch_millis)),
                        ),
                        CoreFieldValue::DateTime { epoch_millis } => (
                            "dateTime",
                            Value::String(epoch_millis_to_iso8601(*epoch_millis)),
                        ),
                        CoreFieldValue::Choice { choice_value } => {
                            ("choice", Value::String(choice_value.clone()))
                        }
                    };

                    vals_obj.insert(
                        field_id.clone(),
                        json!({
                            "id": format!("{}_{}", rec_id, field_id),
                            "recordId": rec_id,
                            "fieldId": field_id,
                            "type": type_str,
                            "value": val_obj
                        }),
                    );
                }

                records_json.push(json!({
                    "id": rec_id,
                    "databaseId": db.id,
                    "values": vals_obj,
                    "createdAt": epoch_millis_to_iso8601(created_at),
                    "updatedAt": epoch_millis_to_iso8601(updated_at)
                }));
                Ok(())
            },
        )?;
    }

    let dbs_json: Vec<Value> = databases
        .iter()
        .map(|db| {
            json!({
                "id": db.id,
                "name": db.name,
                "description": db.description,
                "createdAt": epoch_millis_to_iso8601(db.created_at_epoch_millis),
                "updatedAt": epoch_millis_to_iso8601(db.updated_at_epoch_millis),
            })
        })
        .collect();

    let fields_json: Vec<Value> = all_fields
        .iter()
        .map(|f| {
            let config_json = if !f.choice_options.is_empty() {
                Some(json!({ "type": "choice", "options": f.choice_options }))
            } else {
                None
            };
            json!({
                "id": f.id,
                "databaseId": f.database_id,
                "name": f.name,
                "type": f.field_type.as_serialized_str(),
                "position": f.position,
                "isRequired": f.is_required,
                "configuration": config_json,
                "createdAt": epoch_millis_to_iso8601(f.created_at_epoch_millis),
                "updatedAt": epoch_millis_to_iso8601(f.updated_at_epoch_millis),
            })
        })
        .collect();

    let root = json!({
        "backupFormatVersion": 1,
        "appVersion": app_version,
        "exportDate": epoch_millis_to_iso8601(crate::domain::models::system_time_millis()),
        "databases": dbs_json,
        "fields": fields_json,
        "records": records_json
    });

    Ok(serde_json::to_string_pretty(&root)?)
}

fn validate_backup_payload(
    json_content: &str,
) -> Result<(Value, CoreBackupSummary), VaultCoreError> {
    if json_content.len() > MAX_BACKUP_JSON_BYTES {
        return Err(VaultCoreError::Backup {
            detail: format!(
                "Backup file exceeds maximum supported size of {} MB.",
                MAX_BACKUP_JSON_BYTES / (1024 * 1024)
            ),
        });
    }
    if json_content.trim().is_empty() || json_content.as_bytes().contains(&0) {
        return Err(VaultCoreError::Backup {
            detail: "Invalid backup content: empty or binary data.".to_string(),
        });
    }

    let root: Value = serde_json::from_str(json_content).map_err(|e| VaultCoreError::Backup {
        detail: format!("Invalid JSON: {}", e),
    })?;

    let version = root
        .get("backupFormatVersion")
        .and_then(|v| v.as_i64())
        .ok_or_else(|| VaultCoreError::Backup {
            detail: "Missing or invalid backupFormatVersion".to_string(),
        })?;

    if version != 1 {
        return Err(VaultCoreError::Backup {
            detail: format!("Unsupported backup format version: {}", version),
        });
    }

    let export_date = root
        .get("exportDate")
        .and_then(|v| v.as_str())
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .ok_or_else(|| VaultCoreError::Backup {
            detail: "Missing exportDate in backup file".to_string(),
        })?;
    parse_iso_or_millis(Some(&Value::String(export_date.clone())))?;

    let app_version = root
        .get("appVersion")
        .and_then(|v| v.as_str())
        .map(|s| s.to_string())
        .unwrap_or_else(|| "Unknown".to_string());

    let dbs_array = root
        .get("databases")
        .and_then(|v| v.as_array())
        .ok_or_else(|| VaultCoreError::Backup {
            detail: "Missing databases array".to_string(),
        })?;

    let fields_array = root
        .get("fields")
        .and_then(|v| v.as_array())
        .ok_or_else(|| VaultCoreError::Backup {
            detail: "Missing fields array".to_string(),
        })?;

    let records_array = root
        .get("records")
        .and_then(|v| v.as_array())
        .ok_or_else(|| VaultCoreError::Backup {
            detail: "Missing records array".to_string(),
        })?;

    // In-memory relational integrity & type verification before atomic transaction
    let mut db_ids = HashSet::new();
    let mut field_ids = HashSet::new();
    let mut field_types_by_id: HashMap<String, CoreFieldType> = HashMap::new();
    let mut db_for_field = HashMap::new();
    let mut record_ids = HashSet::new();
    let mut value_ids = HashSet::new();

    // 1. Pre-validate databases
    for db_val in dbs_array {
        let id = db_val
            .get("id")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .trim();
        if id.is_empty() {
            return Err(VaultCoreError::Backup {
                detail: "Database ID cannot be blank".to_string(),
            });
        }
        if !db_ids.insert(id.to_string()) {
            return Err(VaultCoreError::Backup {
                detail: format!("Duplicate database ID: {}", id),
            });
        }
        let name = db_val
            .get("name")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .trim();
        if name.is_empty() {
            return Err(VaultCoreError::Backup {
                detail: "Database name cannot be blank".to_string(),
            });
        }
        parse_iso_or_millis(db_val.get("createdAt"))?;
        parse_iso_or_millis(db_val.get("updatedAt"))?;
    }

    // 2. Pre-validate fields
    for f_val in fields_array {
        let id = f_val
            .get("id")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .trim();
        let db_id = f_val
            .get("databaseId")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .trim();
        let name = f_val
            .get("name")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .trim();
        let type_str = f_val.get("type").and_then(|v| v.as_str()).unwrap_or("");
        if id.is_empty() {
            return Err(VaultCoreError::Backup {
                detail: "Field ID cannot be blank".to_string(),
            });
        }
        if name.is_empty() {
            return Err(VaultCoreError::Backup {
                detail: format!("Field name cannot be blank for field {}", id),
            });
        }
        if !field_ids.insert(id.to_string()) {
            return Err(VaultCoreError::Backup {
                detail: format!("Duplicate field ID: {}", id),
            });
        }
        if !db_ids.contains(db_id) {
            return Err(VaultCoreError::Backup {
                detail: format!("Field {} references missing database {}", id, db_id),
            });
        }
        let parsed_field_type =
            CoreFieldType::from_serialized_str(type_str).ok_or_else(|| VaultCoreError::Backup {
                detail: format!("Unknown field type '{}' for field {}", type_str, id),
            })?;
        parse_iso_or_millis(f_val.get("createdAt"))?;
        parse_iso_or_millis(f_val.get("updatedAt"))?;
        field_types_by_id.insert(id.to_string(), parsed_field_type);
        db_for_field.insert(id.to_string(), db_id.to_string());
    }

    // 3. Pre-validate records & values
    for r_val in records_array {
        let id = r_val
            .get("id")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .trim();
        if id.is_empty() {
            return Err(VaultCoreError::Backup {
                detail: "Record ID cannot be blank".to_string(),
            });
        }
        if !record_ids.insert(id.to_string()) {
            return Err(VaultCoreError::Backup {
                detail: format!("Duplicate record ID: {}", id),
            });
        }

        let db_id = r_val
            .get("databaseId")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .trim();
        if !db_ids.contains(db_id) {
            return Err(VaultCoreError::Backup {
                detail: format!("Record {} references missing database {}", id, db_id),
            });
        }
        parse_iso_or_millis(r_val.get("createdAt"))?;
        parse_iso_or_millis(r_val.get("updatedAt"))?;

        if let Some(Value::Object(vals_map)) = r_val.get("values") {
            for (field_id, val_obj) in vals_map {
                let expected_db = match db_for_field.get(field_id) {
                    Some(d) => d.as_str(),
                    None => {
                        return Err(VaultCoreError::Backup {
                            detail: format!("Record {} references missing field {}", id, field_id),
                        });
                    }
                };

                if expected_db != db_id {
                    return Err(VaultCoreError::Backup {
                        detail: format!(
                            "Record {} in database {} references field {} belonging to database {}",
                            id, db_id, field_id, expected_db
                        ),
                    });
                }

                let val_id = val_obj
                    .get("id")
                    .and_then(|v| v.as_str())
                    .unwrap_or("")
                    .trim();
                if val_id.is_empty() {
                    return Err(VaultCoreError::Backup {
                        detail: format!("Value ID cannot be blank in record {}", id),
                    });
                }
                if !value_ids.insert(val_id.to_string()) {
                    return Err(VaultCoreError::Backup {
                        detail: format!("Duplicate value ID in backup: {}", val_id),
                    });
                }

                if let Some(inner_rec_id) = val_obj.get("recordId").and_then(|v| v.as_str()) {
                    if inner_rec_id != id {
                        return Err(VaultCoreError::Backup {
                            detail: format!(
                                "Record value {} has mismatched recordId '{}' (expected '{}')",
                                val_id, inner_rec_id, id
                            ),
                        });
                    }
                }
                if let Some(inner_field_id) = val_obj.get("fieldId").and_then(|v| v.as_str()) {
                    if inner_field_id != field_id {
                        return Err(VaultCoreError::Backup {
                            detail: format!(
                                "Record value {} has mismatched fieldId '{}' (expected '{}')",
                                val_id, inner_field_id, field_id
                            ),
                        });
                    }
                }

                let expected_type =
                    *field_types_by_id
                        .get(field_id)
                        .ok_or_else(|| VaultCoreError::Backup {
                            detail: format!("Missing type definition for field {}", field_id),
                        })?;

                let val_type_str =
                    val_obj
                        .get("type")
                        .and_then(|v| v.as_str())
                        .ok_or_else(|| VaultCoreError::Backup {
                            detail: format!(
                                "Missing value type for field {} in record {}",
                                field_id, id
                            ),
                        })?;

                let actual_type =
                    CoreFieldType::from_serialized_str(val_type_str).ok_or_else(|| {
                        VaultCoreError::Backup {
                            detail: format!(
                                "Unknown value type '{}' for field {} in record {}",
                                val_type_str, field_id, id
                            ),
                        }
                    })?;

                if actual_type != expected_type {
                    return Err(VaultCoreError::Backup {
                        detail: format!(
                            "Value type '{}' does not match field type '{}' for field {}",
                            val_type_str,
                            expected_type.as_serialized_str(),
                            field_id
                        ),
                    });
                }

                if let Some(val_data) = val_obj.get("value") {
                    if !val_data.is_null() {
                        match expected_type {
                            CoreFieldType::Text
                            | CoreFieldType::LongText
                            | CoreFieldType::Choice => {
                                if val_data.as_str().is_none() {
                                    return Err(VaultCoreError::Backup {
                                        detail: format!(
                                            "Invalid {} value for field {} in record {}",
                                            expected_type.as_serialized_str(),
                                            field_id,
                                            id
                                        ),
                                    });
                                }
                            }
                            CoreFieldType::Date | CoreFieldType::DateTime => {
                                parse_iso_or_millis(Some(val_data))?;
                            }
                            CoreFieldType::Integer => {
                                if val_data.as_i64().is_none() {
                                    return Err(VaultCoreError::Backup {
                                        detail: format!(
                                            "Invalid integer value for field {} in record {}",
                                            field_id, id
                                        ),
                                    });
                                }
                            }
                            CoreFieldType::Decimal => match val_data.as_f64() {
                                Some(f) if f.is_finite() => {}
                                _ => {
                                    return Err(VaultCoreError::Backup {
                                        detail: format!(
                                            "Invalid decimal value for field {} in record {}",
                                            field_id, id
                                        ),
                                    });
                                }
                            },
                            CoreFieldType::Boolean => {
                                if val_data.as_bool().is_none() {
                                    return Err(VaultCoreError::Backup {
                                        detail: format!(
                                            "Invalid boolean value for field {} in record {}",
                                            field_id, id
                                        ),
                                    });
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    let summary = CoreBackupSummary {
        backup_format_version: version,
        app_version,
        export_date,
        database_count: dbs_array.len() as u32,
        field_count: fields_array.len() as u32,
        record_count: records_array.len() as u32,
    };

    Ok((root, summary))
}

pub fn validate_json_backup(json_content: &str) -> Result<CoreBackupSummary, VaultCoreError> {
    let (_root, summary) = validate_backup_payload(json_content)?;
    Ok(summary)
}

pub fn restore_json_backup(
    conn: &mut Connection,
    json_content: &str,
) -> Result<(), VaultCoreError> {
    let (root, _summary) = validate_backup_payload(json_content)?;

    let dbs_array = root
        .get("databases")
        .and_then(|v| v.as_array())
        .ok_or_else(|| VaultCoreError::Backup {
            detail: "Missing databases array".to_string(),
        })?;
    let fields_array = root
        .get("fields")
        .and_then(|v| v.as_array())
        .ok_or_else(|| VaultCoreError::Backup {
            detail: "Missing fields array".to_string(),
        })?;
    let records_array = root
        .get("records")
        .and_then(|v| v.as_array())
        .ok_or_else(|| VaultCoreError::Backup {
            detail: "Missing records array".to_string(),
        })?;

    // Atomic wipe and restore
    let tx = conn.transaction()?;

    tx.execute("DELETE FROM field_values", [])?;
    tx.execute("DELETE FROM records", [])?;
    tx.execute("DELETE FROM fields", [])?;
    tx.execute("DELETE FROM databases", [])?;

    // 1. Insert databases
    for db_val in dbs_array {
        let id = db_val.get("id").and_then(|v| v.as_str()).unwrap_or("");
        let name = db_val.get("name").and_then(|v| v.as_str()).unwrap_or("");
        let desc = db_val
            .get("description")
            .and_then(|v| v.as_str())
            .unwrap_or("");
        let created_at = parse_iso_or_millis(db_val.get("createdAt"))?;
        let updated_at = parse_iso_or_millis(db_val.get("updatedAt"))?;

        tx.execute(
            "INSERT INTO databases (id, name, description, created_at, updated_at) VALUES (?1, ?2, ?3, ?4, ?5)",
            params![id, name, desc, created_at, updated_at],
        )?;
    }

    // 2. Insert fields
    for f_val in fields_array {
        let id = f_val.get("id").and_then(|v| v.as_str()).unwrap_or("");
        let db_id = f_val
            .get("databaseId")
            .and_then(|v| v.as_str())
            .unwrap_or("");
        let name = f_val.get("name").and_then(|v| v.as_str()).unwrap_or("");
        let type_str = f_val.get("type").and_then(|v| v.as_str()).unwrap_or("text");
        let pos = f_val.get("position").and_then(|v| v.as_i64()).unwrap_or(0);
        let req = f_val
            .get("isRequired")
            .and_then(|v| v.as_bool())
            .unwrap_or(false);
        let config_str: Option<String> = f_val.get("configuration").and_then(|v| {
            if v.is_null() {
                None
            } else if let Some(s) = v.as_str() {
                Some(s.to_string())
            } else {
                Some(v.to_string())
            }
        });
        let created_at = parse_iso_or_millis(f_val.get("createdAt"))?;
        let updated_at = parse_iso_or_millis(f_val.get("updatedAt"))?;

        tx.execute(
            "INSERT INTO fields (id, database_id, name, type, position, is_required, configuration, created_at, updated_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)",
            params![id, db_id, name, type_str, pos, if req { 1 } else { 0 }, config_str, created_at, updated_at],
        )?;
    }

    // 3. Insert records & field values
    let mut insert_rec_stmt = tx.prepare_cached(
        "INSERT INTO records (id, database_id, created_at, updated_at) VALUES (?1, ?2, ?3, ?4)",
    )?;
    let mut insert_val_stmt = tx.prepare_cached(
        "INSERT INTO field_values (id, record_id, field_id, text_value, integer_value, decimal_value, boolean_value, date_value, date_time_value, choice_value)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10)",
    )?;

    for r_val in records_array {
        let id = r_val.get("id").and_then(|v| v.as_str()).unwrap_or("");
        let db_id = r_val
            .get("databaseId")
            .and_then(|v| v.as_str())
            .unwrap_or("");
        let created_at = parse_iso_or_millis(r_val.get("createdAt"))?;
        let updated_at = parse_iso_or_millis(r_val.get("updatedAt"))?;

        insert_rec_stmt.execute(params![id, db_id, created_at, updated_at])?;

        if let Some(Value::Object(vals_map)) = r_val.get("values") {
            for (field_id, val_obj) in vals_map {
                let val_id = val_obj.get("id").and_then(|v| v.as_str()).unwrap_or("");
                let val_type = val_obj
                    .get("type")
                    .and_then(|v| v.as_str())
                    .unwrap_or("text");
                let raw_val = val_obj.get("value");
                if raw_val.is_none_or(|v| v.is_null()) {
                    continue;
                }

                let mut text_v = None;
                let mut int_v = None;
                let mut dec_v = None;
                let mut bool_v = None;
                let mut date_v = None;
                let mut dt_v = None;
                let mut choice_v = None;

                match val_type {
                    "text" | "longText" => text_v = raw_val.and_then(|v| v.as_str()),
                    "integer" => int_v = raw_val.and_then(|v| v.as_i64()),
                    "decimal" => dec_v = raw_val.and_then(|v| v.as_f64()),
                    "boolean" => {
                        bool_v = raw_val
                            .and_then(|v| v.as_bool())
                            .map(|b| if b { 1 } else { 0 })
                    }
                    "date" => {
                        if let Some(v) = raw_val {
                            if !v.is_null() {
                                date_v = Some(parse_iso_or_millis(Some(v))?);
                            }
                        }
                    }
                    "dateTime" => {
                        if let Some(v) = raw_val {
                            if !v.is_null() {
                                dt_v = Some(parse_iso_or_millis(Some(v))?);
                            }
                        }
                    }
                    "choice" => choice_v = raw_val.and_then(|v| v.as_str()),
                    _ => {}
                }

                insert_val_stmt.execute(params![
                    val_id, id, field_id, text_v, int_v, dec_v, bool_v, date_v, dt_v, choice_v
                ])?;
            }
        }
    }

    drop(insert_rec_stmt);
    drop(insert_val_stmt);

    tx.commit()?;

    let _ = conn.execute("PRAGMA wal_checkpoint(TRUNCATE)", []);
    let _ = conn.execute("VACUUM", []);

    Ok(())
}

fn parse_iso_or_millis(val: Option<&Value>) -> Result<i64, VaultCoreError> {
    match val {
        Some(Value::Number(n)) => {
            if let Some(i) = n.as_i64() {
                Ok(i)
            } else if let Some(f) = n.as_f64() {
                Ok(f.round() as i64)
            } else {
                Err(VaultCoreError::Backup {
                    detail: "Invalid numeric timestamp in backup".to_string(),
                })
            }
        }
        Some(Value::String(s)) => {
            parse_iso8601_or_millis(s).ok_or_else(|| VaultCoreError::Backup {
                detail: format!("Invalid timestamp string in backup: '{}'", s),
            })
        }
        _ => Err(VaultCoreError::Backup {
            detail: "Missing timestamp value in backup".to_string(),
        }),
    }
}
