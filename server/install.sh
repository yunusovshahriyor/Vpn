#!/usr/bin/env bash
# Sipar VPN — Xray VLESS + Reality server installer (Ubuntu 22.04/24.04, Debian 12).
# Also installs the Sipar node agent, which lets the backend add/remove users.
#
#   sudo bash install.sh install [--sni www.microsoft.com] [--port 443] [--limit 100mbit]
#   sudo bash install.sh node-string         # print the line for `sipar-admin add-node` again
#   sudo bash install.sh add-user <name>     # new key (one per follower / device)
#   sudo bash install.sh del-user <name>
#   sudo bash install.sh list                # print all links again
#
# Each user gets their own UUID, so a single key can be revoked without
# touching the others. Links are printed as text and as a QR code.
set -euo pipefail

RAW_BASE=${SIPAR_RAW_BASE:-https://raw.githubusercontent.com/yunusovshahriyor/Vpn/ccr-d5efb66f-tp8cp4}
CONF=${SIPAR_CONF:-/usr/local/etc/xray/config.json}
AGENT_PORT=8444
LIMIT=""
STATE=${SIPAR_STATE:-/usr/local/etc/xray/sipar.env}
SNI=www.microsoft.com
PORT=443

die() { echo "Error: $*" >&2; exit 1; }
[[ $EUID -eq 0 ]] || die "run as root (sudo)"

need_tools() {
  apt-get update -qq
  DEBIAN_FRONTEND=noninteractive apt-get install -y -qq curl jq qrencode openssl ca-certificates >/dev/null
}

public_ip() {
  curl -4 -fsS --max-time 5 https://api.ipify.org || curl -4 -fsS --max-time 5 https://ifconfig.me
}

link_for() { # $1=uuid $2=name
  # shellcheck disable=SC1090
  source "$STATE"
  local name; name=$(jq -rn --arg s "$2" '$s|@uri')
  echo "vless://$1@$IP:$PORT?encryption=none&flow=xtls-rprx-vision&security=reality&sni=$SNI&fp=chrome&pbk=$PUB&sid=$SID&type=tcp#$name"
}

show() { # $1=uuid $2=name
  local l; l=$(link_for "$1" "$2")
  echo; echo "=== $2 ==="; echo "$l"; qrencode -t ansiutf8 "$l"
}

cmd_install() {
  while [[ $# -gt 0 ]]; do
    case $1 in
      --sni) SNI=$2; shift 2 ;;
      --port) PORT=$2; shift 2 ;;
      --limit) LIMIT=$2; shift 2 ;;
      *) die "unknown option $1" ;;
    esac
  done
  need_tools
  echo "Installing Xray..."
  bash -c "$(curl -fsSL https://github.com/XTLS/Xray-install/raw/main/install-release.sh)" @ install >/dev/null

  local keys priv pub sid uuid ip
  keys=$(xray x25519)
  priv=$(echo "$keys" | grep -i 'private' | awk '{print $NF}')
  pub=$(echo "$keys" | grep -iE 'public|password' | head -1 | awk '{print $NF}')
  sid=$(openssl rand -hex 8)
  uuid=$(xray uuid)
  ip=$(public_ip)
  [[ -n $priv && -n $pub && -n $ip ]] || die "could not generate keys or detect IP"

  cat > "$STATE" <<ENV
IP=$ip
PORT=$PORT
SNI=$SNI
PUB=$pub
SID=$sid
ENV
  chmod 600 "$STATE"

  cat > "$CONF" <<JSON
{
  "log": { "loglevel": "warning" },
  "api": { "tag": "api", "listen": "127.0.0.1:10085", "services": ["HandlerService", "StatsService"] },
  "inbounds": [{
    "listen": "0.0.0.0", "port": $PORT, "protocol": "vless", "tag": "vless-in",
    "settings": { "clients": [{ "id": "$uuid", "flow": "xtls-rprx-vision", "email": "admin" }], "decryption": "none" },
    "streamSettings": {
      "network": "tcp", "security": "reality",
      "realitySettings": { "dest": "$SNI:443", "serverNames": ["$SNI"], "privateKey": "$priv", "shortIds": ["$sid"] }
    },
    "sniffing": { "enabled": true, "destOverride": ["http", "tls", "quic"], "routeOnly": true }
  }],
  "outbounds": [
    { "protocol": "freedom", "tag": "direct" },
    { "protocol": "blackhole", "tag": "block" }
  ],
  "routing": { "rules": [
    { "type": "field", "ip": ["geoip:private"], "outboundTag": "block" },
    { "type": "field", "protocol": ["bittorrent"], "outboundTag": "block" }
  ]}
}
JSON
  chmod 644 "$CONF"
  xray run -test -c "$CONF" >/dev/null || die "generated config is invalid"

  # Kernel tuning for throughput.
  cat > /etc/sysctl.d/99-sipar.conf <<SYS
