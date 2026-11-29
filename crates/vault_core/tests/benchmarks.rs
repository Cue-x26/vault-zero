use std::time::Instant;
use vault_core::*;

#[test]
fn benchmark_sqlite_and_csv_performance() {
    let temp_dir = std::env::temp_dir();
    let now = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap()
        .as_millis();
    let db_path = temp_dir
        .join(format!("bench_vault_{}.db", now))
        .to_string_lossy()
        .to_string();

    vault_core_db_init(db_path.clone()).expect("init db");

    let db_id = "bench_db";
    let db_def = CoreDatabaseDefinition {
        id: db_id.to_string(),
        name: "Benchmark Database".to_string(),
        description: "Benchmark test db".to_string(),
        fields: vec![
            CoreFieldDefinition {
                id: "f_name".to_string(),
                database_id: db_id.to_string(),
                name: "Customer Name".to_string(),
                field_type: CoreFieldType::Text,
                position: 0,
                is_required: true,
                choice_options: Vec::new(),
                created_at_epoch_millis: 1000,
                updated_at_epoch_millis: 1000,
            },
            CoreFieldDefinition {
                id: "f_amount".to_string(),
                database_id: db_id.to_string(),
                name: "Amount".to_string(),
                field_type: CoreFieldType::Decimal,
                position: 1,
                is_required: false,
                choice_options: Vec::new(),
                created_at_epoch_millis: 1000,
                updated_at_epoch_millis: 1000,
            },
            CoreFieldDefinition {
                id: "f_status".to_string(),
                database_id: db_id.to_string(),
                name: "Status".to_string(),
                field_type: CoreFieldType::Text,
                position: 2,
                is_required: false,
                choice_options: Vec::new(),
                created_at_epoch_millis: 1000,
                updated_at_epoch_millis: 1000,
            },
        ],
        created_at_epoch_millis: 1000,
        updated_at_epoch_millis: 1000,
    };
    vault_core_db_create_database(db_path.clone(), db_def).expect("create db");

    // 1. Benchmark bulk insert of 1,000 records
    let mut records = Vec::with_capacity(1000);
    for i in 0..1000 {
        records.push(CoreRecord {
            id: format!("rec_{}", i),
            database_id: db_id.to_string(),
            values: vec![
                CoreRecordValueEntry {
                    field_id: "f_name".to_string(),
                    value: CoreFieldValue::Text {
                        text_value: format!("Customer #{}", i),
                    },
                },
                CoreRecordValueEntry {
                    field_id: "f_amount".to_string(),
                    value: CoreFieldValue::Decimal {
                        dec_value: (i as f64) * 1.5,
                    },
                },
                CoreRecordValueEntry {
                    field_id: "f_status".to_string(),
                    value: CoreFieldValue::Text {
                        text_value: if i % 2 == 0 { "Active" } else { "Pending" }.to_string(),
                    },
                },
            ],
            created_at_epoch_millis: 10000 + i as i64,
            updated_at_epoch_millis: 10000 + i as i64,
        });
    }

    let start_insert = Instant::now();
    vault_core_db_save_records_batch(db_path.clone(), records).expect("batch insert");
    let insert_duration = start_insert.elapsed();
    println!(
        "BENCHMARK: Bulk insert 1,000 records took: {:?}",
        insert_duration
    );

    // 2. Benchmark keyset cursor pagination over 1,000 records (20 pages of 50 records)
    let start_pages = Instant::now();
    let mut total_fetched = 0;
    let mut cursor: Option<CoreRecordCursor> = None;
    let mut page_count = 0;
    loop {
        let (after_created, after_id) = match &cursor {
            Some(c) => (Some(c.created_at_epoch_millis), Some(c.id.clone())),
            None => (None, None),
        };
        let page = vault_core_db_get_records_page(
            db_path.clone(),
            db_id.to_string(),
            50,
            after_created,
            after_id,
        )
        .expect("page fetch");
        total_fetched += page.records.len();
        page_count += 1;
        if !page.has_more {
            break;
        }
        cursor = page.next_cursor;
    }
    let pages_duration = start_pages.elapsed();
    println!(
        "BENCHMARK: Keyset pagination (1,000 records across {} pages) took: {:?}",
        page_count, pages_duration
    );
    assert_eq!(total_fetched, 1000);

    // 3. Benchmark CSV export of 1,000 records
    let csv_export_path = temp_dir
        .join(format!("bench_export_{}.csv", now))
        .to_string_lossy()
        .to_string();
    let start_csv_export = Instant::now();
    vault_core_csv_export(db_path.clone(), db_id.to_string(), csv_export_path.clone())
        .expect("csv export");
    let csv_export_duration = start_csv_export.elapsed();
    println!(
        "BENCHMARK: CSV export 1,000 records took: {:?}",
        csv_export_duration
    );

    // 4. Benchmark CSV import of 1,000 records
    let start_csv_import = Instant::now();
    let imported_db = vault_core_csv_import(
        db_path.clone(),
        csv_export_path.clone(),
        "Imported Bench".to_string(),
    )
    .expect("csv import");
    let csv_import_duration = start_csv_import.elapsed();
    println!(
        "BENCHMARK: CSV import 1,000 records took: {:?}",
        csv_import_duration
    );
    assert_eq!(imported_db.fields.len(), 3);

    // 5. Benchmark Backup JSON export of database with 2,000 records
    let start_backup = Instant::now();
    let backup_json =
        vault_core_backup_export_json(db_path.clone(), "0.2.0".to_string()).expect("backup export");
    let backup_duration = start_backup.elapsed();
    println!(
        "BENCHMARK: JSON backup export (2,000 records) took: {:?} (size: {} KB)",
        backup_duration,
        backup_json.len() / 1024
    );

    // Clean up
    let _ = std::fs::remove_file(db_path);
    let _ = std::fs::remove_file(csv_export_path);
}

