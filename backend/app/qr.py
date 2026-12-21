"""Student discount QR tokens.

token = base64url("<user_id>.<window>.<nonce>.<sig>") where ``window`` is
``unix_time // qr_window_seconds`` (60 s by default), ``nonce`` is 12 random hex chars
(so every issued token is unique) and ``sig`` is the first 24 hex chars of
HMAC-SHA256(jwt_secret, "qr:<user_id>:<window>:<nonce>"). The 4-digit display code
("YON · 4821") is derived from the same HMAC.

Verification (``verify_qr_claims``) checks the signature and accepts the token during
its own window and the next one (clock skew / slow network), nothing older. One-time
use is enforced by the caller: ``QrClaims.token_hash`` is stored in ``qr_redemptions``
(unique), a second scan of the same token is ``token_used``.
"""

from __future__ import annotations

import base64
import hashlib
import hmac
import re
import secrets
import time
from dataclasses import dataclass

from app.config import get_settings

_SIG_LEN = 24
_NONCE_RE = re.compile(r"[0-9a-f]{12}")
_SIG_RE = re.compile(rf"[0-9a-f]{{{_SIG_LEN}}}")


class QrError(Exception):
    def __init__(self, code: str):  # "invalid_token" | "token_expired"
        super().__init__(code)
        self.code = code


@dataclass
class QrToken:
    token: str
    code: str  # "YON · 4821"
    window: int
    expires_ts: int  # unix time when the current window ends (refresh then)


@dataclass
class QrClaims:
    user_id: int
    window: int
    nonce: str
    token_hash: str  # sha256 hex of the canonical payload; unique per issued token


def _window_seconds() -> int:
    return max(1, get_settings().qr_window_seconds)


def current_window(now: float | None = None) -> int:
    return int((time.time() if now is None else now) // _window_seconds())


def _digest(user_id: int, window: int, nonce: str) -> bytes:
    key = get_settings().jwt_secret.encode()
    return hmac.new(key, f"qr:{user_id}:{window}:{nonce}".encode(), hashlib.sha256).digest()


def _code(digest: bytes) -> str:
    return f"YON · {int.from_bytes(digest[-4:], 'big') % 10000:04d}"


def _hash(user_id: int, window: int, nonce: str) -> str:
    return hashlib.sha256(f"{user_id}.{window}.{nonce}".encode()).hexdigest()


def make_qr(
    user_id: int, now: float | None = None, window: int | None = None, nonce: str | None = None
) -> QrToken:
    w = current_window(now) if window is None else window
    n = nonce or secrets.token_hex(6)
    d = _digest(user_id, w, n)
    raw = f"{user_id}.{w}.{n}.{d.hex()[:_SIG_LEN]}".encode()
    token = base64.urlsafe_b64encode(raw).decode().rstrip("=")
    return QrToken(token=token, code=_code(d), window=w, expires_ts=(w + 1) * _window_seconds())


def verify_qr_claims(token: str, now: float | None = None) -> QrClaims:
    """Check signature and expiry; raise ``QrError``. Does not check one-time use."""
    token = (token or "").strip()
    if not token or len(token) > 200:
        raise QrError("invalid_token")
    try:
        raw = base64.urlsafe_b64decode(token + "=" * (-len(token) % 4)).decode("ascii")
        uid_s, win_s, nonce, sig = raw.split(".")
        user_id, window = int(uid_s), int(win_s)
    except (ValueError, UnicodeDecodeError):
        raise QrError("invalid_token") from None
    if not _NONCE_RE.fullmatch(nonce) or not _SIG_RE.fullmatch(sig) or user_id <= 0:
        raise QrError("invalid_token")
    expected = _digest(user_id, window, nonce).hex()[:_SIG_LEN]
    if not hmac.compare_digest(expected, sig):
        raise QrError("invalid_token")
    cur = current_window(now)
    if window > cur:
        raise QrError("invalid_token")
    if window < cur - 1:
        raise QrError("token_expired")
    # Hash the decoded payload (not the token string): base64 decoding ignores stray
    # characters, so different strings can carry the same token.
    return QrClaims(user_id=user_id, window=window, nonce=nonce, token_hash=_hash(user_id, window, nonce))


def verify_qr(token: str, now: float | None = None) -> int:
    """Return the user id, or raise ``QrError``."""
    return verify_qr_claims(token, now).user_id
