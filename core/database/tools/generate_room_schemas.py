#!/usr/bin/env python3
"""Write the Room schema JSON files for core/database.

The checked-in JSON mirrors what Room 3's compiler would export for the entity classes:
same fields, indices, foreign keys, createSql text and identity hashes. Run from anywhere:

    python3 core/database/tools/generate_room_schemas.py
"""

from __future__ import annotations

import hashlib
import json
from dataclasses import dataclass, field
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SCHEMAS = ROOT / "schemas"
PACKAGE = "io.github.kouhinata.kouhi.core.database"
PLACEHOLDER = "${TABLE_NAME}"
SEPARATOR = "?:?"

ROOM_MASTER_CREATE = (
    "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)"
)


def md5_hex(text: str) -> str:
    return hashlib.md5(text.encode("utf-8")).hexdigest()


def kotlin_list(values: list[str]) -> str:
    return "[" + ", ".join(values) + "]"


@dataclass
class FieldModel:
    prop: str
    column: str
    affinity: str
    not_null: bool
    default: str | None = None
    collate: str | None = None


@dataclass
class IndexModel:
    name: str
    columns: list[str]
    unique: bool = False


@dataclass
class ForeignKeyModel:
    parent: str
    parent_columns: list[str]
    child_columns: list[str]
    on_delete: str
    on_update: str = "NO ACTION"
    deferred: bool = False


@dataclass
class EntityModel:
    name: str
    table: str
    fields: list[FieldModel]
    primary_key: list[str]
    auto_generate: bool = False
    indices: list[IndexModel] = field(default_factory=list)
    foreign_keys: list[ForeignKeyModel] = field(default_factory=list)

    def field_by_column(self, column: str) -> FieldModel:
        for item in self.fields:
            if item.column == column:
                return item
        raise KeyError(column)

    def field_id_key(self, item: FieldModel) -> str:
        key = f"{item.column}-{item.affinity}-{str(item.not_null).lower()}"
        if item.default is not None:
            key += f"-defaultValue={item.default}"
        return key

    def primary_key_id_key(self) -> str:
        return f"{str(self.auto_generate).lower()}-{kotlin_list(self.primary_key)}"

    def index_id_key(self, index: IndexModel) -> str:
        return f"{str(index.unique).lower()}-{index.name}-{','.join(index.columns)}"

    def foreign_key_id_key(self, fk: ForeignKeyModel) -> str:
        return (
            f"{fk.parent}-{','.join(fk.parent_columns)}-{','.join(fk.child_columns)}"
            f"-{fk.on_delete}-{fk.on_update}-{str(fk.deferred).lower()}"
        )

    def entity_id_key(self) -> str:
        parts = [self.table, self.primary_key_id_key()]
        parts += sorted(
            (self.field_id_key(item) for item in self.fields),
            key=lambda value: value.lower(),
        )
        parts += sorted(
            (self.index_id_key(index) for index in self.indices),
            key=lambda value: value.lower(),
        )
        parts += sorted(
            (self.foreign_key_id_key(fk) for fk in self.foreign_keys),
            key=lambda value: value.lower(),
        )
        return md5_hex("".join(part + SEPARATOR for part in parts))

    def field_definition(self, item: FieldModel) -> str:
        spec = ""
        if self.auto_generate and item.column in self.primary_key:
            spec += " PRIMARY KEY AUTOINCREMENT"
        if item.not_null:
            spec += " NOT NULL"
        if item.collate is not None:
            spec += f" COLLATE {item.collate}"
        if item.default is not None:
            spec += f" DEFAULT {item.default}"
        return f"`{item.column}` {item.affinity}{spec}"

    def foreign_key_definition(self, fk: ForeignKeyModel) -> str:
        child = ", ".join(f"`{name}`" for name in fk.child_columns)
        parent = ", ".join(f"`{name}`" for name in fk.parent_columns)
        deferred = "DEFERRABLE INITIALLY DEFERRED" if fk.deferred else ""
        return (
            f"FOREIGN KEY({child}) REFERENCES `{fk.parent}`({parent})"
            f" ON UPDATE {fk.on_update} ON DELETE {fk.on_delete} {deferred}"
        )

    def create_sql(self) -> str:
        definitions = [self.field_definition(item) for item in self.fields]
        if self.primary_key and not self.auto_generate:
            keys = ", ".join(f"`{name}`" for name in self.primary_key)
            definitions.append(f"PRIMARY KEY({keys})")
        definitions += [
            self.foreign_key_definition(fk) for fk in self.foreign_keys
        ]
        return (
            f"CREATE TABLE IF NOT EXISTS `{PLACEHOLDER}` ("
            + ", ".join(definitions)
            + ")"
        )

    def index_create_sql(self, index: IndexModel) -> str:
        kind = "UNIQUE INDEX" if index.unique else "INDEX"
        columns = ", ".join(f"`{name}`" for name in index.columns)
        return (
            f"CREATE {kind} IF NOT EXISTS `{index.name}`"
            f" ON `{PLACEHOLDER}` ({columns})"
        )

    def to_bundle(self) -> dict:
        bundle: dict = {
            "tableName": self.table,
            "createSql": self.create_sql(),
            "fields": [],
            "primaryKey": {
                "autoGenerate": self.auto_generate,
                "columnNames": self.primary_key,
            },
        }
        for item in self.fields:
            field_bundle: dict = {
                "fieldPath": item.prop,
                "columnName": item.column,
                "affinity": item.affinity,
            }
            if item.not_null:
                field_bundle["notNull"] = True
            if item.default is not None:
                field_bundle["defaultValue"] = item.default
            bundle["fields"].append(field_bundle)
        if self.indices:
            bundle["indices"] = [
                {
                    "name": index.name,
                    "unique": index.unique,
                    "columnNames": index.columns,
                    "orders": [],
                    "createSql": self.index_create_sql(index),
                }
                for index in self.indices
            ]
        if self.foreign_keys:
            bundle["foreignKeys"] = [
                {
                    "table": fk.parent,
                    "onDelete": fk.on_delete,
                    "onUpdate": fk.on_update,
                    "columns": fk.child_columns,
                    "referencedColumns": fk.parent_columns,
                }
                for fk in self.foreign_keys
            ]
        return bundle


