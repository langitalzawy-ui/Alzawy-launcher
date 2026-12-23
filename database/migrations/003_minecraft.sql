-- Versi Minecraft yang sudah dipasang (engine Rust) dan instance terisolasi.
CREATE TABLE minecraft_versions (
    id TEXT PRIMARY KEY,
    type TEXT NOT NULL,
    main_class TEXT NOT NULL,
    asset_index TEXT NOT NULL,
    java_major INTEGER NOT NULL,
    client_sha1 TEXT NOT NULL DEFAULT '',
    installed_at INTEGER NOT NULL DEFAULT (strftime('%s','now'))
);

CREATE TABLE instances (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    mc_version TEXT NOT NULL REFERENCES minecraft_versions(id),
    loader TEXT NOT NULL DEFAULT 'vanilla',
    loader_version TEXT NOT NULL DEFAULT '',
    java_runtime TEXT NOT NULL DEFAULT 'auto',
    created_at INTEGER NOT NULL DEFAULT (strftime('%s','now'))
);
