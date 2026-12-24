#!/usr/bin/env bash
# Sipar VPN — backend (API + admin tool) installer. Ubuntu 22.04/24.04, Debian 12.
# Can run on the same VPS as a VPN node (ports: Xray 443, agent 8444, API 8443).
#
#   sudo bash install-backend.sh install [--port 8443] [--buy-url https://t.me/your_bot] [--support-url ...]
#   sudo bash install-backend.sh update      # fetch the latest backend code, keep data
#   sudo bash install-backend.sh info        # print API URL and certificate pin again
#
# Data: /var/lib/sipar/sipar.db   Config: /etc/sipar/backend.env   Admin: sipar-admin
set -euo pipefail

RAW_BASE=${SIPAR_RAW_BASE:-https://raw.githubusercontent.com/yunusovshahriyor/Vpn/ccr-d5efb66f-tp8cp4}
DIR=/opt/sipar/backend
ENV=/etc/sipar/backend.env
PORT=8443
BUY_URL=""
SUPPORT_URL=""
FILES="requirements.txt app/__init__.py app/config.py app/db.py app/links.py app/sync.py app/main.py app/cli.py app/admin.py app/admin_ui.py app/google_auth.py app/privacy.py app/terms.py app/bot.py"

die() { echo "Error: $*" >&2; exit 1; }
[[ $EUID -eq 0 ]] || die "run as root (sudo)"

public_ip() {
  curl -4 -fsS --max-time 5 https://api.ipify.org || curl -4 -fsS --max-time 5 https://ifconfig.me
}

fetch_code() {
  mkdir -p "$DIR/app"
  for f in $FILES; do curl -fsSL "$RAW_BASE/backend/$f" -o "$DIR/$f"; done
  [[ -d $DIR/venv ]] || python3 -m venv "$DIR/venv"
  "$DIR/venv/bin/pip" install -q --upgrade pip
  "$DIR/venv/bin/pip" install -q -r "$DIR/requirements.txt"
}

cmd_info() {
  # shellcheck disable=SC1090
  source "$ENV"
  local pin
  pin=$(openssl x509 -in /etc/sipar/backend.crt -outform der | openssl dgst -sha256 -binary | base64)
  echo
  echo "=== Put these into the Android project (gradle.properties or local.properties) ==="
  echo "sipar.apiUrl=https://$SIPAR_PUBLIC_IP:$SIPAR_PORT"
  echo "sipar.apiPin=$pin"
  echo
  echo "Web panel: https://$SIPAR_PUBLIC_IP:$SIPAR_PORT/admin   (set its login once: sipar-admin set-admin)"
  echo "Terminal:  sipar-admin stats | nodes | codes --days 30 --count 10"
}

cmd_install() {
  while [[ $# -gt 0 ]]; do
    case $1 in
      --port) PORT=$2; shift 2 ;;
      --buy-url) BUY_URL=$2; shift 2 ;;
      --support-url) SUPPORT_URL=$2; shift 2 ;;
      *) die "unknown option $1" ;;
    esac
  done
  apt-get update -qq
  DEBIAN_FRONTEND=noninteractive apt-get install -y -qq python3 python3-venv curl openssl jq >/dev/null
  fetch_code

  local ip; ip=$(public_ip)
  [[ -n $ip ]] || die "could not detect public IP"
  mkdir -p /etc/sipar /var/lib/sipar
  if [[ ! -f /etc/sipar/backend.crt ]]; then
    # Self-signed, 10 years. The app pins this exact certificate, so no domain is needed.
    openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -days 3650 \
      -keyout /etc/sipar/backend.key -out /etc/sipar/backend.crt -subj "/CN=sipar-backend" \
      -addext "subjectAltName=IP:$ip" 2>/dev/null
    chmod 600 /etc/sipar/backend.key
  fi
  cat > "$ENV" <<ENV
SIPAR_DB=/var/lib/sipar/sipar.db
SIPAR_PORT=$PORT
SIPAR_PUBLIC_IP=$ip
SIPAR_BUY_URL=$BUY_URL
SIPAR_SUPPORT_URL=$SUPPORT_URL
SIPAR_TRIAL_DAYS=7
SIPAR_GOOGLE_CLIENT_ID=
SIPAR_BOT_TOKEN=
SIPAR_REFERRAL_DAYS=3
SIPAR_SHARE_URL=
ENV
  chmod 600 "$ENV"

  cat > /etc/systemd/system/sipar-backend.service <<UNIT
[Unit]
Description=Sipar VPN backend API
After=network-online.target

[Service]
EnvironmentFile=$ENV
WorkingDirectory=$DIR
ExecStart=$DIR/venv/bin/uvicorn app.main:build --factory --host 0.0.0.0 --port \${SIPAR_PORT} --ssl-certfile /etc/sipar/backend.crt --ssl-keyfile /etc/sipar/backend.key --no-server-header --no-access-log
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
UNIT

  cat > /usr/local/bin/sipar-admin <<ADMIN
#!/usr/bin/env bash
set -a; source $ENV; set +a
cd $DIR && exec $DIR/venv/bin/python -m app.cli "\$@"
ADMIN
  chmod 755 /usr/local/bin/sipar-admin

  if command -v ufw >/dev/null && ufw status | grep -q active; then ufw allow "$PORT"/tcp >/dev/null; fi
  systemctl daemon-reload
  systemctl enable --now sipar-backend >/dev/null 2>&1
  systemctl restart sipar-backend
  sleep 2
  systemctl is-active --quiet sipar-backend || die "backend did not start: journalctl -u sipar-backend"
  echo "Backend is running on https://$ip:$PORT"
  cmd_info
}

# No logs of who visits what: the API keeps no per-request log, and Xray on this machine keeps no
# access log (connection IP + site). Servers installed before this get it on update.
no_logs() {
  local unit=/etc/systemd/system/sipar-backend.service
  if [[ -f $unit ]] && ! grep -q -- '--no-access-log' "$unit"; then
    sed -i 's|--no-server-header|--no-server-header --no-access-log|' "$unit"
    systemctl daemon-reload
  fi
  local xc=${SIPAR_CONF:-/usr/local/etc/xray/config.json}
  if [[ -f $xc ]] && python3 - "$xc" <<'PY'
import json, sys
p = sys.argv[1]
c = json.load(open(p))
log = c.setdefault("log", {})
if log.get("access") == "none":
    sys.exit(1)
log["access"] = "none"
json.dump(c, open(p, "w"), indent=2)
PY
  then
    systemctl restart xray 2>/dev/null || true
    echo "Xray access log turned off."
  fi
}

cmd_update() {
  fetch_code
  no_logs
  # The bot token line, for servers installed before the bot existed.
  grep -q '^SIPAR_BOT_TOKEN=' "$ENV" || echo 'SIPAR_BOT_TOKEN=' >> "$ENV"
  systemctl restart sipar-backend
  sleep 3
  systemctl is-active --quiet sipar-backend || die "backend did not start: journalctl -u sipar-backend -n 30"
  echo "Updated."
}

case ${1:-} in
  install) shift; cmd_install "$@" ;;
  update) cmd_update ;;
  info) cmd_info ;;
  *) sed -n '2,10p' "$0"; exit 1 ;;
esac
