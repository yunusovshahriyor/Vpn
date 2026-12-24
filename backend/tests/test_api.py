import asyncio
import base64
import json

import httpx
import pytest
from fastapi.testclient import TestClient

from app import cli, db
from app.main import create_app
from app.sync import Syncer


class FakeAgent:
    def __init__(self):
        self.pushes = {}

    def handler(self, request: httpx.Request) -> httpx.Response:
        assert request.headers["authorization"] == "Bearer agent-secret"
        self.pushes[str(request.url.host)] = json.loads(request.content)["users"]
        return httpx.Response(200, json={"added": 1, "removed": 0, "total": 1, "live_error": None})


@pytest.fixture
def env(tmp_path, monkeypatch):
    path = str(tmp_path / "t.db")
    monkeypatch.setattr("app.config.DB_PATH", path)
    monkeypatch.setattr("app.config.TRIAL_DAYS", 0)  # tests below start from a plain free account
    agent = FakeAgent()
    syncer = Syncer(path, transport=httpx.MockTransport(agent.handler))
    client = TestClient(create_app(path, syncer=syncer, run_sync=False))
    for name, tier, host in (("Amsterdam", "free", "10.0.0.1"), ("Frankfurt", "premium", "10.0.0.2")):
        ns = base64.b64encode(json.dumps({
            "host": host, "port": 443, "sni": "www.microsoft.com", "pbk": "PBK", "sid": "ab12",
            "agent_url": f"https://{host}:8444", "agent_token": "agent-secret", "agent_cert": "x",
        }).encode()).decode()
        cli.main(["add-node", ns, "--name", name, "--country", "NL" if tier == "free" else "DE", "--tier", tier])
    return client, syncer, agent, path


def register(client, device="device-123456"):
    r = client.post("/v1/register", json={"device_id": device})
    assert r.status_code == 200
    return {"Authorization": f"Bearer {r.json()['token']}"}


def test_free_user_sees_free_link_and_locked_premium(env):
    client, *_ = env
    acc = client.get("/v1/account", headers=register(client)).json()
    assert acc["plan"] == "free"
    by_name = {s["name"]: s for s in acc["servers"]}
    assert by_name["Amsterdam"]["link"].startswith("vless://")
    assert "security=reality" in by_name["Amsterdam"]["link"]
    assert by_name["Frankfurt"]["locked"] is True and by_name["Frankfurt"]["link"] is None


def test_bad_token_rejected(env):
    client, *_ = env
    assert client.get("/v1/account", headers={"Authorization": "Bearer nope"}).status_code == 401


def test_reinstall_keeps_account(env):
    client, *_ = env
    a = client.get("/v1/account", headers=register(client, "same-device-1")).json()
    b = client.get("/v1/account", headers=register(client, "same-device-1")).json()
    assert a["servers"][0]["link"] == b["servers"][0]["link"]  # same VLESS id


def test_redeem_code_unlocks_premium_and_sync(env, capsys):
    client, syncer, agent, path = env
    h = register(client)
    cli.main(["codes", "--days", "30", "--count", "1"])
    code = capsys.readouterr().out.strip().splitlines()[-1]

    asyncio.run(syncer.sync_once())
    assert agent.pushes["10.0.0.2"] == []          # premium node: nobody yet
    assert len(agent.pushes["10.0.0.1"]) == 1      # free node: the new user

    r = client.post("/v1/redeem", json={"code": code.lower().replace("-", " ")}, headers=h)
    assert r.status_code == 200
    acc = r.json()
    assert acc["plan"] == "premium"
    assert all(not s["locked"] for s in acc["servers"])

    asyncio.run(syncer.sync_once())
    assert len(agent.pushes["10.0.0.2"]) == 1      # now on the premium node too

    assert client.post("/v1/redeem", json={"code": code}, headers=h).status_code == 409


def test_ban_removes_from_nodes(env):
    client, syncer, agent, path = env
    register(client)
    cli.main(["ban", "1"])
    asyncio.run(syncer.sync_once())
    assert agent.pushes["10.0.0.1"] == []


