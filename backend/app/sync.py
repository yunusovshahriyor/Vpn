"""Pushes the list of allowed users to every node's agent."""
import asyncio
import hashlib
import json
import logging
import ssl
import time

import httpx

from . import config, db

log = logging.getLogger("sipar.sync")


def desired_users(con, node) -> list[dict]:
    """Who may use this node right now."""
    t = db.now()
    active_since = t - config.INACTIVE_DAYS * 86400
    if node["tier"] == "premium":
        rows = con.execute(
            "SELECT id, vless_id FROM users WHERE banned = 0 AND premium_until > ? ORDER BY id", (t,)
        ).fetchall()
    else:
        # Everyone recently active, premium or not.
        rows = con.execute(
            "SELECT id, vless_id FROM users WHERE banned = 0 AND (last_seen >= ? OR premium_until > ?) ORDER BY id",
            (active_since, t),
        ).fetchall()
    return [{"email": f"sipar-{r['id']}", "id": r["vless_id"]} for r in rows]


def node_ssl_context(cert_pem: str) -> ssl.SSLContext:
    """Trust exactly the agent's self-signed certificate (its IP is in the SAN)."""
    ctx = ssl.create_default_context(cadata=cert_pem)
    ctx.minimum_version = ssl.TLSVersion.TLSv1_2
    return ctx


class Syncer:
    def __init__(self, db_path: str | None = None, transport: httpx.AsyncBaseTransport | None = None):
        self.db_path = db_path
        self.transport = transport          # tests inject a mock transport
        self.wake = asyncio.Event()
        self._pushed: dict[int, tuple[str, float]] = {}  # node id -> (hash, time)

    def kick(self) -> None:
        self.wake.set()

    async def push(self, node, users: list[dict]) -> dict:
        kwargs = {"timeout": 30}
        if self.transport is not None:
            kwargs["transport"] = self.transport
        else:
            kwargs["verify"] = node_ssl_context(node["agent_cert"])
        async with httpx.AsyncClient(**kwargs) as client:
            r = await client.put(
                f"{node['agent_url'].rstrip('/')}/users",
                content=json.dumps({"users": users}),
                headers={"Authorization": f"Bearer {node['agent_token']}", "Content-Type": "application/json"},
            )
            r.raise_for_status()
            return r.json()

    async def sync_once(self) -> None:
        con = db.connect(self.db_path)
        try:
            nodes = con.execute("SELECT * FROM nodes WHERE enabled = 1").fetchall()
            for node in nodes:
                users = desired_users(con, node)
                digest = hashlib.sha256(json.dumps(users).encode()).hexdigest()
                last = self._pushed.get(node["id"])
                if last and last[0] == digest and time.time() - last[1] < config.FORCE_PUSH_EVERY:
                    continue
                try:
                    result = await self.push(node, users)
                    self._pushed[node["id"]] = (digest, time.time())
                    err = result.get("live_error") or ""
                    con.execute(
                        "UPDATE nodes SET last_sync = ?, last_error = ?, user_count = ? WHERE id = ?",
                        (db.now(), err, len(users), node["id"]),
                    )
                    if result.get("added") or result.get("removed"):
                        log.info("node %s: +%s -%s (%s users)", node["name"], result.get("added"), result.get("removed"), len(users))
                except Exception as e:  # keep going with the other nodes
                    log.warning("node %s sync failed: %s", node["name"], e)
                    con.execute("UPDATE nodes SET last_error = ? WHERE id = ?", (str(e)[:300], node["id"]))
        finally:
            con.close()

    async def run(self) -> None:
        while True:
            try:
                await self.sync_once()
            except Exception:
                log.exception("sync loop error")
            self.wake.clear()
            try:
                await asyncio.wait_for(self.wake.wait(), timeout=config.SYNC_INTERVAL)
            except asyncio.TimeoutError:
                pass
