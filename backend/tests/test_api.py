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