def test_wrong_code(env):
    client, *_ = env
    assert client.post("/v1/redeem", json={"code": "SIPAR-AAAA-BBBB-CCCC"}, headers=register(client)).status_code == 404


def node_string(host, **extra):
    d = {"host": host, "port": 443, "sni": "www.microsoft.com", "pbk": "PBK", "sid": "ab12",
         "agent_url": f"https://{host}:8444", "agent_token": "agent-secret", "agent_cert": "x", **extra}
    return base64.b64encode(json.dumps(d).encode()).decode()


def test_relay_routes(env, capsys):
    client, *_ = env
    cli.main(["add-relay", "1", "--host", "198.51.100.9", "--port", "8443", "--name", "Moscow"])
    acc = client.get("/v1/account", headers=register(client)).json()
    ams = [s for s in acc["servers"] if s["name"].endswith("Amsterdam")]
    assert [s["name"] for s in ams] == ["Moscow → Amsterdam", "Amsterdam"]   # relay first
    relayed, direct = ams
    assert relayed["relay"] is True and relayed["id"] == "1-r1" and direct["id"] == "1"
    assert "@198.51.100.9:8443?" in relayed["link"]
    assert "@10.0.0.1:443?" in direct["link"]
    for key in ("pbk=PBK", "sni=www.microsoft.com", "flow=xtls-rprx-vision"):   # keys stay the exit node's
        assert key in relayed["link"]

    cli.main(["node-set", "1", "--direct", "off", "--fp", "firefox"])
    acc = client.get("/v1/account", headers=register(client)).json()
    ams = [s for s in acc["servers"] if s["name"].endswith("Amsterdam")]
    assert [s["id"] for s in ams] == ["1-r1"] and "fp=firefox" in ams[0]["link"]

    cli.main(["relay-disable", "1"])
    acc = client.get("/v1/account", headers=register(client)).json()
    assert not [s for s in acc["servers"] if s["name"].endswith("Amsterdam")]   # direct off, no relay left

    cli.main(["nodes"]); cli.main(["relays"])
    out = capsys.readouterr().out
    assert "relay #1 [off] Moscow" in out and "direct=off" in out


def test_xhttp_node_link(env, capsys):
    client, *_ = env
    cli.main(["add-node", node_string("10.0.0.3", flow="", network="xhttp", path="/abc123"),
              "--name", "Helsinki", "--country", "FI", "--tier", "free"])
    acc = client.get("/v1/account", headers=register(client)).json()
    hel = next(s for s in acc["servers"] if s["name"] == "Helsinki")
    assert hel["network"] == "xhttp"
    link = hel["link"]
    assert "type=xhttp" in link and "path=%2Fabc123" in link and "mode=auto" in link
    assert "flow=" not in link   # Vision does not work over XHTTP


def test_migrates_old_database(tmp_path):
    import sqlite3
    path = str(tmp_path / "old.db")
    con = sqlite3.connect(path)
    old_schema = db.SCHEMA.split("CREATE TABLE IF NOT EXISTS relays")[0]   # users + nodes as in v1
    con.executescript(old_schema)
    con.execute("INSERT INTO nodes (name, tier, host, port, sni, pbk, sid, agent_url, agent_token, agent_cert)"
                " VALUES ('Old', 'free', '1.2.3.4', 443, 's', 'p', 'i', 'u', 't', 'c')")
    con.commit(); con.close()
    con = db.connect(path)
    db.init(con)
    n = con.execute("SELECT * FROM nodes").fetchone()
    assert (n["network"], n["fp"], n["direct"]) == ("tcp", "chrome", 1)
    db.init(con)   # idempotent


def admin_client(path, monkeypatch, password="correct horse battery"):
    from app import db as dbm
    con = dbm.connect(path)
    dbm.set_setting(con, "admin_user", "boss")
    dbm.set_setting(con, "admin_password", dbm.hash_password(password))
    con.close()
    app = create_app(path, syncer=Syncer(path, transport=httpx.MockTransport(FakeAgent().handler)), run_sync=False)
    return TestClient(app, base_url="https://testserver")   # the session cookie is Secure


H = {"X-Sipar": "1"}


