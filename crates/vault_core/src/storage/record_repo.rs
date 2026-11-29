use crate::domain::error::VaultCoreError;
use crate::domain::models::{
    CoreFieldType, CoreFieldValue, CoreRecord, CoreRecordCursor, CoreRecordPage,
    CoreRecordValueEntry,
};
use crate::domain::validation::validate_record;
use crate::storage::database_repo::get_fields_for_database;
use rusqlite::{params, Connection};
use std::collections::{HashMap, HashSet};

pub fn save_record(conn: &mut Connection, record: &CoreRecord) -> Result<(), VaultCoreError> {
    save_records_batch(conn, std::slice::from_ref(record))
}

pub fn save_records_batch(
    conn: &mut Connection,
    records: &[CoreRecord],
) -> Result<(), VaultCoreError> {
    if records.is_empty() {
        return Ok(());
    }

    let tx = conn.transaction()?;
    save_records_batch_in_tx(&tx, records)?;
    tx.commit()?;
    Ok(())
}

/// Persists a batch of records on an already-open transaction/connection without committing.
pub(crate) fn save_records_batch_in_tx(
    tx: &Connection,
    records: &[CoreRecord],
) -> Result<(), VaultCoreError> {
    if records.is_empty() {
        return Ok(());
    }

    // 1. Verify databases and load schema once per unique database
    let mut fields_by_db: HashMap<&str, Vec<crate::domain::models::CoreFieldDefinition>> =
        HashMap::new();
    let mut verified_dbs: HashSet<&str> = HashSet::new();

    for record in records {
        let db_id = record.database_id.as_str();
        if verified_dbs.insert(db_id) {
            let db_exists: bool = tx
                .query_row(
                    "SELECT 1 FROM databases WHERE id = ?1 LIMIT 1",
                    params![db_id],
                    |_| Ok(true),
                )
                .unwrap_or(false);

            if !db_exists {
                return Err(VaultCoreError::DatabaseNotFound {
                    id: record.database_id.clone(),
                });
            }

            let fields = get_fields_for_database(tx, db_id)?;
            fields_by_db.insert(db_id, fields);
        }

        let fields = fields_by_db.get(db_id).unwrap();
        validate_record(fields, record)?;
    }

    // 2. Prepare statements once for all records in this batch
    let mut check_db_stmt =
        tx.prepare_cached("SELECT database_id FROM records WHERE id = ?1 LIMIT 1")?;
    let mut update_rec_stmt =
        tx.prepare_cached("UPDATE records SET updated_at = ?1 WHERE id = ?2")?;
    let mut insert_rec_stmt = tx.prepare_cached(
        "INSERT INTO records (id, database_id, created_at, updated_at) VALUES (?1, ?2, ?3, ?4)",
    )?;
    let mut delete_vals_stmt =
        tx.prepare_cached("DELETE FROM field_values WHERE record_id = ?1")?;
    let mut upsert_val_stmt = tx.prepare_cached(
        "INSERT OR REPLACE INTO field_values (id, record_id, field_id, text_value, integer_value, decimal_value, boolean_value, date_value, date_time_value, choice_value)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10)",
    )?;

    let mut val_id_buf = String::with_capacity(64);

    for record in records {
        // Cross-database ownership check
        let existing_db_id: Option<String> = check_db_stmt
            .query_row(params![record.id], |row| row.get(0))
            .ok();

        if let Some(existing_db) = existing_db_id {
            if existing_db != record.database_id {
                return Err(VaultCoreError::CrossDatabaseViolation {
                    detail: format!(
                        "Record {} belongs to database {}, cannot save under database {}",
                        record.id, existing_db, record.database_id
                    ),
                });
            }
        }

        let updated_count =
            update_rec_stmt.execute(params![record.updated_at_epoch_millis, record.id])?;

        let is_new = updated_count == 0;
        if is_new {
            insert_rec_stmt.execute(params![
                record.id,
                record.database_id,
                record.created_at_epoch_millis,
                record.updated_at_epoch_millis
            ])?;
        } else {
            // Delete existing values for this record to guarantee no stale values remain
            delete_vals_stmt.execute(params![record.id])?;
        }

        // Upsert field values
        for entry in &record.values {
            val_id_buf.clear();
            val_id_buf.push_str(&record.id);
            val_id_buf.push('_');
            val_id_buf.push_str(&entry.field_id);

            let mut text_val: Option<&str> = None;
            let mut int_val: Option<i64> = None;
            let mut dec_val: Option<f64> = None;
            let mut bool_val: Option<i32> = None;
            let mut date_val: Option<i64> = None;
            let mut date_time_val: Option<i64> = None;
            let mut choice_val: Option<&str> = None;

            match &entry.value {
                CoreFieldValue::Text { text_value } => text_val = Some(text_value),
                CoreFieldValue::LongText { text_value } => text_val = Some(text_value),
                CoreFieldValue::Integer { int_value } => int_val = Some(*int_value),
                CoreFieldValue::Decimal { dec_value } => dec_val = Some(*dec_value),
                CoreFieldValue::Boolean { bool_value } => {
                    bool_val = Some(if *bool_value { 1 } else { 0 })
                }
                CoreFieldValue::Date { epoch_millis } => date_val = Some(*epoch_millis),
                CoreFieldValue::DateTime { epoch_millis } => date_time_val = Some(*epoch_millis),
                CoreFieldValue::Choice { choice_value } => choice_val = Some(choice_value),
            }

            upsert_val_stmt.execute(params![
                &val_id_buf,
                &record.id,
                &entry.field_id,
                text_val,
                int_val,
                dec_val,
                bool_val,
                date_val,
                date_time_val,
                choice_val
            ])?;
        }
    }

    drop(check_db_stmt);
    drop(update_rec_stmt);
    drop(insert_rec_stmt);
    drop(delete_vals_stmt);
    drop(upsert_val_stmt);

    Ok(())
}

