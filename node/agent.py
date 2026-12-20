#!/usr/bin/env python3
"""
Sipar node agent: keeps the VLESS users of the local Xray in sync with the backend.

Runs on every VPN server next to Xray. The backend PUTs the full list of users
that may use this node; the agent adds / removes the difference through the
Xray API (no restart, open connections stay up) and writes the list into
config.json so it survives restarts.

Only users whose email starts with "sipar-" are managed; users you add by hand
(install.sh add-user) are never touched.

Standard library only. Configuration via environment (see /etc/sipar/agent.env):
  AGENT_TOKEN   shared secret, required
  AGENT_PORT    default 8444
  AGENT_CERT / AGENT_KEY   TLS certificate (self-signed, pinned by the backend)
  XRAY_CONFIG   default /usr/local/etc/xray/config.json
  XRAY_BIN      default xray
  XRAY_API      default 127.0.0.1:10085
  INBOUND_TAG   default vless-in
"""
import hmac
import json
import os
import ssl
import subprocess
import sys
import tempfile
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PREFIX = "sipar-"
TOKEN = os.environ.get("AGENT_TOKEN", "")
PORT = int(os.environ.get("AGENT_PORT", "8444"))
CERT = os.environ.get("AGENT_CERT", "/etc/sipar/agent.crt")
KEY = os.environ.get("AGENT_KEY", "/etc/sipar/agent.key")
CONFIG = os.environ.get("XRAY_CONFIG", "/usr/local/etc/xray/config.json")
XRAY = os.environ.get("XRAY_BIN", "xray")
API = os.environ.get("XRAY_API", "127.0.0.1:10085")
TAG = os.environ.get("INBOUND_TAG", "vless-in")
FLOW_OVERRIDE = os.environ.get("VLESS_FLOW")  # normally derived from the inbound's transport

lock = threading.Lock()


def log(*a):
    print(*a, file=sys.stderr, flush=True)


def load_config():
    with open(CONFIG) as f:
        return json.load(f)


def inbound(cfg):
    for inb in cfg.get("inbounds", []):
        if inb.get("tag") == TAG:
            return inb
    raise RuntimeError(f"inbound with tag {TAG!r} not found in {CONFIG}")


def flow_for(inb):
    """Vision works only over raw TCP; XHTTP and others need an empty flow."""
    if FLOW_OVERRIDE is not None:
        return FLOW_OVERRIDE
    net = (inb.get("streamSettings") or {}).get("network", "tcp")
    return "xtls-rprx-vision" if net in ("tcp", "raw") else ""


def client(uid, email, flow):
    c = {"id": uid, "email": email}
    if flow:
        c["flow"] = flow
    return c


def save_config(cfg):
    d = os.path.dirname(CONFIG)
    fd, tmp = tempfile.mkstemp(dir=d, prefix=".config.", suffix=".json")
    with os.fdopen(fd, "w") as f:
        json.dump(cfg, f, indent=2)
    os.chmod(tmp, 0o644)
    os.replace(tmp, CONFIG)


def xray_api(cmd, args):
    # Flags must come before positional arguments (file names / emails).
    r = subprocess.run([XRAY, "api", cmd, f"--server={API}", *args], capture_output=True, text=True, timeout=60)
    if r.returncode != 0:
        raise RuntimeError((r.stderr or r.stdout).strip()[:500])
    return r.stdout


def apply(users):
    """users: [{"email": "sipar-12", "id": "<uuid>"}] -> stats dict."""
    wanted = {}
    for u in users:
        email, uid = str(u["email"]), str(u["id"])
        if not email.startswith(PREFIX):
            raise ValueError(f"email must start with {PREFIX}")
        wanted[email] = uid

    with lock:
        cfg = load_config()
        inb = inbound(cfg)
        flow = flow_for(inb)
        clients = inb["settings"].setdefault("clients", [])
        current = {c["email"]: c["id"] for c in clients if str(c.get("email", "")).startswith(PREFIX)}

        remove = [e for e, uid in current.items() if wanted.get(e) != uid]   # gone or key changed
        add = [e for e, uid in wanted.items() if current.get(e) != uid]

        live_error = None
        try:
            for i in range(0, len(remove), 200):
                xray_api("rmu", [f"-tag={TAG}", *remove[i:i + 200]])
            if add:
                payload = {"inbounds": [{
                    # Xray validates the snippet as an inbound, so it needs a port.
                    "tag": TAG, "protocol": "vless", "port": inb.get("port", 443),
                    "settings": {"decryption": "none", "clients": [
                        client(wanted[e], e, flow) for e in add]},
                }]}
                with tempfile.NamedTemporaryFile("w", suffix=".json", delete=False) as f:
                    json.dump(payload, f)
                    path = f.name
                try:
                    out = xray_api("adu", [path])
                    # `xray api adu` exits 0 even when it fails: check what it reports.
                    if f"Added {len(add)} user" not in out:
                        raise RuntimeError(out.strip()[-300:])
                finally:
                    os.unlink(path)
        except Exception as e:  # Xray down: the config below still takes effect on its next start
            live_error = str(e)
            log("xray api:", live_error)

        manual = [c for c in clients if not str(c.get("email", "")).startswith(PREFIX)]
        inb["settings"]["clients"] = manual + [client(uid, e, flow) for e, uid in sorted(wanted.items())]
        if add or remove:
            save_config(cfg)
        return {"added": len(add), "removed": len(remove), "total": len(wanted), "live_error": live_error}


class Handler(BaseHTTPRequestHandler):
    server_version = "sipar-agent"

    def _reply(self, code, obj):
        body = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _authorized(self):
        got = self.headers.get("Authorization", "").removeprefix("Bearer ").strip()
        return bool(TOKEN) and hmac.compare_digest(got, TOKEN)

    def do_GET(self):
        if not self._authorized():
            return self._reply(401, {"error": "unauthorized"})
        if self.path == "/health":
            try:
                n = len([c for c in inbound(load_config())["settings"].get("clients", [])
                         if str(c.get("email", "")).startswith(PREFIX)])
                return self._reply(200, {"ok": True, "users": n})
            except Exception as e:
                return self._reply(500, {"ok": False, "error": str(e)})
        self._reply(404, {"error": "not found"})

    def do_PUT(self):
        if not self._authorized():
            return self._reply(401, {"error": "unauthorized"})
        if self.path != "/users":
            return self._reply(404, {"error": "not found"})
        try:
            n = int(self.headers.get("Content-Length", "0"))
            if n > 50 * 1024 * 1024:
                return self._reply(413, {"error": "too large"})
            data = json.loads(self.rfile.read(n))
            self._reply(200, apply(data["users"]))
        except (ValueError, KeyError, TypeError) as e:
            self._reply(400, {"error": str(e)})
        except Exception as e:
            log("apply failed:", e)
            self._reply(500, {"error": str(e)})

    def log_message(self, fmt, *args):
        pass


def main():
    if not TOKEN:
        sys.exit("AGENT_TOKEN is not set")
    srv = ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.minimum_version = ssl.TLSVersion.TLSv1_2
    ctx.load_cert_chain(CERT, KEY)
    srv.socket = ctx.wrap_socket(srv.socket, server_side=True)
    log(f"sipar agent listening on :{PORT}, managing {CONFIG} [{TAG}]")
    srv.serve_forever()


if __name__ == "__main__":
    main()