def test_admin_login_and_grant(env, monkeypatch):
    client, syncer, agent, path = env
    register(client)                                     # user #1
    a = admin_client(path, monkeypatch)

    assert a.get("/admin").status_code == 200 and "app.js" in a.get("/admin").text
    assert a.get("/admin/api/stats").status_code == 401
    assert a.post("/admin/api/login", json={"username": "boss", "password": "wrong"}, headers=H).status_code == 401
    assert a.post("/admin/api/login", json={"username": "boss", "password": "correct horse battery"}).status_code == 403
    r = a.post("/admin/api/login", json={"username": "boss", "password": "correct horse battery"}, headers=H)
    assert r.status_code == 200 and "httponly" in r.headers["set-cookie"].lower()

    assert a.get("/admin/api/stats").json()["users"] == 1
    # POST without the header is refused even with a valid session (CSRF guard)
    assert a.post("/admin/api/users/1/premium", json={"days": 30}).status_code == 403
    u = a.post("/admin/api/users/1/premium", json={"days": 30, "amount": 199, "note": "SBP"}, headers=H).json()
    assert u["premium_until"] > 0 and u["payments"][0]["amount"] == 199

    acc = client.get("/v1/account", headers=register(client)).json()   # same device -> same user #1
    assert acc["plan"] == "premium"
    s = a.get("/admin/api/stats").json()
    assert s["premium"] == 1 and s["revenue_month"] == 199 and s["payments_month"] == 1

    assert a.get("/admin/api/users?q=1").json()["users"][0]["id"] == 1
    assert a.get("/admin/api/users?filter=premium").json()["users"][0]["id"] == 1
    a.post("/admin/api/users/1/note", json={"note": "@ali_tg"}, headers=H)
    assert a.get("/admin/api/users?q=ali").json()["users"][0]["note"] == "@ali_tg"

    u = a.post("/admin/api/users/1/revoke", json={}, headers=H).json()
    assert u["premium_until"] == 0 and u["payments"][0]["days"] < 0
    u = a.post("/admin/api/users/1/ban", json={"banned": True}, headers=H).json()
    assert u["banned"] is True

    codes = a.post("/admin/api/codes", json={"days": 30, "count": 3, "note": "tg"}, headers=H).json()["codes"]
    assert len(codes) == 3 and len(a.get("/admin/api/codes?unused=true").json()) == 3
    assert a.get("/admin/api/nodes").json()[0]["name"] == "Amsterdam"
    assert a.get("/admin/api/users/999").status_code == 404

    assert a.post("/admin/api/logout", json={}, headers=H).status_code == 200
    assert a.get("/admin/api/stats").status_code == 401


def test_admin_login_throttled(env, monkeypatch):
    *_, path = env
    a = admin_client(path, monkeypatch)
    for _ in range(5):
        assert a.post("/admin/api/login", json={"username": "boss", "password": "nope"}, headers=H).status_code == 401
    # even the right password is refused while locked out
    r = a.post("/admin/api/login", json={"username": "boss", "password": "correct horse battery"}, headers=H)
    assert r.status_code == 429


def test_admin_without_password_configured(env):
    client, *_ = env
    c = TestClient(client.app, base_url="https://testserver")
    r = c.post("/admin/api/login", json={"username": "admin", "password": "x"}, headers=H)
    assert r.status_code == 409 and "set-admin" in r.json()["detail"]


def test_code_redeem_is_logged(env, capsys):
    client, *_ = env
    h = register(client)
    cli.main(["codes", "--days", "30"])
    code = capsys.readouterr().out.strip().splitlines()[-1]
    client.post("/v1/redeem", json={"code": code}, headers=h)
    from app import db as dbm
    con = dbm.connect(env[3])
    row = con.execute("SELECT * FROM payments").fetchone()
    assert (row["user_id"], row["days"], row["source"]) == (1, 30, "code")


