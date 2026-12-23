"""SQLite storage. One file, WAL mode, no ORM."""
import hashlib
import hmac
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
CREATE TABLE IF NOT EXISTS settings (
    key   TEXT PRIMARY KEY,
    value TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS admin_sessions (
    token_hash TEXT PRIMARY KEY,
    created_at INTEGER NOT NULL,
    expires_at INTEGER NOT NULL,
    ip         TEXT NOT NULL DEFAULT ''
);
CREATE TABLE IF NOT EXISTS payments (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id    INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    days       INTEGER NOT NULL,              -- negative = premium taken back
    amount     INTEGER NOT NULL DEFAULT 0,    -- in rubles, 0 = free / unknown
    note       TEXT NOT NULL DEFAULT '',
    source     TEXT NOT NULL DEFAULT 'admin', -- admin | code | cli
    created_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS payments_user ON payments(user_id);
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
    # End of the welcome trial. While premium_until still equals it, the premium is the
    # trial alone; any grant or code moves premium_until past it.
    ("users", "trial_until", "INTEGER NOT NULL DEFAULT 0"),
    ("users", "google_sub", "TEXT"),                         # optional Google account (its stable id)
    ("users", "email", "TEXT NOT NULL DEFAULT ''"),
    ("users", "ref_code", "TEXT"),                           # this user's invite code
    ("users", "referred_by", "INTEGER"),                     # who invited them (users.id)
    ("users", "referred_at", "INTEGER NOT NULL DEFAULT 0"),
]


def init(con: sqlite3.Connection) -> None:
    con.executescript(SCHEMA)
    for table, column, definition in MIGRATIONS:
        have = {r["name"] for r in con.execute(f"PRAGMA table_info({table})")}
        if column not in have:
            con.execute(f"ALTER TABLE {table} ADD COLUMN {column} {definition}")
    con.execute("CREATE UNIQUE INDEX IF NOT EXISTS users_google ON users(google_sub) WHERE google_sub IS NOT NULL")
    con.execute("CREATE UNIQUE INDEX IF NOT EXISTS users_ref_code ON users(ref_code) WHERE ref_code IS NOT NULL")
    con.execute("CREATE INDEX IF NOT EXISTS users_referred_by ON users(referred_by)")
    # Every phone that ever registered. A phone gets the welcome trial only once, even
    # after its account moved to another phone by Google sign-in.
    con.execute("CREATE TABLE IF NOT EXISTS seen_devices (device_id TEXT PRIMARY KEY, first_seen INTEGER NOT NULL)")
    con.execute("INSERT OR IGNORE INTO seen_devices SELECT device_id, created_at FROM users")
    # Messages to users from the admin panel; the app shows each once when it is opened.
    con.execute("""CREATE TABLE IF NOT EXISTS announcements (
        id          INTEGER PRIMARY KEY AUTOINCREMENT,
        title       TEXT NOT NULL,
        body        TEXT NOT NULL DEFAULT '',
        button_text TEXT NOT NULL DEFAULT '',
        button_url  TEXT NOT NULL DEFAULT '',
        audience    TEXT NOT NULL DEFAULT 'all',  -- all | free | premium
        created_at  INTEGER NOT NULL,
        expires_at  INTEGER NOT NULL,
        active      INTEGER NOT NULL DEFAULT 1,
        push        INTEGER NOT NULL DEFAULT 0    -- also as a phone notification
    )""")
    # Telegram Stars payments (bot.py): the charge id makes a payment count once and allows a refund.
    con.execute("""CREATE TABLE IF NOT EXISTS star_payments (
        charge_id   TEXT PRIMARY KEY,
        payment_id  INTEGER,
        user_id     INTEGER NOT NULL,
        tg_user_id  INTEGER NOT NULL,
        days        INTEGER NOT NULL,
        stars       INTEGER NOT NULL,
        created_at  INTEGER NOT NULL,
        refunded_at INTEGER
    )""")
    if "push" not in {r["name"] for r in con.execute("PRAGMA table_info(announcements)")}:
        con.execute("ALTER TABLE announcements ADD COLUMN push INTEGER NOT NULL DEFAULT 0")


def get_setting(con, key: str, default: str = "") -> str:
    row = con.execute("SELECT value FROM settings WHERE key = ?", (key,)).fetchone()
    return row["value"] if row else default


def set_setting(con, key: str, value: str) -> None:
    con.execute("INSERT INTO settings (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                (key, value))


def hash_password(password: str) -> str:
    salt = secrets.token_bytes(16)
    h = hashlib.scrypt(password.encode(), salt=salt, n=2 ** 14, r=8, p=1, dklen=32)
    return f"scrypt${salt.hex()}${h.hex()}"


def check_password(password: str, stored: str) -> bool:
    try:
        kind, salt, want = stored.split("$")
        if kind != "scrypt":
            return False
        got = hashlib.scrypt(password.encode(), salt=bytes.fromhex(salt), n=2 ** 14, r=8, p=1, dklen=32)
        return hmac.compare_digest(got.hex(), want)
    except ValueError:
        return False


def grant_premium(con, user_id: int, days: int, amount: int = 0, note: str = "", source: str = "admin") -> int:
    """Adds (or with negative days removes) premium time and logs it. Returns the new premium_until."""
    t = now()
    u = con.execute("SELECT premium_until FROM users WHERE id = ?", (user_id,)).fetchone()
    if u is None:
        raise KeyError(user_id)
    until = max(t, u["premium_until"]) + days * 86400
    if until <= t:
        until = 0
    con.execute("UPDATE users SET premium_until = ? WHERE id = ?", (until, user_id))
    con.execute("INSERT INTO payments (user_id, days, amount, note, source, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                (user_id, days, max(0, amount), note, source, t))
    return until


# Starting prices until the admin panel saves its own (saving an empty list turns plans off).
DEFAULT_PLANS = '[{"days": 30, "price": 99}, {"days": 90, "price": 249}, {"days": 365, "price": 799}]'


LINK_KEYS = ("buy_url", "support_url", "share_url")


def get_links(con) -> dict:
    """Links set in the admin panel; until one is saved there, the value from backend.env."""
    env = {"buy_url": config.BUY_URL, "support_url": config.SUPPORT_URL, "share_url": config.SHARE_URL}
    out = {}
    for k in LINK_KEYS:
        row = con.execute("SELECT value FROM settings WHERE key = ?", ("link_" + k,)).fetchone()
        out[k] = row["value"] if row else env[k]
    return out


def get_plans(con) -> list[dict]:
    """Premium plans set in the admin panel: [{"days", "price"}], shortest first. Empty = none."""
    import json
    try:
        raw = json.loads(get_setting(con, "plans", DEFAULT_PLANS))
        plans = [{"days": int(p["days"]), "price": int(p["price"]), "stars": int(p.get("stars") or 0)} for p in raw]
    except (ValueError, KeyError, TypeError):
        return []
    return sorted((p for p in plans if p["days"] > 0 and p["price"] >= 0), key=lambda p: p["days"])


def stars_for(plan: dict) -> int:
    """Price of a plan in Telegram Stars: set in the admin panel, else from the ruble price."""
    import math
    if plan.get("stars"):
        return int(plan["stars"])
    return max(1, math.ceil(plan["price"] / config.STAR_RUB))


def plans_for_app(plans: list[dict]) -> list[dict]:
    """Adds the price per 30 days and the saving against the shortest plan; marks the best deal."""
    if not plans:
        return []
    base = plans[0]["price"] / plans[0]["days"]
    out = []
    for p in plans:
        per_day = p["price"] / p["days"]
        discount = round(100 * (1 - per_day / base)) if base > 0 else 0
        out.append({**p, "stars": stars_for(p), "per_month": round(per_day * 30), "discount": max(0, discount), "best": False})
    top = max(out, key=lambda p: p["discount"])
    if top["discount"] > 0:
        top["best"] = True
    return out


def get_app_update(con) -> dict | None:
    """Latest app version set in the admin panel: {"code", "name", "url", "notes", "min_code"}."""
    import json
    try:
        u = json.loads(get_setting(con, "app_update", "null"))
    except ValueError:
        return None
    if not isinstance(u, dict) or not u.get("code") or not u.get("url"):
        return None
    return {"code": int(u["code"]), "name": str(u.get("name", "")), "url": str(u["url"]),
            "notes": str(u.get("notes", "")), "min_code": int(u.get("min_code") or 0)}


def announcements_for(con, premium: bool, t: int) -> list[dict]:
    """Running announcements this user should see, newest first (at most 3)."""
    rows = con.execute(
        "SELECT * FROM announcements WHERE active = 1 AND expires_at > ? AND audience IN ('all', ?)"
        " ORDER BY id DESC LIMIT 3", (t, "premium" if premium else "free")).fetchall()
    return [{"id": r["id"], "title": r["title"], "body": r["body"],
             "button_text": r["button_text"], "button_url": r["button_url"], "push": bool(r["push"])} for r in rows]


def add_bonus(con, user_id: int, days: int, note: str, source: str) -> int:
    """Free Premium days (invites). A user still on the welcome trial stays "trial" (the trial
    just gets longer), so the admin panel does not count them as a paying Premium user."""
    t = now()
    u = con.execute("SELECT premium_until, trial_until FROM users WHERE id = ?", (user_id,)).fetchone()
    until = grant_premium(con, user_id, days, 0, note, source)
    if is_trial(u, t):
        con.execute("UPDATE users SET trial_until = ? WHERE id = ?", (until, user_id))
    return until


def ensure_ref_code(con, user_id: int) -> str:
    row = con.execute("SELECT ref_code FROM users WHERE id = ?", (user_id,)).fetchone()
    if row["ref_code"]:
        return row["ref_code"]
    while True:
        code = "".join(secrets.choice(_ALPHABET) for _ in range(6))
        try:
            con.execute("UPDATE users SET ref_code = ? WHERE id = ?", (code, user_id))
            return code
        except sqlite3.IntegrityError:
            continue  # taken: 32^6 codes, so this is rare


def normalize_ref_code(code: str) -> str:
    c = "".join(ch for ch in code.upper() if ch.isalnum())
    return c if len(c) == 6 else ""


def is_trial(user, t: int) -> bool:
    return bool(user["trial_until"]) and user["premium_until"] == user["trial_until"] and user["premium_until"] > t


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
