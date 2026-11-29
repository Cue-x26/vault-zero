## Summary

Describe what changed and why.

## Area(s) Affected

- [ ] Kotlin / Jetpack Compose UI (`android/app`)
- [ ] Rust Core / SQLite / IO (`crates/vault_core`)
- [ ] Build / Gradle / CI
- [ ] Documentation

## Safety & Invariants Checklist

- [ ] No network permissions, telemetry, or cloud calls introduced
- [ ] Database schema / `.vzbackup` backward compatibility preserved (or migration tested)
- [ ] No secrets, keystores, `key.properties`, `local.properties`, or local filesystem paths included
- [ ] Focused changes aligned with `Vault Zero Project Guidelines.md`

## Verification Run

Paste observed command results (`cargo fmt --check`, `cargo test`, `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`, `git diff --check`).
