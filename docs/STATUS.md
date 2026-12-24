# Status

Phase: 1 — started; T-101 done, next T-102
Task: T-101 database and first migration — done 2026-12-24. Room 3 databases (`KouhiDatabase`, `MitsukiDatabase`, `VaultDatabase`) over the canonical SQL schema in `core/database`, with schema-aware SQLite driver, migration runner, JVM migration/driver tests and Room schema JSON parity checks. Proof: 17/17 `:core:database:testDebugUnitTest` tests pass, 24/24 `test_schema.py`, 6/6 `test_room_schema.py`, rules + licence checks pass
Last green commit: c958002 (CI run 51645371131: rules, build, device 26/34/35 green)
APK: CI debug 22,647,956 bytes, sha256 09a2d7dd8cc80a6788758b45d1b2240eb89022e95930d84cbb9aeae6ebc40651; not installed over the prior CI build because CI debug keys rotate per run and the app module does not use `core:database` yet (UI unchanged)
Release APK: signed v2 with CN=Kouhi, O=Kouhinata, C=ID, 18,336,228 bytes, sha256 413dd135b154612abd24b68d65c6fae66bb80bd16601bdb5639982cefca9e052 (run 51527086271)
Next: T-102 Import files (FR-001) — folders `core/documents`, `feature/library`
