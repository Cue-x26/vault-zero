use crate::domain::error::VaultCoreError;
use crate::domain::models::{CoreDatabaseDefinition, CoreFieldDefinition, CoreFieldType};
use crate::domain::validation::{validate_database_name, validate_field_definition};
use rusqlite::{params, Connection};
use serde_json::Value;

fn serialize_field_config(field: &CoreFieldDefinition) -> Option<String> {
    if !field.choice_options.is_empty() {
        Some(serde_json::json!({ "options": field.choice_options }).to_string())
    } else {
        None
    }
}

/// Inserts a database definition and its fields using an existing open transaction or connection.
pub fn create_database_in_tx(
    conn: &Connection,
    db: &CoreDatabaseDefinition,
) -> Result<(), VaultCoreError> {
    validate_database_name(&db.name)?;

    conn.execute(
        "INSERT INTO databases (id, name, description, created_at, updated_at) VALUES (?1, ?2, ?3, ?4, ?5)",
        params![db.id, db.name, db.description, db.created_at_epoch_millis, db.updated_at_epoch_millis],
    )?;

    for field in &db.fields {
        validate_field_definition(field)?;
        let config_json = serialize_field_config(field);

        conn.execute(
            "INSERT INTO fields (id, database_id, name, type, position, is_required, configuration, created_at, updated_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)",
            params![
                field.id,
                db.id,
                field.name,
                field.field_type.as_serialized_str(),
                field.position,
                if field.is_required { 1 } else { 0 },
                config_json,
                field.created_at_epoch_millis,
                field.updated_at_epoch_millis
            ],
        )?;
    }

    Ok(())
}

pub fn create_database(
    conn: &mut Connection,
    db: &CoreDatabaseDefinition,
) -> Result<(), VaultCoreError> {
    let tx = conn.transaction()?;
    create_database_in_tx(&tx, db)?;
    tx.commit()?;
    Ok(())
}

pub fn update_database(
    conn: &Connection,
    db: &CoreDatabaseDefinition,
) -> Result<(), VaultCoreError> {
    validate_database_name(&db.name)?;

    let count = conn.execute(
        "UPDATE databases SET name = ?1, description = ?2, updated_at = ?3 WHERE id = ?4",
        params![db.name, db.description, db.updated_at_epoch_millis, db.id],
    )?;

    if count == 0 {
        return Err(VaultCoreError::DatabaseNotFound { id: db.id.clone() });
    }
    Ok(())
}

pub fn delete_database(conn: &mut Connection, id: &str) -> Result<(), VaultCoreError> {
    let tx = conn.transaction()?;
    // Manual fallback cascade deletion to ensure complete cleanup
    tx.execute(
        "DELETE FROM field_values WHERE record_id IN (SELECT id FROM records WHERE database_id = ?1)",
        params![id],
    )?;
    tx.execute("DELETE FROM records WHERE database_id = ?1", params![id])?;
    tx.execute("DELETE FROM fields WHERE database_id = ?1", params![id])?;
    let count = tx.execute("DELETE FROM databases WHERE id = ?1", params![id])?;

    if count == 0 {
        return Err(VaultCoreError::DatabaseNotFound { id: id.to_string() });
    }

    tx.commit()?;
    Ok(())
}

pub fn get_database(
    conn: &Connection,
    id: &str,
) -> Result<Option<CoreDatabaseDefinition>, VaultCoreError> {
    let mut stmt = conn.prepare(
        "SELECT id, name, description, created_at, updated_at FROM databases WHERE id = ?1",
    )?;
    let mut rows = stmt.query(params![id])?;

    if let Some(row) = rows.next()? {
        let db_id: String = row.get(0)?;
        let name: String = row.get(1)?;
        let description: String = row.get(2)?;
        let created_at: i64 = row.get(3)?;
        let updated_at: i64 = row.get(4)?;

        let fields = get_fields_for_database(conn, &db_id)?;

        Ok(Some(CoreDatabaseDefinition {
            id: db_id,
            name,
            description,
            fields,
            created_at_epoch_millis: created_at,
            updated_at_epoch_millis: updated_at,
        }))
    } else {
        Ok(None)
    }
}

pub fn get_all_databases(conn: &Connection) -> Result<Vec<CoreDatabaseDefinition>, VaultCoreError> {
    let mut stmt = conn.prepare("SELECT id, name, description, created_at, updated_at FROM databases ORDER BY created_at ASC, id ASC")?;
    let mut rows = stmt.query([])?;

    let mut databases = Vec::new();
    while let Some(row) = rows.next()? {
        let id: String = row.get(0)?;
        let name: String = row.get(1)?;
        let description: String = row.get(2)?;
        let created_at: i64 = row.get(3)?;
        let updated_at: i64 = row.get(4)?;

        let fields = get_fields_for_database(conn, &id)?;

        databases.push(CoreDatabaseDefinition {
            id,
            name,
            description,
            fields,
            created_at_epoch_millis: created_at,
            updated_at_epoch_millis: updated_at,
        });
    }

    Ok(databases)
}