def test_new_device_gets_trial_once(env, monkeypatch):
    client, syncer, agent, path = env
    monkeypatch.setattr("app.config.TRIAL_DAYS", 7)
    acc = client.get("/v1/account", headers=register(client, "fresh-phone-1")).json()
    assert acc["plan"] == "premium" and acc["trial"] is True
    left = acc["premium_until"] - int(__import__("time").time())
    assert 7 * 86400 - 60 < left <= 7 * 86400
    assert all(not s["locked"] for s in acc["servers"])  # premium servers open during the trial

    # Reinstall on the same phone: same account, no second trial.
    again = client.get("/v1/account", headers=register(client, "fresh-phone-1")).json()
    assert again["premium_until"] == acc["premium_until"]

    a = admin_client(path, monkeypatch)
    a.post("/admin/api/login", json={"username": "boss", "password": "correct horse battery"}, headers=H)
    s = a.get("/admin/api/stats").json()
    assert s["trial"] == 1 and s["premium"] == 0 and s["payments_month"] == 0
    assert a.get("/admin/api/users?filter=trial").json()["users"][0]["trial"] is True

    # Paying during the trial: the bought days come on top and it is no longer a trial.
    u = a.post("/admin/api/users/1/premium", json={"days": 30, "amount": 199}, headers=H).json()
    assert u["trial"] is False and u["premium_until"] == acc["premium_until"] + 30 * 86400
    acc = client.get("/v1/account", headers=register(client, "fresh-phone-1")).json()
    assert acc["plan"] == "premium" and acc["trial"] is False
    s = a.get("/admin/api/stats").json()
    assert s["trial"] == 0 and s["premium"] == 1


def test_trial_off(env, monkeypatch):
    client, *_ = env
    monkeypatch.setattr("app.config.TRIAL_DAYS", 0)
    acc = client.get("/v1/account", headers=register(client, "fresh-phone-2")).json()
    assert acc["plan"] == "free" and acc["trial"] is False


# ---------- Google sign-in ----------
from cryptography.hazmat.primitives.asymmetric import rsa as _rsa
import jwt as _jwt
import time as _time

_GKEY = _rsa.generate_private_key(public_exponent=65537, key_size=2048)
CLIENT = "123-web.apps.googleusercontent.com"


def gtoken(sub, email="a@gmail.com", aud=CLIENT, iss="https://accounts.google.com", verified=True, exp=3600):
    t = int(_time.time())
    return _jwt.encode({"sub": sub, "email": email, "email_verified": verified, "aud": aud, "iss": iss,
                        "iat": t, "exp": t + exp}, _GKEY, algorithm="RS256", headers={"kid": "k1"})


@pytest.fixture
def google(monkeypatch):
    monkeypatch.setattr("app.config.GOOGLE_CLIENT_ID", CLIENT)
    monkeypatch.setattr("app.google_auth._signing_key", lambda token: _GKEY.public_key())


def gsign(client, headers, token):
    return client.post("/v1/google", json={"id_token": token}, headers=headers)


def test_google_not_configured(env):
    client, *_ = env
    h = register(client)
    assert client.get("/v1/account", headers=h).json()["google_enabled"] is False
    assert gsign(client, h, gtoken("s1")).status_code == 409


def test_google_rejects_bad_tokens(env, google):
    client, *_ = env
    h = register(client)
    assert gsign(client, h, gtoken("s1", aud="someone-else")).status_code == 401
    assert gsign(client, h, gtoken("s1", iss="https://evil.example")).status_code == 401
    assert gsign(client, h, gtoken("s1", verified=False)).status_code == 401
    assert gsign(client, h, gtoken("s1", exp=-600)).status_code == 401
    other = _rsa.generate_private_key(public_exponent=65537, key_size=2048)
    forged = _jwt.encode({"sub": "s1", "email": "a@gmail.com", "email_verified": True, "aud": CLIENT,
                          "iss": "accounts.google.com", "iat": int(_time.time()), "exp": int(_time.time()) + 600},
                         other, algorithm="RS256")
    assert gsign(client, h, forged).status_code == 401
    assert client.get("/v1/account", headers=h).json()["email"] == ""


