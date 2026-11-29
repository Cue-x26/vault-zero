use crate::domain::error::VaultCoreError;
use crate::domain::models::{
    next_unique_id, system_time_millis, CoreDatabaseDefinition, CoreFieldDefinition, CoreFieldType,
    CoreFieldValue, CoreRecord, CoreRecordValueEntry,
};
use crate::domain::time::{
    days_from_civil, epoch_millis_to_date_str, epoch_millis_to_datetime_str,
};
use crate::domain::validation::{
    normalize_headers, sanitize_csv_cell, sanitize_file_name, sanitize_sheet_name,
    validate_database_name,
};
use crate::storage::database_repo::{create_database_in_tx, get_database, get_fields_for_database};
use crate::storage::record_repo::save_records_batch_in_tx;
use quick_xml::events::Event;
use quick_xml::reader::Reader;
use rusqlite::Connection;
use std::collections::{BTreeMap, HashMap};
use std::fs::File;
use std::io::{BufReader, Read, Write};
use zip::write::SimpleFileOptions;
use zip::{ZipArchive, ZipWriter};

#[derive(Debug, Clone)]
struct SheetMeta {
    name: String,
    sheet_id: String,
    r_id: String,
}

/// Converts a 0-based column index to an Excel column string:
/// 0 -> "A", 25 -> "Z", 26 -> "AA", 27 -> "AB", etc.
pub fn column_index_to_excel_col(mut idx: usize) -> String {
    let mut s = Vec::new();
    loop {
        let rem = (idx % 26) as u8;
        s.push(b'A' + rem);
        if idx < 26 {
            break;
        }
        idx = (idx / 26) - 1;
    }
    s.reverse();
    String::from_utf8(s).unwrap_or_else(|_| "A".to_string())
}

/// Parses an Excel cell reference (e.g. "C5" or "AA12") into a 0-based column index.
pub fn col_ref_to_index(cell_ref: &str) -> Option<usize> {
    let mut col: usize = 0;
    let mut saw_letter = false;
    for b in cell_ref.bytes() {
        if b.is_ascii_alphabetic() {
            saw_letter = true;
            let upper = b.to_ascii_uppercase();
            col = col
                .checked_mul(26)?
                .checked_add((upper - b'A' + 1) as usize)?;
        } else {
            break;
        }
    }
    if saw_letter {
        Some(col - 1)
    } else {
        None
    }
}

fn normalize_newlines(s: &str) -> String {
    s.replace("\r\n", "\n").replace('\r', "\n")
}

