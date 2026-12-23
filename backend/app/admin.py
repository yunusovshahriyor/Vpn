"""Web admin panel: /admin (page) and /admin/api/* (JSON).

One admin account, set with `sipar-admin set-admin`. Sessions are random
tokens in an HttpOnly cookie; POSTs also need the X-Sipar header, which a
foreign site cannot send (no CORS), so they cannot be forged.
"""
import datetime as dt
import hashlib
import hmac
import secrets
import time
from collections import defaultdict, deque

from fastapi import Depends, FastAPI, HTTPException, Request, Response
from fastapi.responses import HTMLResponse, PlainTextResponse
from pydantic import BaseModel, Field

from . import db
from .admin_ui import APP_CSS, APP_JS, PAGE_HTML

COOKIE = "sipar_admin"
SESSION_DAYS = 30
LOGIN_FAILS_PER_IP = 5       # per 15 minutes
LOGIN_FAILS_GLOBAL = 30      # per hour, all IPs together


def _hash(token: str) -> str:
    return hashlib.sha256(token.encode()).hexdigest()


def _month_start() -> int:
    d = dt.datetime.now().replace(day=1, hour=0, minute=0, second=0, microsecond=0)
    return int(d.timestamp())


def _user(u, t: int) -> dict:
    return {
        "id": u["id"],
        "created_at": u["created_at"],
        "last_seen": u["last_seen"],
        "premium_until": u["premium_until"] if u["premium_until"] > t else 0,
        "trial": db.is_trial(u, t),
        "email": u["email"] or "",
        "ref_code": u["ref_code"] or "",
        "referred_by": u["referred_by"],
        "banned": bool(u["banned"]),
        "note": u["note"],
        "deleted": u["device_id"].startswith("deleted-"),
    }


class Failures:
    """Failed logins in a sliding window; only failures count."""

    def __init__(self, limit: int, window: int):
        self.limit, self.window = limit, window
        self.hits: dict[str, deque] = defaultdict(deque)

    def _recent(self, key: str) -> deque:
        q, t = self.hits[key], time.time()
        while q and q[0] < t - self.window:
            q.popleft()
        return q

    def blocked(self, key: str) -> bool:
        return len(self._recent(key)) >= self.limit

    def add(self, key: str) -> None:
        self._recent(key).append(time.time())


class LoginIn(BaseModel):
    username: str = Field(max_length=64)
    password: str = Field(max_length=256)


class GrantIn(BaseModel):
    days: int = Field(ge=1, le=3650)
    amount: int = Field(default=0, ge=0, le=10_000_000)
    note: str = Field(default="", max_length=200)


class BanIn(BaseModel):
    banned: bool


class NoteIn(BaseModel):
    note: str = Field(max_length=200)


class CodesIn(BaseModel):
    days: int = Field(ge=1, le=3650)
    count: int = Field(ge=1, le=200)
    note: str = Field(default="", max_length=200)