def test_google_moves_account_to_new_phone(env, google, monkeypatch):
    client, syncer, agent, path = env
    monkeypatch.setattr("app.config.TRIAL_DAYS", 7)
    old = register(client, "old-phone-01")
    r = gsign(client, old, gtoken("sub-1", "boss@gmail.com"))
    assert r.status_code == 200 and r.json()["token"] is None            # linked in place
    acc = client.get("/v1/account", headers=old).json()
    assert acc["email"] == "boss@gmail.com" and acc["google_enabled"] is True

    a = admin_client(path, monkeypatch)
    a.post("/admin/api/login", json={"username": "boss", "password": "correct horse battery"}, headers=H)
    paid = a.post(f"/admin/api/users/{acc['user_id']}/premium", json={"days": 30, "amount": 199}, headers=H).json()
    assert a.get("/admin/api/users?q=boss@").json()["users"][0]["email"] == "boss@gmail.com"

    new = register(client, "new-phone-02")                               # new phone: its own trial account
    assert client.get("/v1/account", headers=new).json()["trial"] is True
    r = gsign(client, new, gtoken("sub-1", "boss@gmail.com"))
    token = r.json()["token"]
    assert r.status_code == 200 and token
    assert client.get("/v1/account", headers=new).status_code == 401    # the throwaway account is gone
    moved = client.get("/v1/account", headers={"Authorization": f"Bearer {token}"}).json()
    assert moved["user_id"] == acc["user_id"] and moved["plan"] == "premium" and moved["trial"] is False
    assert moved["premium_until"] == paid["premium_until"]               # the trial did not add days
    assert a.get("/admin/api/stats").json()["users"] == 1

    # The old phone is signed out and starts again as plain free: no second trial.
    assert client.get("/v1/account", headers=old).status_code == 401
    again = client.get("/v1/account", headers=register(client, "old-phone-01")).json()
    assert again["plan"] == "free" and again["user_id"] != acc["user_id"]
    # The new phone reinstalling keeps the account.
    same = client.get("/v1/account", headers=register(client, "new-phone-02")).json()
    assert same["user_id"] == acc["user_id"]


def test_google_carries_paid_time_and_refuses_second_account(env, google, monkeypatch):
    client, syncer, agent, path = env
    first = register(client, "phone-aaaa-1")
    gsign(client, first, gtoken("sub-A"))
    a = admin_client(path, monkeypatch)
    a.post("/admin/api/login", json={"username": "boss", "password": "correct horse battery"}, headers=H)
    other = register(client, "phone-bbbb-2")
    oid = client.get("/v1/account", headers=other).json()["user_id"]
    a.post(f"/admin/api/users/{oid}/premium", json={"days": 10, "amount": 99}, headers=H)
    token = gsign(client, other, gtoken("sub-A")).json()["token"]
    acc = client.get("/v1/account", headers={"Authorization": f"Bearer {token}"}).json()
    left = acc["premium_until"] - int(_time.time())
    assert 10 * 86400 - 60 < left <= 10 * 86400                          # the 10 paid days came along
    pays = a.get(f"/admin/api/users/{acc['user_id']}").json()["payments"]
    assert [p["amount"] for p in pays] == [99]                           # and so did the payment record

    h = {"Authorization": f"Bearer {token}"}
    assert gsign(client, h, gtoken("sub-B")).status_code == 409          # one Google account per phone


def test_referral_rewards_both_once(env, monkeypatch):
    client, syncer, agent, path = env
    alice = register(client, "alice-phone")
    me = client.get("/v1/account", headers=alice).json()
    ref = me["referral"]
    assert len(ref["code"]) == 6 and ref["invited"] == 0 and ref["days"] == 3 and ref["can_enter"] is True
    assert client.get("/v1/account", headers=alice).json()["referral"]["code"] == ref["code"]  # stable

    # Own code is refused.
    r = client.post("/v1/redeem", json={"code": ref["code"]}, headers=alice)
    assert r.status_code == 409 and r.json()["detail"] == "ref_own"
    assert client.post("/v1/redeem", json={"code": "ZZZZZZ"}, headers=alice).json()["detail"] == "ref_not_found"

    bob = register(client, "bob-phone")
    r = client.post("/v1/redeem", json={"code": ref["code"].lower()}, headers=bob)
    assert r.status_code == 200, r.text
    b = r.json()
    assert b["redeemed"] == {"kind": "referral", "days": 3}
    assert b["plan"] == "premium" and b["referral"]["can_enter"] is False
    t = int(__import__("time").time())
    assert 3 * 86400 - 60 < b["premium_until"] - t <= 3 * 86400
    a = client.get("/v1/account", headers=alice).json()
    assert a["plan"] == "premium" and a["referral"]["invited"] == 1

    # Only once per user, and not with a second code.
    carol = register(client, "carol-phone")
    carol_code = client.get("/v1/account", headers=carol).json()["referral"]["code"]
    r = client.post("/v1/redeem", json={"code": carol_code}, headers=bob)
    assert r.status_code == 409 and r.json()["detail"] == "ref_used"
    # Reinstall keeps the account, so the code cannot be entered again either.
    bob = register(client, "bob-phone")
    assert client.post("/v1/redeem", json={"code": carol_code}, headers=bob).json()["detail"] == "ref_used"


