use crate::domain::error::VaultCoreError;
use crate::domain::models::{
    next_unique_id, system_time_millis, CoreDatabaseDefinition, CoreFieldDefinition, CoreFieldType,
    CoreFieldValue, CoreRecord, CoreRecordValueEntry,
};
use crate::domain::validation::{
    normalize_headers, sanitize_csv_cell, sanitize_file_name, validate_database_name,
};
use crate::storage::database_repo::{create_database_in_tx, get_database, get_fields_for_database};
use crate::storage::record_repo::save_records_batch_in_tx;
use rusqlite::Connection;
use std::fs::File;
use std::io::Write;

fn normalize_cell_newlines(cell: &str) -> String {
    cell.replace("\r\n", "\n").replace('\r', "\n")
}

pub fn parse_csv_headers(file_path: &str) -> Result<Vec<String>, VaultCoreError> {
    let file = File::open(file_path)?;
    let mut reader = csv::ReaderBuilder::new()
        .has_headers(false)
        .flexible(true)
        .from_reader(std::io::BufReader::with_capacity(65536, file));

    if let Some(result) = reader.records().next() {
        let record = result.map_err(|e| VaultCoreError::ImportExport {
            detail: e.to_string(),
        })?;
        let raw: Vec<String> = record.iter().map(normalize_cell_newlines).collect();
        if raw.is_empty() || raw.iter().all(|c| c.trim().is_empty()) {
            return Ok(Vec::new());
        }
        return Ok(normalize_headers(raw));
    }

    Ok(Vec::new())
}

pub fn parse_csv_preview_rows(
    file_path: &str,
    limit: u32,
) -> Result<Vec<Vec<String>>, VaultCoreError> {
    if limit == 0 {
        return Ok(Vec::new());
    }

    let file = File::open(file_path)?;
    let mut reader = csv::ReaderBuilder::new()
        .has_headers(true)
        .flexible(true)
        .from_reader(std::io::BufReader::with_capacity(65536, file));

    let mut rows = Vec::new();
    let mut record = csv::StringRecord::new();
    while reader
        .read_record(&mut record)
        .map_err(|e| VaultCoreError::ImportExport {
            detail: e.to_string(),
        })?
    {
        let cells: Vec<String> = record.iter().map(normalize_cell_newlines).collect();
        if cells.iter().all(|c| c.trim().is_empty()) {
            continue;
        }
        rows.push(cells);
        if rows.len() >= limit as usize {
            break;
        }
    }

    Ok(rows)
}

pub fn import_csv(
    conn: &mut Connection,
    file_path: &str,
    target_database_name: &str,
) -> Result<CoreDatabaseDefinition, VaultCoreError> {
    let valid_name = validate_database_name(target_database_name)?;
    let headers = parse_csv_headers(file_path)?;
    if headers.is_empty() {
        return Err(VaultCoreError::ImportExport {
            detail: "CSV file contains no headers or records.".to_string(),
        });
    }

    let now = system_time_millis();
    let db_id = next_unique_id("db");

    let fields: Vec<CoreFieldDefinition> = headers
        .into_iter()
        .enumerate()
        .map(|(i, name)| CoreFieldDefinition {
            id: format!("f_{}_{}", db_id, i),
            database_id: db_id.clone(),
            name,
            field_type: CoreFieldType::Text,
            position: i as u32,
            is_required: false,
            choice_options: Vec::new(),
            created_at_epoch_millis: now,
            updated_at_epoch_millis: now,
        })
        .collect();

    let db_def = CoreDatabaseDefinition {
        id: db_id.clone(),
        name: valid_name,
        description: format!("Imported from {}", sanitize_file_name(file_path)),
        fields: fields.clone(),
        created_at_epoch_millis: now,
        updated_at_epoch_millis: now,
    };

    // Single transaction guarantees complete rollback on any malformed CSV row or SQLite error.
    let tx = conn.transaction()?;
    create_database_in_tx(&tx, &db_def)?;

    let file = File::open(file_path)?;
    let mut reader = csv::ReaderBuilder::new()
        .has_headers(true)
        .flexible(true)
        .from_reader(std::io::BufReader::with_capacity(65536, file));

    let mut record = csv::StringRecord::new();
    let mut batch = Vec::with_capacity(250);
    let mut row_idx = 0usize;

    while reader
        .read_record(&mut record)
        .map_err(|e| VaultCoreError::ImportExport {
            detail: e.to_string(),
        })?
    {
        if record.iter().all(|c| c.trim().is_empty()) {
            continue;
        }

        let rec_id = format!("rec_{}_{}", db_id, row_idx);
        let rec_time = now + row_idx as i64;

        let mut values = Vec::with_capacity(fields.len());
        for (i, field) in fields.iter().enumerate() {
            let cell = record
                .get(i)
                .map(normalize_cell_newlines)
                .unwrap_or_default();
            values.push(CoreRecordValueEntry {
                field_id: field.id.clone(),
                value: CoreFieldValue::Text { text_value: cell },
            });
        }

        batch.push(CoreRecord {
            id: rec_id,
            database_id: db_id.clone(),
            values,
            created_at_epoch_millis: rec_time,
            updated_at_epoch_millis: rec_time,
        });

        if batch.len() >= 250 {
            save_records_batch_in_tx(&tx, &batch)?;
            batch.clear();
        }
        row_idx += 1;
    }

    if !batch.is_empty() {
        save_records_batch_in_tx(&tx, &batch)?;
    }

    tx.commit()?;
    Ok(db_def)
}

pub fn export_csv(
    conn: &Connection,
    database_id: &str,
    output_path: &str,
) -> Result<String, VaultCoreError> {
    if get_database(conn, database_id)?.is_none() {
        return Err(VaultCoreError::DatabaseNotFound {
            id: database_id.to_string(),
        });
    }

    let fields = get_fields_for_database(conn, database_id)?;
    if fields.is_empty() {
        return Err(VaultCoreError::ImportExport {
            detail: "Database contains no fields to export.".to_string(),
        });
    }

    let file = File::create(output_path)?;
    let mut writer = std::io::BufWriter::with_capacity(65536, file);

    // Write header
    let header_line = fields
        .iter()
        .map(|f| escape_csv_field(&sanitize_csv_cell(&f.name)))
        .collect::<Vec<_>>()
        .join(",");
    writeln!(writer, "{}", header_line)?;

    // Stream records in a single query directly to disk
    crate::storage::record_repo::stream_database_records(
        conn,
        database_id,
        |_rec_id, _created, _updated, val_map| {
            let row_line = fields
                .iter()
                .map(|f| {
                    let cell_str = match val_map.get(f.id.as_str()) {
                        Some(val) => val.as_display_string(),
                        None => String::new(),
                    };
                    escape_csv_field(&sanitize_csv_cell(&cell_str))
                })
                .collect::<Vec<_>>()
                .join(",");

            writeln!(writer, "{}", row_line)?;
            Ok(())
        },
    )?;

    writer.flush()?;
    Ok(output_path.to_string())
}

fn escape_csv_field(val: &str) -> String {
    if val.contains(',') || val.contains('"') || val.contains('\n') || val.contains('\r') {
        format!("\"{}\"", val.replace('"', "\"\""))
    } else {
        val.to_string()
    }
}