def fk(parent: str, column: str, on_delete: str, parent_column: str = "id") -> ForeignKeyModel:
    return ForeignKeyModel(
        parent=parent,
        parent_columns=[parent_column],
        child_columns=[column],
        on_delete=on_delete,
    )


def index(table_prefix: str, suffix: str, *columns: str) -> IndexModel:
    return IndexModel(name=f"{table_prefix}_{suffix}_idx", columns=list(columns))


SETTING = EntityModel(
    "SettingEntity",
    "setting",
    [
        FieldModel("key", "key", "TEXT", True),
        FieldModel("value", "value", "TEXT", True),
    ],
    ["key"],
)

STATUS = EntityModel(
    "StatusEntity",
    "status",
    [
        FieldModel("id", "id", "INTEGER", True),
        FieldModel("name", "name", "TEXT", True, collate="NOCASE"),
        FieldModel("sortOrder", "sort_order", "INTEGER", True, default="0"),
    ],
    ["id"],
    auto_generate=True,
)

TAG = EntityModel(
    "TagEntity",
    "tag",
    [
        FieldModel("id", "id", "INTEGER", True),
        FieldModel("name", "name", "TEXT", True, collate="NOCASE"),
    ],
    ["id"],
    auto_generate=True,
)

LIBRARY_GROUP = EntityModel(
    "LibraryGroupEntity",
    "library_group",
    [
        FieldModel("id", "id", "INTEGER", True),
        FieldModel("name", "name", "TEXT", True),
        FieldModel("parentId", "parent_id", "INTEGER", False),
        FieldModel("sortOrder", "sort_order", "INTEGER", True, default="0"),
        FieldModel("createdAt", "created_at", "INTEGER", True),
    ],
    ["id"],
    auto_generate=True,
    indices=[IndexModel("library_group_parent_idx", ["parent_id"])],
    foreign_keys=[fk("library_group", "parent_id", "SET NULL")],
)