pub fn delete_record(conn: &mut Connection, id: &str) -> Result<(), VaultCoreError> {
    let tx = conn.transaction()?;
    tx.execute("DELETE FROM field_values WHERE record_id = ?1", params![id])?;
    let count = tx.execute("DELETE FROM records WHERE id = ?1", params![id])?;
    if count == 0 {
        return Err(VaultCoreError::RecordNotFound { id: id.to_string() });
    }
    tx.commit()?;
    Ok(())
}

pub fn get_record(conn: &Connection, id: &str) -> Result<Option<CoreRecord>, VaultCoreError> {
    let mut stmt = conn.prepare_cached(
        "SELECT id, database_id, created_at, updated_at FROM records WHERE id = ?1",
    )?;
    let mut rows = stmt.query(params![id])?;

    if let Some(row) = rows.next()? {
        let record_id: String = row.get(0)?;
        let database_id: String = row.get(1)?;
        let created_at: i64 = row.get(2)?;
        let updated_at: i64 = row.get(3)?;

        let mut val_stmt = conn.prepare_cached(
            "SELECT fv.field_id, f.type, fv.text_value, fv.integer_value, fv.decimal_value, fv.boolean_value, fv.date_value, fv.date_time_value, fv.choice_value
             FROM field_values fv
             INNER JOIN fields f ON fv.field_id = f.id
             WHERE fv.record_id = ?1
             ORDER BY f.position ASC, f.id ASC",
        )?;
        let mut val_rows = val_stmt.query(params![id])?;

        let mut values = Vec::new();
        while let Some(vr) = val_rows.next()? {
            let field_id: String = vr.get(0)?;
            let type_str: String = vr.get(1)?;
            let field_type =
                CoreFieldType::from_serialized_str(&type_str).unwrap_or(CoreFieldType::Text);

            if let Some(value) = map_row_to_field_value(vr, field_type, 2)? {
                values.push(CoreRecordValueEntry { field_id, value });
            }
        }

        Ok(Some(CoreRecord {
            id: record_id,
            database_id,
            values,
            created_at_epoch_millis: created_at,
            updated_at_epoch_millis: updated_at,
        }))
    } else {
        Ok(None)
    }
}

