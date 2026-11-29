//! Precise, dependency-free UTC civil calendar and ISO-8601 date/time utilities.

/// Converts a civil date (year, month, day) to days since Unix epoch (1970-01-01).
/// Based on Howard Hinnant's public domain civil calendar algorithm.
pub fn days_from_civil(y: i64, m: u32, d: u32) -> i64 {
    let y = y - (m <= 2) as i64;
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = (y - era * 400) as u32; // [0, 399]
    let doy = (153 * (if m > 2 { m - 3 } else { m + 9 }) + 2) / 5 + d - 1; // [0, 365]
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy; // [0, 146096]
    era * 146097 + doe as i64 - 719468
}

/// Converts days since Unix epoch (1970-01-01) to civil date (year, month, day).
pub fn civil_from_days(z: i64) -> (i64, u32, u32) {
    let z = z + 719468;
    let era = if z >= 0 { z } else { z - 146096 } / 146097;
    let doe = (z - era * 146097) as u32; // [0, 146096]
    let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365; // [0, 399]
    let y = yoe as i64 + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100); // [0, 365]
    let mp = (5 * doy + 2) / 153; // [0, 11]
    let d = doy - (153 * mp + 2) / 5 + 1; // [1, 31]
    let m = if mp < 10 { mp + 3 } else { mp - 9 }; // [1, 12]
    let y = y + (m <= 2) as i64;
    (y, m, d)
}

/// Formats epoch milliseconds as a standard UTC ISO-8601 string: YYYY-MM-DDTHH:MM:SS.sssZ
pub fn epoch_millis_to_iso8601(epoch_millis: i64) -> String {
    let total_secs = if epoch_millis >= 0 {
        epoch_millis / 1000
    } else {
        (epoch_millis - 999) / 1000
    };
    let rem_millis = (epoch_millis - total_secs * 1000) as u32;

    let days = if total_secs >= 0 {
        total_secs / 86400
    } else {
        (total_secs - 86399) / 86400
    };
    let day_secs = (total_secs - days * 86400) as u32;

    let (year, month, day) = civil_from_days(days);
    let hour = day_secs / 3600;
    let minute = (day_secs % 3600) / 60;
    let second = day_secs % 60;

    format!(
        "{:04}-{:02}-{:02}T{:02}:{:02}:{:02}.{:03}Z",
        year, month, day, hour, minute, second, rem_millis
    )
}

/// Formats epoch milliseconds as a UTC calendar date string: YYYY-MM-DD.
pub fn epoch_millis_to_date_str(epoch_millis: i64) -> String {
    let total_secs = if epoch_millis >= 0 {
        epoch_millis / 1000
    } else {
        (epoch_millis - 999) / 1000
    };
    let days = if total_secs >= 0 {
        total_secs / 86400
    } else {
        (total_secs - 86399) / 86400
    };
    let (year, month, day) = civil_from_days(days);
    format!("{:04}-{:02}-{:02}", year, month, day)
}

/// Formats epoch milliseconds as a UTC date/time string: YYYY-MM-DD HH:MM:SS.
pub fn epoch_millis_to_datetime_str(epoch_millis: i64) -> String {
    let total_secs = if epoch_millis >= 0 {
        epoch_millis / 1000
    } else {
        (epoch_millis - 999) / 1000
    };
    let days = if total_secs >= 0 {
        total_secs / 86400
    } else {
        (total_secs - 86399) / 86400
    };
    let day_secs = (total_secs - days * 86400) as u32;
    let (year, month, day) = civil_from_days(days);
    let hour = day_secs / 3600;
    let minute = (day_secs % 3600) / 60;
    let second = day_secs % 60;
    format!(
        "{:04}-{:02}-{:02} {:02}:{:02}:{:02}",
        year, month, day, hour, minute, second
    )
}

/// Parses an ISO-8601 string or numeric representation to epoch milliseconds.
/// Supports formats:
/// - "2026-11-13T11:29:01.123Z"
/// - "2026-11-13T11:29:01Z"
/// - "2026-11-13T11:29:01"
/// - "2026-11-13 11:29:01"
/// - "2026-11-13"
/// - "1700000000123" (epoch millis)
/// - "1700000000.123Z" (seconds with decimal)
pub fn parse_iso8601_or_millis(s: &str) -> Option<i64> {
    let trimmed = s.trim();
    if trimmed.is_empty() {
        return None;
    }

    // 1. Plain integer (epoch millis)
    if let Ok(n) = trimmed.parse::<i64>() {
        return Some(n);
    }

    // 2. Seconds.fraction format (e.g. "1700000000.123Z")
    if let Some(rest) = trimmed.strip_suffix('Z') {
        if let Ok(f) = rest.parse::<f64>() {
            return Some((f * 1000.0).round() as i64);
        }
    }

    // 3. Full ISO-8601 format: YYYY-MM-DD[T| ]HH:MM:SS[.sss][Z|(+|-)HH:MM]
    parse_iso_string(trimmed)
}

