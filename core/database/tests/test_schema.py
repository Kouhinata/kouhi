#!/usr/bin/env python3
"""Schema and migration proof for core/database (T-005).

Runs against real SQLite files using only the Python standard library:

    python3 core/database/tests/test_schema.py

Covers:
  * fresh creation of the main, mitsuki and vault schemas
  * main/mitsuki content-table parity (columns and indexes)
  * isolation between the three buckets (no shared tables, files or search)
  * constraints, foreign keys, check rules and cascades on sample data
  * an upgrade through a test-only 0002 migration that keeps every row
  * a broken migration rolling back completely
"""

from __future__ import annotations

import shutil
import sqlite3
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SCHEMA = ROOT / "schema"
FIXTURES = Path(__file__).resolve().parent / "fixtures"

CONTENT_TABLES = {
    "setting",
    "status",
    "tag",
    "library_group",
    "plugin_repo",
    "plugin",
    "source",
    "item",
    "item_group",
    "item_tag",
    "chapter",
    "progress",
    "bookmark",
    "highlight",
    "download",
    "item_setting",
}

EXPECTED_TABLES = {
    "main": CONTENT_TABLES,
    "mitsuki": CONTENT_TABLES,
    "vault": {"vault_state"},
}


class MigrationError(RuntimeError):
    pass


def migration_files(folder: Path) -> list[Path]:
    files = sorted(folder.glob("*.sql"))
    if not files:
        raise MigrationError(f"no migrations in {folder}")
    for expected, path in enumerate(files, start=1):
        prefix = path.name[:4]
        if not prefix.isdigit() or int(prefix) != expected:
            raise MigrationError(
                f"{folder.name}: expected {expected:04d}.sql, found {path.name}"
            )
    return files


def connect(path: Path) -> sqlite3.Connection:
    conn = sqlite3.connect(path)
    conn.execute("PRAGMA foreign_keys = ON")
    return conn


def apply_migrations(conn: sqlite3.Connection, folder: Path) -> int:
    files = migration_files(folder)
    current = conn.execute("PRAGMA user_version").fetchone()[0]
    if current > len(files):
        raise MigrationError(
            f"database is version {current}, only {len(files)} migrations exist"
        )
    for version in range(current + 1, len(files) + 1):
        path = files[version - 1]
        script = (
            "BEGIN IMMEDIATE;\n"
            f"{path.read_text(encoding='utf-8')}\n"
            f"PRAGMA user_version = {version};\n"
            "COMMIT;"
        )
        try:
            conn.executescript(script)
        except sqlite3.Error as exc:
            if conn.in_transaction:
                conn.rollback()
            raise MigrationError(f"{path.name} failed: {exc}") from exc
    return len(files)


def user_version(conn: sqlite3.Connection) -> int:
    return conn.execute("PRAGMA user_version").fetchone()[0]


def table_names(conn: sqlite3.Connection) -> list[str]:
    rows = conn.execute(
        "SELECT name FROM sqlite_master "
        "WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name"
    )
    return [row[0] for row in rows]


def table_shape(conn: sqlite3.Connection, table: str) -> list[tuple]:
    return [
        (row[1], row[2], row[3], row[4], row[5])
        for row in conn.execute(f'PRAGMA table_info("{table}")')
    ]


def index_shape(conn: sqlite3.Connection, table: str) -> list[tuple]:
    shape = []
    indexes = conn.execute(f'PRAGMA index_list("{table}")').fetchall()
    for index in sorted(indexes, key=lambda row: row[1]):
        name = index[1]
        columns = [
            (row[1], row[2])
            for row in conn.execute(f'PRAGMA index_info("{name}")')
        ]
        shape.append((name, index[2], index[3], columns))
    return shape


def snapshot(conn: sqlite3.Connection) -> dict[str, tuple[list[str], list[tuple]]]:
    state = {}
    for table in table_names(conn):
        columns = [row[1] for row in conn.execute(f'PRAGMA table_info("{table}")')]
        rows = conn.execute(f'SELECT * FROM "{table}" ORDER BY rowid').fetchall()
        state[table] = (columns, rows)
    return state


