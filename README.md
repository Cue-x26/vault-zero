# Vault Zero

<p align="center">
  <img src="assets/branding/vault_zero_icon.png" width="170" alt="Vault Zero Logo">
</p>

<p align="center">
  <b>Offline by design. Fast by default.</b>
</p>

<p align="center">
  A customizable, 100% offline-first structured database application for Android, built with Kotlin, Jetpack Compose, Rust, and SQLite.
</p>

---

## Overview

Vault Zero lets you define your own structured personal databases, customize typed fields, and capture, search, sort, import, export, and back up records completely offline on your Android device.

It is intentionally **not** a spreadsheet formula engine or a cloud SaaS product—all data lives locally in SQLite on your device.

---

## Architecture

Vault Zero uses a native Android UI paired with a shared Rust data engine via Mozilla UniFFI:

| Layer | Technology | Responsibilities |
| :--- | :--- | :--- |
| **UI & Android Shell** | **Kotlin 2.2.0 + Jetpack Compose (Material 3)** | Screens, Navigation Compose, `ViewModel` + `StateFlow` state orchestration (`DefaultAppContainer`), 5 theme presets (`Light`/`Dark`/`System`), Android Storage Access Framework (SAF) file pickers, `FileProvider` sharing, IME sequential keyboard navigation, and responsive layouts (`600dp` / `720dp` / `900dp`). |
| **FFI Bridge** | **Mozilla UniFFI 0.28 + JNA 5.19.1** | Type-safe generated Kotlin bindings (`:app:generateUniFFIBindings`) linking Kotlin repositories/services to `libvault_core.so` via `DefaultRustEngine` and `DefaultVaultCoreBridge`. |
| **Core Engine** | **Rust (`crates/vault_core`)** | Domain validation, header normalization, CSV/Excel (`.xlsx`) streaming import & export, `.vzbackup` JSON validation/serialization, and safe file/sheet/CSV-cell sanitization. |
| **Persistence** | **SQLite (`rusqlite 0.32` bundled)** | Local `characters.db` (Schema Version 4) with `PRAGMA foreign_keys = ON`, WAL journal mode, bounded LRU connection cache (max 4 connections), atomic transactions, and deterministic keyset pagination `(created_at, id)`. |

---

## Implemented Features

- **Database Management:** Create, rename, describe, and delete custom databases with cascading foreign-key cleanup.
- **Field Management & Reordering:** Create, edit, and drag-and-drop reorder fields per database.
  - User-facing field creation UI supports **Text**, **Boolean (`Yes/No`)**, and **Choice** (custom option chips).
  - Underlying schema & engine also support **Long Text**, **Integer**, **Decimal**, **Date**, and **Date & Time** types for imported/migrated data.
- **Record Entry & Browsing:**
  - Create, edit, and delete records with rapid sequential keyboard entry (`ImeAction.Next` / `Done`).
  - Switch between **Card view** and **Spreadsheet view**.
  - Keyset cursor pagination ordered by creation time (**Newest First**: `created_at DESC, id DESC`; 200 records initially, 100 per page), with in-memory live search and sorting (**Newest First**, **Oldest First**, **Primary Ascending**, **Primary Descending**) across currently loaded records.
- **CSV Import & Export:**
  - Import `.csv` files with automatic header normalization and a 5-row preview screen before database creation.
  - Export any populated database to `.csv` with formula-injection cell sanitization and native Android sharing.
- **Excel (`.xlsx`) Import & Export:**
  - Multi-sheet `.xlsx` import with worksheet selection, workbook style/date-serial handling (1900 & 1904 date systems), sparse-column handling, and preview screen.
  - Export databases to typed `.xlsx` workbooks shared via `FileProvider`.
- **Full-Vault Backup & Restore (`.vzbackup`):**
  - Export the entire vault (all databases, fields, and records) as versioned JSON.
  - Validate schema and foreign-key integrity before atomic transaction restore (`50 MiB` payload limit).
