-- Akun pemain. Offline: UUID dibuat dari nama (UUID.nameUUIDFromBytes di Kotlin/Rust).
-- Akun Microsoft menyimpan token OAuth; alur login perangkat dikerjakan di tahap berikutnya.
CREATE TABLE accounts (
    uuid TEXT PRIMARY KEY,
    username TEXT NOT NULL,
    kind TEXT NOT NULL DEFAULT 'offline',
    access_token TEXT NOT NULL DEFAULT '',
    refresh_token TEXT NOT NULL DEFAULT '',
    xuid TEXT NOT NULL DEFAULT '',
    created_at INTEGER NOT NULL DEFAULT (strftime('%s','now')),
    last_used INTEGER NOT NULL DEFAULT 0
);
