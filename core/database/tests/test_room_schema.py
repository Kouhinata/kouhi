#!/usr/bin/env python3
"""Checks the Room schema JSON against the canonical SQL schema.

Run with:

    python3 core/database/tests/test_room_schema.py

Covers:
  * checked-in schema files match the generator output
  * identity hashes and setup queries are consistent with the entity metadata
  * every Room table, column, primary key, index and foreign key matches its canonical SQL file
  * main and mitsuki Room schemas are identical
"""

from __future__ import annotations

import hashlib
import json
import sqlite3
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SCHEMA = ROOT / "schema"
SCHEMAS = ROOT / "schemas"
PACKAGE = "io.github.kouhinata.kouhi.core.database"
SEPARATOR = "?:?"

sys.path.insert(0, str(ROOT / "tools"))
import generate_room_schemas as generator  # noqa: E402


def md5_hex(text: str) -> str:
    return hashlib.md5(text.encode("utf-8")).hexdigest()


def load_schema(name: str) -> dict:
    path = SCHEMAS / f"{PACKAGE}.{name}" / "1.json"
    return json.loads(path.read_text(encoding="utf-8"))


def kotlin_list(values: list[str]) -> str:
    return "[" + ", ".join(values) + "]"


def entity_id_key_from_json(entity: dict) -> str:
    parts = [entity["tableName"]]

    pk = entity["primaryKey"]
    auto = str(bool(pk["autoGenerate"])).lower()
    algorithm = pk.get("algorithm", "AUTOINCREMENT")
    if pk["autoGenerate"] and algorithm != "AUTOINCREMENT":
        pk_key = f"{auto}-{algorithm}-{kotlin_list(pk['columnNames'])}"
    else:
        pk_key = f"{auto}-{kotlin_list(pk['columnNames'])}"
    parts.append(pk_key)

    field_keys = []
    for item in entity["fields"]:
        key = (
            f"{item['columnName']}-{item['affinity']}-"
            f"{str(bool(item.get('notNull', False))).lower()}"
        )
        if "defaultValue" in item and item["defaultValue"] is not None:
            key += f"-defaultValue={item['defaultValue']}"
        field_keys.append(key)
    parts.extend(sorted(field_keys, key=str.lower))

    index_keys = []
    for index in entity.get("indices", []):
        key = (
            f"{str(bool(index['unique'])).lower()}-{index['name']}-"
            f"{','.join(index['columnNames'])}"
        )
        orders = index.get("orders") or []
        if orders:
            key += f"-{','.join(orders)}"
        index_keys.append(key)
    parts.extend(sorted(index_keys, key=str.lower))

    fk_keys = []
    for fk in entity.get("foreignKeys", []):
        key = (
            f"{fk['table']}-{','.join(fk['referencedColumns'])}-"
            f"{','.join(fk['columns'])}-{fk['onDelete']}-{fk['onUpdate']}-false"
        )
        fk_keys.append(key)
    parts.extend(sorted(fk_keys, key=str.lower))

    if entity.get("withoutRowId"):
        parts.append("1")
    return md5_hex("".join(part + SEPARATOR for part in parts))


def database_id_key_from_json(database: dict) -> str:
    keys = sorted(
        (entity_id_key_from_json(entity) for entity in database["entities"]),
        key=str.lower,
    )
    return md5_hex("".join(key + SEPARATOR for key in keys))


class JsonSchemaTest(unittest.TestCase):
    def test_matches_generator(self) -> None:
        for name, version, entities in generator.DATABASES:
            with self.subTest(database=name):
                expected = generator.schema_bundle(name, version, entities)
                self.assertEqual(load_schema(name), expected)

    def test_identity_hash_and_setup_queries(self) -> None:
        for name, _version, _entities in generator.DATABASES:
            with self.subTest(database=name):
                bundle = load_schema(name)
                self.assertEqual(bundle["formatVersion"], 1)
                database = bundle["database"]
                self.assertEqual(database["version"], 1)
                expected_hash = database_id_key_from_json(database)
                self.assertEqual(database["identityHash"], expected_hash)
                self.assertEqual(
                    database["setupQueries"],
                    [
                        "CREATE TABLE IF NOT EXISTS room_master_table "
                        "(id INTEGER PRIMARY KEY,identity_hash TEXT)",
                        "INSERT OR REPLACE INTO room_master_table (id,identity_hash) "
                        f"VALUES(42, '{expected_hash}')",
                    ],
                )

    def test_main_and_mitsuki_are_identical(self) -> None:
        self.assertEqual(load_schema("KouhiDatabase"), load_schema("MitsukiDatabase"))


