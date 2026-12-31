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

-- mc_version TANPA foreign key: versi bisa dicatat di tabel ini setelah terpasang,
-- sementara penanda pemasangan yang dipakai launcher adalah berkas versions/<id>/.installed.
CREATE TABLE instances (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    mc_version TEXT NOT NULL,
    loader TEXT NOT NULL DEFAULT 'vanilla',
    loader_version TEXT NOT NULL DEFAULT '',
    java_runtime TEXT NOT NULL DEFAULT 'auto',
    last_played INTEGER NOT NULL DEFAULT 0,
    created_at INTEGER NOT NULL DEFAULT (strftime('%s','now'))
);