PLUGIN_REPO = EntityModel(
    "PluginRepoEntity",
    "plugin_repo",
    [
        FieldModel("id", "id", "INTEGER", True),
        FieldModel("url", "url", "TEXT", True),
        FieldModel("name", "name", "TEXT", False),
        FieldModel("addedAt", "added_at", "INTEGER", True),
        FieldModel("lastCheckedAt", "last_checked_at", "INTEGER", False),
    ],
    ["id"],
    auto_generate=True,
)

PLUGIN = EntityModel(
    "PluginEntity",
    "plugin",
    [
        FieldModel("id", "id", "INTEGER", True),
        FieldModel("repoId", "repo_id", "INTEGER", False),
        FieldModel("type", "type", "TEXT", True),
        FieldModel("identifier", "identifier", "TEXT", True),
        FieldModel("name", "name", "TEXT", True),
        FieldModel("version", "version", "TEXT", False),
        FieldModel("language", "language", "TEXT", False),
        FieldModel("signature", "signature", "TEXT", False),
        FieldModel("enabled", "enabled", "INTEGER", True, default="1"),
        FieldModel("installedAt", "installed_at", "INTEGER", True),
        FieldModel("updatedAt", "updated_at", "INTEGER", True),
    ],
    ["id"],
    auto_generate=True,
    indices=[IndexModel("plugin_repo_idx", ["repo_id"])],
    foreign_keys=[fk("plugin_repo", "repo_id", "SET NULL")],
)

SOURCE = EntityModel(
    "SourceEntity",
    "source",
    [
        FieldModel("id", "id", "INTEGER", True),
        FieldModel("pluginId", "plugin_id", "INTEGER", False),
        FieldModel("type", "type", "TEXT", True),
        FieldModel("name", "name", "TEXT", True),
        FieldModel("language", "language", "TEXT", False),
        FieldModel("url", "url", "TEXT", False),
        FieldModel("version", "version", "TEXT", False),
        FieldModel("enabled", "enabled", "INTEGER", True, default="1"),
        FieldModel("health", "health", "TEXT", True, default="'working'"),
        FieldModel("lastError", "last_error", "TEXT", False),
        FieldModel("lastCheckedAt", "last_checked_at", "INTEGER", False),
        FieldModel("addedAt", "added_at", "INTEGER", True),
    ],
    ["id"],
    auto_generate=True,
    indices=[IndexModel("source_plugin_idx", ["plugin_id"])],
    foreign_keys=[fk("plugin", "plugin_id", "CASCADE")],
)

ITEM = EntityModel(
    "ItemEntity",
    "item",
    [
        FieldModel("id", "id", "INTEGER", True),
        FieldModel("title", "title", "TEXT", True),
        FieldModel("author", "author", "TEXT", False),
        FieldModel("otherTitles", "other_titles", "TEXT", False),
        FieldModel("type", "type", "TEXT", True),
        FieldModel("format", "format", "TEXT", False),
        FieldModel("sourceId", "source_id", "INTEGER", False),
        FieldModel("location", "location", "TEXT", False),
        FieldModel("coverPath", "cover_path", "TEXT", False),
        FieldModel("sizeBytes", "size_bytes", "INTEGER", False),
        FieldModel("synopsis", "synopsis", "TEXT", False),
        FieldModel("statusId", "status_id", "INTEGER", False),
        FieldModel("addedAt", "added_at", "INTEGER", True),
        FieldModel("updatedAt", "updated_at", "INTEGER", True),
    ],
    ["id"],
    auto_generate=True,
    indices=[
        IndexModel("item_title_idx", ["title"]),
        IndexModel("item_source_idx", ["source_id"]),
        IndexModel("item_status_idx", ["status_id"]),
        IndexModel("item_added_idx", ["added_at"]),
    ],
    foreign_keys=[
        fk("source", "source_id", "SET NULL"),
        fk("status", "status_id", "SET NULL"),
    ],
)

ITEM_GROUP = EntityModel(
    "ItemGroupEntity",
    "item_group",
    [
        FieldModel("itemId", "item_id", "INTEGER", True),
        FieldModel("groupId", "group_id", "INTEGER", True),
    ],
    ["item_id", "group_id"],
    indices=[IndexModel("item_group_group_idx", ["group_id"])],
    foreign_keys=[
        fk("item", "item_id", "CASCADE"),
        fk("library_group", "group_id", "CASCADE"),
    ],
)