pub fn get_records_page(
    conn: &Connection,
    database_id: &str,
    limit: u32,
    after: Option<CoreRecordCursor>,
) -> Result<CoreRecordPage, VaultCoreError> {
    let limit_plus_one = limit + 1;
    let mut raw_records = Vec::with_capacity(limit_plus_one as usize);

    if let Some(cursor) = after {
        let mut stmt = conn.prepare_cached(
            "SELECT id, created_at, updated_at FROM records
             WHERE database_id = ?1 AND (created_at, id) < (?2, ?3)
             ORDER BY created_at DESC, id DESC LIMIT ?4",
        )?;
        let mut rows = stmt.query(params![
            database_id,
            cursor.created_at_epoch_millis,
            cursor.id,
            limit_plus_one
        ])?;
        while let Some(row) = rows.next()? {
            raw_records.push((
                row.get::<_, String>(0)?,
                row.get::<_, i64>(1)?,
                row.get::<_, i64>(2)?,
            ));
        }
    } else {
        let mut stmt = conn.prepare_cached(
            "SELECT id, created_at, updated_at FROM records
             WHERE database_id = ?1
             ORDER BY created_at DESC, id DESC LIMIT ?2",
        )?;
        let mut rows = stmt.query(params![database_id, limit_plus_one])?;
        while let Some(row) = rows.next()? {
            raw_records.push((
                row.get::<_, String>(0)?,
                row.get::<_, i64>(1)?,
                row.get::<_, i64>(2)?,
            ));
        }
    }

    let has_more = raw_records.len() > limit as usize;
    let page_records = if has_more {
        &raw_records[..limit as usize]
    } else {
        &raw_records[..]
    };

    if page_records.is_empty() {
        return Ok(CoreRecordPage {
            records: Vec::new(),
            next_cursor: None,
            has_more: false,
        });
    }

    // Load fields once to avoid expensive per-cell joins on the fields table
    let fields = get_fields_for_database(conn, database_id)?;
    let field_type_map: HashMap<&str, CoreFieldType> = fields
        .iter()
        .map(|f| (f.id.as_str(), f.field_type))
        .collect();
    let field_pos_map: HashMap<&str, usize> = fields
        .iter()
        .enumerate()
        .map(|(idx, f)| (f.id.as_str(), idx))
        .collect();

    let page_ids: Vec<&str> = page_records.iter().map(|(id, _, _)| id.as_str()).collect();
    let placeholders = page_ids.iter().map(|_| "?").collect::<Vec<_>>().join(",");
    let sql = format!(
        "SELECT fv.record_id, fv.field_id, fv.text_value, fv.integer_value, fv.decimal_value, fv.boolean_value, fv.date_value, fv.date_time_value, fv.choice_value
         FROM field_values fv
         WHERE fv.record_id IN ({})",
        placeholders
    );

    let mut stmt = conn.prepare(&sql)?;
    let mut bind_params: Vec<&dyn rusqlite::ToSql> = Vec::with_capacity(page_ids.len());
    for id in &page_ids {
        bind_params.push(id);
    }
    let mut val_rows = stmt.query(rusqlite::params_from_iter(bind_params))?;

    let mut values_by_record: HashMap<&str, Vec<CoreRecordValueEntry>> =
        HashMap::with_capacity(page_records.len());
    for id in &page_ids {
        values_by_record.insert(*id, Vec::new());
    }

    while let Some(vr) = val_rows.next()? {
        let record_id: &str = vr.get_ref(0)?.as_str()?;
        let field_id: &str = vr.get_ref(1)?.as_str()?;
        let field_type = field_type_map
            .get(field_id)
            .copied()
            .unwrap_or(CoreFieldType::Text);

        if let Some(value) = map_row_to_field_value(vr, field_type, 2)? {
            if let Some(list) = values_by_record.get_mut(record_id) {
                list.push(CoreRecordValueEntry {
                    field_id: field_id.to_string(),
                    value,
                });
            }
        }
    }

    for list in values_by_record.values_mut() {
        list.sort_by_key(|e| {
            field_pos_map
                .get(e.field_id.as_str())
                .copied()
                .unwrap_or(usize::MAX)
        });
    }

    let records: Vec<CoreRecord> = page_records
        .iter()
        .map(|(id, created_at, updated_at)| CoreRecord {
            id: id.clone(),
            database_id: database_id.to_string(),
            values: values_by_record.remove(id.as_str()).unwrap_or_default(),
            created_at_epoch_millis: *created_at,
            updated_at_epoch_millis: *updated_at,
        })
        .collect();

    let next_cursor = if has_more && !records.is_empty() {
        let last = records.last().unwrap();
        Some(CoreRecordCursor {
            created_at_epoch_millis: last.created_at_epoch_millis,
            id: last.id.clone(),
        })
    } else {
        None
    };

    Ok(CoreRecordPage {
        records,
        next_cursor,
        has_more,
    })
}