def insert_item(
    conn: sqlite3.Connection,
    title: str,
    item_type: str = "book",
    source_id: int | None = None,
) -> int:
    cursor = conn.execute(
        "INSERT INTO item (title, type, format, source_id, added_at, updated_at) "
        "VALUES (?, ?, 'epub', ?, 1000, 1000)",
        (title, item_type, source_id),
    )
    conn.commit()
    return cursor.lastrowid


def seed_content(conn: sqlite3.Connection, title: str) -> dict[str, int]:
    ids: dict[str, int] = {}

    conn.execute("INSERT INTO setting (key, value) VALUES ('theme', 'dark')")
    ids["status"] = conn.execute(
        "INSERT INTO status (name, sort_order) VALUES ('Reading', 1)"
    ).lastrowid
    ids["tag"] = conn.execute("INSERT INTO tag (name) VALUES ('Fantasy')").lastrowid
    ids["group"] = conn.execute(
        "INSERT INTO library_group (name, created_at) VALUES ('Shelf', 1000)"
    ).lastrowid
    ids["child_group"] = conn.execute(
        "INSERT INTO library_group (name, parent_id, created_at) VALUES ('Sub', ?, 1000)",
        (ids["group"],),
    ).lastrowid
    ids["repo"] = conn.execute(
        "INSERT INTO plugin_repo (url, name, added_at) "
        "VALUES ('https://example.test/repo.json', 'Repo', 1000)"
    ).lastrowid
    ids["plugin"] = conn.execute(
        "INSERT INTO plugin (repo_id, type, identifier, name, version, language, "
        "signature, installed_at, updated_at) "
        "VALUES (?, 'lnreader', 'novel-source', 'Novel Source', '1.0.0', 'en', "
        "'sha256:abc', 1000, 1000)",
        (ids["repo"],),
    ).lastrowid
    ids["source"] = conn.execute(
        "INSERT INTO source (plugin_id, type, name, language, url, version, added_at) "
        "VALUES (?, 'plugin', 'Novel Source', 'en', 'https://example.test', '1.0.0', 1000)",
        (ids["plugin"],),
    ).lastrowid
    ids["item"] = conn.execute(
        "INSERT INTO item (title, author, other_titles, type, format, source_id, "
        "location, cover_path, size_bytes, synopsis, status_id, added_at, updated_at) "
        "VALUES (?, 'Author', 'Alt Title', 'book', 'epub', ?, 'content://book/1', "
        "'covers/1.webp', 2048, 'Summary', ?, 1000, 1000)",
        (title, ids["source"], ids["status"]),
    ).lastrowid
    ids["local_item"] = conn.execute(
        "INSERT INTO item (title, type, format, location, added_at, updated_at) "
        "VALUES ('Local Video', 'video', 'mp4', '/storage/movie.mp4', 1000, 1000)"
    ).lastrowid
    conn.execute(
        "INSERT INTO item_group (item_id, group_id) VALUES (?, ?)",
        (ids["item"], ids["group"]),
    )
    conn.execute(
        "INSERT INTO item_tag (item_id, tag_id) VALUES (?, ?)",
        (ids["item"], ids["tag"]),
    )
    ids["chapter"] = conn.execute(
        "INSERT INTO chapter (item_id, position, title, url) "
        "VALUES (?, 1, 'Chapter 1', 'https://example.test/c1')",
        (ids["item"],),
    ).lastrowid
    conn.execute(
        "INSERT INTO chapter (item_id, position, title, url) "
        "VALUES (?, 2, 'Chapter 2', 'https://example.test/c2')",
        (ids["item"],),
    )
    conn.execute(
        "INSERT INTO progress (item_id, chapter_id, position, percent, updated_at) "
        "VALUES (?, ?, 'block:12', 0.25, 2000)",
        (ids["item"], ids["chapter"]),
    )
    ids["bookmark"] = conn.execute(
        "INSERT INTO bookmark (item_id, chapter_id, position, label, created_at) "
        "VALUES (?, ?, 'block:12', 'Here', 2000)",
        (ids["item"], ids["chapter"]),
    ).lastrowid
    ids["highlight"] = conn.execute(
        "INSERT INTO highlight (item_id, chapter_id, position, text, note, created_at) "
        "VALUES (?, ?, 'block:12:4-9', 'A line', 'Note', 2000)",
        (ids["item"], ids["chapter"]),
    ).lastrowid
    ids["download"] = conn.execute(
        "INSERT INTO download (item_id, chapter_id, source_url, local_path, status, "
        "bytes_done, bytes_total, created_at, updated_at) "
        "VALUES (?, ?, 'https://example.test/c1', 'downloads/1/c1', 'done', 100, 100, "
        "1000, 2000)",
        (ids["item"], ids["chapter"]),
    ).lastrowid
    conn.execute(
        "INSERT INTO item_setting (item_id, key, value) "
        "VALUES (?, 'font_size', '18')",
        (ids["item"],),
    )
    conn.commit()
    return ids


