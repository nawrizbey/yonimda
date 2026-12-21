from datetime import UTC, datetime, timedelta

from sqlalchemy import func, select, update

from app.models import OtpCode, User
from app.security import hash_code, make_token
from conftest import auth

PHONE = "+998901112233"


async def _age_codes(db, phone: str = PHONE, seconds: int = 120) -> None:
    """Pretend the last code was sent long ago (bypass the resend limit)."""
    await db.execute(
        update(OtpCode).where(OtpCode.phone == phone)
        .values(created_at=datetime.now(UTC) - timedelta(seconds=seconds))
    )
    await db.commit()


async def _request(client, phone: str = PHONE) -> str:
    r = await client.post("/auth/otp/request", json={"phone": phone})
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["sent"] is True
    assert body["resend_after"] == 60
    code = body["dev_code"]
    assert len(code) == 5 and code.isdigit()
    return code


async def test_request_returns_dev_code_and_stores_hash(client, db):
    code = await _request(client, "90 111 22 33")  # normalized to +998901112233
    rows = (await db.execute(select(OtpCode.phone, OtpCode.code_hash))).all()
    assert len(rows) == 1
    assert rows[0][0] == PHONE
    assert rows[0][1] == hash_code(PHONE, code)


async def test_request_invalid_phone(client):
    r = await client.post("/auth/otp/request", json={"phone": "12345"})
    assert r.status_code == 422
    assert r.json()["detail"] == "invalid_phone"


async def test_request_rate_limited(client):
    await _request(client)
    r = await client.post("/auth/otp/request", json={"phone": PHONE})
    assert r.status_code == 429
    assert r.json()["detail"] == "too_many_requests"


async def test_verify_creates_user_then_logs_in(client, db, factory):
    await factory.city()
    code = await _request(client)
    r = await client.post("/auth/otp/verify", json={"phone": PHONE, "code": code}, params={"lang": "ru"})
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["is_new"] is True
    assert body["access_token"] and body["refresh_token"]
    user = body["user"]
    assert user["phone"] == PHONE
    assert user["lang"] == "ru"
    assert user["role"] == "user"
    assert user["city"]["slug"] == "urganch"
    assert user["student"] is None
    assert user["owned_venue_ids"] == []

    # The access token works.
    me = await client.get("/me", headers={"Authorization": f"Bearer {body['access_token']}"})
    assert me.status_code == 200
    assert me.json()["id"] == user["id"]

    # A used code can't be reused.
    r = await client.post("/auth/otp/verify", json={"phone": PHONE, "code": code})
    assert r.status_code == 400
    assert r.json()["detail"] == "invalid_code"

    # Second login: same user, not new.
    await _age_codes(db)
    code2 = await _request(client)
    r = await client.post("/auth/otp/verify", json={"phone": PHONE, "code": code2})
    assert r.status_code == 200
    assert r.json()["is_new"] is False
    assert r.json()["user"]["id"] == user["id"]
    assert await db.scalar(select(func.count()).select_from(User)) == 1


async def test_verify_wrong_code_and_attempt_limit(client):
    code = await _request(client)
    wrong = "00000" if code != "00000" else "11111"
    for _ in range(4):
        r = await client.post("/auth/otp/verify", json={"phone": PHONE, "code": wrong})
        assert r.status_code == 400
        assert r.json()["detail"] == "invalid_code"
    r = await client.post("/auth/otp/verify", json={"phone": PHONE, "code": wrong})
    assert r.json()["detail"] == "too_many_attempts"
    # Even the right code is refused now.
    r = await client.post("/auth/otp/verify", json={"phone": PHONE, "code": code})
    assert r.json()["detail"] == "too_many_attempts"


async def test_verify_expired(client, db):
    code = await _request(client)
    await db.execute(update(OtpCode).values(expires_at=datetime.now(UTC) - timedelta(seconds=1)))
    await db.commit()
    r = await client.post("/auth/otp/verify", json={"phone": PHONE, "code": code})
    assert r.status_code == 400
    assert r.json()["detail"] == "code_expired"


async def test_new_code_invalidates_old_one(client, db):
    old = await _request(client)
    await _age_codes(db)
    new = await _request(client)
    if old != new:
        r = await client.post("/auth/otp/verify", json={"phone": PHONE, "code": old})
        assert r.json()["detail"] == "invalid_code"
    r = await client.post("/auth/otp/verify", json={"phone": PHONE, "code": new})
    assert r.status_code == 200


async def test_verify_without_request(client):
    r = await client.post("/auth/otp/verify", json={"phone": PHONE, "code": "12345"})
    assert r.status_code == 400
    assert r.json()["detail"] == "invalid_code"


async def test_refresh(client, factory):
    user = await factory.user()
    r = await client.post("/auth/refresh", json={"refresh_token": make_token(user.id, "refresh")})
    assert r.status_code == 200
    body = r.json()
    me = await client.get("/me", headers={"Authorization": f"Bearer {body['access_token']}"})
    assert me.status_code == 200

    # An access token is not a refresh token.
    r = await client.post("/auth/refresh", json={"refresh_token": make_token(user.id)})
    assert r.status_code == 401
    assert r.json()["detail"] == "invalid_token"


async def test_me_requires_auth(client, factory):
    r = await client.get("/me")
    assert r.status_code == 401
    assert r.json()["detail"] == "auth_required"
    user = await factory.user()
    assert (await client.get("/me", headers=auth(user))).status_code == 200


async def test_otp_daily_limit(client, db, monkeypatch):
    from datetime import UTC, datetime, timedelta

    from app.config import get_settings
    from app.models import OtpCode

    monkeypatch.setattr(get_settings(), "otp_daily_limit", 3)
    old = datetime.now(UTC) - timedelta(hours=2)
    for _ in range(3):
        db.add(OtpCode(phone="+998907777777", code_hash="x", expires_at=old, created_at=old))
    await db.commit()
    r = await client.post("/auth/otp/request", json={"phone": "+998907777777"})
    assert r.status_code == 429
    assert r.json()["detail"] == "daily_limit"