/// Streams records and their field values for a database directly from SQLite
/// in keyset order `(created_at ASC, id ASC)` without materializing full record pages.
pub fn stream_database_records<F>(
    conn: &Connection,
    database_id: &str,
    mut on_record: F,
) -> Result<(), VaultCoreError>
where
    F: FnMut(&str, i64, i64, &HashMap<String, CoreFieldValue>) -> Result<(), VaultCoreError>,
{
    let fields = get_fields_for_database(conn, database_id)?;
    let field_type_map: HashMap<&str, CoreFieldType> = fields
        .iter()
        .map(|f| (f.id.as_str(), f.field_type))
        .collect();

    let mut stmt = conn.prepare_cached(
        "SELECT r.id, r.created_at, r.updated_at, fv.field_id, fv.text_value, fv.integer_value, fv.decimal_value, fv.boolean_value, fv.date_value, fv.date_time_value, fv.choice_value
         FROM records r
         LEFT JOIN field_values fv ON r.id = fv.record_id
         WHERE r.database_id = ?1
         ORDER BY r.created_at ASC, r.id ASC",
    )?;

    let mut rows = stmt.query(params![database_id])?;

    let mut current_id: Option<String> = None;
    let mut current_created: i64 = 0;
    let mut current_updated: i64 = 0;
    let mut current_values: HashMap<String, CoreFieldValue> = HashMap::with_capacity(fields.len());

    while let Some(row) = rows.next()? {
        let rec_id: &str = row.get_ref(0)?.as_str()?;

        match &current_id {
            Some(curr) if curr == rec_id => {
                if let Ok(rusqlite::types::ValueRef::Text(f_bytes)) = row.get_ref(3) {
                    let field_id = std::str::from_utf8(f_bytes).unwrap_or("");
                    let field_type = field_type_map
                        .get(field_id)
                        .copied()
                        .unwrap_or(CoreFieldType::Text);
                    if let Some(val) = map_row_to_field_value(row, field_type, 4)? {
                        current_values.insert(field_id.to_string(), val);
                    }
                }
            }
            Some(curr) => {
                on_record(curr, current_created, current_updated, &current_values)?;
                current_values.clear();

                current_id = Some(rec_id.to_string());
                current_created = row.get(1)?;
                current_updated = row.get(2)?;

                if let Ok(rusqlite::types::ValueRef::Text(f_bytes)) = row.get_ref(3) {
                    let field_id = std::str::from_utf8(f_bytes).unwrap_or("");
                    let field_type = field_type_map
                        .get(field_id)
                        .copied()
                        .unwrap_or(CoreFieldType::Text);
                    if let Some(val) = map_row_to_field_value(row, field_type, 4)? {
                        current_values.insert(field_id.to_string(), val);
                    }
                }
            }
            None => {
                current_id = Some(rec_id.to_string());
                current_created = row.get(1)?;
                current_updated = row.get(2)?;

                if let Ok(rusqlite::types::ValueRef::Text(f_bytes)) = row.get_ref(3) {
                    let field_id = std::str::from_utf8(f_bytes).unwrap_or("");
                    let field_type = field_type_map
                        .get(field_id)
                        .copied()
                        .unwrap_or(CoreFieldType::Text);
                    if let Some(val) = map_row_to_field_value(row, field_type, 4)? {
                        current_values.insert(field_id.to_string(), val);
                    }
                }
            }
        }
    }

    if let Some(curr) = current_id {
        on_record(&curr, current_created, current_updated, &current_values)?;
    }

    Ok(())
}

fn map_row_to_field_value(
    row: &rusqlite::Row,
    field_type: CoreFieldType,
    start_idx: usize,
) -> Result<Option<CoreFieldValue>, rusqlite::Error> {
    match field_type {
        CoreFieldType::Text => {
            let s: Option<String> = row.get(start_idx)?;
            Ok(s.map(|text_value| CoreFieldValue::Text { text_value }))
        }
        CoreFieldType::LongText => {
            let s: Option<String> = row.get(start_idx)?;
            Ok(s.map(|text_value| CoreFieldValue::LongText { text_value }))
        }
        CoreFieldType::Integer => {
            let v: Option<i64> = row.get(start_idx + 1)?;
            Ok(v.map(|int_value| CoreFieldValue::Integer { int_value }))
        }
        CoreFieldType::Decimal => {
            let v: Option<f64> = row.get(start_idx + 2)?;
            Ok(v.map(|dec_value| CoreFieldValue::Decimal { dec_value }))
        }
        CoreFieldType::Boolean => {
            let v: Option<i32> = row.get(start_idx + 3)?;
            Ok(v.map(|b| CoreFieldValue::Boolean { bool_value: b != 0 }))
        }
        CoreFieldType::Date => {
            let v: Option<i64> = row.get(start_idx + 4)?;
            Ok(v.map(|epoch_millis| CoreFieldValue::Date { epoch_millis }))
        }
        CoreFieldType::DateTime => {
            let v: Option<i64> = row.get(start_idx + 5)?;
            Ok(v.map(|epoch_millis| CoreFieldValue::DateTime { epoch_millis }))
        }
        CoreFieldType::Choice => {
            let s: Option<String> = row.get(start_idx + 6)?;
            Ok(s.map(|choice_value| CoreFieldValue::Choice { choice_value }))
        }
    }
}