def seed_vault(conn: sqlite3.Connection) -> None:
    conn.execute(
        "INSERT INTO vault_state (id, kdf, pin_salt, pin_hash, pin_kdf_params, "
        "pin_wrapped_key, pin_wrap_nonce, recovery_salt, recovery_hash, "
        "recovery_kdf_params, recovery_wrapped_key, recovery_wrap_nonce, "
        "created_at, updated_at) "
        "VALUES (1, 'pbkdf2-sha256', X'00', X'01', '{}', X'02', X'03', "
        "X'04', X'05', '{}', X'06', X'07', 1000, 1000)"
    )
    conn.commit()


class DatabaseTestCase(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = Path(tempfile.mkdtemp(prefix="kouhi-schema-"))
        self.addCleanup(shutil.rmtree, self.tmp, ignore_errors=True)

    def fresh(self, schema: str, name: str | None = None) -> sqlite3.Connection:
        path = self.tmp / (name or f"{schema}.db")
        conn = connect(path)
        self.addCleanup(conn.close)
        apply_migrations(conn, SCHEMA / schema)
        return conn

    def fresh_path(self, schema: str, filename: str) -> Path:
        path = self.tmp / filename
        conn = connect(path)
        apply_migrations(conn, SCHEMA / schema)
        conn.close()
        return path

    def assert_integrity(self, conn: sqlite3.Connection) -> None:
        self.assertEqual(conn.execute("PRAGMA integrity_check").fetchone()[0], "ok")
        self.assertEqual(conn.execute("PRAGMA foreign_key_check").fetchall(), [])


class MigrationFilesTest(DatabaseTestCase):
    def test_numbered_without_gaps(self) -> None:
        for schema in ("main", "mitsuki", "vault"):
            files = migration_files(SCHEMA / schema)
            self.assertEqual(files[0].name, "0001.sql")
            self.assertEqual(
                [path.name for path in files],
                [f"{number:04d}.sql" for number in range(1, len(files) + 1)],
            )
            for path in files:
                self.assertTrue(path.read_text(encoding="utf-8").strip())

    def test_schema_files_never_attach_another_database(self) -> None:
        for path in (ROOT / "schema").rglob("*.sql"):
            text = path.read_text(encoding="utf-8").lower()
            self.assertNotIn("attach ", text, path)
            self.assertNotIn("detach ", text, path)

    def test_fake_migration_folder_is_rejected(self) -> None:
        folder = self.tmp / "bad"
        folder.mkdir()
        (folder / "0001.sql").write_text("SELECT 1;", encoding="utf-8")
        (folder / "0003.sql").write_text("SELECT 1;", encoding="utf-8")
        with self.assertRaises(MigrationError):
            migration_files(folder)


class FreshSchemaTest(DatabaseTestCase):
    def test_fresh_databases(self) -> None:
        for schema in ("main", "mitsuki", "vault"):
            with self.subTest(schema=schema):
                conn = self.fresh(schema)
                self.assertEqual(user_version(conn), 1)
                self.assertEqual(set(table_names(conn)), EXPECTED_TABLES[schema])
                self.assert_integrity(conn)

    def test_expected_columns_exist(self) -> None:
        conn = self.fresh("main")
        item_columns = {row[0] for row in table_shape(conn, "item")}
        self.assertTrue(
            {
                "title",
                "author",
                "other_titles",
                "type",
                "format",
                "source_id",
                "location",
                "cover_path",
                "size_bytes",
                "synopsis",
                "status_id",
                "added_at",
                "updated_at",
            }.issubset(item_columns)
        )
        progress_columns = {row[0] for row in table_shape(conn, "progress")}
        self.assertTrue({"item_id", "chapter_id", "position", "percent", "updated_at"} <= progress_columns)
        vault = self.fresh("vault")
        vault_columns = {row[0] for row in table_shape(vault, "vault_state")}
        self.assertTrue(
            {
                "pin_salt",
                "pin_hash",
                "pin_wrapped_key",
                "recovery_salt",
                "recovery_hash",
                "recovery_wrapped_key",
                "failed_attempts",
                "lock_until",
            }.issubset(vault_columns)
        )

    def test_main_and_mitsuki_content_tables_are_identical(self) -> None:
        main = self.fresh("main")
        mitsuki = self.fresh("mitsuki")
        self.assertEqual(table_names(main), table_names(mitsuki))
        for table in sorted(CONTENT_TABLES):
            with self.subTest(table=table):
                self.assertEqual(
                    table_shape(main, table), table_shape(mitsuki, table)
                )
                self.assertEqual(
                    index_shape(main, table), index_shape(mitsuki, table)
                )

    def test_main_and_mitsuki_schema_text_is_same_after_header(self) -> None:
        main = (SCHEMA / "main" / "0001.sql").read_text(encoding="utf-8")
        mitsuki = (SCHEMA / "mitsuki" / "0001.sql").read_text(encoding="utf-8")
        main_body = main.split("CREATE TABLE setting", 1)[1]
        mitsuki_body = mitsuki.split("CREATE TABLE setting", 1)[1]
        self.assertEqual(main_body, mitsuki_body)


class IsolationTest(DatabaseTestCase):
    def test_no_cross_bucket_names_in_schemas(self) -> None:
        main_conn = self.fresh("main")
        mitsuki_conn = self.fresh("mitsuki")
        vault_conn = self.fresh("vault")

        def schema_text(conn: sqlite3.Connection) -> str:
            rows = conn.execute("SELECT sql FROM sqlite_master WHERE sql IS NOT NULL")
            return "\n".join(row[0] for row in rows).lower()

        self.assertNotIn("mitsuki", schema_text(main_conn))
        self.assertNotIn("vault", schema_text(main_conn))
        self.assertNotIn("mitsuki", schema_text(vault_conn))
        self.assertNotIn("vault", schema_text(mitsuki_conn))
        self.assertNotIn("kouhi.db", schema_text(mitsuki_conn))

    def test_each_connection_sees_one_database(self) -> None:
        for schema in ("main", "mitsuki", "vault"):
            conn = self.fresh(schema)
            self.assertEqual(len(conn.execute("PRAGMA database_list").fetchall()), 1)

    def test_search_does_not_leak_between_main_and_mitsuki(self) -> None:
        main = self.fresh("main")
        mitsuki = self.fresh("mitsuki")
        seed_content(main, "Kouhi Public Novel")
        seed_content(mitsuki, "Mitsuki Secret Novel")

        def search(conn: sqlite3.Connection, term: str) -> list[str]:
            rows = conn.execute(
                "SELECT title FROM item WHERE title LIKE ? COLLATE NOCASE ORDER BY title",
                (f"%{term}%",),
            )
            return [row[0] for row in rows]

        self.assertEqual(search(main, "public"), ["Kouhi Public Novel"])
        self.assertEqual(search(main, "secret"), [])
        self.assertEqual(search(mitsuki, "secret"), ["Mitsuki Secret Novel"])
        self.assertEqual(search(mitsuki, "public"), [])

    def test_auth_metadata_is_not_in_content_databases(self) -> None:
        for schema in ("main", "mitsuki"):
            conn = self.fresh(schema)
            names = set(table_names(conn))
            self.assertNotIn("vault_state", names)
            self.assertFalse(any("vault" in name for name in names))
        vault = self.fresh("vault")
        self.assertEqual(table_names(vault), ["vault_state"])

    def test_separate_database_files_stay_separate(self) -> None:
        main_path = self.fresh_path("main", "main.db")
        mitsuki_path = self.fresh_path("mitsuki", "mitsuki.db")
        vault_path = self.fresh_path("vault", "vault-meta.db")
        self.assertEqual(len({main_path, mitsuki_path, vault_path}), 3)
        main = connect(main_path)
        self.addCleanup(main.close)
        mitsuki = connect(mitsuki_path)
        self.addCleanup(mitsuki.close)
        vault = connect(vault_path)
        self.addCleanup(vault.close)
        seed_content(main, "Only In Main")
        self.assertEqual(main.execute("SELECT COUNT(*) FROM item").fetchone()[0], 2)
        self.assertEqual(mitsuki.execute("SELECT COUNT(*) FROM item").fetchone()[0], 0)
        self.assertEqual(set(table_names(main)), EXPECTED_TABLES["main"])
        self.assertEqual(set(table_names(mitsuki)), EXPECTED_TABLES["mitsuki"])
        self.assertEqual(set(table_names(vault)), EXPECTED_TABLES["vault"])


class ConstraintsTest(DatabaseTestCase):
    def test_sample_data_fits_every_table(self) -> None:
        for schema, title in (("main", "Kouhi"), ("mitsuki", "Mitsuki")):
            with self.subTest(schema=schema):
                conn = self.fresh(schema)
                seed_content(conn, title)
                self.assertGreater(conn.execute("SELECT COUNT(*) FROM item").fetchone()[0], 0)
                self.assert_integrity(conn)
        vault = self.fresh("vault")
        seed_vault(vault)
        self.assertEqual(vault.execute("SELECT COUNT(*) FROM vault_state").fetchone()[0], 1)
        self.assert_integrity(vault)

    def test_item_delete_cascades_but_leaves_other_items(self) -> None:
        conn = self.fresh("main")
        ids = seed_content(conn, "Book")
        other = insert_item(conn, "Other")
        conn.execute("DELETE FROM item WHERE id = ?", (ids["item"],))
        conn.commit()
        for table, column in (
            ("chapter", "item_id"),
            ("progress", "item_id"),
            ("bookmark", "item_id"),
            ("highlight", "item_id"),
            ("download", "item_id"),
            ("item_group", "item_id"),
            ("item_tag", "item_id"),
            ("item_setting", "item_id"),
        ):
            count = conn.execute(
                f"SELECT COUNT(*) FROM {table} WHERE {column} = ?", (ids["item"],)
            ).fetchone()[0]
            self.assertEqual(count, 0, table)
        self.assertEqual(
            conn.execute("SELECT COUNT(*) FROM item WHERE id = ?", (other,)).fetchone()[0], 1
        )
        self.assertEqual(
            conn.execute("SELECT COUNT(*) FROM setting").fetchone()[0], 1
        )

    def test_chapter_delete_keeps_progress_and_marks_without_chapter(self) -> None:
        conn = self.fresh("mitsuki")
        ids = seed_content(conn, "Book")
        conn.execute("DELETE FROM chapter WHERE id = ?", (ids["chapter"],))
        conn.commit()
        for table in ("progress", "bookmark", "highlight", "download"):
            row = conn.execute(
                f"SELECT chapter_id FROM {table} WHERE item_id = ?", (ids["item"],)
            ).fetchone()
            self.assertIsNotNone(row, table)
            self.assertIsNone(row[0], table)

    def test_source_plugin_status_and_group_deletes(self) -> None:
        conn = self.fresh("main")
        ids = seed_content(conn, "Book")
        conn.execute("DELETE FROM plugin WHERE id = ?", (ids["plugin"],))
        conn.commit()
        self.assertEqual(
            conn.execute("SELECT COUNT(*) FROM source WHERE id = ?", (ids["source"],)).fetchone()[0],
            0,
        )
        self.assertIsNone(
            conn.execute("SELECT source_id FROM item WHERE id = ?", (ids["item"],)).fetchone()[0]
        )
        conn.execute("DELETE FROM status WHERE id = ?", (ids["status"],))
        conn.commit()
        self.assertIsNone(
            conn.execute("SELECT status_id FROM item WHERE id = ?", (ids["item"],)).fetchone()[0]
        )
        conn.execute("DELETE FROM library_group WHERE id = ?", (ids["group"],))
        conn.commit()
        row = conn.execute(
            "SELECT parent_id FROM library_group WHERE id = ?", (ids["child_group"],)
        ).fetchone()
        self.assertIsNotNone(row)
        self.assertIsNone(row[0])

    def test_unique_rules(self) -> None:
        conn = self.fresh("main")
        ids = seed_content(conn, "Book")
        with self.assertRaises(sqlite3.IntegrityError):
            conn.execute("INSERT INTO tag (name) VALUES ('fantasy')")
        with self.assertRaises(sqlite3.IntegrityError):
            conn.execute(
                "INSERT INTO chapter (item_id, position) VALUES (?, 1)", (ids["item"],)
            )
        with self.assertRaises(sqlite3.IntegrityError):
            conn.execute(
                "INSERT INTO plugin (type, identifier, name, installed_at, updated_at) "
                "VALUES ('lnreader', 'novel-source', 'Copy', 1, 1)"
            )
        conn.rollback()

    def test_check_and_foreign_key_rules(self) -> None:
        conn = self.fresh("main")
        insert_item(conn, "Book")
        bad_statements = [
            "INSERT INTO item (title, type, added_at, updated_at) VALUES ('X', 'movie', 1, 1)",
            "INSERT INTO item (title, type, source_id, added_at, updated_at) VALUES ('X', 'book', 999, 1, 1)",
            "INSERT INTO progress (item_id, percent, updated_at) VALUES (1, 1.5, 1)",
            "INSERT INTO download (item_id, status, created_at, updated_at) VALUES (1, 'paused', 1, 1)",
            "INSERT INTO plugin (type, identifier, name, installed_at, updated_at) VALUES ('other', 'x', 'X', 1, 1)",
            "INSERT INTO source (type, name, added_at) VALUES ('other', 'X', 1)",
        ]
        for statement in bad_statements:
            with self.subTest(statement=statement):
                with self.assertRaises(sqlite3.IntegrityError):
                    conn.execute(statement)
        conn.rollback()

    def test_vault_single_row_and_checks(self) -> None:
        conn = self.fresh("vault")
        seed_vault(conn)
        with self.assertRaises(sqlite3.IntegrityError):
            conn.execute(
                "INSERT INTO vault_state (id, kdf, pin_salt, pin_hash, pin_kdf_params, "
                "pin_wrapped_key, pin_wrap_nonce, recovery_salt, recovery_hash, "
                "recovery_kdf_params, recovery_wrapped_key, recovery_wrap_nonce, "
                "created_at, updated_at) "
                "VALUES (2, 'k', X'00', X'01', '{}', X'02', X'03', X'04', X'05', '{}', "
                "X'06', X'07', 1, 1)"
            )
        conn.rollback()
        with self.assertRaises(sqlite3.IntegrityError):
            conn.execute("UPDATE vault_state SET failed_attempts = -1 WHERE id = 1")
        conn.rollback()


class MigrationTest(DatabaseTestCase):
    def test_upgrade_keeps_every_row(self) -> None:
        for schema, title in (("main", "Kouhi"), ("mitsuki", "Mitsuki")):
            with self.subTest(schema=schema):
                folder = self.tmp / f"migrate-{schema}"
                shutil.copytree(SCHEMA / schema, folder)
                shutil.copy(FIXTURES / schema / "0002.sql", folder / "0002.sql")
                conn = connect(self.tmp / f"{schema}-upgrade.db")
                self.addCleanup(conn.close)
                apply_migrations(conn, SCHEMA / schema)
                seed_content(conn, title)
                before = snapshot(conn)
                self.assertEqual(apply_migrations(conn, folder), 2)
                self.assertEqual(user_version(conn), 2)
                columns = [row[1] for row in conn.execute("PRAGMA table_info(item)")]
                self.assertIn("test_migration_marker", columns)
                self.assert_integrity(conn)
                after = snapshot(conn)
                self.assertEqual(set(before), set(after))
                for table, (old_columns, old_rows) in before.items():
                    new_columns, new_rows = after[table]
                    self.assertEqual(old_columns, new_columns[: len(old_columns)], table)
                    projected = [
                        tuple(row[new_columns.index(col)] for col in old_columns)
                        for row in new_rows
                    ]
                    self.assertEqual(old_rows, projected, table)

    def test_vault_upgrade_keeps_row(self) -> None:
        folder = self.tmp / "migrate-vault"
        shutil.copytree(SCHEMA / "vault", folder)
        shutil.copy(FIXTURES / "vault" / "0002.sql", folder / "0002.sql")
        conn = connect(self.tmp / "vault-upgrade.db")
        self.addCleanup(conn.close)
        apply_migrations(conn, SCHEMA / "vault")
        seed_vault(conn)
        before = snapshot(conn)
        self.assertEqual(apply_migrations(conn, folder), 2)
        self.assertEqual(user_version(conn), 2)
        columns = [row[1] for row in conn.execute("PRAGMA table_info(vault_state)")]
        self.assertIn("test_migration_marker", columns)
        self.assert_integrity(conn)
        old_columns, old_rows = before["vault_state"]
        new_columns, new_rows = snapshot(conn)["vault_state"]
        projected = [
            tuple(row[new_columns.index(col)] for col in old_columns) for row in new_rows
        ]
        self.assertEqual(old_rows, projected)

    def test_upgrade_is_not_reapplied(self) -> None:
        folder = self.tmp / "migrate-once"
        shutil.copytree(SCHEMA / "main", folder)
        shutil.copy(FIXTURES / "main" / "0002.sql", folder / "0002.sql")
        conn = connect(self.tmp / "once.db")
        self.addCleanup(conn.close)
        apply_migrations(conn, SCHEMA / "main")
        seed_content(conn, "Book")
        self.assertEqual(apply_migrations(conn, folder), 2)
        self.assertEqual(apply_migrations(conn, folder), 2)
        self.assert_integrity(conn)

    def test_broken_migration_rolls_back_completely(self) -> None:
        folder = self.tmp / "broken"
        shutil.copytree(SCHEMA / "main", folder)
        (folder / "0002.sql").write_text(
            "CREATE TABLE migration_probe (id INTEGER PRIMARY KEY);\n"
            "ALTER TABLE setting ADD COLUMN probe TEXT;\n"
            "INSERT INTO missing_table VALUES (1);\n",
            encoding="utf-8",
        )
        conn = connect(self.tmp / "broken.db")
        self.addCleanup(conn.close)
        apply_migrations(conn, SCHEMA / "main")
        seed_content(conn, "Keep Me")
        before = snapshot(conn)
        with self.assertRaises(MigrationError):
            apply_migrations(conn, folder)
        self.assertEqual(user_version(conn), 1)
        self.assertNotIn("migration_probe", table_names(conn))
        self.assertNotIn(
            "probe", [row[1] for row in conn.execute("PRAGMA table_info(setting)")]
        )
        self.assertEqual(snapshot(conn), before)
        self.assert_integrity(conn)

    def test_database_newer_than_schema_is_refused(self) -> None:
        conn = self.fresh("main")
        conn.execute("PRAGMA user_version = 99")
        conn.commit()
        with self.assertRaises(MigrationError):
            apply_migrations(conn, SCHEMA / "main")


if __name__ == "__main__":
    unittest.main(verbosity=2)