class CanonicalParityTest(unittest.TestCase):
    def canonical(self, bucket: str) -> sqlite3.Connection:
        connection = sqlite3.connect(":memory:")
        self.addCleanup(connection.close)
        connection.executescript((SCHEMA / bucket / "0001.sql").read_text(encoding="utf-8"))
        return connection

    def check_bucket(self, bucket: str, database_name: str) -> None:
        connection = self.canonical(bucket)
        database = load_schema(database_name)["database"]

        tables = {
            row[0]: row[1]
            for row in connection.execute(
                "SELECT name, sql FROM sqlite_master "
                "WHERE type = 'table' AND name NOT LIKE 'sqlite_%'"
            )
        }
        entities = {entity["tableName"]: entity for entity in database["entities"]}
        self.assertEqual(set(entities), set(tables))

        for table, entity in entities.items():
            with self.subTest(bucket=bucket, table=table):
                self.check_columns(connection, table, entity)
                self.check_indexes(connection, table, entity)
                self.check_foreign_keys(connection, table, entity)

    def check_columns(
        self, connection: sqlite3.Connection, table: str, entity: dict
    ) -> None:
        columns = list(connection.execute(f"PRAGMA table_info(`{table}`)"))
        fields = entity["fields"]
        self.assertEqual([column[1] for column in columns], [item["columnName"] for item in fields])

        for (_cid, name, affinity, not_null, default, pk_position), item in zip(columns, fields):
            self.assertEqual(item["affinity"], affinity)
            field_not_null = bool(item.get("notNull", False))
            if pk_position > 0:
                self.assertTrue(field_not_null, f"{table}.{name} PK must be non-null")
            else:
                self.assertEqual(field_not_null, bool(not_null))
            self.assertEqual(item.get("defaultValue"), default)

        pk_columns = [
            row[1] for row in sorted((row for row in columns if row[5] > 0), key=lambda row: row[5])
        ]
        self.assertEqual(entity["primaryKey"]["columnNames"], pk_columns)
        auto_generate = "AUTOINCREMENT" in (self.table_sql(connection, table) or "").upper()
        self.assertEqual(entity["primaryKey"]["autoGenerate"], auto_generate)
        self.assertIn("`${TABLE_NAME}`", entity["createSql"])

    def check_indexes(
        self, connection: sqlite3.Connection, table: str, entity: dict
    ) -> None:
        db_indexes = {}
        for row in connection.execute(f"PRAGMA index_list(`{table}`)"):
            _seq, name, unique, origin, _partial = row
            if origin == "c":
                db_indexes[name] = bool(unique)
        json_indexes = {index["name"]: index for index in entity.get("indices", [])}
        self.assertEqual(set(json_indexes), set(db_indexes))
        for name, index in json_indexes.items():
            self.assertFalse(db_indexes[name])
            self.assertFalse(index["unique"])
            self.assertEqual(index.get("orders"), [])
            columns = [
                row[2] for row in connection.execute(f"PRAGMA index_info(`{name}`)")
            ]
            self.assertEqual(index["columnNames"], columns)

    def check_foreign_keys(
        self, connection: sqlite3.Connection, table: str, entity: dict
    ) -> None:
        grouped: dict[int, list[tuple]] = {}
        for row in connection.execute(f"PRAGMA foreign_key_list(`{table}`)"):
            grouped.setdefault(row[0], []).append(row)
        db_keys = set()
        for rows in grouped.values():
            rows.sort(key=lambda row: row[1])
            db_keys.add(
                (
                    rows[0][2],
                    tuple(row[3] for row in rows),
                    tuple(row[4] for row in rows),
                    rows[0][6],
                    rows[0][5],
                )
            )
        json_keys = {
            (
                fk["table"],
                tuple(fk["columns"]),
                tuple(fk["referencedColumns"]),
                fk["onDelete"],
                fk["onUpdate"],
            )
            for fk in entity.get("foreignKeys", [])
        }
        self.assertEqual(json_keys, db_keys)

    @staticmethod
    def table_sql(connection: sqlite3.Connection, table: str) -> str | None:
        row = connection.execute(
            "SELECT sql FROM sqlite_master WHERE type = 'table' AND name = ?", (table,)
        ).fetchone()
        return row[0] if row else None

    def test_main_matches_kouhi(self) -> None:
        self.check_bucket("main", "KouhiDatabase")

    def test_mitsuki_matches_mitsuki(self) -> None:
        self.check_bucket("mitsuki", "MitsukiDatabase")

    def test_vault_matches_vault(self) -> None:
        self.check_bucket("vault", "VaultDatabase")


if __name__ == "__main__":
    unittest.main()
