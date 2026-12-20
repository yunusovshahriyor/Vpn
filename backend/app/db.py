"""SQLite storage. One file, WAL mode, no ORM."""
import secrets
import sqlite3
import time
import uuid

from . import config

SCHEMA = """
CREATE TABLE IF NOT EXISTS users (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    device_id     TEXT NOT NULL UNIQUE,
    token_hash    TEXT NOT NULL UNIQUE,
    vless_id      TEXT NOT NULL UNIQUE,
    created_at    INTEGER NOT NULL,
    last_seen     INTEGER NOT NULL,
    premium_until INTEGER NOT NULL DEFAULT 0,
    banned        INTEGER NOT NULL DEFAULT 0,
    note          TEXT NOT NULL DEFAULT ''
);
CREATE TABLE IF NOT EXISTS nodes (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    name        TEXT NOT NULL,
    country     TEXT NOT NULL DEFAULT '',
    tier        TEXT NOT NULL CHECK (tier IN ('free', 'premium')),
    host        TEXT NOT NULL,
    port        INTEGER NOT NULL,
    sni         TEXT NOT NULL,
    pbk         TEXT NOT NULL,
    sid         TEXT NOT NULL,
    flow        TEXT NOT NULL DEFAULT 'xtls-rprx-vision',
    agent_url   TEXT NOT NULL,
    agent_token TEXT NOT NULL,
    agent_cert  TEXT NOT NULL,
    enabled     INTEGER NOT NULL DEFAULT 1,
    last_sync   INTEGER NOT NULL DEFAULT 0,
    last_error  TEXT NOT NULL DEFAULT '',
    user_count  INTEGER NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS relays (
    id       INTEGER PRIMARY KEY AUTOINCREMENT,
    node_id  INTEGER NOT NULL REFERENCES nodes(id) ON DELETE CASCADE,
    name     TEXT NOT NULL,
    host     TEXT NOT NULL,
    port     INTEGER NOT NULL,
    enabled  INTEGER NOT NULL DEFAULT 1
);
CREATE TABLE IF NOT EXISTS codes (
    code        TEXT PRIMARY KEY,
    days        INTEGER NOT NULL,
    created_at  INTEGER NOT NULL,
    note        TEXT NOT NULL DEFAULT '',
    redeemed_by INTEGER REFERENCES users(id),
    redeemed_at INTEGER
);
"""


def connect(path: str | None = None) -> sqlite3.Connection:
    con = sqlite3.connect(path or config.DB_PATH, timeout=10, isolation_level=None, check_same_thread=False)
    con.row_factory = sqlite3.Row
    con.execute("PRAGMA journal_mode=WAL")
    con.execute("PRAGMA foreign_keys=ON")
    return con


# Columns added after the first release: (table, column, definition).
MIGRATIONS = [
    ("nodes", "network", "TEXT NOT NULL DEFAULT 'tcp'"),     # tcp | xhttp
    ("nodes", "path", "TEXT NOT NULL DEFAULT ''"),           # xhttp path
    ("nodes", "fp", "TEXT NOT NULL DEFAULT 'chrome'"),       # TLS fingerprint the client imitates
    ("nodes", "direct", "INTEGER NOT NULL DEFAULT 1"),       # 0 = reachable only through its relays
]


def init(con: sqlite3.Connection) -> None:
    con.executescript(SCHEMA)
    for table, column, definition in MIGRATIONS:
        have = {r["name"] for r in con.execute(f"PRAGMA table_info({table})")}
        if column not in have:
            con.execute(f"ALTER TABLE {table} ADD COLUMN {column} {definition}")


def now() -> int:
    return int(time.time())


def new_token() -> str:
    return secrets.token_urlsafe(32)


def new_vless_id() -> str:
    return str(uuid.uuid4())


_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"  # no 0/O, 1/I


def new_code() -> str:
    raw = "".join(secrets.choice(_ALPHABET) for _ in range(12))
    return f"SIPAR-{raw[:4]}-{raw[4:8]}-{raw[8:]}"


def normalize_code(code: str) -> str:
    c = "".join(ch for ch in code.upper() if ch.isalnum())
    if c.startswith("SIPAR"):
        c = c[5:]
    return f"SIPAR-{c[:4]}-{c[4:8]}-{c[8:12]}" if len(c) == 12 else ""