def test_referral_only_for_new_installs(env, monkeypatch):
    client, syncer, agent, path = env
    alice = register(client, "alice-phone")
    code = client.get("/v1/account", headers=alice).json()["referral"]["code"]
    old = register(client, "old-phone")
    con = db.connect(path)
    con.execute("UPDATE users SET created_at = created_at - 8 * 86400 WHERE device_id = 'old-phone'")
    acc = client.get("/v1/account", headers=old).json()
    assert acc["referral"]["can_enter"] is False
    assert client.post("/v1/redeem", json={"code": code}, headers=old).json()["detail"] == "ref_too_late"


def test_referral_keeps_trial_and_caps_inviter(env, monkeypatch):
    client, syncer, agent, path = env
    monkeypatch.setattr("app.config.TRIAL_DAYS", 7)
    monkeypatch.setattr("app.config.REFERRAL_MAX", 1)
    alice = register(client, "alice-phone")
    a0 = client.get("/v1/account", headers=alice).json()
    code = a0["referral"]["code"]
    bob = register(client, "bob-phone")
    b = client.post("/v1/redeem", json={"code": code}, headers=bob).json()
    assert b["trial"] is True  # 7 + 3 days, still the free trial
    a1 = client.get("/v1/account", headers=alice).json()
    assert a1["trial"] is True and a1["premium_until"] == a0["premium_until"] + 3 * 86400
    # Over the cap the friend still gets the days, the inviter no more.
    carol = register(client, "carol-phone")
    assert client.post("/v1/redeem", json={"code": code}, headers=carol).status_code == 200
    a2 = client.get("/v1/account", headers=alice).json()
    assert a2["premium_until"] == a1["premium_until"] and a2["referral"]["invited"] == 2


def test_referral_off(env, monkeypatch):
    client, syncer, agent, path = env
    monkeypatch.setattr("app.config.REFERRAL_DAYS", 0)
    h = register(client)
    assert client.get("/v1/account", headers=h).json()["referral"] is None
    assert client.post("/v1/redeem", json={"code": "ABCDEF"}, headers=h).status_code == 404


def test_plans_from_admin_reach_the_app(env, monkeypatch):
    client, syncer, agent, path = env
    h = register(client)
    start = client.get("/v1/account", headers=h).json()["plans"]  # starting prices, before the panel saves any
    assert [(p["days"], p["price"], p["per_month"], p["discount"], p["best"]) for p in start] == [
        (30, 99, 99, 0, False), (90, 249, 83, 16, False), (365, 799, 66, 34, True)]
    a = admin_client(path, monkeypatch)
    a.post("/admin/api/login", json={"username": "boss", "password": "correct horse battery"}, headers=H)
    r = a.post("/admin/api/plans", json={"plans": [{"days": 365, "price": 1490}, {"days": 30, "price": 199},
                                                     {"days": 90, "price": 499}]}, headers=H)
    assert r.status_code == 200 and [p["days"] for p in r.json()["plans"]] == [30, 90, 365]
    acc = client.get("/v1/account", headers=h).json()
    assert acc["currency"] == "₽"
    m, q, y = acc["plans"]
    assert (m["discount"], m["per_month"], m["best"]) == (0, 199, False)
    assert (q["discount"], q["per_month"], q["best"]) == (16, 166, False)
    assert (y["discount"], y["per_month"], y["best"]) == (38, 122, True)
    assert a.get("/admin/api/users/1").json()["plans"][0] == {"days": 30, "price": 199, "stars": 0}
    bad = a.post("/admin/api/plans", json={"plans": [{"days": 30, "price": 1}, {"days": 30, "price": 2}]}, headers=H)
    assert bad.status_code == 400
    assert a.post("/admin/api/plans", json={"plans": []}, headers=H).status_code == 200
    assert client.get("/v1/account", headers=h).json()["plans"] == []