ITEM_TAG = EntityModel(
    "ItemTagEntity",
    "item_tag",
    [
        FieldModel("itemId", "item_id", "INTEGER", True),
        FieldModel("tagId", "tag_id", "INTEGER", True),
    ],
    ["item_id", "tag_id"],
    indices=[IndexModel("item_tag_tag_idx", ["tag_id"])],
    foreign_keys=[
        fk("item", "item_id", "CASCADE"),
        fk("tag", "tag_id", "CASCADE"),
    ],
)

CHAPTER = EntityModel(
    "ChapterEntity",
    "chapter",
    [
        FieldModel("id", "id", "INTEGER", True),
        FieldModel("itemId", "item_id", "INTEGER", True),
        FieldModel("position", "position", "INTEGER", True),
        FieldModel("title", "title", "TEXT", False),
        FieldModel("url", "url", "TEXT", False),
    ],
    ["id"],
    auto_generate=True,
    foreign_keys=[fk("item", "item_id", "CASCADE")],
)

PROGRESS = EntityModel(
    "ProgressEntity",
    "progress",
    [
        FieldModel("itemId", "item_id", "INTEGER", True),
        FieldModel("chapterId", "chapter_id", "INTEGER", False),
        FieldModel("position", "position", "TEXT", False),
        FieldModel("percent", "percent", "REAL", False),
        FieldModel("updatedAt", "updated_at", "INTEGER", True),
    ],
    ["item_id"],
    indices=[IndexModel("progress_updated_idx", ["updated_at"])],
    foreign_keys=[
        fk("item", "item_id", "CASCADE"),
        fk("chapter", "chapter_id", "SET NULL"),
    ],
)

BOOKMARK = EntityModel(
    "BookmarkEntity",
    "bookmark",
    [
        FieldModel("id", "id", "INTEGER", True),
        FieldModel("itemId", "item_id", "INTEGER", True),
        FieldModel("chapterId", "chapter_id", "INTEGER", False),
        FieldModel("position", "position", "TEXT", True),
        FieldModel("label", "label", "TEXT", False),
        FieldModel("createdAt", "created_at", "INTEGER", True),
    ],
    ["id"],
    auto_generate=True,
    indices=[IndexModel("bookmark_item_idx", ["item_id", "created_at"])],
    foreign_keys=[
        fk("item", "item_id", "CASCADE"),
        fk("chapter", "chapter_id", "SET NULL"),
    ],
)

HIGHLIGHT = EntityModel(
    "HighlightEntity",
    "highlight",
    [
        FieldModel("id", "id", "INTEGER", True),
        FieldModel("itemId", "item_id", "INTEGER", True),
        FieldModel("chapterId", "chapter_id", "INTEGER", False),
        FieldModel("position", "position", "TEXT", True),
        FieldModel("text", "text", "TEXT", True),
        FieldModel("note", "note", "TEXT", False),
        FieldModel("createdAt", "created_at", "INTEGER", True),
    ],
    ["id"],
    auto_generate=True,
    indices=[IndexModel("highlight_item_idx", ["item_id", "position"])],
    foreign_keys=[
        fk("item", "item_id", "CASCADE"),
        fk("chapter", "chapter_id", "SET NULL"),
    ],
)

DOWNLOAD = EntityModel(
    "DownloadEntity",
    "download",
    [
        FieldModel("id", "id", "INTEGER", True),
        FieldModel("itemId", "item_id", "INTEGER", True),
        FieldModel("chapterId", "chapter_id", "INTEGER", False),
        FieldModel("sourceUrl", "source_url", "TEXT", False),
        FieldModel("localPath", "local_path", "TEXT", False),
        FieldModel("status", "status", "TEXT", True, default="'queued'"),
        FieldModel("bytesDone", "bytes_done", "INTEGER", True, default="0"),
        FieldModel("bytesTotal", "bytes_total", "INTEGER", False),
        FieldModel("failureReason", "failure_reason", "TEXT", False),
        FieldModel("createdAt", "created_at", "INTEGER", True),
        FieldModel("updatedAt", "updated_at", "INTEGER", True),
    ],
    ["id"],
    auto_generate=True,
    indices=[
        IndexModel("download_item_idx", ["item_id"]),
        IndexModel("download_status_idx", ["status", "created_at"]),
    ],
    foreign_keys=[
        fk("item", "item_id", "CASCADE"),
        fk("chapter", "chapter_id", "SET NULL"),
    ],
)