pub fn get_fields_for_database(
    conn: &Connection,
    database_id: &str,
) -> Result<Vec<CoreFieldDefinition>, VaultCoreError> {
    let mut stmt = conn.prepare(
        "SELECT id, database_id, name, type, position, is_required, configuration, created_at, updated_at
         FROM fields WHERE database_id = ?1 ORDER BY position ASC, id ASC",
    )?;
    let mut rows = stmt.query(params![database_id])?;

    let mut fields = Vec::new();
    while let Some(row) = rows.next()? {
        let id: String = row.get(0)?;
        let db_id: String = row.get(1)?;
        let name: String = row.get(2)?;
        let type_str: String = row.get(3)?;
        let position: u32 = row.get(4)?;
        let is_required_int: i32 = row.get(5)?;
        let config_str: Option<String> = row.get(6)?;
        let created_at: i64 = row.get(7)?;
        let updated_at: i64 = row.get(8)?;

        let field_type =
            CoreFieldType::from_serialized_str(&type_str).unwrap_or(CoreFieldType::Text);
        let mut choice_options = Vec::new();

        if let Some(json_str) = config_str {
            if let Ok(Value::Object(map)) = serde_json::from_str::<Value>(&json_str) {
                if let Some(Value::Array(opts)) = map.get("options") {
                    for opt in opts {
                        if let Some(s) = opt.as_str() {
                            choice_options.push(s.to_string());
                        }
                    }
                }
            }
        }

        fields.push(CoreFieldDefinition {
            id,
            database_id: db_id,
            name,
            field_type,
            position,
            is_required: is_required_int != 0,
            choice_options,
            created_at_epoch_millis: created_at,
            updated_at_epoch_millis: updated_at,
        });
    }

    Ok(fields)
}

pub fn create_field(conn: &Connection, field: &CoreFieldDefinition) -> Result<(), VaultCoreError> {
    validate_field_definition(field)?;
    let config_json = serialize_field_config(field);

    conn.execute(
        "INSERT INTO fields (id, database_id, name, type, position, is_required, configuration, created_at, updated_at)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)",
        params![
            field.id,
            field.database_id,
            field.name,
            field.field_type.as_serialized_str(),
            field.position,
            if field.is_required { 1 } else { 0 },
            config_json,
            field.created_at_epoch_millis,
            field.updated_at_epoch_millis
        ],
    )?;

    Ok(())
}

pub fn update_field(conn: &Connection, field: &CoreFieldDefinition) -> Result<(), VaultCoreError> {
    validate_field_definition(field)?;
    let config_json = serialize_field_config(field);

    let count = conn.execute(
        "UPDATE fields SET name = ?1, position = ?2, is_required = ?3, configuration = ?4, updated_at = ?5 WHERE id = ?6",
        params![
            field.name,
            field.position,
            if field.is_required { 1 } else { 0 },
            config_json,
            field.updated_at_epoch_millis,
            field.id
        ],
    )?;

    if count == 0 {
        return Err(VaultCoreError::FieldNotFound {
            id: field.id.clone(),
        });
    }

    Ok(())
}

pub fn update_fields(
    conn: &mut Connection,
    fields: &[CoreFieldDefinition],
) -> Result<(), VaultCoreError> {
    if fields.is_empty() {
        return Ok(());
    }
    let tx = conn.transaction()?;
    for field in fields {
        update_field(&tx, field)?;
    }
    tx.commit()?;
    Ok(())
}

pub fn delete_field(conn: &mut Connection, id: &str) -> Result<String, VaultCoreError> {
    let tx = conn.transaction()?;
    let database_id: String = tx
        .query_row(
            "SELECT database_id FROM fields WHERE id = ?1 LIMIT 1",
            params![id],
            |row| row.get(0),
        )
        .map_err(|err| match err {
            rusqlite::Error::QueryReturnedNoRows => {
                VaultCoreError::FieldNotFound { id: id.to_string() }
            }
            other => VaultCoreError::from(other),
        })?;

    tx.execute("DELETE FROM field_values WHERE field_id = ?1", params![id])?;
    let count = tx.execute("DELETE FROM fields WHERE id = ?1", params![id])?;
    if count == 0 {
        return Err(VaultCoreError::FieldNotFound { id: id.to_string() });
    }
    tx.commit()?;
    Ok(database_id)
}