def test_app_update_from_admin(env, monkeypatch):
    client, syncer, agent, path = env
    h = register(client)
    assert client.get("/v1/account", headers=h).json()["update"] is None
    a = admin_client(path, monkeypatch)
    a.post("/admin/api/login", json={"username": "boss", "password": "correct horse battery"}, headers=H)
    assert a.post("/admin/api/app-update", json={"code": 15, "url": "ftp://x"}, headers=H).status_code == 400
    assert a.post("/admin/api/app-update", json={"code": 15, "url": "https://x", "min_code": 16}, headers=H).status_code == 400
    r = a.post("/admin/api/app-update", json={"code": 15, "name": "0.12.0", "url": "https://t.me/sipar/10",
                                              "notes": "Быстрее", "min_code": 12}, headers=H)
    assert r.status_code == 200
    assert client.get("/v1/account", headers=h).json()["update"] == {
        "code": 15, "name": "0.12.0", "url": "https://t.me/sipar/10", "notes": "Быстрее", "min_code": 12}
    assert a.post("/admin/api/app-update", json={"code": 0}, headers=H).json()["update"] is None
    assert client.get("/v1/account", headers=h).json()["update"] is None


def test_announcements_reach_their_audience(env, monkeypatch):
    client, syncer, agent, path = env
    free = register(client, "free-phone")
    paid = register(client, "paid-phone")
    a = admin_client(path, monkeypatch)
    a.post("/admin/api/login", json={"username": "boss", "password": "correct horse battery"}, headers=H)
    a.post("/admin/api/users/2/premium", json={"days": 30, "amount": 99}, headers=H)
    post = lambda **b: a.post("/admin/api/announcements", json=b, headers=H)
    assert post(title="X", button_text="Купить").status_code == 400            # button needs a link
    assert post(title="X", button_text="B", button_url="ftp://x").status_code == 400
    assert post(title="Технические работы", body="С 2 до 3 ночи").status_code == 200
    sale = post(title="Скидка 50%", audience="free", button_text="Купить", button_url="https://t.me/x", push=True).json()["id"]
    post(title="Спасибо!", audience="premium")
    f = client.get("/v1/account", headers=free).json()["announcements"]
    p = client.get("/v1/account", headers=paid).json()["announcements"]
    assert [x["title"] for x in f] == ["Скидка 50%", "Технические работы"]
    assert f[0] == {"id": sale, "title": "Скидка 50%", "body": "", "button_text": "Купить", "button_url": "https://t.me/x", "push": True}
    assert f[1]["push"] is False
    assert [x["title"] for x in p] == ["Спасибо!", "Технические работы"]
    assert a.post(f"/admin/api/announcements/{sale}/stop", headers=H).status_code == 200
    assert [x["title"] for x in client.get("/v1/account", headers=free).json()["announcements"]] == ["Технические работы"]
    listed = a.get("/admin/api/announcements").json()
    assert [x["running"] for x in listed] == [True, False, True]
    con = db.connect(path)
    con.execute("UPDATE announcements SET expires_at = 1")
    assert client.get("/v1/account", headers=free).json()["announcements"] == []


