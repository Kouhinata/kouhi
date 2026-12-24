-- Mitsuki data schema · version 1
-- Separate encrypted database for the private space (FR-041): its own
-- library, history, downloads, sources, plugins and settings.
-- Content tables stay identical to the main schema; there is no reference
-- to the main database and no path from the main database to this one.

CREATE TABLE setting (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
);

CREATE TABLE status (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL UNIQUE COLLATE NOCASE,
    sort_order INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE tag (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL UNIQUE COLLATE NOCASE
);

CREATE TABLE library_group (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL,
    parent_id INTEGER REFERENCES library_group (id) ON DELETE SET NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    created_at INTEGER NOT NULL
);

CREATE TABLE plugin_repo (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    url TEXT NOT NULL UNIQUE,
    name TEXT,
    added_at INTEGER NOT NULL,
    last_checked_at INTEGER
);

CREATE TABLE plugin (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    repo_id INTEGER REFERENCES plugin_repo (id) ON DELETE SET NULL,
    type TEXT NOT NULL CHECK (type IN ('lnreader', 'mihon', 'anime', 'cloudstream')),
    identifier TEXT NOT NULL,
    name TEXT NOT NULL,
    version TEXT,
    language TEXT,
    signature TEXT,
    enabled INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0, 1)),
    installed_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    UNIQUE (type, identifier)
);

CREATE TABLE source (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    plugin_id INTEGER REFERENCES plugin (id) ON DELETE CASCADE,
    type TEXT NOT NULL CHECK (type IN ('local', 'plugin', 'site', 'feed', 'opds')),
    name TEXT NOT NULL,
    language TEXT,
    url TEXT,
    version TEXT,
    enabled INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0, 1)),
    health TEXT NOT NULL DEFAULT 'working' CHECK (health IN ('working', 'failing')),
    last_error TEXT,
    last_checked_at INTEGER,
    added_at INTEGER NOT NULL
);

CREATE TABLE item (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    title TEXT NOT NULL,
    author TEXT,
    other_titles TEXT,
    type TEXT NOT NULL CHECK (type IN ('book', 'comic', 'video')),
    format TEXT,
    source_id INTEGER REFERENCES source (id) ON DELETE SET NULL,
    location TEXT,
    cover_path TEXT,
    size_bytes INTEGER CHECK (size_bytes IS NULL OR size_bytes >= 0),
    synopsis TEXT,
    status_id INTEGER REFERENCES status (id) ON DELETE SET NULL,
    added_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE TABLE item_group (
    item_id INTEGER NOT NULL REFERENCES item (id) ON DELETE CASCADE,
    group_id INTEGER NOT NULL REFERENCES library_group (id) ON DELETE CASCADE,
    PRIMARY KEY (item_id, group_id)
);

CREATE TABLE item_tag (
    item_id INTEGER NOT NULL REFERENCES item (id) ON DELETE CASCADE,
    tag_id INTEGER NOT NULL REFERENCES tag (id) ON DELETE CASCADE,
    PRIMARY KEY (item_id, tag_id)
);

CREATE TABLE chapter (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    item_id INTEGER NOT NULL REFERENCES item (id) ON DELETE CASCADE,
    position INTEGER NOT NULL,
    title TEXT,
    url TEXT,
    UNIQUE (item_id, position)
);

CREATE TABLE progress (
    item_id INTEGER PRIMARY KEY REFERENCES item (id) ON DELETE CASCADE,
    chapter_id INTEGER REFERENCES chapter (id) ON DELETE SET NULL,
    position TEXT,
    percent REAL CHECK (percent IS NULL OR (percent >= 0.0 AND percent <= 1.0)),
    updated_at INTEGER NOT NULL
);

CREATE TABLE bookmark (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    item_id INTEGER NOT NULL REFERENCES item (id) ON DELETE CASCADE,
    chapter_id INTEGER REFERENCES chapter (id) ON DELETE SET NULL,
    position TEXT NOT NULL,
    label TEXT,
    created_at INTEGER NOT NULL
);

CREATE TABLE highlight (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    item_id INTEGER NOT NULL REFERENCES item (id) ON DELETE CASCADE,
    chapter_id INTEGER REFERENCES chapter (id) ON DELETE SET NULL,
    position TEXT NOT NULL,
    text TEXT NOT NULL,
    note TEXT,
    created_at INTEGER NOT NULL
);

CREATE TABLE download (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    item_id INTEGER NOT NULL REFERENCES item (id) ON DELETE CASCADE,
    chapter_id INTEGER REFERENCES chapter (id) ON DELETE SET NULL,
    source_url TEXT,
    local_path TEXT,
    status TEXT NOT NULL DEFAULT 'queued'
        CHECK (status IN ('queued', 'running', 'done', 'failed', 'cancelled')),
    bytes_done INTEGER NOT NULL DEFAULT 0 CHECK (bytes_done >= 0),
    bytes_total INTEGER CHECK (bytes_total IS NULL OR bytes_total >= 0),
    failure_reason TEXT,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE TABLE item_setting (
    item_id INTEGER NOT NULL REFERENCES item (id) ON DELETE CASCADE,
    key TEXT NOT NULL,
    value TEXT NOT NULL,
    PRIMARY KEY (item_id, key)
);

CREATE INDEX item_title_idx ON item (title COLLATE NOCASE);
CREATE INDEX item_source_idx ON item (source_id);
CREATE INDEX item_status_idx ON item (status_id);
CREATE INDEX item_added_idx ON item (added_at);
CREATE INDEX item_group_group_idx ON item_group (group_id);
CREATE INDEX item_tag_tag_idx ON item_tag (tag_id);
CREATE INDEX library_group_parent_idx ON library_group (parent_id);
CREATE INDEX source_plugin_idx ON source (plugin_id);
CREATE INDEX plugin_repo_idx ON plugin (repo_id);
CREATE INDEX progress_updated_idx ON progress (updated_at);
CREATE INDEX bookmark_item_idx ON bookmark (item_id, created_at);
CREATE INDEX highlight_item_idx ON highlight (item_id, position);
CREATE INDEX download_item_idx ON download (item_id);
CREATE INDEX download_status_idx ON download (status, created_at);
