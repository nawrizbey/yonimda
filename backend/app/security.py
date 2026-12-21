"""JWT tokens and phone helpers."""

from __future__ import annotations

import hashlib
import hmac
import re
from datetime import UTC, datetime, timedelta

import jwt

from app.config import get_settings

ALGO = "HS256"


def make_token(user_id: int, kind: str = "access") -> str:
    s = get_settings()
    ttl = timedelta(minutes=s.access_token_minutes) if kind == "access" else timedelta(days=s.refresh_token_days)
    now = datetime.now(UTC)
    payload = {"sub": str(user_id), "typ": kind, "iat": int(now.timestamp()), "exp": int((now + ttl).timestamp())}
    return jwt.encode(payload, s.jwt_secret, algorithm=ALGO)


def decode_token(token: str, kind: str = "access") -> int | None:
    try:
        payload = jwt.decode(token, get_settings().jwt_secret, algorithms=[ALGO])
    except jwt.PyJWTError:
        return None
    if payload.get("typ") != kind:
        return None
    try:
        return int(payload["sub"])
    except (KeyError, ValueError):
        return None


def hash_code(phone: str, code: str) -> str:
    key = get_settings().jwt_secret.encode()
    return hmac.new(key, f"{phone}:{code}".encode(), hashlib.sha256).hexdigest()


_PHONE_RE = re.compile(r"^\+998\d{9}$")


def normalize_phone(raw: str) -> str | None:
    """Return E.164 Uzbek number ("+998901234567") or None."""
    digits = re.sub(r"\D", "", raw or "")
    if len(digits) == 9:
        digits = "998" + digits
    phone = "+" + digits
    return phone if _PHONE_RE.match(phone) else None
