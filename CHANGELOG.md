# Changelog

All notable repository milestones and verified releases for Vault Zero are documented in this file.

## [Unreleased] — Native Android Architecture Migration (`com.flame26.vaultzero` `1.1.0` / `versionCode 2`)

> **Versioning note:** The Android application configuration retains `versionName = "1.1.0"` and `versionCode = 2` for in-place upgrade continuity with `v1.1.0`, while Git tag `v1.1.0` (`b248e48`) continues to point to the earlier Flutter release. No new native release tag has been created yet.

### Architecture
- Migrated the active Android application from Flutter/Dart to **Kotlin 2.2.0 + Jetpack Compose (Material 3)** paired with a native **Rust (`crates/vault_core` v0.2.0)** core engine via **Mozilla UniFFI 0.28**.
- Configured **Gradle 9.1.0** (`AGP 9.0.1`) with automated Cargo host builds, UniFFI Kotlin binding generation (`:app:generateUniFFIBindings`), and `cargo-ndk` cross-compilation (`arm64-v8a`, `x86_64`).
- Replaced `sqflite` with bundled **SQLite (`rusqlite 0.32`)** inside `crates/vault_core`, preserving `characters.db` Schema Version 4 (`PRAGMA foreign_keys = ON`, WAL mode) and adding a bounded LRU connection cache (max 4 connections).
- Replaced Flutter/Riverpod controllers with `DefaultAppContainer` and AndroidX `ViewModel` + `StateFlow`/`SharedFlow`.
- Added automatic fallback migration in `PreferencesRepository` for legacy `app_flutter/vault_zero_preferences.json` theme settings.
- Removed the retired Flutter/Dart source and configuration from the active working tree; historical Flutter releases remain accessible through Git history and the existing `v1.0.0` and `v1.1.0` tags.

### Core Fixes & Hardening Included in Migration
- Corrected keyset pagination cursor ordering in `crates/vault_core` to align with `NewestFirst` (`created_at DESC, id DESC`) and deterministic ID tie-breaking.
- Added workbook-aware OpenXML date/style parsing (`xl/styles.xml`, 1900 and 1904 date systems) and sparse-column alignment in the Rust `.xlsx` reader.
- Implemented both CSV and `.xlsx` export paths via Rust with CSV formula-cell sanitization (`sanitize_csv_cell`).
- Enforced `50 MiB` bounded backup reading and relational validation prior to atomic restore in both Kotlin (`TempStorageService`) and Rust (`backup.rs`).
- Added GitHub Actions CI, issue/PR templates, `CONTRIBUTING.md`, `SECURITY.md`, and `android/key.properties.example`.

## [1.1.0] - 2026-10-05 (`tag: v1.1.0`, commit `b248e48`, Flutter)

- Final tagged Flutter release (`pubspec.yaml` `1.1.0+2`).
- Responsive UI and theme polish (`cdeba0a`), README refresh (`6d153c3`), and repository cleanup (`95002f6`).

## [1.0.0] - 2026-08-14 (`tag: v1.0.0`, commit `2b8f259`, Flutter)

- Initial tagged Flutter release (`v1.0.0`) featuring generic database/field/record CRUD, keyset pagination, `.vzbackup` JSON backup & restore, CSV import, Excel import/export, 5 theme presets with Light/Dark modes, and responsive phone/tablet layouts.
