use crate::domain::error::VaultCoreError;
use crate::domain::models::{CoreFieldDefinition, CoreFieldType, CoreRecord};
use std::collections::{HashMap, HashSet};

/// Truncates a string to at most `max_chars` Unicode scalar values without splitting UTF-8 bytes.
fn truncate_chars(s: &str, max_chars: usize) -> String {
    if s.chars().count() <= max_chars {
        s.to_string()
    } else {
        s.chars().take(max_chars).collect()
    }
}

/// Validates a database name. Trims whitespace and rejects blank names.
pub fn validate_database_name(name: &str) -> Result<String, VaultCoreError> {
    let trimmed = name.trim();
    if trimmed.is_empty() {
        return Err(VaultCoreError::Validation {
            detail: "Database name cannot be blank.".to_string(),
        });
    }
    if trimmed.chars().count() > 100 {
        return Err(VaultCoreError::Validation {
            detail: "Database name cannot exceed 100 characters.".to_string(),
        });
    }
    Ok(trimmed.to_string())
}

/// Validates a field definition.
pub fn validate_field_definition(field: &CoreFieldDefinition) -> Result<(), VaultCoreError> {
    if field.id.trim().is_empty() {
        return Err(VaultCoreError::InvalidArgument {
            field: "id".to_string(),
            reason: "Field ID cannot be blank.".to_string(),
        });
    }
    if field.database_id.trim().is_empty() {
        return Err(VaultCoreError::InvalidArgument {
            field: "database_id".to_string(),
            reason: "Field databaseId cannot be blank.".to_string(),
        });
    }
    let name_trimmed = field.name.trim();
    if name_trimmed.is_empty() {
        return Err(VaultCoreError::Validation {
            detail: "Field name cannot be blank.".to_string(),
        });
    }
    if name_trimmed.chars().count() > 100 {
        return Err(VaultCoreError::Validation {
            detail: "Field name cannot exceed 100 characters.".to_string(),
        });
    }

    if field.field_type == CoreFieldType::Choice {
        let valid_options: Vec<String> = field
            .choice_options
            .iter()
            .map(|opt| opt.trim().to_string())
            .filter(|opt| !opt.is_empty())
            .collect();

        if valid_options.is_empty() {
            return Err(VaultCoreError::Validation {
                detail: format!(
                    "Choice field '{}' must have at least one non-empty option.",
                    field.name
                ),
            });
        }
    }

    Ok(())
}

/// Validates a record against its database field definitions.
pub fn validate_record(
    fields: &[CoreFieldDefinition],
    record: &CoreRecord,
) -> Result<(), VaultCoreError> {
    if record.id.trim().is_empty() {
        return Err(VaultCoreError::InvalidArgument {
            field: "id".to_string(),
            reason: "Record ID cannot be blank.".to_string(),
        });
    }
    if record.database_id.trim().is_empty() {
        return Err(VaultCoreError::InvalidArgument {
            field: "database_id".to_string(),
            reason: "Record database_id cannot be blank.".to_string(),
        });
    }

    // Duplicate check without heap allocation for typical record size (<= 32 fields)
    if record.values.len() <= 32 {
        for i in 0..record.values.len() {
            for j in (i + 1)..record.values.len() {
                if record.values[i].field_id == record.values[j].field_id {
                    return Err(VaultCoreError::Validation {
                        detail: format!(
                            "Duplicate value for field '{}' in record.",
                            record.values[i].field_id
                        ),
                    });
                }
            }
        }
    } else {
        let mut seen = HashSet::with_capacity(record.values.len());
        for entry in &record.values {
            if !seen.insert(entry.field_id.as_str()) {
                return Err(VaultCoreError::Validation {
                    detail: format!("Duplicate value for field '{}' in record.", entry.field_id),
                });
            }
        }
    }

    for entry in &record.values {
        let field_def = match fields.iter().find(|f| f.id == entry.field_id) {
            Some(def) => def,
            None => {
                return Err(VaultCoreError::CrossDatabaseViolation {
                    detail: format!(
                        "Field '{}' does not belong to database '{}'.",
                        entry.field_id, record.database_id
                    ),
                });
            }
        };

        // Type match validation
        let actual_type = entry.value.field_type();
        if actual_type != field_def.field_type {
            return Err(VaultCoreError::TypeMismatch {
                field_id: entry.field_id.clone(),
                expected: field_def.field_type.as_serialized_str().to_string(),
                actual: actual_type.as_serialized_str().to_string(),
            });
        }

        // Float finiteness check
        if let crate::domain::models::CoreFieldValue::Decimal { dec_value } = entry.value {
            if !dec_value.is_finite() {
                return Err(VaultCoreError::Validation {
                    detail: format!(
                        "Decimal value for field '{}' must be finite.",
                        field_def.name
                    ),
                });
            }
        }
    }

    // Required field validation
    for field in fields {
        if field.is_required {
            let entry = record.values.iter().find(|e| e.field_id == field.id);
            match entry {
                None => {
                    return Err(VaultCoreError::RequiredFieldMissing {
                        field_id: field.id.clone(),
                        field_name: field.name.clone(),
                    });
                }
                Some(e) if e.value.is_empty_value() => {
                    return Err(VaultCoreError::RequiredFieldMissing {
                        field_id: field.id.clone(),
                        field_name: field.name.clone(),
                    });
                }
                _ => {}
            }
        }
    }

    Ok(())
}

