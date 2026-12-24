# core/database — data schema and Room layer (T-005, T-101)

Canonical SQL schema for Kouhi's three storage buckets, the migration runner
and proof that run on plain SQLite, and the Room 3 databases mapped onto the
same canonical tables.

## Files

| Path | What it is |
| --- | --- |
| `schema/{main,mitsuki,vault}/0001.sql` | Canonical schema, version 1 (shipped; never edit) |
| `schema/SchemaVersions.kt` | Canonical schema versions shared with Room |
| `schema/SqlScriptSplitter.kt` | Splits a migration script into single statements |
| `schema/SchemaMigrator.kt` | Runs the numbered canonical files in transactions |
| `schema/SchemaAwareSQLiteDriver.kt` | SQLite driver that migrates then seeds the Room identity hash |
| `KouhiDatabase.kt`, `MitsukiDatabase.kt`, `VaultDatabase.kt` | Room databases (exported schemas under `schemas/`) |
| `KouhiDatabases.kt` | Entry points: `openMain`, `openMitsuki`, `openVaultState` |
| `entities/` | Room entities mirroring the canonical tables |
| `schemas/<database>/1.json` | Room exported schemas (generated, checked in) |
| `tools/generate_room_schemas.py` | Regenerates the Room schema JSON |
| `tests/test_schema.py` | Schema and migration proof on plain SQLite |
| `tests/test_room_schema.py` | Room schema JSON vs canonical SQL parity |
| `tests/fixtures/<bucket>/0002.sql` | Test-only migrations used by both proofs |
| `src/test/kotlin/.../schema/` | JVM tests: splitter, migrator, driver on bundled SQLite |

Run the local proofs from the repo root:

```sh
python3 core/database/tests/test_schema.py
python3 core/database/tests/test_room_schema.py
python3 core/database/tools/generate_room_schemas.py   # after entity changes
```

The Kotlin tests run in CI (`./gradlew testDebugUnitTest`); the Android Gradle
build is not run on the phone.

## Room mapping

- Canonical SQL stays the source of truth: the driver migrates the file with
  `SchemaMigrator` first, then writes the KSP-generated identity hash into
  `room_master_table`, so Room skips its own SQLite-form schema check.
- Room schemas are exported to `schemas/<qualified database name>/1.json` via
  `room.schemaLocation`; `test_room_schema.py` checks they match the generator
  and the canonical SQL table by table.
- Main and Mitsuki share the same entity list; vault has only `vault_state`.

## Buckets and separation

| Bucket | File (design) | Holds |
| --- | --- | --- |
| Main | app internal `databases/kouhi.db` | Public library, history, sources, downloads, settings |
| Mitsuki | separate encrypted database in its own folder (`core/vault`, Phase 7) | Same content tables as main, only Mitsuki data |
| Vault metadata | small separate plaintext file in the vault folder | `vault_state`: salted PIN/recovery hashes and the wrapped Mitsuki database key; no titles, history or settings |

Separation rules (checked by the test):

- No `ATTACH`, no foreign keys and no triggers between buckets. The main schema
  never names Mitsuki or vault; the Mitsuki schema never names main.
- Main and Mitsuki content tables stay identical in columns and indexes. A
  migration adds the same content-table change to both schema folders.
- Mitsuki covers, downloads, caches and backups live under the vault folder,
  never in main storage.
- `vault_state` is one row: KDF name/params, salted hashes for PIN and recovery
  code, and each of them wrapping a copy of the random database key with
  AES-GCM. Either secret unlocks the key; changing the PIN re-wraps it; losing
  both means the Mitsuki database cannot be opened (FR-043, MITSUKI.md).
- Mitsuki search uses its own connection and database file; a main search can
  never see a Mitsuki row (FR-041).

## Schema map

| Table | Supports |
| --- | --- |
| `item` | Library entry: title, author, other titles, type (`book`/`comic`/`video`), format, source, location, cover, size, synopsis, status, dates (FR-001, FR-006) |
| `library_group`, `item_group` | Nested groups/folders; subfolders import as groups (FR-002, FR-004) |
| `tag`, `item_tag` | Tags (FR-004, FR-005) |
| `status` | Reading/watching status per item (FR-004, FR-005) |
| `chapter` | Chapter/episode list for a title (FR-006) |
| `progress` | One current position per item: chapter, locator, percent, last time; drives resume and history (FR-014, FR-050) |
| `bookmark`, `highlight` | Positions, selected text, notes (FR-014) |
| `plugin_repo`, `plugin` | Plugin repos and installed plugins: type, version, language, signature (FR-030 to FR-034) |
| `source` | Local, plugin, own site, feed or OPDS source with health and last error (Discover) |
| `download` | Queue, status, bytes and failure reason (FR-051) |
| `setting` | Global settings |
| `item_setting` | Per-item display settings, e.g. reader font (FR-011) |
| `vault_state` | Mitsuki PIN/recovery hashes and wrapped database key (FR-040, FR-042, FR-043) |

Timestamps are epoch milliseconds (`INTEGER`). `percent` is 0.0–1.0. Deleting
an item removes its chapters, progress, marks, downloads, group/tag links and
per-item settings; deleting a chapter keeps progress and marks with no chapter.

## Migrations

- One folder per bucket (`main`, `mitsuki`, `vault`) with numbered SQL files:
  `0001.sql`, `0002.sql`, and so on, no gaps.
- A shipped file is never edited. Change the schema by adding the next number.
- The runner applies only files above `PRAGMA user_version`, one transaction per
  file, and raises `user_version` inside that same transaction. A broken
  migration rolls back completely.
- Never wipe or recreate tables to fix data. Schema changes always ship with a
  migration test; the Room layer repeats these rules with exported schemas.
