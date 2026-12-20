"""
Admin commands (run on the backend server):

  sipar-admin add-node <node-string> --name Amsterdam --country NL --tier free
  sipar-admin nodes
  sipar-admin node-enable <id> | node-disable <id> | node-delete <id>
  sipar-admin node-set <id> [--name ..] [--country ..] [--tier free|premium] [--fp chrome|firefox|safari|...]
                            [--direct on|off]      off = hide the direct route, offer only relays
  sipar-admin add-relay <node-id> --host <ru-ip> [--port 443] [--name Moscow]
  sipar-admin relays
  sipar-admin relay-enable <id> | relay-disable <id> | relay-delete <id>
  sipar-admin codes --days 30 --count 10 [--note "batch for Telegram"]
  sipar-admin list-codes [--unused]
  sipar-admin stats
  sipar-admin user <id>              show a user
  sipar-admin give <id> --days 30 [--amount 199] [--note "SBP"]   grant premium by hand
  sipar-admin set-admin [--username admin]   login for the web panel https://<server>:8443/admin
  sipar-admin ban <id> | unban <id>

<node-string> is printed by `install.sh install` on the VPN server.
A relay is a VPS inside Russia set up with `install.sh relay --to <exit-ip>`.
"""
import argparse
import base64
import datetime as dt
import getpass
import json
import os
import sys

from . import db


FINGERPRINTS = ["chrome", "firefox", "safari", "edge", "ios", "android", "random", "randomized"]


def fmt_time(ts: int) -> str:
    return dt.datetime.fromtimestamp(ts).strftime("%Y-%m-%d %H:%M") if ts else "-"


def parse_node_string(s: str) -> dict:
    try:
        d = json.loads(base64.b64decode(s.strip() + "==="))
    except Exception:
        sys.exit("Invalid node string: copy the whole SIPAR-NODE line printed by install.sh")
    for k in ("host", "port", "sni", "pbk", "sid", "agent_url", "agent_token", "agent_cert"):
        if k not in d:
            sys.exit(f"Node string is missing {k}")
    return d