/// Normalizes headers for CSV/Excel imports. Handles empty names, BOM, invisible/control chars,
/// Unicode-safe truncation, and case-insensitive deduplication.
pub fn normalize_headers(raw_headers: Vec<String>) -> Vec<String> {
    let mut normalized = Vec::with_capacity(raw_headers.len());
    let mut seen_lower: HashSet<String> = HashSet::with_capacity(raw_headers.len());
    let mut counts: HashMap<String, usize> = HashMap::new();
    let mut empty_count = 0usize;

    for raw in raw_headers {
        let stripped: String = raw
            .chars()
            .filter(|&c| {
                !c.is_control()
                    && !matches!(
                        c,
                        '\u{FEFF}'
                            | '\u{200B}'..='\u{200D}'
                            | '\u{2060}'
                            | '\u{FE0E}'
                            | '\u{FE0F}'
                            | '\u{202A}'..='\u{202E}'
                            | '\u{2066}'..='\u{2069}'
                    )
            })
            .collect();
        let trimmed = stripped.trim();

        let base_header = if trimmed.is_empty() {
            let col_name = if empty_count < 26 {
                format!("Column {}", (b'A' + empty_count as u8) as char)
            } else {
                format!("Column {}", empty_count + 1)
            };
            empty_count += 1;
            col_name
        } else {
            truncate_chars(trimmed, 60)
        };

        let key = base_header.to_lowercase();
        let mut count = *counts.get(&key).unwrap_or(&0);
        let mut candidate = base_header.clone();

        while seen_lower.contains(&candidate.to_lowercase()) {
            count += 1;
            let suffix = format!(" ({})", count);
            let suffix_chars = suffix.chars().count();
            let base_limit = 60usize.saturating_sub(suffix_chars);
            let truncated_base = truncate_chars(&base_header, base_limit);
            candidate = format!("{}{}", truncated_base, suffix);
        }

        counts.insert(key, count);
        seen_lower.insert(candidate.to_lowercase());
        normalized.push(candidate);
    }

    normalized
}

/// Sanitizes a file name for safe filesystem export.
pub fn sanitize_file_name(name: &str) -> String {
    let mut safe = String::new();
    let mut last_was_underscore = false;

    for c in name.chars() {
        if c.is_ascii_alphanumeric() || c == '-' || c == '_' {
            safe.push(c);
            last_was_underscore = false;
        } else if !last_was_underscore {
            safe.push('_');
            last_was_underscore = true;
        }
    }

    let trimmed = safe.trim_matches('_').trim();
    if trimmed.is_empty() {
        "database".to_string()
    } else {
        truncate_chars(trimmed, 50)
    }
}

/// Sanitizes an Excel worksheet name (max 31 Unicode chars, invalid characters replaced).
pub fn sanitize_sheet_name(name: &str) -> String {
    let mut safe = String::new();
    for c in name.chars() {
        match c {
            '\\' | '/' | '?' | '*' | '[' | ']' | ':' => safe.push('_'),
            _ => safe.push(c),
        }
    }
    let trimmed = safe.trim();
    if trimmed.is_empty() {
        "Database".to_string()
    } else {
        truncate_chars(trimmed, 31)
    }
}

/// Sanitizes a cell string to neutralize spreadsheet formula injection.
pub fn sanitize_csv_cell(value: &str) -> String {
    if value.is_empty() {
        return value.to_string();
    }

    if value.starts_with('\t') || value.starts_with('\r') {
        return format!("'{}", value);
    }

    let trimmed = value.trim_start_matches(' ');
    if trimmed.is_empty() {
        return value.to_string();
    }

    let first_char = trimmed.chars().next().unwrap();
    let is_formula_starter = first_char == '='
        || first_char == '@'
        || first_char == '\t'
        || first_char == '\r'
        || first_char == '|';
    let is_sign = first_char == '+' || first_char == '-';

    if is_formula_starter {
        return format!("'{}", value);
    }

    if is_sign {
        // If it's a numeric sign, it is safe; otherwise prepend single quote
        let is_numeric = trimmed.parse::<f64>().is_ok();
        if !is_numeric {
            return format!("'{}", value);
        }
    }

    value.to_string()
}
