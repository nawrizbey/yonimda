"""SMS sending. ``sms_provider`` setting: ``log`` (write to the server log) or ``eskiz``
(Eskiz.uz gateway). The Eskiz bearer token is cached in memory and refreshed on 401."""

from __future__ import annotations

import asyncio
import logging

import httpx

from app.config import get_settings

log = logging.getLogger("yonimda.sms")

ESKIZ_BASE = "https://notify.eskiz.uz/api"
ESKIZ_FROM = "4546"

_eskiz_token: str | None = None
_eskiz_lock = asyncio.Lock()


class SmsError(Exception):
    """The SMS could not be sent."""


def http_client() -> httpx.AsyncClient:
    """Factory for the outgoing HTTP client (tests may monkeypatch it)."""
    return httpx.AsyncClient(timeout=10.0)


async def _eskiz_login(client: httpx.AsyncClient) -> str:
    s = get_settings()
    if not s.eskiz_email or not s.eskiz_password:
        raise SmsError("eskiz credentials are not configured")
    r = await client.post(f"{ESKIZ_BASE}/auth/login", data={"email": s.eskiz_email, "password": s.eskiz_password})
    if r.status_code != 200:
        raise SmsError(f"eskiz login failed: HTTP {r.status_code} {r.text[:200]}")
    try:
        return r.json()["data"]["token"]
    except (ValueError, KeyError, TypeError) as e:
        raise SmsError(f"eskiz login: unexpected response {r.text[:200]}") from e


async def _eskiz_send(phone: str, text: str) -> None:
    global _eskiz_token
    digits = phone.lstrip("+")
    async with http_client() as client:
        for attempt in range(2):
            async with _eskiz_lock:
                if _eskiz_token is None:
                    _eskiz_token = await _eskiz_login(client)
                token = _eskiz_token
            r = await client.post(
                f"{ESKIZ_BASE}/message/sms/send",
                data={"mobile_phone": digits, "message": text, "from": ESKIZ_FROM},
                headers={"Authorization": f"Bearer {token}"},
            )
            if r.status_code == 401 and attempt == 0:
                async with _eskiz_lock:
                    if _eskiz_token == token:
                        _eskiz_token = None
                continue
            if r.status_code >= 400:
                raise SmsError(f"eskiz send failed: HTTP {r.status_code} {r.text[:200]}")
            return
    raise SmsError("eskiz send failed: unauthorized after token refresh")


async def send_sms(phone: str, text: str) -> None:
    """Send ``text`` to ``phone`` (E.164). Raises ``SmsError`` on failure."""
    provider = get_settings().sms_provider
    if provider == "eskiz":
        try:
            await _eskiz_send(phone, text)
        except httpx.HTTPError as e:
            raise SmsError(f"eskiz: {e!r}") from e
        log.info("SMS sent to %s via eskiz", phone)
        return
    log.info("SMS (log provider) to %s: %s", phone, text)