def install(app: FastAPI, get_db, syncer) -> None:
    ip_fails = Failures(LOGIN_FAILS_PER_IP, window=900)
    all_fails = Failures(LOGIN_FAILS_GLOBAL, window=3600)

    def client_ip(request: Request) -> str:
        return request.client.host if request.client else "?"

    def admin(request: Request, con=Depends(get_db)):
        token = request.cookies.get(COOKIE, "")
        row = con.execute("SELECT expires_at FROM admin_sessions WHERE token_hash = ?", (_hash(token),)).fetchone() \
            if token else None
        if row is None or row["expires_at"] < db.now():
            raise HTTPException(401, "login required")
        if request.method != "GET" and request.headers.get("x-sipar") != "1":
            raise HTTPException(403, "bad request origin")
        return True

    # ---------- page ----------
    security_headers = {
        "Content-Security-Policy": "default-src 'self'; img-src 'self' data:; frame-ancestors 'none'; base-uri 'none'",
        "X-Frame-Options": "DENY",
        "Referrer-Policy": "no-referrer",
        "X-Content-Type-Options": "nosniff",
        "Cache-Control": "no-store",
    }

    @app.get("/admin", include_in_schema=False)
    def page():
        return HTMLResponse(PAGE_HTML, headers=security_headers)

    @app.get("/admin/app.js", include_in_schema=False)
    def js():
        return PlainTextResponse(APP_JS, media_type="text/javascript", headers=security_headers)

    @app.get("/admin/app.css", include_in_schema=False)
    def css():
        return PlainTextResponse(APP_CSS, media_type="text/css", headers=security_headers)

    # ---------- session ----------
    @app.post("/admin/api/login")
    def login(body: LoginIn, request: Request, response: Response, con=Depends(get_db)):
        ip = client_ip(request)
        if request.headers.get("x-sipar") != "1":
            raise HTTPException(403, "bad request origin")
        stored_user = db.get_setting(con, "admin_user")
        stored_hash = db.get_setting(con, "admin_password")
        if not stored_hash:
            raise HTTPException(409, "no admin yet: run `sipar-admin set-admin` on the server")
        if ip_fails.blocked(ip) or all_fails.blocked("*"):
            raise HTTPException(429, "too many attempts, wait 15 minutes")
        user_ok = hmac.compare_digest(body.username.strip().encode(), stored_user.encode())
        pass_ok = db.check_password(body.password, stored_hash)   # always computed: same timing
        if not (user_ok and pass_ok):
            ip_fails.add(ip)
            all_fails.add("*")
            raise HTTPException(401, "wrong username or password")
        token = secrets.token_urlsafe(32)
        t = db.now()
        con.execute("DELETE FROM admin_sessions WHERE expires_at < ?", (t,))
        con.execute("INSERT INTO admin_sessions (token_hash, created_at, expires_at, ip) VALUES (?, ?, ?, ?)",
                    (_hash(token), t, t + SESSION_DAYS * 86400, ip))
        response.set_cookie(COOKIE, token, max_age=SESSION_DAYS * 86400, path="/admin",
                            httponly=True, secure=True, samesite="strict")
        return {"ok": True}

    @app.post("/admin/api/logout")
    def logout(request: Request, response: Response, _=Depends(admin), con=Depends(get_db)):
        con.execute("DELETE FROM admin_sessions WHERE token_hash = ?", (_hash(request.cookies.get(COOKIE, "")),))
        response.delete_cookie(COOKIE, path="/admin")
        return {"ok": True}

    @app.get("/admin/api/me")
    def me(_=Depends(admin), con=Depends(get_db)):
        return {"username": db.get_setting(con, "admin_user")}

    # ---------- dashboard ----------
    @app.get("/admin/api/stats")
    def stats(_=Depends(admin), con=Depends(get_db)):
        t = db.now()
        q = lambda sql, *a: con.execute(sql, a).fetchone()[0]
        month = _month_start()
        return {
            "users": q("SELECT COUNT(*) FROM users"),
            "active_24h": q("SELECT COUNT(*) FROM users WHERE last_seen >= ?", t - 86400),
            "active_30d": q("SELECT COUNT(*) FROM users WHERE last_seen >= ?", t - 30 * 86400),
            "new_today": q("SELECT COUNT(*) FROM users WHERE created_at >= ?", t - 86400),
            "premium": q("SELECT COUNT(*) FROM users WHERE premium_until > ? AND premium_until != trial_until AND banned = 0", t),
            "trial": q("SELECT COUNT(*) FROM users WHERE premium_until > ? AND premium_until = trial_until AND banned = 0", t),
            "revenue_month": q("SELECT COALESCE(SUM(amount), 0) FROM payments WHERE created_at >= ?", month),
            "payments_month": q("SELECT COUNT(*) FROM payments WHERE created_at >= ? AND days > 0", month),
            "revenue_total": q("SELECT COALESCE(SUM(amount), 0) FROM payments"),
            "codes_unused": q("SELECT COUNT(*) FROM codes WHERE redeemed_by IS NULL"),
        }

    class PlanIn(BaseModel):
        days: int = Field(ge=1, le=3650)
        price: int = Field(ge=0, le=1_000_000)
        stars: int = Field(default=0, ge=0, le=100_000)   # 0 = from the ruble price

    class PlansIn(BaseModel):
        plans: list[PlanIn] = Field(max_length=4)

    @app.get("/admin/api/plans")
    def get_plans(_=Depends(admin), con=Depends(get_db)):
        return {"plans": db.get_plans(con)}

    @app.post("/admin/api/plans")
    def set_plans(body: PlansIn, _=Depends(admin), con=Depends(get_db)):
        days = [p.days for p in body.plans]
        if len(set(days)) != len(days):
            raise HTTPException(400, "Ду нарх бо як шумораи рӯз")
        import json
        db.set_setting(con, "plans", json.dumps([p.model_dump() for p in body.plans]))
        return {"plans": db.get_plans(con)}

    @app.get("/admin/api/stars")
    def star_payments(_=Depends(admin), con=Depends(get_db)):
        rows = con.execute("SELECT * FROM star_payments ORDER BY created_at DESC LIMIT 100").fetchall()
        name = db.get_setting(con, "bot_username")
        return {"bot": name if app.state.bot is not None else "", "payments": [dict(r) for r in rows],
                "star_rub": db.config.STAR_RUB}

    @app.post("/admin/api/stars/{charge}/refund")
    async def refund_stars(charge: str, _=Depends(admin), con=Depends(get_db)):
        if app.state.bot is None:
            raise HTTPException(400, "Бот фаъол нест")
        try:
            return await app.state.bot.refund(con, charge)
        except KeyError:
            raise HTTPException(404, "not found")
        except RuntimeError as e:
            raise HTTPException(502, f"Telegram: {e}")

    class LinksIn(BaseModel):
        buy_url: str = Field(default="", max_length=500)
        support_url: str = Field(default="", max_length=500)
        share_url: str = Field(default="", max_length=500)

    @app.get("/admin/api/links")
    def get_links(_=Depends(admin), con=Depends(get_db)):
        return db.get_links(con)

    @app.post("/admin/api/links")
    def set_links(body: LinksIn, _=Depends(admin), con=Depends(get_db)):
        for k, v in body.model_dump().items():
            v = v.strip()
            if v and not v.startswith(("https://", "http://", "tg://")):
                raise HTTPException(400, "Пайванд бояд бо https:// сар шавад")
            db.set_setting(con, "link_" + k, v)
        return db.get_links(con)

    class AppUpdateIn(BaseModel):
        code: int = Field(ge=0, le=2_000_000_000)          # 0 = no update announced
        name: str = Field(default="", max_length=32)
        url: str = Field(default="", max_length=500)
        notes: str = Field(default="", max_length=1000)
        min_code: int = Field(default=0, ge=0, le=2_000_000_000)  # older than this must update

    @app.get("/admin/api/app-update")
    def get_app_update(_=Depends(admin), con=Depends(get_db)):
        return {"update": db.get_app_update(con)}

    @app.post("/admin/api/app-update")
    def set_app_update(body: AppUpdateIn, _=Depends(admin), con=Depends(get_db)):
        import json
        if body.code and not body.url.startswith(("https://", "http://", "tg://")):
            raise HTTPException(400, "Пайванд бояд бо https:// сар шавад")
        if body.min_code > body.code:
            raise HTTPException(400, "Версияи ҳатмӣ аз версияи нав калон буда наметавонад")
        db.set_setting(con, "app_update", json.dumps(body.model_dump()) if body.code else "null")
        return {"update": db.get_app_update(con)}

    class AnnouncementIn(BaseModel):
        title: str = Field(min_length=1, max_length=120)
        body: str = Field(default="", max_length=2000)
        button_text: str = Field(default="", max_length=40)
        button_url: str = Field(default="", max_length=500)
        audience: str = Field(default="all", pattern="^(all|free|premium)$")
        days: int = Field(default=7, ge=1, le=365)
        push: bool = False

    @app.get("/admin/api/announcements")
    def list_announcements(_=Depends(admin), con=Depends(get_db)):
        t = db.now()
        rows = con.execute("SELECT * FROM announcements ORDER BY id DESC LIMIT 30").fetchall()
        return [{**dict(r), "running": bool(r["active"]) and r["expires_at"] > t} for r in rows]

    @app.post("/admin/api/announcements")
    def create_announcement(body: AnnouncementIn, _=Depends(admin), con=Depends(get_db)):
        if bool(body.button_text.strip()) != bool(body.button_url.strip()):
            raise HTTPException(400, "Барои тугма ҳам матн ва ҳам пайванд лозим аст")
        if body.button_url and not body.button_url.startswith(("https://", "http://", "tg://")):
            raise HTTPException(400, "Пайванд бояд бо https:// сар шавад")
        t = db.now()
        cur = con.execute(
            "INSERT INTO announcements (title, body, button_text, button_url, audience, created_at, expires_at, push)"
            " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            (body.title.strip(), body.body.strip(), body.button_text.strip(), body.button_url.strip(),
             body.audience, t, t + body.days * 86400, int(body.push)))
        return {"id": cur.lastrowid}

    @app.post("/admin/api/announcements/{ann_id}/stop")
    def stop_announcement(ann_id: int, _=Depends(admin), con=Depends(get_db)):
        if con.execute("UPDATE announcements SET active = 0 WHERE id = ?", (ann_id,)).rowcount == 0:
            raise HTTPException(404, "not found")
        return {"ok": True}

    @app.get("/admin/api/payments")
    def payments(limit: int = 50, _=Depends(admin), con=Depends(get_db)):
        rows = con.execute("SELECT * FROM payments ORDER BY id DESC LIMIT ?", (max(1, min(limit, 500)),)).fetchall()
        return [dict(r) for r in rows]

    # ---------- users ----------
    @app.get("/admin/api/users")
    def users(q: str = "", filter: str = "all", page: int = 0, _=Depends(admin), con=Depends(get_db)):
        t = db.now()
        where, args = [], []
        q = q.strip().lstrip("#")
        if q:
            if q.isdigit():
                where.append("id = ?"); args.append(int(q))
            else:
                where.append("(note LIKE ? OR email LIKE ?)"); args += [f"%{q}%", f"%{q}%"]
        if filter == "premium":
            where.append("premium_until > ? AND premium_until != trial_until"); args.append(t)
        elif filter == "trial":
            where.append("premium_until > ? AND premium_until = trial_until"); args.append(t)
        elif filter == "banned":
            where.append("banned = 1")
        sql = "SELECT * FROM users" + (" WHERE " + " AND ".join(where) if where else "")
        rows = con.execute(sql + " ORDER BY id DESC LIMIT 51 OFFSET ?", (*args, max(0, page) * 50)).fetchall()
        return {"users": [_user(u, t) for u in rows[:50]], "more": len(rows) > 50}

    def load_user(con, user_id: int):
        u = con.execute("SELECT * FROM users WHERE id = ?", (user_id,)).fetchone()
        if u is None:
            raise HTTPException(404, "no such user")
        return u

    def user_detail(con, user_id: int) -> dict:
        u = load_user(con, user_id)
        pays = con.execute(
            "SELECT p.*, s.charge_id, s.stars, s.refunded_at FROM payments p"
            " LEFT JOIN star_payments s ON s.payment_id = p.id WHERE p.user_id = ? ORDER BY p.id DESC LIMIT 100",
            (user_id,)).fetchall()
        invited = con.execute("SELECT COUNT(*) FROM users WHERE referred_by = ?", (user_id,)).fetchone()[0]
        return {**_user(u, db.now()), "invited": invited, "plans": db.get_plans(con), "payments": [dict(p) for p in pays]}

    @app.get("/admin/api/users/{user_id}")
    def user(user_id: int, _=Depends(admin), con=Depends(get_db)):
        return user_detail(con, user_id)

    @app.post("/admin/api/users/{user_id}/premium")
    def grant(user_id: int, body: GrantIn, _=Depends(admin), con=Depends(get_db)):
        load_user(con, user_id)
        db.grant_premium(con, user_id, body.days, body.amount, body.note.strip())
        syncer.kick()
        return user_detail(con, user_id)

    @app.post("/admin/api/users/{user_id}/revoke")
    def revoke(user_id: int, _=Depends(admin), con=Depends(get_db)):
        u = load_user(con, user_id)
        t = db.now()
        left = max(0, u["premium_until"] - t)
        con.execute("UPDATE users SET premium_until = 0 WHERE id = ?", (user_id,))
        if left:
            con.execute("INSERT INTO payments (user_id, days, amount, note, source, created_at)"
                        " VALUES (?, ?, 0, 'premium taken back', 'admin', ?)", (user_id, -((left + 86399) // 86400), t))
        syncer.kick()
        return user_detail(con, user_id)

    @app.post("/admin/api/users/{user_id}/ban")
    def ban(user_id: int, body: BanIn, _=Depends(admin), con=Depends(get_db)):
        load_user(con, user_id)
        con.execute("UPDATE users SET banned = ? WHERE id = ?", (int(body.banned), user_id))
        syncer.kick()
        return user_detail(con, user_id)

    @app.post("/admin/api/users/{user_id}/erase")
    def erase(user_id: int, _=Depends(admin), con=Depends(get_db)):
        """A user's request to delete their data (privacy policy, "#delete"). The row stays, emptied,
        so payment totals still add up; nothing in it points to the person any more. The phone's
        "already had the trial" mark (seen_devices) stays, as the policy says."""
        load_user(con, user_id)
        con.execute(
            "UPDATE users SET device_id = ?, token_hash = ?, vless_id = ?, email = '', google_sub = NULL,"
            " ref_code = NULL, premium_until = 0, trial_until = 0, last_seen = 0, banned = 0, note = ?"
            " WHERE id = ?",
            (f"deleted-{user_id}", hashlib.sha256(db.new_token().encode()).hexdigest(), db.new_vless_id(), "удалён по запросу", user_id))
        con.execute("UPDATE payments SET note = '' WHERE user_id = ?", (user_id,))
        con.execute("UPDATE codes SET note = '' WHERE redeemed_by = ?", (user_id,))
        syncer.kick()
        return user_detail(con, user_id)

    @app.post("/admin/api/users/{user_id}/note")
    def note(user_id: int, body: NoteIn, _=Depends(admin), con=Depends(get_db)):
        load_user(con, user_id)
        con.execute("UPDATE users SET note = ? WHERE id = ?", (body.note.strip(), user_id))
        return user_detail(con, user_id)

    # ---------- codes ----------
    @app.get("/admin/api/codes")
    def codes(unused: bool = False, _=Depends(admin), con=Depends(get_db)):
        sql = "SELECT * FROM codes" + (" WHERE redeemed_by IS NULL" if unused else "") + \
              " ORDER BY created_at DESC, code LIMIT 300"
        return [dict(r) for r in con.execute(sql)]

    @app.post("/admin/api/codes")
    def make_codes(body: CodesIn, _=Depends(admin), con=Depends(get_db)):
        made, t = [], db.now()
        while len(made) < body.count:
            code = db.new_code()
            try:
                con.execute("INSERT INTO codes (code, days, created_at, note) VALUES (?, ?, ?, ?)",
                            (code, body.days, t, body.note.strip()))
                made.append(code)
            except Exception:
                continue
        return {"codes": made, "days": body.days}

    # ---------- servers ----------
    @app.get("/admin/api/nodes")
    def nodes(_=Depends(admin), con=Depends(get_db)):
        out = []
        for n in con.execute("SELECT * FROM nodes ORDER BY id"):
            relays = [dict(id=r["id"], name=r["name"], host=r["host"], port=r["port"], enabled=bool(r["enabled"]))
                      for r in con.execute("SELECT * FROM relays WHERE node_id = ? ORDER BY id", (n["id"],))]
            out.append({
                "id": n["id"], "name": n["name"], "country": n["country"], "tier": n["tier"],
                "host": n["host"], "port": n["port"], "network": n["network"], "enabled": bool(n["enabled"]),
                "direct": bool(n["direct"]), "users": n["user_count"], "last_sync": n["last_sync"],
                "error": n["last_error"], "relays": relays,
            })
        return out
