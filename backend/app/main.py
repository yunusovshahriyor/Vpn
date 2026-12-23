"""Sipar VPN backend API."""
import asyncio
import hashlib
import logging
import time
from collections import defaultdict, deque
from contextlib import asynccontextmanager

from fastapi import Depends, FastAPI, Header, HTTPException, Request
from pydantic import BaseModel, Field

from . import admin, config, db, google_auth, privacy
from .bot import Bot
from .links import flag, server_name, vless_link
from .sync import Syncer

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")


def hash_token(token: str) -> str:
    return hashlib.sha256(token.encode()).hexdigest()


class RateLimiter:
    """Sliding-window counter kept in memory (single process)."""

    def __init__(self, limit: int, window: int = 3600):
        self.limit, self.window = limit, window
        self.hits: dict[str, deque] = defaultdict(deque)

    def allow(self, key: str) -> bool:
        t = time.time()
        q = self.hits[key]
        while q and q[0] < t - self.window:
            q.popleft()
        if len(q) >= self.limit:
            return False
        q.append(t)
        return True


def create_app(db_path: str | None = None, syncer: Syncer | None = None, run_sync: bool = True,
               bot: Bot | None = None) -> FastAPI:
    syncer = syncer or Syncer(db_path)
    if bot is None and config.BOT_TOKEN:
        bot = Bot(config.BOT_TOKEN, db_path, on_paid=syncer.kick)
    register_limit = RateLimiter(config.REGISTER_PER_HOUR)
    redeem_limit = RateLimiter(config.REDEEM_PER_HOUR)

    con0 = db.connect(db_path)
    db.init(con0)
    con0.close()

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        tasks = [asyncio.create_task(syncer.run())] if run_sync else []
        if bot is not None and run_sync:
            tasks.append(asyncio.create_task(bot.run()))
        yield
        for task in tasks:
            task.cancel()

    app = FastAPI(title="Sipar VPN", lifespan=lifespan, docs_url=None, redoc_url=None)
    app.state.syncer = syncer
    app.state.bot = bot

    def get_db():
        con = db.connect(db_path)
        try:
            yield con
        finally:
            con.close()

    def current_user(authorization: str = Header(default=""), con=Depends(get_db)):
        token = authorization.removeprefix("Bearer ").strip()
        if not token:
            raise HTTPException(401, "missing token")
        user = con.execute("SELECT * FROM users WHERE token_hash = ?", (hash_token(token),)).fetchone()
        if user is None:
            raise HTTPException(401, "invalid token")
        if user["banned"]:
            raise HTTPException(403, "banned")
        return user

    def account(con, user) -> dict:
        t = db.now()
        if t - user["last_seen"] > 300:
            con.execute("UPDATE users SET last_seen = ? WHERE id = ?", (t, user["id"]))
            if t - user["last_seen"] > config.INACTIVE_DAYS * 86400 - 86400:
                syncer.kick()  # was (nearly) dropped from free nodes: re-add now
        premium = user["premium_until"] > t
        servers = []
        relays: dict[int, list] = defaultdict(list)
        for r in con.execute("SELECT * FROM relays WHERE enabled = 1 ORDER BY id"):
            relays[r["node_id"]].append(r)
        for n in con.execute("SELECT * FROM nodes WHERE enabled = 1 ORDER BY tier DESC, name").fetchall():
            allowed = n["tier"] == "free" or premium
            # Relayed routes first: from Russia they survive DPI better than the direct one.
            routes = [(f"{n['id']}-r{r['id']}", r) for r in relays[n["id"]]]
            if n["direct"]:
                routes.append((str(n["id"]), None))
            for sid, via in routes:
                servers.append({
                    "id": sid,
                    "name": server_name(n, via),
                    "country": n["country"],
                    "flag": flag(n["country"]),
                    "tier": n["tier"],
                    "network": n["network"],
                    "relay": via is not None,
                    "locked": not allowed,
                    "link": vless_link(n, user["vless_id"], via) if allowed else None,
                })
        return {
            "user_id": user["id"],
            "plan": "premium" if premium else "free",
            "premium_until": user["premium_until"] if premium else 0,
            "trial": db.is_trial(user, t),
            "email": user["email"] or "",
            "google_enabled": bool(google_auth.client_ids()),
            "servers": servers,
            "referral": referral(con, user, t),
            "plans": db.plans_for_app(db.get_plans(con)),
            "update": db.get_app_update(con),
            "announcements": db.announcements_for(con, premium, t),
            "currency": "₽",
            **links_for(con, user),
        }

    def links_for(con, user) -> dict:
        links = {k: v for k, v in db.get_links(con).items() if k != "share_url"}
        # With the Stars bot running, "Buy" opens it for this account; the app adds "_d<days>".
        name = db.get_setting(con, "bot_username") if bot is not None else ""
        if name:
            links["buy_url"] = f"https://t.me/{name}?start=u{user['id']}"
        links["buy_bot"] = bool(name)
        return links

    def referral(con, user, t: int) -> dict | None:
        if config.REFERRAL_DAYS <= 0:
            return None
        invited = con.execute("SELECT COUNT(*) FROM users WHERE referred_by = ?", (user["id"],)).fetchone()[0]
        return {
            "code": db.ensure_ref_code(con, user["id"]),
            "invited": invited,
            "days": config.REFERRAL_DAYS,
            "can_enter": ref_eligible(con, user, t) is None,
            "share_url": db.get_links(con)["share_url"],
        }

    def ref_eligible(con, user, t: int) -> str | None:
        """Why this user may not enter a friend's code, or None. Only a new phone, soon after
        install, once: otherwise old users would just swap codes with each other."""
        if user["referred_by"] is not None:
            return "ref_used"
        if t - user["created_at"] > config.REFERRAL_WINDOW_DAYS * 86400:
            return "ref_too_late"
        seen = con.execute("SELECT first_seen FROM seen_devices WHERE device_id = ?", (user["device_id"],)).fetchone()
        if seen is not None and seen["first_seen"] < user["created_at"]:
            return "ref_old_phone"  # this phone had an account before
        return None

    def apply_referral(con, user, code: str) -> dict:
        t = db.now()
        con.execute("BEGIN IMMEDIATE")
        try:
            fresh = con.execute("SELECT * FROM users WHERE id = ?", (user["id"],)).fetchone()
            why = ref_eligible(con, fresh, t)
            if why:
                raise HTTPException(409, why)
            inviter = con.execute("SELECT * FROM users WHERE ref_code = ?", (code,)).fetchone()
            if inviter is None:
                raise HTTPException(404, "ref_not_found")
            if inviter["id"] == fresh["id"]:
                raise HTTPException(409, "ref_own")
            days = config.REFERRAL_DAYS
            con.execute("UPDATE users SET referred_by = ?, referred_at = ? WHERE id = ?", (inviter["id"], t, fresh["id"]))
            db.add_bonus(con, fresh["id"], days, f"invited by #{inviter['id']}", "referral")
            rewarded = con.execute("SELECT COUNT(*) FROM payments WHERE user_id = ? AND source = 'referral'"
                                   " AND note LIKE 'invited #%'", (inviter["id"],)).fetchone()[0]
            if not inviter["banned"] and rewarded < config.REFERRAL_MAX:
                db.add_bonus(con, inviter["id"], days, f"invited #{fresh['id']}", "referral")
            con.execute("COMMIT")
        except BaseException:
            con.execute("ROLLBACK")
            raise
        syncer.kick()
        out = account(con, con.execute("SELECT * FROM users WHERE id = ?", (user["id"],)).fetchone())
        out["redeemed"] = {"kind": "referral", "days": days}
        return out

    class RegisterIn(BaseModel):
        device_id: str = Field(min_length=8, max_length=128)

    class GoogleIn(BaseModel):
        id_token: str = Field(min_length=20, max_length=4096)

    class RedeemIn(BaseModel):
        code: str = Field(min_length=4, max_length=40)

    admin.install(app, get_db, syncer)
    privacy.install(app, get_db)

    @app.get("/health")
    def health():
        return {"ok": True}

    @app.post("/v1/register")
    def register(body: RegisterIn, request: Request, con=Depends(get_db)):
        ip = request.client.host if request.client else "?"
        if not register_limit.allow(ip):
            raise HTTPException(429, "too many registrations, try later")
        token = db.new_token()
        t = db.now()
        existing = con.execute("SELECT id, banned FROM users WHERE device_id = ?", (body.device_id,)).fetchone()
        if existing:
            if existing["banned"]:
                raise HTTPException(403, "banned")
            # Reinstall on the same phone: keep the account (and premium), issue a new token.
            con.execute("UPDATE users SET token_hash = ?, last_seen = ? WHERE id = ?",
                        (hash_token(token), t, existing["id"]))
        else:
            # A new phone gets the welcome trial. ANDROID_ID survives reinstalls, so
            # reinstalling does not start a second one; seen_devices also covers a phone
            # whose account has moved to another phone.
            seen = con.execute("SELECT 1 FROM seen_devices WHERE device_id = ?", (body.device_id,)).fetchone()
            trial = t + config.TRIAL_DAYS * 86400 if config.TRIAL_DAYS > 0 and not seen else 0
            con.execute("INSERT OR IGNORE INTO seen_devices (device_id, first_seen) VALUES (?, ?)", (body.device_id, t))
            con.execute(
                "INSERT INTO users (device_id, token_hash, vless_id, created_at, last_seen, premium_until, trial_until)"
                " VALUES (?, ?, ?, ?, ?, ?, ?)",
                (body.device_id, hash_token(token), db.new_vless_id(), t, t, trial, trial),
            )
        syncer.kick()
        return {"token": token}

    @app.get("/v1/account")
    def get_account(user=Depends(current_user), con=Depends(get_db)):
        return account(con, user)

    @app.post("/v1/google")
    def google_sign_in(body: GoogleIn, user=Depends(current_user), con=Depends(get_db)):
        """Optional Google account. First sign-in links it to this phone's account; signing in
        on another phone moves that account (and its Premium) there. Returns a new token when
        the phone switched accounts, else token = null."""
        if not google_auth.client_ids():
            raise HTTPException(409, "Google sign-in is not configured")
        if not redeem_limit.allow(f"g{user['id']}"):
            raise HTTPException(429, "too many attempts, try later")
        try:
            g = google_auth.verify(body.id_token)
        except google_auth.InvalidToken as e:
            raise HTTPException(401, f"invalid Google token: {e}")
        t = db.now()
        new_token = None
        con.execute("BEGIN IMMEDIATE")
        try:
            owner = con.execute("SELECT * FROM users WHERE google_sub = ?", (g["sub"],)).fetchone()
            if owner is None:
                if user["google_sub"]:
                    raise HTTPException(409, "this phone is signed in with another Google account")
                con.execute("UPDATE users SET google_sub = ?, email = ? WHERE id = ?", (g["sub"], g["email"], user["id"]))
            elif owner["id"] == user["id"]:
                con.execute("UPDATE users SET email = ? WHERE id = ?", (g["email"], user["id"]))
            else:
                if owner["banned"]:
                    raise HTTPException(403, "banned")
                # Paid time this phone had on its own account goes along; a trial does not.
                left = 0 if db.is_trial(user, t) else max(0, user["premium_until"] - t)
                until = max(t, owner["premium_until"]) + left if left else owner["premium_until"]
                con.execute("UPDATE payments SET user_id = ? WHERE user_id = ?", (owner["id"], user["id"]))
                con.execute("UPDATE codes SET redeemed_by = ? WHERE redeemed_by = ?", (owner["id"], user["id"]))
                con.execute("DELETE FROM users WHERE id = ?", (user["id"],))
                new_token = db.new_token()
                # The account's previous phone loses its token; on its next start it gets a
                # plain free account (its trial was used, see seen_devices).
                con.execute("UPDATE users SET device_id = ?, token_hash = ?, email = ?, premium_until = ?, last_seen = ?"
                            " WHERE id = ?", (user["device_id"], hash_token(new_token), g["email"], until, t, owner["id"]))
            con.execute("COMMIT")
        except BaseException:
            con.execute("ROLLBACK")
            raise
        syncer.kick()
        return {"token": new_token}

    @app.post("/v1/redeem")
    def redeem(body: RedeemIn, user=Depends(current_user), con=Depends(get_db)):
        if not redeem_limit.allow(str(user["id"])):
            raise HTTPException(429, "too many attempts, try later")
        code = db.normalize_code(body.code)
        if not code:
            ref = db.normalize_ref_code(body.code)
            if ref and config.REFERRAL_DAYS > 0:
                return apply_referral(con, user, ref)
        con.execute("BEGIN IMMEDIATE")
        try:
            row = con.execute("SELECT * FROM codes WHERE code = ?", (code,)).fetchone() if code else None
            if row is None:
                raise HTTPException(404, "code not found")
            if row["redeemed_by"] is not None:
                raise HTTPException(409, "code already used")
            t = db.now()
            new_until = max(t, user["premium_until"]) + row["days"] * 86400
            con.execute("UPDATE codes SET redeemed_by = ?, redeemed_at = ? WHERE code = ?", (user["id"], t, code))
            con.execute("UPDATE users SET premium_until = ? WHERE id = ?", (new_until, user["id"]))
            con.execute("INSERT INTO payments (user_id, days, amount, note, source, created_at)"
                        " VALUES (?, ?, 0, ?, 'code', ?)", (user["id"], row["days"], code, t))
            con.execute("COMMIT")
        except BaseException:
            con.execute("ROLLBACK")
            raise
        syncer.kick()
        fresh = con.execute("SELECT * FROM users WHERE id = ?", (user["id"],)).fetchone()
        return account(con, fresh)

    return app


app = None  # created by `uvicorn app.main:build --factory`


def build() -> FastAPI:
    return create_app()