fn parse_iso_string(s: &str) -> Option<i64> {
    let date_time_str = s.strip_suffix('Z').unwrap_or(s);
    let parts: Vec<&str> = date_time_str.split(['T', ' ']).collect();
    if parts.is_empty() {
        return None;
    }

    let date_parts: Vec<&str> = parts[0].split('-').collect();
    if date_parts.len() != 3 {
        return None;
    }

    let year = date_parts[0].parse::<i64>().ok()?;
    let month = date_parts[1].parse::<u32>().ok()?;
    let day = date_parts[2].parse::<u32>().ok()?;
    if !(1..=12).contains(&month) || !(1..=31).contains(&day) {
        return None;
    }

    let days = days_from_civil(year, month, day);
    let mut total_secs = days * 86400;
    let mut millis = 0u32;

    if parts.len() > 1 && !parts[1].is_empty() {
        let time_str = parts[1];
        // Handle timezone offset if present (e.g. "+00:00" or "-05:00")
        let (time_no_tz, tz_offset_mins) = if let Some(idx) = time_str.find('+') {
            let (t, tz) = time_str.split_at(idx);
            (t, parse_tz_offset(tz)?)
        } else if let Some(idx) = time_str.rfind('-') {
            let (t, tz) = time_str.split_at(idx);
            (t, parse_tz_offset(tz)?)
        } else {
            (time_str, 0)
        };

        let hms_parts: Vec<&str> = time_no_tz.split(':').collect();
        if hms_parts.len() >= 2 {
            let hour = hms_parts[0].parse::<i64>().ok()?;
            let minute = hms_parts[1].parse::<i64>().ok()?;
            let (second, parsed_millis) = if hms_parts.len() >= 3 {
                let sec_str = hms_parts[2];
                if let Some(dot_idx) = sec_str.find('.') {
                    let sec = sec_str[..dot_idx].parse::<i64>().ok()?;
                    let frac_str = &sec_str[dot_idx + 1..];
                    let frac_3: String = frac_str.chars().take(3).collect();
                    let frac_str_padded = format!("{:0<3}", frac_3);
                    let ms = frac_str_padded.parse::<u32>().ok()?;
                    (sec, ms)
                } else {
                    (sec_str.parse::<i64>().ok()?, 0)
                }
            } else {
                (0, 0)
            };

            total_secs += hour * 3600 + (minute - tz_offset_mins) * 60 + second;
            millis = parsed_millis;
        }
    }

    Some(total_secs * 1000 + millis as i64)
}

fn parse_tz_offset(tz: &str) -> Option<i64> {
    let sign = if tz.starts_with('+') {
        1
    } else if tz.starts_with('-') {
        -1
    } else {
        return None;
    };
    let rest = &tz[1..];
    let parts: Vec<&str> = rest.split(':').collect();
    let hours = parts.first()?.parse::<i64>().ok()?;
    let mins = if let Some(m) = parts.get(1) {
        m.parse::<i64>().ok()?
    } else {
        0
    };
    Some(sign * (hours * 60 + mins))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_civil_calendar_roundtrip() {
        let (y, m, d) = (2026, 11, 13);
        let days = days_from_civil(y, m, d);
        let (ry, rm, rd) = civil_from_days(days);
        assert_eq!((y, m, d), (ry, rm, rd));

        let epoch_days = days_from_civil(1970, 1, 1);
        assert_eq!(epoch_days, 0);
        assert_eq!(civil_from_days(0), (1970, 1, 1));
    }

    #[test]
    fn test_iso8601_formatting_and_parsing_roundtrip() {
        let timestamp = 1763033341123i64; // arbitrary ms in 2025/2026
        let iso = epoch_millis_to_iso8601(timestamp);
        assert!(iso.ends_with(".123Z"));

        let parsed = parse_iso8601_or_millis(&iso).expect("must parse");
        assert_eq!(timestamp, parsed);

        // Test without milliseconds
        let iso_no_ms = "2026-11-13T11:29:01Z";
        let parsed_no_ms = parse_iso8601_or_millis(iso_no_ms).expect("must parse no ms");
        let formatted = epoch_millis_to_iso8601(parsed_no_ms);
        assert_eq!(formatted, "2026-11-13T11:29:01.000Z");

        // Test raw millis string
        assert_eq!(parse_iso8601_or_millis("1234567890"), Some(1234567890));
    }
}