net.core.default_qdisc=fq
net.ipv4.tcp_congestion_control=bbr
SYS
  sysctl --system >/dev/null 2>&1 || true

  if command -v ufw >/dev/null && ufw status | grep -q active; then ufw allow "$PORT"/tcp >/dev/null; fi
  systemctl enable --now xray >/dev/null 2>&1
  systemctl restart xray
  install_agent
  [[ -n $LIMIT ]] && install_limit "$LIMIT"
  echo "Xray is running on port $PORT (mask: $SNI)."
  show "$uuid" "admin"
  echo; echo "Manual use: copy the link above, then in Sipar VPN: Settings → Own key."
  cmd_node_string
}

install_agent() {
  echo "Installing Sipar node agent..."
  mkdir -p /opt/sipar /etc/sipar
  curl -fsSL "$RAW_BASE/node/agent.py" -o /opt/sipar/agent.py
  # shellcheck disable=SC1090
  source "$STATE"
  if [[ ! -f /etc/sipar/agent.crt ]]; then
    openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -days 3650 \
      -keyout /etc/sipar/agent.key -out /etc/sipar/agent.crt -subj "/CN=sipar-agent" \
      -addext "subjectAltName=IP:$IP" 2>/dev/null
    chmod 600 /etc/sipar/agent.key
  fi
  if [[ ! -f /etc/sipar/agent.env ]]; then
    echo "AGENT_TOKEN=$(openssl rand -hex 24)" > /etc/sipar/agent.env
    echo "AGENT_PORT=$AGENT_PORT" >> /etc/sipar/agent.env
    chmod 600 /etc/sipar/agent.env
  fi
  cat > /etc/systemd/system/sipar-agent.service <<UNIT
[Unit]
Description=Sipar VPN node agent
After=network-online.target xray.service

[Service]
EnvironmentFile=/etc/sipar/agent.env
ExecStart=/usr/bin/python3 /opt/sipar/agent.py
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
UNIT
  systemctl daemon-reload
  systemctl enable --now sipar-agent >/dev/null 2>&1
  systemctl restart sipar-agent
  if command -v ufw >/dev/null && ufw status | grep -q active; then ufw allow "$AGENT_PORT"/tcp >/dev/null; fi
}

# Shapes all outgoing traffic of a free server with CAKE: total cap, fair share per user.
install_limit() {
  local rate=$1 dev
  dev=$(ip route show default | awk '{print $5; exit}')
  cat > /etc/systemd/system/sipar-limit.service <<UNIT
[Unit]
Description=Sipar bandwidth limit ($rate on $dev)
After=network-online.target

[Service]
Type=oneshot
RemainAfterExit=yes
ExecStart=/sbin/tc qdisc replace dev $dev root cake bandwidth $rate dual-dsthost
ExecStop=/sbin/tc qdisc del dev $dev root

[Install]
WantedBy=multi-user.target
UNIT
  systemctl daemon-reload
  systemctl enable --now sipar-limit >/dev/null 2>&1 && echo "Bandwidth limit: $rate on $dev"
}

cmd_node_string() {
  # shellcheck disable=SC1090
  source "$STATE"
  # shellcheck disable=SC1091
  source /etc/sipar/agent.env
  local ns
  ns=$(jq -cn --arg host "$IP" --argjson port "$PORT" --arg sni "$SNI" --arg pbk "$PUB" --arg sid "$SID" \
    --arg url "https://$IP:$AGENT_PORT" --arg tok "$AGENT_TOKEN" --rawfile cert /etc/sipar/agent.crt \
    '{host:$host,port:$port,sni:$sni,pbk:$pbk,sid:$sid,flow:"xtls-rprx-vision",agent_url:$url,agent_token:$tok,agent_cert:$cert}' \
    | base64 -w0)
  echo
  echo "=== Node string (keep it secret) — on the backend server run: ==="
  echo "sipar-admin add-node $ns --name \"City\" --country NL --tier free"
}

cmd_add_user() {
  local name=${1:?name required} uuid tmp
  jq -e --arg n "$name" '.inbounds[0].settings.clients[] | select(.email==$n)' "$CONF" >/dev/null && die "user $name exists"
  uuid=$(xray uuid); tmp=$(mktemp)
  jq --arg id "$uuid" --arg n "$name" \
    '.inbounds[0].settings.clients += [{"id":$id,"flow":"xtls-rprx-vision","email":$n}]' "$CONF" > "$tmp"
  install -m 644 "$tmp" "$CONF"; rm -f "$tmp"
  systemctl restart xray
  show "$uuid" "$name"
}

cmd_del_user() {
  local name=${1:?name required} tmp; tmp=$(mktemp)
  jq --arg n "$name" '.inbounds[0].settings.clients |= map(select(.email != $n))' "$CONF" > "$tmp"
  install -m 644 "$tmp" "$CONF"; rm -f "$tmp"
  systemctl restart xray
  echo "Removed $name"
}

cmd_list() {
  jq -r '.inbounds[0].settings.clients[] | "\(.id) \(.email)"' "$CONF" | while read -r id name; do
    echo "$name: $(link_for "$id" "$name")"
  done
}

case ${1:-} in
  install) shift; cmd_install "$@" ;;
  add-user) shift; cmd_add_user "$@" ;;
  del-user) shift; cmd_del_user "$@" ;;
  list) cmd_list ;;
  node-string) cmd_node_string ;;
  *) sed -n '2,15p' "$0"; exit 1 ;;
esac
