"""vless:// share links handed to the app."""
from urllib.parse import quote, urlencode


def flag(country: str) -> str:
    c = (country or "").upper()
    if len(c) != 2 or not c.isalpha():
        return ""
    return "".join(chr(0x1F1E6 + ord(ch) - ord("A")) for ch in c)


def vless_link(node, vless_id: str, via=None) -> str:
    """Link to `node`. With `via` (a relay row) the client dials the relay, which
    forwards raw TCP to the node: Reality keys and SNI stay the node's."""
    q = {
        "encryption": "none",
        "security": "reality",
        "sni": node["sni"],
        "fp": node["fp"] or "chrome",
        "pbk": node["pbk"],
        "sid": node["sid"],
    }
    if node["network"] == "xhttp":
        q.update(type="xhttp", path=node["path"] or "/", mode="auto")
    else:
        q.update(flow=node["flow"], type="tcp")
    host, port = (via["host"], via["port"]) if via is not None else (node["host"], node["port"])
    host = f"[{host}]" if ":" in host else host
    name = f"{flag(node['country'])} {server_name(node, via)}".strip()
    return f"vless://{vless_id}@{host}:{port}?{urlencode(q)}#{quote(name)}"


def server_name(node, via=None) -> str:
    return f"{via['name']} → {node['name']}" if via is not None else node["name"]
