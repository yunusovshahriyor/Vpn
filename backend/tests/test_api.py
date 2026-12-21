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
