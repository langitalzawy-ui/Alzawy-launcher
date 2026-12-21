CREATE TABLE java_runtimes (
    id INTEGER PRIMARY KEY,
    version TEXT NOT NULL,
    architecture TEXT NOT NULL,
    runtime_path TEXT NOT NULL UNIQUE,
    provider TEXT NOT NULL,
    source_url TEXT NOT NULL DEFAULT '',
    checksum TEXT NOT NULL DEFAULT '',
    license TEXT NOT NULL DEFAULT '',
    validation_status TEXT NOT NULL,
    created_at INTEGER NOT NULL DEFAULT (strftime('%s','now'))
);