def main(argv=None):
    p = argparse.ArgumentParser(prog="sipar-admin", description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)

    a = sub.add_parser("add-node"); a.add_argument("node_string"); a.add_argument("--name", required=True)
    a.add_argument("--country", default=""); a.add_argument("--tier", choices=["free", "premium"], required=True)
    sub.add_parser("nodes")
    for c in ("node-enable", "node-disable", "node-delete", "relay-enable", "relay-disable", "relay-delete"):
        sub.add_parser(c).add_argument("id", type=int)
    ns = sub.add_parser("node-set"); ns.add_argument("id", type=int); ns.add_argument("--name")
    ns.add_argument("--country"); ns.add_argument("--tier", choices=["free", "premium"])
    ns.add_argument("--fp", choices=FINGERPRINTS); ns.add_argument("--direct", choices=["on", "off"])
    ar = sub.add_parser("add-relay"); ar.add_argument("node_id", type=int); ar.add_argument("--host", required=True)
    ar.add_argument("--port", type=int, default=443); ar.add_argument("--name", default="RU")
    sub.add_parser("relays")
    c = sub.add_parser("codes"); c.add_argument("--days", type=int, required=True)
    c.add_argument("--count", type=int, default=1); c.add_argument("--note", default="")
    lc = sub.add_parser("list-codes"); lc.add_argument("--unused", action="store_true")
    sub.add_parser("stats")
    sub.add_parser("user").add_argument("id", type=int)
    g = sub.add_parser("give"); g.add_argument("id", type=int); g.add_argument("--days", type=int, required=True)
    g.add_argument("--amount", type=int, default=0); g.add_argument("--note", default="")
    sa = sub.add_parser("set-admin"); sa.add_argument("--username", default="admin")
    sub.add_parser("ban").add_argument("id", type=int)
    sub.add_parser("unban").add_argument("id", type=int)

    args = p.parse_args(argv)
    con = db.connect()
    db.init(con)
    t = db.now()

    if args.cmd == "add-node":
        d = parse_node_string(args.node_string)
        cur = con.execute(
            "INSERT INTO nodes (name, country, tier, host, port, sni, pbk, sid, flow, network, path,"
            " agent_url, agent_token, agent_cert) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            (args.name, args.country.upper(), args.tier, d["host"], int(d["port"]), d["sni"], d["pbk"], d["sid"],
             d.get("flow", "xtls-rprx-vision"), d.get("network", "tcp"), d.get("path", ""),
             d["agent_url"], d["agent_token"], d["agent_cert"]),
        )
        print(f"Node #{cur.lastrowid} added ({args.tier}, {d.get('network', 'tcp')}). Users are pushed to it within ~30 s.")

    elif args.cmd == "nodes":
        rows = con.execute("SELECT * FROM nodes ORDER BY id").fetchall()
        if not rows:
            print("No nodes yet. Add one with: sipar-admin add-node <node-string> --name ... --tier free")
        for n in rows:
            state = "on " if n["enabled"] else "off"
            err = f"  ERROR: {n['last_error']}" if n["last_error"] else ""
            direct = "" if n["direct"] else "  direct=off"
            print(f"#{n['id']:<3} [{state}] {n['tier']:<7} {n['country']:<2} {n['name']:<18} {n['host']}:{n['port']}"
                  f"  {n['network']}/{n['fp']}  users={n['user_count']}  synced={fmt_time(n['last_sync'])}{direct}{err}")
            for r in con.execute("SELECT * FROM relays WHERE node_id = ? ORDER BY id", (n["id"],)):
                print(f"       relay #{r['id']} [{'on ' if r['enabled'] else 'off'}] {r['name']:<12} {r['host']}:{r['port']}")

    elif args.cmd == "node-set":
        if con.execute("SELECT 1 FROM nodes WHERE id = ?", (args.id,)).fetchone() is None:
            sys.exit("No such node")
        changes = {"name": args.name, "country": args.country.upper() if args.country else None,
                   "tier": args.tier, "fp": args.fp,
                   "direct": None if args.direct is None else int(args.direct == "on")}
        changes = {k: v for k, v in changes.items() if v is not None}
        if not changes:
            sys.exit("Nothing to change")
        con.execute(f"UPDATE nodes SET {', '.join(f'{k} = ?' for k in changes)} WHERE id = ?", (*changes.values(), args.id))
        print("OK")

    elif args.cmd == "add-relay":
        n = con.execute("SELECT name FROM nodes WHERE id = ?", (args.node_id,)).fetchone()
        if n is None:
            sys.exit("No such node: see `sipar-admin nodes`")
        if not 1 <= args.port <= 65535:
            sys.exit("Bad port")
        cur = con.execute("INSERT INTO relays (node_id, name, host, port) VALUES (?, ?, ?, ?)",
                          (args.node_id, args.name, args.host.strip("[]"), args.port))
        print(f"Relay #{cur.lastrowid} added: {args.name} → {n['name']} via {args.host}:{args.port}")

    elif args.cmd == "relays":
        rows = con.execute("SELECT r.*, n.name AS node_name FROM relays r JOIN nodes n ON n.id = r.node_id ORDER BY r.id")
        found = False
        for r in rows:
            found = True
            print(f"#{r['id']:<3} [{'on ' if r['enabled'] else 'off'}] {r['name']:<12} {r['host']}:{r['port']}"
                  f"  → node #{r['node_id']} {r['node_name']}")
        if not found:
            print("No relays. Set one up with `install.sh relay --to <exit-ip>` on a VPS in Russia.")

    elif args.cmd in ("relay-enable", "relay-disable"):
        con.execute("UPDATE relays SET enabled = ? WHERE id = ?", (1 if args.cmd == "relay-enable" else 0, args.id))
        print("OK")

    elif args.cmd == "relay-delete":
        con.execute("DELETE FROM relays WHERE id = ?", (args.id,))
        print("Deleted")

    elif args.cmd in ("node-enable", "node-disable"):
        con.execute("UPDATE nodes SET enabled = ? WHERE id = ?", (1 if args.cmd == "node-enable" else 0, args.id))
        print("OK")

    elif args.cmd == "node-delete":
        con.execute("DELETE FROM nodes WHERE id = ?", (args.id,))
        print("Deleted (users stay on that server until you reinstall or clean it).")

    elif args.cmd == "codes":
        if not 1 <= args.count <= 1000 or not 1 <= args.days <= 3650:
            sys.exit("count must be 1..1000, days 1..3650")
        made = []
        while len(made) < args.count:
            code = db.new_code()
            try:
                con.execute("INSERT INTO codes (code, days, created_at, note) VALUES (?, ?, ?, ?)",
                            (code, args.days, t, args.note))
                made.append(code)
            except Exception:
                continue  # extremely unlikely collision
        print(f"{len(made)} code(s), {args.days} days each:")
        print("\n".join(made))

    elif args.cmd == "list-codes":
        q = "SELECT * FROM codes" + (" WHERE redeemed_by IS NULL" if args.unused else "") + " ORDER BY created_at DESC"
        for r in con.execute(q):
            used = f"used by #{r['redeemed_by']} {fmt_time(r['redeemed_at'])}" if r["redeemed_by"] else "unused"
            print(f"{r['code']}  {r['days']:>4}d  {used:<30} {r['note']}")

    elif args.cmd == "stats":
        q = lambda sql, *a: con.execute(sql, a).fetchone()[0]
        print(f"Users total:        {q('SELECT COUNT(*) FROM users')}")
        print(f"Active 24h:         {q('SELECT COUNT(*) FROM users WHERE last_seen >= ?', t - 86400)}")
        print(f"Active 30d:         {q('SELECT COUNT(*) FROM users WHERE last_seen >= ?', t - 30 * 86400)}")
        print(f"New today:          {q('SELECT COUNT(*) FROM users WHERE created_at >= ?', t - 86400)}")
        print(f"Premium now:        {q('SELECT COUNT(*) FROM users WHERE premium_until > ?', t)}")
        print(f"Codes unused/used:  {q('SELECT COUNT(*) FROM codes WHERE redeemed_by IS NULL')}"
              f"/{q('SELECT COUNT(*) FROM codes WHERE redeemed_by IS NOT NULL')}")
        print(f"Nodes enabled:      {q('SELECT COUNT(*) FROM nodes WHERE enabled = 1')}")

    elif args.cmd == "user":
        u = con.execute("SELECT * FROM users WHERE id = ?", (args.id,)).fetchone()
        if not u:
            sys.exit("No such user")
        print(f"#{u['id']} created {fmt_time(u['created_at'])}, last seen {fmt_time(u['last_seen'])}")
        print(f"premium until {fmt_time(u['premium_until']) if u['premium_until'] > t else '-'}, banned={bool(u['banned'])}")

    elif args.cmd == "give":
        try:
            until = db.grant_premium(con, args.id, args.days, args.amount, args.note, source="cli")
        except KeyError:
            sys.exit("No such user")
        print(f"Premium until {fmt_time(until)}" if until else "Premium removed")

    elif args.cmd == "set-admin":
        username = args.username.strip()
        if not username:
            sys.exit("Username must not be empty")
        password = getpass.getpass("New admin password (at least 10 characters): ")
        if len(password) < 10:
            sys.exit("Too short: use at least 10 characters")
        if getpass.getpass("Repeat it: ") != password:
            sys.exit("The two passwords differ")
        db.set_setting(con, "admin_user", username)
        db.set_setting(con, "admin_password", db.hash_password(password))
        con.execute("DELETE FROM admin_sessions")   # log out everywhere
        ip = os.environ.get("SIPAR_PUBLIC_IP", "<server-ip>")
        port = os.environ.get("SIPAR_PORT", "8443")
        print(f"Saved. Open https://{ip}:{port}/admin and log in as '{username}'.")

    elif args.cmd in ("ban", "unban"):
        con.execute("UPDATE users SET banned = ? WHERE id = ?", (1 if args.cmd == "ban" else 0, args.id))
        print("OK (applied to servers within ~30 s)")


if __name__ == "__main__":
    main()