ITEM_SETTING = EntityModel(
    "ItemSettingEntity",
    "item_setting",
    [
        FieldModel("itemId", "item_id", "INTEGER", True),
        FieldModel("key", "key", "TEXT", True),
        FieldModel("value", "value", "TEXT", True),
    ],
    ["item_id", "key"],
    foreign_keys=[fk("item", "item_id", "CASCADE")],
)

CONTENT_ENTITIES = [
    SETTING,
    STATUS,
    TAG,
    LIBRARY_GROUP,
    PLUGIN_REPO,
    PLUGIN,
    SOURCE,
    ITEM,
    ITEM_GROUP,
    ITEM_TAG,
    CHAPTER,
    PROGRESS,
    BOOKMARK,
    HIGHLIGHT,
    DOWNLOAD,
    ITEM_SETTING,
]

VAULT_STATE = EntityModel(
    "VaultStateEntity",
    "vault_state",
    [
        FieldModel("id", "id", "INTEGER", True),
        FieldModel("kdf", "kdf", "TEXT", True),
        FieldModel("pinSalt", "pin_salt", "BLOB", True),
        FieldModel("pinHash", "pin_hash", "BLOB", True),
        FieldModel("pinKdfParams", "pin_kdf_params", "TEXT", True),
        FieldModel("pinWrappedKey", "pin_wrapped_key", "BLOB", True),
        FieldModel("pinWrapNonce", "pin_wrap_nonce", "BLOB", True),
        FieldModel("recoverySalt", "recovery_salt", "BLOB", True),
        FieldModel("recoveryHash", "recovery_hash", "BLOB", True),
        FieldModel("recoveryKdfParams", "recovery_kdf_params", "TEXT", True),
        FieldModel("recoveryWrappedKey", "recovery_wrapped_key", "BLOB", True),
        FieldModel("recoveryWrapNonce", "recovery_wrap_nonce", "BLOB", True),
        FieldModel("failedAttempts", "failed_attempts", "INTEGER", True, default="0"),
        FieldModel("lockUntil", "lock_until", "INTEGER", False),
        FieldModel("createdAt", "created_at", "INTEGER", True),
        FieldModel("updatedAt", "updated_at", "INTEGER", True),
    ],
    ["id"],
)

DATABASES = [
    ("KouhiDatabase", 1, CONTENT_ENTITIES),
    ("MitsukiDatabase", 1, CONTENT_ENTITIES),
    ("VaultDatabase", 1, [VAULT_STATE]),
]


def database_identity_hash(entities: list[EntityModel]) -> str:
    keys = sorted((entity.entity_id_key() for entity in entities), key=lambda value: value.lower())
    return md5_hex("".join(key + SEPARATOR for key in keys))


def schema_bundle(name: str, version: int, entities: list[EntityModel]) -> dict:
    identity_hash = database_identity_hash(entities)
    return {
        "formatVersion": 1,
        "database": {
            "version": version,
            "identityHash": identity_hash,
            "entities": [entity.to_bundle() for entity in entities],
            "setupQueries": [
                ROOM_MASTER_CREATE,
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) "
                f"VALUES(42, '{identity_hash}')",
            ],
        },
    }


def main() -> None:
    for name, version, entities in DATABASES:
        folder = SCHEMAS / f"{PACKAGE}.{name}"
        folder.mkdir(parents=True, exist_ok=True)
        path = folder / f"{version}.json"
        path.write_text(
            json.dumps(schema_bundle(name, version, entities), indent=2, ensure_ascii=False)
            + "\n",
            encoding="utf-8",
        )
        print(path.relative_to(ROOT), database_identity_hash(entities))


if __name__ == "__main__":
    main()
