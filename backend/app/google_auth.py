"""Checks Google ID tokens ("Sign in with Google") sent by the app.

The token is a JWT signed by Google. We check the signature against Google's
published keys, that it was issued for our own OAuth client (aud), by Google
(iss), is not expired, and that the e-mail is verified.
"""
import jwt

from . import config

ISSUERS = ("accounts.google.com", "https://accounts.google.com")
CERTS_URL = "https://www.googleapis.com/oauth2/v3/certs"

_jwks = None


def _signing_key(token: str):
    global _jwks
    if _jwks is None:
        _jwks = jwt.PyJWKClient(CERTS_URL, cache_keys=True, lifespan=6 * 3600, timeout=10)
    return _jwks.get_signing_key_from_jwt(token).key


class InvalidToken(Exception):
    pass


def client_ids() -> list[str]:
    return [c.strip() for c in config.GOOGLE_CLIENT_ID.split(",") if c.strip()]


def verify(token: str, key=None) -> dict:
    """Returns {"sub", "email"}; raises InvalidToken. `key` is for tests."""
    audiences = client_ids()
    if not audiences:
        raise InvalidToken("Google sign-in is not configured")
    try:
        claims = jwt.decode(
            token, key if key is not None else _signing_key(token),
            algorithms=["RS256"], audience=audiences, leeway=60,
            options={"require": ["exp", "iat", "iss", "aud", "sub"]},
        )
    except jwt.PyJWTError as e:
        raise InvalidToken(str(e)) from e
    if claims.get("iss") not in ISSUERS:
        raise InvalidToken("wrong issuer")
    if not claims.get("email_verified"):
        raise InvalidToken("e-mail not verified")
    return {"sub": str(claims["sub"]), "email": str(claims.get("email", ""))[:200]}