#[derive(Debug, Clone)]
struct WorkbookInfo {
    sheets: Vec<SheetMeta>,
    date_1904: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum ExcelNumberKind {
    General,
    Date,
    DateTime,
    Time,
}

#[derive(Debug, Default)]
struct StyleTable {
    xf_kinds: Vec<ExcelNumberKind>,
}

impl StyleTable {
    fn classify_cell_style(&self, style_idx: Option<usize>) -> ExcelNumberKind {
        style_idx
            .and_then(|idx| self.xf_kinds.get(idx).copied())
            .unwrap_or(ExcelNumberKind::General)
    }
}

fn classify_builtin_num_fmt(num_fmt_id: u32) -> Option<ExcelNumberKind> {
    match num_fmt_id {
        14..=17 | 27..=36 | 50..=58 => Some(ExcelNumberKind::Date),
        18..=21 | 45..=47 => Some(ExcelNumberKind::Time),
        22 => Some(ExcelNumberKind::DateTime),
        _ => None,
    }
}

fn classify_custom_format_code(code: &str) -> ExcelNumberKind {
    // Inspect only the positive (first) format section outside quoted literals.
    let mut primary = String::with_capacity(code.len());
    let mut in_quotes = false;
    let mut escaped = false;
    for ch in code.chars() {
        if escaped {
            escaped = false;
            continue;
        }
        if ch == '\\' && !in_quotes {
            escaped = true;
            continue;
        }
        if ch == '"' {
            in_quotes = !in_quotes;
            continue;
        }
        if !in_quotes {
            if ch == ';' {
                break;
            }
            primary.push(ch);
        }
    }

    // Strip [...] tags unless they represent elapsed time tokens like [h], [m], [s].
    let mut cleaned = String::with_capacity(primary.len());
    let chars: Vec<char> = primary.chars().collect();
    let mut i = 0;
    while i < chars.len() {
        if chars[i] == '[' {
            if let Some(end_rel) = chars[i + 1..].iter().position(|&c| c == ']') {
                let inner: String = chars[i + 1..i + 1 + end_rel].iter().collect();
                let lower_inner = inner.to_ascii_lowercase();
                if matches!(lower_inner.as_str(), "h" | "hh" | "m" | "mm" | "s" | "ss") {
                    cleaned.push_str(&lower_inner);
                }
                i += end_rel + 2;
                continue;
            }
        }
        cleaned.push(chars[i].to_ascii_lowercase());
        i += 1;
    }

    if cleaned.contains("general") || cleaned == "@" {
        return ExcelNumberKind::General;
    }

    let has_y_or_d = cleaned.contains('y') || cleaned.contains('d');
    let has_time_hms = cleaned.contains('h')
        || cleaned.contains('s')
        || cleaned.contains("am/pm")
        || cleaned.contains("a/p");

    match (has_y_or_d, has_time_hms) {
        (true, true) => ExcelNumberKind::DateTime,
        (true, false) => ExcelNumberKind::Date,
        (false, true) => ExcelNumberKind::Time,
        (false, false) => ExcelNumberKind::General,
    }
}

fn read_cell_styles(archive: &mut ZipArchive<BufReader<File>>) -> StyleTable {
    let entry = match archive.by_name("xl/styles.xml") {
        Ok(e) => e,
        Err(_) => return StyleTable::default(),
    };

    let mut reader = Reader::from_reader(BufReader::new(entry));
    let mut custom_formats: HashMap<u32, String> = HashMap::new();
    let mut xf_num_fmt_ids: Vec<u32> = Vec::new();
    let mut in_num_fmts = false;
    let mut in_cell_xfs = false;
    let mut buf = Vec::new();

    loop {
        buf.clear();
        match reader.read_event_into(&mut buf) {
            Ok(Event::Start(ref e)) => match e.name().as_ref() {
                b"numFmts" => in_num_fmts = true,
                b"cellXfs" => in_cell_xfs = true,
                b"numFmt" if in_num_fmts => {
                    parse_num_fmt_attrs(e, &mut custom_formats);
                }
                b"xf" if in_cell_xfs => {
                    xf_num_fmt_ids.push(parse_xf_num_fmt_id(e));
                }
                _ => {}
            },
            Ok(Event::Empty(ref e)) => match e.name().as_ref() {
                b"numFmt" if in_num_fmts => {
                    parse_num_fmt_attrs(e, &mut custom_formats);
                }
                b"xf" if in_cell_xfs => {
                    xf_num_fmt_ids.push(parse_xf_num_fmt_id(e));
                }
                _ => {}
            },
            Ok(Event::End(ref e)) => match e.name().as_ref() {
                b"numFmts" => in_num_fmts = false,
                b"cellXfs" => in_cell_xfs = false,
                _ => {}
            },
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
    }

    let xf_kinds = xf_num_fmt_ids
        .into_iter()
        .map(|fmt_id| {
            if let Some(code) = custom_formats.get(&fmt_id) {
                classify_custom_format_code(code)
            } else {
                classify_builtin_num_fmt(fmt_id).unwrap_or(ExcelNumberKind::General)
            }
        })
        .collect();

    StyleTable { xf_kinds }
}

fn parse_num_fmt_attrs(e: &quick_xml::events::BytesStart<'_>, out: &mut HashMap<u32, String>) {
    let mut id: Option<u32> = None;
    let mut code: Option<String> = None;
    for attr in e.attributes().flatten() {
        match attr.key.as_ref() {
            b"numFmtId" => {
                if let Ok(s) = std::str::from_utf8(&attr.value) {
                    id = s.trim().parse::<u32>().ok();
                }
            }
            b"formatCode" => {
                if let Ok(s) = attr.unescape_value() {
                    code = Some(s.into_owned());
                }
            }
            _ => {}
        }
    }
    if let (Some(k), Some(v)) = (id, code) {
        out.insert(k, v);
    }
}

fn parse_xf_num_fmt_id(e: &quick_xml::events::BytesStart<'_>) -> u32 {
    for attr in e.attributes().flatten() {
        if attr.key.as_ref() == b"numFmtId" {
            if let Ok(s) = std::str::from_utf8(&attr.value) {
                if let Ok(id) = s.trim().parse::<u32>() {
                    return id;
                }
            }
        }
    }
    0
}

fn format_excel_serial(serial: f64, kind: ExcelNumberKind, date_1904: bool) -> Option<String> {
    if !serial.is_finite() || serial < 0.0 || serial > 2_958_465.999_999 {
        return None;
    }

    let mut whole_days = serial.floor() as i64;
    let mut frac_millis = ((serial - serial.floor()) * 86_400_000.0).round() as i64;
    if frac_millis >= 86_400_000 {
        whole_days += 1;
        frac_millis -= 86_400_000;
    }

    if kind == ExcelNumberKind::Time && whole_days == 0 {
        let dt = epoch_millis_to_datetime_str(frac_millis);
        return Some(dt.get(11..).unwrap_or(&dt).to_string());
    }

    let unix_days = if date_1904 {
        whole_days + days_from_civil(1904, 1, 1)
    } else {
        let base_1900 = days_from_civil(1900, 1, 1);
        if whole_days == 0 {
            base_1900 - 1
        } else if whole_days < 60 {
            (whole_days - 1) + base_1900
        } else if whole_days == 60 {
            // Excel intentionally models non-existent 1900-02-29; clamp safely to 1900-02-28.
            58 + base_1900
        } else {
            whole_days + base_1900 - 2
        }
    };

    let epoch_millis = unix_days * 86_400_000 + frac_millis;
    if kind == ExcelNumberKind::Date && frac_millis == 0 {
        Some(epoch_millis_to_date_str(epoch_millis))
    } else {
        Some(epoch_millis_to_datetime_str(epoch_millis))
    }
}

fn read_workbook_info(
    archive: &mut ZipArchive<BufReader<File>>,
) -> Result<WorkbookInfo, VaultCoreError> {
    let mut wb_entry =
        archive
            .by_name("xl/workbook.xml")
            .map_err(|_| VaultCoreError::ImportExport {
                detail: "Missing xl/workbook.xml in workbook".to_string(),
            })?;

    let mut xml_data = String::new();
    wb_entry.read_to_string(&mut xml_data)?;

    let mut reader = Reader::from_str(&xml_data);
    let mut sheets = Vec::new();
    let mut date_1904 = false;
    let mut buf = Vec::new();

    loop {
        buf.clear();
        match reader.read_event_into(&mut buf) {
            Ok(Event::Start(ref e)) | Ok(Event::Empty(ref e))
                if e.name().as_ref() == b"workbookPr" =>
            {
                for attr in e.attributes().flatten() {
                    if attr.key.as_ref() == b"date1904" {
                        if let Ok(val) = std::str::from_utf8(&attr.value) {
                            let trimmed = val.trim();
                            date_1904 = trimmed == "1" || trimmed.eq_ignore_ascii_case("true");
                        }
                    }
                }
            }
            Ok(Event::Start(ref e)) | Ok(Event::Empty(ref e)) if e.name().as_ref() == b"sheet" => {
                let mut name = String::new();
                let mut sheet_id = String::new();
                let mut r_id = String::new();

                for attr in e.attributes().flatten() {
                    let key = attr.key.as_ref();
                    if key == b"name" {
                        if let Ok(val) = attr.unescape_value() {
                            name = val.into_owned();
                        }
                    } else if key == b"sheetId" {
                        if let Ok(val) = std::str::from_utf8(&attr.value) {
                            sheet_id = val.to_string();
                        }
                    } else if key == b"r:id" || key == b"id" {
                        if let Ok(val) = std::str::from_utf8(&attr.value) {
                            r_id = val.to_string();
                        }
                    }
                }

                if !name.is_empty() {
                    sheets.push(SheetMeta {
                        name,
                        sheet_id,
                        r_id,
                    });
                }
            }
            Ok(Event::Eof) => break,
            Err(e) => {
                return Err(VaultCoreError::ImportExport {
                    detail: format!("Failed reading workbook.xml: {}", e),
                })
            }
            _ => {}
        }
    }

    if sheets.is_empty() {
        return Err(VaultCoreError::ImportExport {
            detail: "Workbook contains no sheets.".to_string(),
        });
    }

    Ok(WorkbookInfo { sheets, date_1904 })
}

fn read_workbook_relationships(
    archive: &mut ZipArchive<BufReader<File>>,
) -> HashMap<String, String> {
    let mut rels = HashMap::new();
    let mut rel_entry = match archive.by_name("xl/_rels/workbook.xml.rels") {
        Ok(e) => e,
        Err(_) => return rels,
    };

    let mut xml_data = String::new();
    if rel_entry.read_to_string(&mut xml_data).is_err() {
        return rels;
    }

    let mut reader = Reader::from_str(&xml_data);
    let mut buf = Vec::new();

    loop {
        buf.clear();
        match reader.read_event_into(&mut buf) {
            Ok(Event::Start(ref e)) | Ok(Event::Empty(ref e))
                if e.name().as_ref() == b"Relationship" =>
            {
                let mut id = String::new();
                let mut target = String::new();

                for attr in e.attributes().flatten() {
                    let key = attr.key.as_ref();
                    if key == b"Id" {
                        if let Ok(v) = std::str::from_utf8(&attr.value) {
                            id = v.to_string();
                        }
                    } else if key == b"Target" {
                        if let Ok(v) = std::str::from_utf8(&attr.value) {
                            target = v.to_string();
                        }
                    }
                }

                if !id.is_empty() && !target.is_empty() {
                    rels.insert(id, target);
                }
            }
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
    }

    rels
}

fn resolve_worksheet_path(
    archive: &mut ZipArchive<BufReader<File>>,
    sheet_name: Option<&str>,
) -> Result<(String, bool), VaultCoreError> {
    let wb_info = read_workbook_info(archive)?;
    let rels = read_workbook_relationships(archive);

    let selected_sheet = match sheet_name {
        Some(name) => wb_info
            .sheets
            .iter()
            .find(|s| s.name.eq_ignore_ascii_case(name))
            .ok_or_else(|| VaultCoreError::ImportExport {
                detail: format!("Worksheet '{}' not found in workbook.", name),
            })?,
        None => &wb_info.sheets[0],
    };

    if let Some(target) = rels.get(&selected_sheet.r_id) {
        let clean_target = target.trim_start_matches('/');
        let path = if clean_target.starts_with("xl/") {
            clean_target.to_string()
        } else {
            format!("xl/{}", clean_target)
        };
        if archive.by_name(&path).is_ok() {
            return Ok((path, wb_info.date_1904));
        }
    }

    let fallback_path = format!("xl/worksheets/sheet{}.xml", selected_sheet.sheet_id);
    if archive.by_name(&fallback_path).is_ok() {
        return Ok((fallback_path, wb_info.date_1904));
    }

    let default_path = "xl/worksheets/sheet1.xml".to_string();
    if archive.by_name(&default_path).is_ok() {
        return Ok((default_path, wb_info.date_1904));
    }

    Err(VaultCoreError::ImportExport {
        detail: format!(
            "Cannot locate worksheet XML part for '{}'",
            selected_sheet.name
        ),
    })
}

pub fn get_excel_sheets(file_path: &str) -> Result<Vec<String>, VaultCoreError> {
    let file = File::open(file_path)?;
    let mut archive =
        ZipArchive::new(BufReader::new(file)).map_err(|e| VaultCoreError::ImportExport {
            detail: format!("Invalid Excel zip: {}", e),
        })?;

    let info = read_workbook_info(&mut archive)?;
    Ok(info.sheets.into_iter().map(|s| s.name).collect())
}

/// Reads `xl/sharedStrings.xml`, accumulating multi-run rich text (`<si><r><t>...</t></r></si>`)
/// while ignoring phonetic guide runs (`<rPh>`).
fn read_shared_strings(archive: &mut ZipArchive<BufReader<File>>) -> Vec<String> {
    let mut strings = Vec::new();
    let entry = match archive.by_name("xl/sharedStrings.xml") {
        Ok(e) => e,
        Err(_) => return strings,
    };

    let mut reader = Reader::from_reader(BufReader::new(entry));
    let mut in_si = false;
    let mut in_text = false;
    let mut in_phonetic = false;
    let mut current_si = String::new();
    let mut buf = Vec::new();

    loop {
        buf.clear();
        match reader.read_event_into(&mut buf) {
            Ok(Event::Start(ref e)) => match e.name().as_ref() {
                b"si" => {
                    in_si = true;
                    in_text = false;
                    in_phonetic = false;
                    current_si.clear();
                }
                b"rPh" if in_si => {
                    in_phonetic = true;
                }
                b"t" if in_si && !in_phonetic => {
                    in_text = true;
                }
                _ => {}
            },
            Ok(Event::Empty(ref e)) => {
                if e.name().as_ref() == b"si" {
                    strings.push(String::new());
                }
            }
            Ok(Event::Text(ref e)) if in_si && in_text && !in_phonetic => {
                if let Ok(text) = e.unescape() {
                    current_si.push_str(&text);
                }
            }
            Ok(Event::CData(ref e)) if in_si && in_text && !in_phonetic => {
                if let Ok(text) = std::str::from_utf8(e.as_ref()) {
                    current_si.push_str(text);
                }
            }
            Ok(Event::End(ref e)) => match e.name().as_ref() {
                b"t" => in_text = false,
                b"rPh" => in_phonetic = false,
                b"si" if in_si => {
                    in_si = false;
                    in_text = false;
                    in_phonetic = false;
                    strings.push(normalize_newlines(&current_si));
                    current_si.clear();
                }
                _ => {}
            },
            Ok(Event::Eof) => break,
            Err(_) => break,
            _ => {}
        }
    }

    strings
}

fn stream_worksheet_rows<F>(
    archive: &mut ZipArchive<BufReader<File>>,
    worksheet_path: &str,
    shared_strings: &[String],
    styles: &StyleTable,
    date_1904: bool,
    mut on_row: F,
) -> Result<(), VaultCoreError>
where
    F: FnMut(&[String]) -> Result<bool, VaultCoreError>,
{
    let sheet_entry =
        archive
            .by_name(worksheet_path)
            .map_err(|_| VaultCoreError::ImportExport {
                detail: format!("Missing worksheet XML at '{}'", worksheet_path),
            })?;

    let mut reader = Reader::from_reader(BufReader::new(entry_or_sheet(sheet_entry)));
    let mut row_cells: BTreeMap<usize, String> = BTreeMap::new();
    let mut next_fallback_col: usize = 0;
    let mut current_cell_col: usize = 0;
    let mut current_cell_style: Option<usize> = None;
    let mut current_cell_type = String::new();
    let mut current_cell_value = String::new();
    let mut in_cell = false;
    let mut in_value = false;
    let mut buf = Vec::new();

    let resolve_cell_value = |cell_type: &str, style_idx: Option<usize>, raw_val: &str| -> String {
        match cell_type {
            "s" => {
                if let Ok(idx) = raw_val.trim().parse::<usize>() {
                    shared_strings.get(idx).cloned().unwrap_or_default()
                } else {
                    String::new()
                }
            }
            "b" => {
                let trimmed = raw_val.trim();
                if trimmed == "1" || trimmed.eq_ignore_ascii_case("true") {
                    "true".to_string()
                } else {
                    "false".to_string()
                }
            }
            "" | "n" => {
                let kind = styles.classify_cell_style(style_idx);
                if kind != ExcelNumberKind::General {
                    if let Ok(serial) = raw_val.trim().parse::<f64>() {
                        if let Some(formatted) = format_excel_serial(serial, kind, date_1904) {
                            return formatted;
                        }
                    }
                }
                normalize_newlines(raw_val)
            }
            _ => normalize_newlines(raw_val),
        }
    };

    loop {
        buf.clear();
        match reader.read_event_into(&mut buf) {
            Ok(Event::Start(ref e)) => match e.name().as_ref() {
                b"row" => {
                    row_cells.clear();
                    next_fallback_col = 0;
                }
                b"c" => {
                    in_cell = true;
                    in_value = false;
                    current_cell_type.clear();
                    current_cell_value.clear();
                    current_cell_style = None;
                    let mut parsed_col: Option<usize> = None;
                    for attr in e.attributes().flatten() {
                        match attr.key.as_ref() {
                            b"r" => {
                                if let Ok(r_str) = std::str::from_utf8(&attr.value) {
                                    parsed_col = col_ref_to_index(r_str);
                                }
                            }
                            b"t" => {
                                if let Ok(t_str) = std::str::from_utf8(&attr.value) {
                                    current_cell_type = t_str.to_string();
                                }
                            }
                            b"s" => {
                                if let Ok(s_str) = std::str::from_utf8(&attr.value) {
                                    current_cell_style = s_str.trim().parse::<usize>().ok();
                                }
                            }
                            _ => {}
                        }
                    }
                    current_cell_col = parsed_col.unwrap_or(next_fallback_col);
                    next_fallback_col = current_cell_col + 1;
                }
                b"v" | b"t" if in_cell => {
                    in_value = true;
                }
                _ => {}
            },
            Ok(Event::Empty(ref e)) => {
                if e.name().as_ref() == b"c" {
                    let mut parsed_col: Option<usize> = None;
                    for attr in e.attributes().flatten() {
                        if attr.key.as_ref() == b"r" {
                            if let Ok(r_str) = std::str::from_utf8(&attr.value) {
                                parsed_col = col_ref_to_index(r_str);
                            }
                        }
                    }
                    let col = parsed_col.unwrap_or(next_fallback_col);
                    next_fallback_col = col + 1;
                    row_cells.entry(col).or_default();
                }
            }
            Ok(Event::Text(ref e)) if in_cell && in_value => {
                if let Ok(text) = e.unescape() {
                    current_cell_value.push_str(&text);
                }
            }
            Ok(Event::CData(ref e)) if in_cell && in_value => {
                if let Ok(text) = std::str::from_utf8(e.as_ref()) {
                    current_cell_value.push_str(text);
                }
            }
            Ok(Event::End(ref e)) => match e.name().as_ref() {
                b"v" | b"t" => in_value = false,
                b"c" if in_cell => {
                    in_cell = false;
                    in_value = false;
                    let val = resolve_cell_value(
                        &current_cell_type,
                        current_cell_style,
                        &current_cell_value,
                    );
                    row_cells.insert(current_cell_col, val);
                }
                b"row" => {
                    if let Some(&max_col) = row_cells.keys().next_back() {
                        let mut dense = vec![String::new(); max_col + 1];
                        for (col, val) in &row_cells {
                            dense[*col] = val.clone();
                        }
                        if !on_row(&dense)? {
                            break;
                        }
                    }
                    row_cells.clear();
                }
                _ => {}
            },
            Ok(Event::Eof) => break,
            Err(e) => {
                return Err(VaultCoreError::ImportExport {
                    detail: e.to_string(),
                })
            }
            _ => {}
        }
    }

    Ok(())
}

#[inline]
fn entry_or_sheet<R: Read>(r: R) -> R {
    r
}

fn populated_col_width(row: &[String]) -> usize {
    row.iter()
        .rposition(|c| !c.trim().is_empty())
        .map(|idx| idx + 1)
        .unwrap_or(0)
}

fn scan_normalized_headers(
    archive: &mut ZipArchive<BufReader<File>>,
    worksheet_path: &str,
    shared_strings: &[String],
    styles: &StyleTable,
    date_1904: bool,
) -> Result<Vec<String>, VaultCoreError> {
    let mut header_raw: Option<Vec<String>> = None;
    let mut max_width: usize = 0;

    stream_worksheet_rows(
        archive,
        worksheet_path,
        shared_strings,
        styles,
        date_1904,
        |row| {
            let width = populated_col_width(row);
            if width == 0 {
                return Ok(true);
            }
            if width > max_width {
                max_width = width;
            }
            if header_raw.is_none() {
                header_raw = Some(row[..width].to_vec());
            }
            Ok(true)
        },
    )?;

    let Some(mut raw) = header_raw else {
        return Ok(Vec::new());
    };
    if raw.len() < max_width {
        raw.resize(max_width, String::new());
    }
    Ok(normalize_headers(raw))
}

pub fn parse_excel_headers(
    file_path: &str,
    sheet_name: Option<&str>,
) -> Result<Vec<String>, VaultCoreError> {
    let file = File::open(file_path)?;
    let mut archive =
        ZipArchive::new(BufReader::new(file)).map_err(|e| VaultCoreError::ImportExport {
            detail: format!("Invalid Excel zip: {}", e),
        })?;

    let shared_strings = read_shared_strings(&mut archive);
    let styles = read_cell_styles(&mut archive);
    let (worksheet_path, date_1904) = resolve_worksheet_path(&mut archive, sheet_name)?;

    scan_normalized_headers(
        &mut archive,
        &worksheet_path,
        &shared_strings,
        &styles,
        date_1904,
    )
}

pub fn parse_excel_preview_rows(
    file_path: &str,
    sheet_name: Option<&str>,
    limit: u32,
) -> Result<Vec<Vec<String>>, VaultCoreError> {
    if limit == 0 {
        return Ok(Vec::new());
    }

    let file = File::open(file_path)?;
    let mut archive =
        ZipArchive::new(BufReader::new(file)).map_err(|e| VaultCoreError::ImportExport {
            detail: format!("Invalid Excel zip: {}", e),
        })?;

    let shared_strings = read_shared_strings(&mut archive);
    let styles = read_cell_styles(&mut archive);
    let (worksheet_path, date_1904) = resolve_worksheet_path(&mut archive, sheet_name)?;
    let headers = scan_normalized_headers(
        &mut archive,
        &worksheet_path,
        &shared_strings,
        &styles,
        date_1904,
    )?;
    if headers.is_empty() {
        return Ok(Vec::new());
    }
    let width = headers.len();

    let mut rows = Vec::new();
    let mut skipped_header = false;
    stream_worksheet_rows(
        &mut archive,
        &worksheet_path,
        &shared_strings,
        &styles,
        date_1904,
        |row| {
            if populated_col_width(row) == 0 {
                return Ok(true);
            }
            if !skipped_header {
                skipped_header = true;
                return Ok(true);
            }
            let mut normalized_row = row[..row.len().min(width)].to_vec();
            if normalized_row.len() < width {
                normalized_row.resize(width, String::new());
            }
            rows.push(normalized_row);
            Ok(rows.len() < limit as usize)
        },
    )?;

    Ok(rows)
}

pub fn import_excel(
    conn: &mut Connection,
    file_path: &str,
    sheet_name: Option<&str>,
    target_database_name: &str,
) -> Result<CoreDatabaseDefinition, VaultCoreError> {
    let valid_name = validate_database_name(target_database_name)?;

    let file = File::open(file_path)?;
    let mut archive =
        ZipArchive::new(BufReader::new(file)).map_err(|e| VaultCoreError::ImportExport {
            detail: format!("Invalid Excel zip: {}", e),
        })?;

    let shared_strings = read_shared_strings(&mut archive);
    let styles = read_cell_styles(&mut archive);
    let (worksheet_path, date_1904) = resolve_worksheet_path(&mut archive, sheet_name)?;
    let headers = scan_normalized_headers(
        &mut archive,
        &worksheet_path,
        &shared_strings,
        &styles,
        date_1904,
    )?;
    if headers.is_empty() {
        return Err(VaultCoreError::ImportExport {
            detail: "Worksheet contains no valid column headers.".to_string(),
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

    let definition = CoreDatabaseDefinition {
        id: db_id.clone(),
        name: valid_name,
        description: format!("Imported from {}", sanitize_file_name(file_path)),
        fields: fields.clone(),
        created_at_epoch_millis: now,
        updated_at_epoch_millis: now,
    };

    // Single transaction ensures complete rollback if worksheet parsing or batch saving fails.
    let tx = conn.transaction()?;
    create_database_in_tx(&tx, &definition)?;

    let mut is_first_row = true;
    let mut batch: Vec<CoreRecord> = Vec::with_capacity(250);
    let mut row_idx = 0usize;

    stream_worksheet_rows(
        &mut archive,
        &worksheet_path,
        &shared_strings,
        &styles,
        date_1904,
        |row| {
            if populated_col_width(row) == 0 {
                return Ok(true);
            }

            if is_first_row {
                is_first_row = false;
                return Ok(true);
            }

            let rec_id = format!("rec_{}_{}", db_id, row_idx);
            let rec_time = now + row_idx as i64;

            let mut values = Vec::with_capacity(fields.len());
            for (i, field) in fields.iter().enumerate() {
                let text_value = row.get(i).cloned().unwrap_or_default();
                values.push(CoreRecordValueEntry {
                    field_id: field.id.clone(),
                    value: CoreFieldValue::Text { text_value },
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
            Ok(true)
        },
    )?;

    if !batch.is_empty() {
        save_records_batch_in_tx(&tx, &batch)?;
    }

    tx.commit()?;
    Ok(definition)
}

pub fn export_excel(
    conn: &Connection,
    database_id: &str,
    output_path: &str,
) -> Result<String, VaultCoreError> {
    let db = match get_database(conn, database_id)? {
        Some(d) => d,
        None => {
            return Err(VaultCoreError::DatabaseNotFound {
                id: database_id.to_string(),
            })
        }
    };

    let fields = get_fields_for_database(conn, database_id)?;
    if fields.is_empty() {
        return Err(VaultCoreError::ImportExport {
            detail: "Cannot export database without fields.".to_string(),
        });
    }

    let file = File::create(output_path)?;
    let mut zip = ZipWriter::new(std::io::BufWriter::with_capacity(65536, file));
    let options = SimpleFileOptions::default().compression_method(zip::CompressionMethod::Deflated);

    // 1. [Content_Types].xml
    zip.start_file("[Content_Types].xml", options)
        .map_err(|e| VaultCoreError::ImportExport {
            detail: e.to_string(),
        })?;
    zip.write_all(br#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
    <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
    <Default Extension="xml" ContentType="application/xml"/>
    <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
    <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"#)?;

    // 2. _rels/.rels
    zip.start_file("_rels/.rels", options)
        .map_err(|e| VaultCoreError::ImportExport {
            detail: e.to_string(),
        })?;
    zip.write_all(br#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
    <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"#)?;

    // 3. xl/_rels/workbook.xml.rels
    zip.start_file("xl/_rels/workbook.xml.rels", options)
        .map_err(|e| VaultCoreError::ImportExport {
            detail: e.to_string(),
        })?;
    zip.write_all(br#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
    <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>"#)?;

    // 4. xl/workbook.xml
    let safe_sheet_name = escape_xml(&sanitize_sheet_name(&db.name));
    zip.start_file("xl/workbook.xml", options)
        .map_err(|e| VaultCoreError::ImportExport {
            detail: e.to_string(),
        })?;
    let wb_xml = format!(
        r#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
    <sheets>
        <sheet name="{}" sheetId="1" r:id="rId1"/>
    </sheets>
</workbook>"#,
        safe_sheet_name
    );
    zip.write_all(wb_xml.as_bytes())?;

    // 5. xl/worksheets/sheet1.xml
    zip.start_file("xl/worksheets/sheet1.xml", options)
        .map_err(|e| VaultCoreError::ImportExport {
            detail: e.to_string(),
        })?;

    zip.write_all(
        br#"<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
    <sheetData>
        <row r="1">
"#,
    )?;

    for (c_idx, f) in fields.iter().enumerate() {
        let col_str = column_index_to_excel_col(c_idx);
        let cell_ref = format!("{}1", col_str);
        let cell_xml = format!(
            "            <c r=\"{}\" t=\"inlineStr\"><is><t>{}</t></is></c>\n",
            cell_ref,
            escape_xml(&sanitize_csv_cell(&f.name))
        );
        zip.write_all(cell_xml.as_bytes())?;
    }
    zip.write_all(b"        </row>\n")?;

    let mut row_num = 2usize;
    crate::storage::record_repo::stream_database_records(
        conn,
        database_id,
        |_rec_id, _created, _updated, val_map| {
            let row_tag = format!("        <row r=\"{}\">\n", row_num);
            zip.write_all(row_tag.as_bytes())?;

            for (c_idx, f) in fields.iter().enumerate() {
                let col_str = column_index_to_excel_col(c_idx);
                let cell_ref = format!("{}{}", col_str, row_num);
                let cell_xml = match val_map.get(f.id.as_str()) {
                    Some(CoreFieldValue::Integer { int_value }) => format!(
                        "            <c r=\"{}\" t=\"n\"><v>{}</v></c>\n",
                        cell_ref, int_value
                    ),
                    Some(CoreFieldValue::Decimal { dec_value }) if dec_value.is_finite() => {
                        format!(
                            "            <c r=\"{}\" t=\"n\"><v>{}</v></c>\n",
                            cell_ref, dec_value
                        )
                    }
                    Some(CoreFieldValue::Boolean { bool_value }) => format!(
                        "            <c r=\"{}\" t=\"b\"><v>{}</v></c>\n",
                        cell_ref,
                        if *bool_value { 1 } else { 0 }
                    ),
                    Some(v) => format!(
                        "            <c r=\"{}\" t=\"inlineStr\"><is><t>{}</t></is></c>\n",
                        cell_ref,
                        escape_xml(&sanitize_csv_cell(&v.as_display_string()))
                    ),
                    None => format!(
                        "            <c r=\"{}\" t=\"inlineStr\"><is><t></t></is></c>\n",
                        cell_ref
                    ),
                };
                zip.write_all(cell_xml.as_bytes())?;
            }

            zip.write_all(b"        </row>\n")?;
            row_num += 1;
            Ok(())
        },
    )?;

    zip.write_all(b"    </sheetData>\n</worksheet>")?;

    zip.finish().map_err(|e| VaultCoreError::ImportExport {
        detail: e.to_string(),
    })?;

    Ok(output_path.to_string())
}

fn escape_xml(s: &str) -> String {
    s.replace('&', "&amp;")
        .replace('<', "&lt;")
        .replace('>', "&gt;")
        .replace('"', "&quot;")
        .replace('\'', "&apos;")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_column_index_to_excel_col() {
        assert_eq!(column_index_to_excel_col(0), "A");
        assert_eq!(column_index_to_excel_col(25), "Z");
        assert_eq!(column_index_to_excel_col(26), "AA");
        assert_eq!(column_index_to_excel_col(27), "AB");
        assert_eq!(column_index_to_excel_col(51), "AZ");
        assert_eq!(column_index_to_excel_col(52), "BA");
        assert_eq!(column_index_to_excel_col(701), "ZZ");
        assert_eq!(column_index_to_excel_col(702), "AAA");
    }

    #[test]
    fn test_col_ref_to_index() {
        assert_eq!(col_ref_to_index("A1"), Some(0));
        assert_eq!(col_ref_to_index("C5"), Some(2));
        assert_eq!(col_ref_to_index("Z10"), Some(25));
        assert_eq!(col_ref_to_index("AA1"), Some(26));
        assert_eq!(col_ref_to_index("AAA99"), Some(702));
        assert_eq!(col_ref_to_index("123"), None);
    }
}