def test_links_from_admin_override_env(env, monkeypatch):
    client, syncer, agent, path = env
    monkeypatch.setattr("app.config.BUY_URL", "https://t.me/env_buy")
    h = register(client)
    acc = client.get("/v1/account", headers=h).json()
    assert acc["buy_url"] == "https://t.me/env_buy" and acc["support_url"] == ""
    a = admin_client(path, monkeypatch)
    a.post("/admin/api/login", json={"username": "boss", "password": "correct horse battery"}, headers=H)
    assert a.post("/admin/api/links", json={"support_url": "javascript:x"}, headers=H).status_code == 400
    r = a.post("/admin/api/links", json={"buy_url": "https://t.me/pay", "support_url": "https://t.me/help",
                                         "share_url": "https://t.me/chan"}, headers=H)
    assert r.json() == {"buy_url": "https://t.me/pay", "support_url": "https://t.me/help", "share_url": "https://t.me/chan"}
    acc = client.get("/v1/account", headers=h).json()
    assert (acc["buy_url"], acc["support_url"], acc["referral"]["share_url"]) == (
        "https://t.me/pay", "https://t.me/help", "https://t.me/chan")
    a.post("/admin/api/links", json={"buy_url": "", "support_url": "https://t.me/help", "share_url": ""}, headers=H)
    assert client.get("/v1/account", headers=h).json()["buy_url"] == ""  # cleared in the panel = off


def test_privacy_page_and_erase(env, monkeypatch):
    client, syncer, agent, path = env
    r = client.get("/privacy")
    assert r.status_code == 200 and "Политика конфиденциальности" in r.text and 'id=delete' in r.text
    assert "default-src 'none'" in r.headers["content-security-policy"]
    assert "Privacy Policy" in client.get("/privacy?lang=en").text
    assert "Сиёсати махфият" in client.get("/privacy?lang=tg").text
    assert "Политика" in client.get("/privacy?lang=xx").text
    a = admin_client(path, monkeypatch)
    a.post("/admin/api/login", json={"username": "boss", "password": "correct horse battery"}, headers=H)
    a.post("/admin/api/links", json={"support_url": "https://t.me/help\"><script>"}, headers=H)
    page = client.get("/privacy").text
    assert "https://t.me/help&quot;&gt;&lt;script&gt;" in page and "<script>" not in page

    h = register(client, "phone-xx-1234")
    client.get("/v1/account", headers=h)
    a.post("/admin/api/users/1/premium", json={"days": 30, "amount": 99, "note": "Иван, Сбер"}, headers=H)
    con = db.connect(path)
    before = con.execute("SELECT * FROM users WHERE id = 1").fetchone()
    u = a.post("/admin/api/users/1/erase", headers=H).json()
    assert u["deleted"] and u["premium_until"] == 0 and u["email"] == "" and u["ref_code"] == ""
    after = con.execute("SELECT * FROM users WHERE id = 1").fetchone()
    assert after["device_id"] == "deleted-1" and after["vless_id"] != before["vless_id"]
    assert after["token_hash"] != before["token_hash"]
    pays = con.execute("SELECT amount, note FROM payments WHERE user_id = 1").fetchall()
    assert [(p["amount"], p["note"]) for p in pays] == [(99, "")]          # totals kept, no names
    assert client.get("/v1/account", headers=h).status_code == 401          # old token dead
    # Same phone again: a fresh account, but no second trial.
    acc = client.get("/v1/account", headers=register(client, "phone-xx-1234")).json()
    assert acc["plan"] == "free"


def test_terms_page(env, tmp_path):
    client = env[0]
    r = client.get("/terms")
    assert r.status_code == 200 and "Условия использования" in r.text and 'id=refund' in r.text
    assert 'href="/privacy"' in r.text and "default-src 'none'" in r.headers["content-security-policy"]
    en = client.get("/terms?lang=en").text
    assert "Terms of Use" in en and 'href="/privacy?lang=en"' in en
    assert "Шартҳои истифода" in client.get("/terms?lang=tg").text
    from app import privacy, terms
    privacy.write_static(str(tmp_path / "terms"), "https://t.me/x", terms.TEXT, terms.UPDATED, privacy_url="../privacy/")
    page = (tmp_path / "terms" / "en.html").read_text()
    assert 'href="../privacy/en.html"' in page and 'href="index.html"' in page and "https://t.me/x" in page
    assert 'href="../privacy/"' in (tmp_path / "terms" / "index.html").read_text()
