"""vless:// share links handed to the app."""
from urllib.parse import quote, urlencode


def flag(country: str) -> str:
    c = (country or "").upper()
    if len(c) != 2 or not c.isalpha():
        return ""
    return "".join(chr(0x1F1E6 + ord(ch) - ord("A")) for ch in c)


def vless_link(node, vless_id: str) -> str:
    q = urlencode({
        "encryption": "none",
        "flow": node["flow"],
        "security": "reality",
        "sni": node["sni"],
        "fp": "chrome",
        "pbk": node["pbk"],
        "sid": node["sid"],
        "type": "tcp",
    })
    host = f"[{node['host']}]" if ":" in node["host"] else node["host"]
    name = f"{flag(node['country'])} {node['name']}".strip()
    return f"vless://{vless_id}@{host}:{node['port']}?{q}#{quote(name)}"