#[test]
fn benchmark_large_dataset_10000_records() {
    let temp_dir = std::env::temp_dir();
    let now = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap()
        .as_millis()
        + 999;
    let db_path = temp_dir
        .join(format!("bench_large_{}.db", now))
        .to_string_lossy()
        .to_string();

    vault_core_db_init(db_path.clone()).expect("init db");

    let db_id = "large_db";
    let db_def = CoreDatabaseDefinition {
        id: db_id.to_string(),
        name: "Large 10k Database".to_string(),
        description: "10,000 records scale test".to_string(),
        fields: vec![
            CoreFieldDefinition {
                id: "f_sku".to_string(),
                database_id: db_id.to_string(),
                name: "SKU".to_string(),
                field_type: CoreFieldType::Text,
                position: 0,
                is_required: true,
                choice_options: Vec::new(),
                created_at_epoch_millis: 1000,
                updated_at_epoch_millis: 1000,
            },
            CoreFieldDefinition {
                id: "f_qty".to_string(),
                database_id: db_id.to_string(),
                name: "Quantity".to_string(),
                field_type: CoreFieldType::Integer,
                position: 1,
                is_required: false,
                choice_options: Vec::new(),
                created_at_epoch_millis: 1000,
                updated_at_epoch_millis: 1000,
            },
            CoreFieldDefinition {
                id: "f_price".to_string(),
                database_id: db_id.to_string(),
                name: "Unit Price".to_string(),
                field_type: CoreFieldType::Decimal,
                position: 2,
                is_required: false,
                choice_options: Vec::new(),
                created_at_epoch_millis: 1000,
                updated_at_epoch_millis: 1000,
            },
        ],
        created_at_epoch_millis: 1000,
        updated_at_epoch_millis: 1000,
    };
    vault_core_db_create_database(db_path.clone(), db_def).expect("create db");

    // 1. Generate and bulk insert 10,000 records in batches of 1,000
    let total_records = 10_000;
    let batch_size = 1_000;
    let start_10k_insert = Instant::now();

    for batch_idx in 0..(total_records / batch_size) {
        let mut batch = Vec::with_capacity(batch_size);
        for i in 0..batch_size {
            let record_num = batch_idx * batch_size + i;
            batch.push(CoreRecord {
                id: format!("rec_10k_{}", record_num),
                database_id: db_id.to_string(),
                values: vec![
                    CoreRecordValueEntry {
                        field_id: "f_sku".to_string(),
                        value: CoreFieldValue::Text {
                            text_value: format!("SKU-PROD-{:06}", record_num),
                        },
                    },
                    CoreRecordValueEntry {
                        field_id: "f_qty".to_string(),
                        value: CoreFieldValue::Integer {
                            int_value: (record_num % 500) as i64,
                        },
                    },
                    CoreRecordValueEntry {
                        field_id: "f_price".to_string(),
                        value: CoreFieldValue::Decimal {
                            dec_value: 9.99 + ((record_num % 100) as f64) * 0.5,
                        },
                    },
                ],
                created_at_epoch_millis: 100000 + record_num as i64,
                updated_at_epoch_millis: 100000 + record_num as i64,
            });
        }
        vault_core_db_save_records_batch(db_path.clone(), batch).expect("insert batch");
    }
    let insert_10k_duration = start_10k_insert.elapsed();
    println!(
        "BENCHMARK: Bulk insert 10,000 records (10x1k batches) took: {:?}",
        insert_10k_duration
    );

    // 2. Keyset pagination over 10,000 records (200 pages of 50 records)
    let start_10k_pages = Instant::now();
    let mut total_fetched = 0;
    let mut cursor: Option<CoreRecordCursor> = None;
    let mut pages_count = 0;
    loop {
        let (after_created, after_id) = match &cursor {
            Some(c) => (Some(c.created_at_epoch_millis), Some(c.id.clone())),
            None => (None, None),
        };
        let page = vault_core_db_get_records_page(
            db_path.clone(),
            db_id.to_string(),
            50,
            after_created,
            after_id,
        )
        .expect("page fetch");
        total_fetched += page.records.len();
        pages_count += 1;
        if !page.has_more {
            break;
        }
        cursor = page.next_cursor;
    }
    let pages_10k_duration = start_10k_pages.elapsed();
    println!(
        "BENCHMARK: Keyset pagination (10,000 records across {} pages) took: {:?}",
        pages_count, pages_10k_duration
    );
    assert_eq!(total_fetched, 10_000);

    // 3. Single record read by ID in 10,000-record database
    let start_single_read = Instant::now();
    for i in [50, 500, 2500, 5000, 7500, 9999] {
        let rec = vault_core_db_get_record(db_path.clone(), format!("rec_10k_{}", i))
            .expect("get record")
            .expect("record exists");
        assert_eq!(rec.id, format!("rec_10k_{}", i));
    }
    let single_read_duration = start_single_read.elapsed();
    println!(
        "BENCHMARK: 6 random record lookups in 10,000 records took: {:?} (~{:?} per lookup)",
        single_read_duration,
        single_read_duration / 6
    );

    // 4. Single cell update in 10,000-record database
    let start_single_update = Instant::now();
    let mut rec_to_update = vault_core_db_get_record(db_path.clone(), "rec_10k_5000".to_string())
        .expect("get record")
        .expect("record exists");
    let sku_entry = rec_to_update
        .values
        .iter_mut()
        .find(|v| v.field_id == "f_sku")
        .expect("f_sku entry exists");
    sku_entry.value = CoreFieldValue::Text {
        text_value: "SKU-PROD-MODIFIED".to_string(),
    };
    vault_core_db_save_record(db_path.clone(), rec_to_update).expect("save record update");
    let single_update_duration = start_single_update.elapsed();
    println!(
        "BENCHMARK: Single cell update in 10,000 records took: {:?}",
        single_update_duration
    );

    // 5. CSV export of 10,000 records
    let csv_10k_export_path = temp_dir
        .join(format!("bench_10k_{}.csv", now))
        .to_string_lossy()
        .to_string();
    let start_10k_csv = Instant::now();
    vault_core_csv_export(
        db_path.clone(),
        db_id.to_string(),
        csv_10k_export_path.clone(),
    )
    .expect("export 10k csv");
    let csv_10k_duration = start_10k_csv.elapsed();
    let file_size_kb = std::fs::metadata(&csv_10k_export_path)
        .map(|m| m.len() / 1024)
        .unwrap_or(0);
    println!(
        "BENCHMARK: CSV export 10,000 records took: {:?} (file size: {} KB)",
        csv_10k_duration, file_size_kb
    );

    // Clean up
    let _ = std::fs::remove_file(db_path);
    let _ = std::fs::remove_file(csv_10k_export_path);
}
