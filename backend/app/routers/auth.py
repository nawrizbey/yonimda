"""Phone + SMS code login."""

from __future__ import annotations

import hmac
import logging
import secrets
from datetime import UTC, datetime, timedelta

from fastapi import APIRouter, HTTPException, status
from pydantic import BaseModel, Field
from sqlalchemy import func, select, update

from app.config import get_settings
from app.deps import DB, LangDep
from app.models import City, Lang, OtpCode, User
from app.security import decode_token, hash_code, make_token, normalize_phone
from app.sms import SmsError, send_sms
from app.user_out import UserOut, build_user_out

log = logging.getLogger("yonimda.auth")

router = APIRouter(tags=["auth"])

CODE_LENGTH = 5
SMS_TEXT = "Yonimda: kirish kodi {code}. Kodni hech kimga bermang."


class OtpRequestIn(BaseModel):
    phone: str = Field(max_length=32)


class OtpRequestOut(BaseModel):
    sent: bool
    resend_after: int
    dev_code: str | None = None


class OtpVerifyIn(BaseModel):
    phone: str = Field(max_length=32)
    code: str = Field(max_length=16)


class TokensOut(BaseModel):
    access_token: str
    refresh_token: str


class LoginOut(TokensOut):
    user: UserOut
    is_new: bool


class RefreshIn(BaseModel):
    refresh_token: str = Field(max_length=2048)


def _phone_or_422(raw: str) -> str:
    phone = normalize_phone(raw)
    if phone is None:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "invalid_phone")
    return phone


def _tokens(user_id: int) -> dict[str, str]:
    return {"access_token": make_token(user_id), "refresh_token": make_token(user_id, "refresh")}


@router.post("/auth/otp/request", response_model=OtpRequestOut, response_model_exclude_none=True)
async def otp_request(body: OtpRequestIn, db: DB) -> OtpRequestOut:
    s = get_settings()
    phone = _phone_or_422(body.phone)
    now = datetime.now(UTC)

    last_created = await db.scalar(
        select(OtpCode.created_at).where(OtpCode.phone == phone).order_by(OtpCode.id.desc()).limit(1)
    )
    if last_created is not None and last_created > now - timedelta(seconds=s.otp_resend_seconds):
        raise HTTPException(status.HTTP_429_TOO_MANY_REQUESTS, "too_many_requests")
    sent_today = await db.scalar(
        select(func.count()).select_from(OtpCode).where(
            OtpCode.phone == phone, OtpCode.created_at > now - timedelta(days=1)
        )
    )
    if (sent_today or 0) >= s.otp_daily_limit:
        raise HTTPException(status.HTTP_429_TOO_MANY_REQUESTS, "daily_limit")

    code = f"{secrets.randbelow(10**CODE_LENGTH):0{CODE_LENGTH}d}"
    try:
        await send_sms(phone, SMS_TEXT.format(code=code))
    except SmsError as e:
        log.error("SMS to %s failed: %s", phone, e)
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, "sms_failed") from None

    # Only the newest code is valid.
    await db.execute(update(OtpCode).where(OtpCode.phone == phone, OtpCode.used.is_(False)).values(used=True))
    db.add(
        OtpCode(
            phone=phone,
            code_hash=hash_code(phone, code),
            expires_at=now + timedelta(seconds=s.otp_ttl_seconds),
            attempts=0,
            used=False,
        )
    )
    await db.commit()
    return OtpRequestOut(sent=True, resend_after=s.otp_resend_seconds, dev_code=code if s.env != "prod" else None)


@router.post("/auth/otp/verify", response_model=LoginOut)
async def otp_verify(body: OtpVerifyIn, db: DB, lang: LangDep) -> LoginOut:
    s = get_settings()
    phone = _phone_or_422(body.phone)
    code = body.code.strip()
    now = datetime.now(UTC)

    otp = await db.scalar(
        select(OtpCode)
        .where(OtpCode.phone == phone, OtpCode.used.is_(False))
        .order_by(OtpCode.id.desc())
        .limit(1)
        .with_for_update()
    )
    if otp is None:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "invalid_code")
    if otp.attempts >= s.otp_max_attempts:
        raise HTTPException(status.HTTP_429_TOO_MANY_REQUESTS, "too_many_attempts")
    if otp.expires_at <= now:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "code_expired")
    if not hmac.compare_digest(otp.code_hash, hash_code(phone, code)):
        otp.attempts += 1
        attempts = otp.attempts
        await db.commit()
        if attempts >= s.otp_max_attempts:
            raise HTTPException(status.HTTP_429_TOO_MANY_REQUESTS, "too_many_attempts")
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "invalid_code")

    otp.used = True
    user = await db.scalar(select(User).where(User.phone == phone))
    is_new = user is None
    if user is None:
        city_id = await db.scalar(select(City.id).where(City.slug == s.default_city))
        user = User(phone=phone, lang=Lang(lang), city_id=city_id)
        db.add(user)
    await db.commit()
    await db.refresh(user)
    if not user.is_active:
        raise HTTPException(status.HTTP_403_FORBIDDEN, "user_blocked")

    return LoginOut(**_tokens(user.id), user=await build_user_out(db, user, lang), is_new=is_new)


@router.post("/auth/refresh", response_model=TokensOut)
async def refresh(body: RefreshIn, db: DB) -> TokensOut:
    user_id = decode_token(body.refresh_token, "refresh")
    if user_id is None:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "invalid_token")
    user = await db.get(User, user_id)
    if user is None or not user.is_active:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "invalid_token")
    return TokensOut(**_tokens(user.id))