- **Themes & Responsive Design:**
  - Five Material 3 theme presets (**Royal Purple**, **Ocean Blue**, **Emerald Green**, **Sunset Orange**, **Rose Pink**) with **System**, **Light**, and **Dark** modes persisted locally (`vault_zero_preferences.json`, with automatic fallback migration from legacy Flutter preferences if present).
  - Adaptive layouts across phones, foldables, and tablets (`600dp`, `720dp`, `900dp` breakpoints).
- **Offline Privacy Posture:**
  - Zero `INTERNET` or network permissions in [AndroidManifest.xml](android/app/src/main/AndroidManifest.xml).
  - `android:allowBackup="false"` and explicit exclusion rules in [backup_rules.xml](android/app/src/main/res/xml/backup_rules.xml) and [data_extraction_rules.xml](android/app/src/main/res/xml/data_extraction_rules.xml).

---

## Explicitly Not Included & Current Limitations

- **64-bit Android Only:** Built for `arm64-v8a` and `x86_64` (`minSdk = 21`, `targetSdk = 36`). 32-bit `armeabi-v7a` devices are intentionally excluded.
- **Excel Format:** Only OpenXML `.xlsx` files are supported (legacy binary `.xls` is not supported).
- **Backup Format:** `.vzbackup` files are unencrypted JSON text capped at `50 MiB` and replace existing vault data upon restore. Vault Zero does not implement custom encryption at rest beyond Android's OS application sandbox.
- **Not a Spreadsheet or Cloud App:** No cloud sync, user accounts, database templates, file/media attachments, or formula evaluation are included or planned.
- **No Independent Security Audit:** No third-party security audit has been performed on this repository.

---

## Version & Release History

- **Current Android Application Configuration:** `versionName = "1.1.0"`, `versionCode = 2` (`com.flame26.vaultzero` in [android/app/build.gradle.kts](android/app/build.gradle.kts)).
- **Historical Git Tags:** Existing Git tags `v1.0.0` (`2b8f259`) and `v1.1.0` (`b248e48`) point to the previous Flutter releases. The native Kotlin/Compose/Rust migration has not yet been assigned a new release tag. See [CHANGELOG.md](CHANGELOG.md).
- **Legacy Flutter Code:** The retired Flutter/Dart source was removed from the active working tree; historical Flutter releases remain accessible through Git history and the existing `v1.0.0` and `v1.1.0` tags.

---

## Building from Source

### Prerequisites

- **JDK:** 17
- **Android SDK:** `compileSdk 36`, `build-tools 36.0.0`, and **Android NDK** (configured via `ANDROID_NDK_HOME` or `ndk.dir` in `android/local.properties`)
- **Rust Toolchain:** `rustc` & `cargo` (developed on `1.100.0`) with targets:
  ```bash
  rustup target add aarch64-linux-android x86_64-linux-android
  ```
- **`cargo-ndk`:** e.g. `cargo install cargo-ndk` (verified with `4.1.2`)
- **Gradle Wrapper:** Included at `android/gradlew` (Gradle `9.1.0`)

### Build & Test Commands

```bash
# Rust checks & unit tests
cargo fmt --manifest-path crates/Cargo.toml --check
cargo test --manifest-path crates/Cargo.toml --offline

# Android unit tests, lint, and debug APK
cd android
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
```

Debug APKs are output to `android/app/build/outputs/apk/debug/app-debug.apk`.

### Release Signing

To sign release builds locally, copy [android/key.properties.example](android/key.properties.example) to `android/key.properties` (git-ignored) and replace the placeholder values for `storeFile`, `storePassword`, `keyAlias`, and `keyPassword` (`storeFile` paths are resolved relative to `android/app/`). Never commit `android/key.properties` or any keystore file to version control.

---

## Documentation

- [CHANGELOG.md](CHANGELOG.md) — Release and migration history
- [android/key.properties.example](android/key.properties.example) — Local release signing configuration template
- [.github/workflows/ci.yml](.github/workflows/ci.yml) — GitHub Actions Rust and Android verification workflow
- [LICENSE](LICENSE) — MIT License

---

## License

Vault Zero is released under the MIT License. See [LICENSE](LICENSE) for details.
