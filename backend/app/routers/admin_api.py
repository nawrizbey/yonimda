"""Admin JSON endpoints. ``GET /admin/kpi`` returns the pilot KPIs (same numbers as the
admin page ``/admin/kpi``).

Access: the admin panel session (log in at ``/admin`` in the same browser), or a Bearer
token of a user with role ``admin``. Otherwise 401 ``auth_required`` / 403 ``admin_required``.
"""

from __future__ import annotations

import hmac
import json
from base64 import b64decode

import itsdangerous
from fastapi import APIRouter, HTTPException, Request, status

from app.deps import DB, OptionalUser
from app.kpi import compute_kpi
from app.models import UserRole

router = APIRouter(tags=["admin"])

ADMIN_COOKIE = "yonimda_admin"
ADMIN_SESSION_MAX_AGE = 12 * 3600


def admin_session_ok(request: Request) -> bool:
    """True when the request carries a valid SQLAdmin session cookie (signed the same way
    as Starlette's SessionMiddleware in ``app.admin.AdminAuth``)."""
    raw = request.cookies.get(ADMIN_COOKIE)
    if not raw:
        return False
    from app.admin import _session_token
    from app.config import get_settings

    try:
        signer = itsdangerous.TimestampSigner(str(get_settings().session_secret))
        data = json.loads(b64decode(signer.unsign(raw.encode(), max_age=ADMIN_SESSION_MAX_AGE)))
    except (itsdangerous.BadSignature, ValueError, TypeError):
        return False
    token = data.get("admin") if isinstance(data, dict) else None
    return bool(token) and hmac.compare_digest(str(token), _session_token())


@router.get("/admin/kpi")
async def admin_kpi(request: Request, db: DB, user: OptionalUser) -> dict:
    if not admin_session_ok(request):
        if user is None:
            raise HTTPException(status.HTTP_401_UNAUTHORIZED, "auth_required")
        if user.role != UserRole.admin:
            raise HTTPException(status.HTTP_403_FORBIDDEN, "admin_required")
    return await compute_kpi(db)
