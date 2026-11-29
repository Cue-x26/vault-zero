use crate::domain::error::VaultCoreError;
use rusqlite::Connection;

pub const DATABASE_VERSION: i32 = 4;

/// Configures PRAGMAs and runs idempotent migrations to guarantee Schema Version 4.
pub fn initialize_database(conn: &mut Connection) -> Result<(), VaultCoreError> {
    // Enforce foreign key cascade integrity, WAL journal mode, memory temp store, cache size, mmap and busy timeout
    conn.execute_batch(
        "PRAGMA foreign_keys = ON;
         PRAGMA journal_mode = WAL;
         PRAGMA synchronous = NORMAL;
         PRAGMA busy_timeout = 5000;
         PRAGMA cache_size = -2048;
         PRAGMA temp_store = MEMORY;
         PRAGMA mmap_size = 33554432;",
    )?;

    let current_version: i32 = conn.query_row("PRAGMA user_version", [], |row| row.get(0))?;
    if current_version >= DATABASE_VERSION {
        return Ok(());
    }

    let tx = conn.transaction()?;

    if current_version < 2 {
        tx.execute_batch(
            "CREATE TABLE IF NOT EXISTS databases (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                description TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            );

            CREATE TABLE IF NOT EXISTS fields (
                id TEXT PRIMARY KEY,
                database_id TEXT NOT NULL,
                name TEXT NOT NULL,
                type TEXT NOT NULL,
                position INTEGER NOT NULL,
                is_required INTEGER NOT NULL,
                configuration TEXT,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                FOREIGN KEY (database_id) REFERENCES databases (id) ON DELETE CASCADE
            );

            CREATE TABLE IF NOT EXISTS records (
                id TEXT PRIMARY KEY,
                database_id TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                FOREIGN KEY (database_id) REFERENCES databases (id) ON DELETE CASCADE
            );

            CREATE TABLE IF NOT EXISTS field_values (
                id TEXT PRIMARY KEY,
                record_id TEXT NOT NULL,
                field_id TEXT NOT NULL,
                text_value TEXT,
                integer_value INTEGER,
                decimal_value REAL,
                boolean_value INTEGER,
                date_value INTEGER,
                date_time_value INTEGER,
                choice_value TEXT,
                FOREIGN KEY (record_id) REFERENCES records (id) ON DELETE CASCADE,
                FOREIGN KEY (field_id) REFERENCES fields (id) ON DELETE CASCADE,
                UNIQUE(record_id, field_id)
            );",
        )?;
    }

    if current_version < 3 {
        tx.execute(
            "CREATE INDEX IF NOT EXISTS idx_records_database_created_id ON records(database_id, created_at, id);",
            [],
        )?;
    }

    if current_version < 4 {
        tx.execute("DROP TABLE IF EXISTS characters;", [])?;
    }

    // Indices for foreign keys and queries
    tx.execute(
        "CREATE INDEX IF NOT EXISTS idx_fields_database_id ON fields(database_id);",
        [],
    )?;
    tx.execute(
        "CREATE INDEX IF NOT EXISTS idx_fields_database_pos_id ON fields(database_id, position, id);",
        [],
    )?;
    tx.execute(
        "CREATE INDEX IF NOT EXISTS idx_field_values_field_id ON field_values(field_id);",
        [],
    )?;
    tx.execute(
        "CREATE INDEX IF NOT EXISTS idx_records_database_created_id ON records(database_id, created_at, id);",
        [],
    )?;

    if current_version < DATABASE_VERSION {
        tx.execute(&format!("PRAGMA user_version = {};", DATABASE_VERSION), [])?;
    }

    tx.commit()?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_sqlite_pragmas_and_schema_version() {
        let temp_dir = std::env::temp_dir();
        let timestamp = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap()
            .as_millis();
        let db_path = temp_dir
            .join(format!("test_pragma_{}.db", timestamp))
            .to_string_lossy()
            .to_string();

        let mut conn = Connection::open(&db_path).expect("open file db");
        initialize_database(&mut conn).expect("initialize_database");

        let cache_size: i64 = conn
            .query_row("PRAGMA cache_size", [], |r| r.get(0))
            .expect("cache_size");
        assert_eq!(cache_size, -2048, "cache_size must be -2048 (2MB)");

        let temp_store: i64 = conn
            .query_row("PRAGMA temp_store", [], |r| r.get(0))
            .expect("temp_store");
        assert_eq!(temp_store, 2, "temp_store must be 2 (MEMORY)");

        let mmap_size: i64 = conn
            .query_row("PRAGMA mmap_size", [], |r| r.get(0))
            .expect("mmap_size");
        assert_eq!(mmap_size, 33554432, "mmap_size must be 33554432 (32MB)");

        let foreign_keys: i64 = conn
            .query_row("PRAGMA foreign_keys", [], |r| r.get(0))
            .expect("foreign_keys");
        assert_eq!(foreign_keys, 1, "foreign_keys must be ON");

        let user_version: i32 = conn
            .query_row("PRAGMA user_version", [], |r| r.get(0))
            .expect("user_version");
        assert_eq!(user_version, DATABASE_VERSION);

        drop(conn);
        let _ = std::fs::remove_file(db_path);
    }
}
