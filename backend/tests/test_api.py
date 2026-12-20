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
