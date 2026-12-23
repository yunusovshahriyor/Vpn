"""Settings, read from the environment (/etc/sipar/backend.env on the server)."""
import os


def _int(name: str, default: int) -> int:
    return int(os.environ.get(name, default))


DB_PATH = os.environ.get("SIPAR_DB", "/var/lib/sipar/sipar.db")
SYNC_INTERVAL = _int("SIPAR_SYNC_INTERVAL", 30)          # seconds between node syncs
FORCE_PUSH_EVERY = _int("SIPAR_FORCE_PUSH_EVERY", 600)   # re-send even if unchanged
INACTIVE_DAYS = _int("SIPAR_INACTIVE_DAYS", 30)          # drop keys of devices not seen for N days
REGISTER_PER_HOUR = _int("SIPAR_REGISTER_PER_HOUR", 30)  # per IP
REDEEM_PER_HOUR = _int("SIPAR_REDEEM_PER_HOUR", 10)      # per user (brute-force guard)
BUY_URL = os.environ.get("SIPAR_BUY_URL", "")            # e.g. https://t.me/your_bot
SUPPORT_URL = os.environ.get("SIPAR_SUPPORT_URL", "")
# OAuth "Web application" client ID(s) from Google Cloud, comma separated; empty = Google sign-in off.
GOOGLE_CLIENT_ID = os.environ.get("SIPAR_GOOGLE_CLIENT_ID", "")
TRIAL_DAYS = _int("SIPAR_TRIAL_DAYS", 7)                 # free premium for a new device; 0 = off
# Invite a friend: both get this much Premium; 0 = invites off.
REFERRAL_DAYS = _int("SIPAR_REFERRAL_DAYS", 3)
REFERRAL_WINDOW_DAYS = _int("SIPAR_REFERRAL_WINDOW_DAYS", 7)  # a friend's code is accepted this long after install
REFERRAL_MAX = _int("SIPAR_REFERRAL_MAX", 50)            # rewarded invites per inviter (the friend is always rewarded)
# Download link put into the invite text (e.g. your Telegram channel); empty = text without a link.
SHARE_URL = os.environ.get("SIPAR_SHARE_URL", "")
# Telegram bot that sells Premium for Stars (token from @BotFather); empty = bot off.
BOT_TOKEN = os.environ.get("SIPAR_BOT_TOKEN", "")
# Rubles per Star, to price a plan in Stars when the admin panel gives none.
STAR_RUB = float(os.environ.get("SIPAR_STAR_RUB", "1.4"))
