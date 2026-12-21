import io
import re
import time

import pytest
from PIL import Image
from sqlalchemy import select, update

from app.config import get_settings
from app.models import StudentProfile, StudentStatus
from app.qr import QrError, make_qr, verify_qr, verify_qr_claims
from app.routers.student import private_dir
from conftest import LAT, LNG, auth


def _png(w: int = 2400, h: int = 1500) -> bytes:
    buf = io.BytesIO()
    Image.new("RGB", (w, h), (20, 120, 200)).save(buf, "PNG")
    return buf.getvalue()


FORM = {"full_name": "Dilnoza Rahimova", "university": "UrDU", "course_year": "1"}


async def _submit(client, user, photo: bytes | None = None, form: dict | None = None):
    return await client.post(
        "/student",
        headers=auth(user),
        data=form or FORM,
        files={"card_photo": ("card.png", photo if photo is not None else _png(), "image/png")},
    )


async def test_student_submit_and_get(client, factory, db):
    user = await factory.user()
    user_id = user.id
    r = await client.get("/student", headers=auth(user))
    assert r.status_code == 404

    r = await _submit(client, user)
    assert r.status_code == 201, r.text
    body = r.json()
    assert body == {"full_name": "Dilnoza Rahimova", "university": "UrDU", "course_year": 1,
                    "status": "pending", "reject_reason": None}

    rel = await db.scalar(select(StudentProfile.card_photo_url).where(StudentProfile.user_id == user_id))
    assert rel.startswith(f"students/{user_id}/") and rel.endswith(".jpg")
    path = private_dir() / rel
    assert path.is_file()
    # Private: not inside the public media dir.
    assert str(path.resolve()).startswith(str(private_dir()))
    assert not str(path.resolve()).startswith(str(get_settings().media_dir))
    with Image.open(path) as im:
        assert im.format == "JPEG"
        assert max(im.size) == 1600

    r = await client.get("/student", headers=auth(user))
    assert r.json()["status"] == "pending"

    me = await client.get("/me", headers=auth(user))
    assert me.json()["student"]["status"] == "pending"


async def test_student_rejects_bad_files(client, factory):
    user = await factory.user()
    r = await _submit(client, user, photo=b"not an image at all")
    assert r.status_code == 422
    assert r.json()["detail"] == "invalid_image"

    r = await _submit(client, user, photo=b"\xff" * (8 * 1024 * 1024 + 10))
    assert r.status_code == 413
    assert r.json()["detail"] == "file_too_large"

    r = await client.post("/student", headers=auth(user), data=FORM)  # no photo
    assert r.status_code == 422

    r = await client.post("/student", data=FORM, files={"card_photo": ("c.png", _png(10, 10), "image/png")})
    assert r.status_code == 401


async def test_student_resubmit_rules(client, factory, db):
    user = await factory.user()
    user_id = user.id
    assert (await _submit(client, user)).status_code == 201

    await db.execute(
        update(StudentProfile).where(StudentProfile.user_id == user_id)
        .values(status=StudentStatus.rejected, reject_reason="Rasm xira")
    )
    await db.commit()
    r = await client.get("/student", headers=auth(user))
    assert r.json()["status"] == "rejected"
    assert r.json()["reject_reason"] == "Rasm xira"

    r = await _submit(client, user, form={**FORM, "course_year": "2"})
    assert r.status_code == 201
    assert r.json()["status"] == "pending"
    assert r.json()["reject_reason"] is None
    assert r.json()["course_year"] == 2

    await db.execute(
        update(StudentProfile).where(StudentProfile.user_id == user_id).values(status=StudentStatus.verified)
    )
    await db.commit()
    r = await _submit(client, user)
    assert r.status_code == 409
    assert r.json()["detail"] == "already_verified"


async def test_qr_requires_verified(client, factory):
    user = await factory.user()
    r = await client.get("/student/qr", headers=auth(user))
    assert r.status_code == 403
    assert r.json()["detail"] == "student_not_verified"
    await factory.student(user, StudentStatus.pending)
    r = await client.get("/student/qr", headers=auth(user))
    assert r.status_code == 403


async def test_qr_for_verified_student(client, factory):
    user = await factory.user()
    await factory.student(user)
    r = await client.get("/student/qr", headers=auth(user))
    assert r.status_code == 200, r.text
    body = r.json()
    assert re.fullmatch(r"YON · \d{4}", body["code"])
    assert body["full_name"] == "Dilnoza R."
    assert body["university"] == "UrDU"
    assert body["course_year"] == 1
    assert 0 < body["refresh_in_seconds"] <= get_settings().qr_window_seconds
    assert body["expires_at"].endswith("+05:00")
    assert verify_qr(body["token"]) == user.id


def test_qr_token_windows():
    w = get_settings().qr_window_seconds
    assert w == 60
    now = time.time()
    q = make_qr(42, now)
    assert verify_qr(q.token, now) == 42
    assert verify_qr(q.token, now + w) == 42  # previous window still accepted
    with pytest.raises(QrError) as e:
        verify_qr(q.token, now + 2 * w)
    assert e.value.code == "token_expired"
    with pytest.raises(QrError) as e:
        verify_qr(q.token, now - 2 * w)  # from the future
    assert e.value.code == "invalid_token"

    # Every issued token is unique (random nonce), even in the same window.
    q2 = make_qr(42, now)
    assert q2.token != q.token and q2.window == q.window
    assert verify_qr_claims(q.token, now).token_hash != verify_qr_claims(q2.token, now).token_hash

    # Tampered user id / nonce / signature.
    import base64

    raw = base64.urlsafe_b64decode(q.token + "=" * (-len(q.token) % 4)).decode()
    uid, win, nonce, sig = raw.split(".")

    def enc(s: str) -> str:
        return base64.urlsafe_b64encode(s.encode()).decode().rstrip("=")

    forged_uid = enc(f"43.{win}.{nonce}.{sig}")
    forged_nonce = enc(f"{uid}.{win}.{'0' * 12}.{sig}")
    forged_sig = enc(f"{uid}.{win}.{nonce}.{'0' * len(sig)}")
    old_format = enc(f"{uid}.{win}.{sig[:16]}")  # pre-nonce token format
    for bad in (forged_uid, forged_nonce, forged_sig, old_format, "", "abc", "!!!", q.token[:-2]):
        with pytest.raises(QrError) as e:
            verify_qr(bad, now)
        assert e.value.code == "invalid_token"

    # Stray characters decode to the same payload -> same hash (replay protection holds).
    mangled = q.token[:5] + "!!!!" + q.token[5:]
    assert mangled != q.token
    assert verify_qr_claims(mangled, now).token_hash == verify_qr_claims(q.token, now).token_hash


async def test_student_discounts(client, factory):
    city = await factory.city()
    cat = await factory.category("cafe", name={"uz": "Kafe"})
    far = await factory.venue(city, cat, "Uzoq kafe", dlat=0.02, student_discount_percent=15)
    near = await factory.venue(city, cat, "Lola kafesi", dlat=0.002, student_discount_percent=10,
                               discount_note={"uz": "tushlik menyusiga", "ru": "на бизнес-ланч"})
    await factory.venue(city, cat, "Chegirmasiz", dlat=0.001)
    await factory.venue(city, cat, "Yopiq", student_discount_percent=20, is_active=False)

    r = await client.get("/student/discounts", params={"lat": LAT, "lng": LNG})
    assert r.status_code == 200
    items = r.json()
    assert [i["id"] for i in items] == [near.id, far.id]
    assert items[0]["discount_percent"] == 10
    assert items[0]["badge"] == "Talaba −10%"
    assert items[0]["extra"] == "tushlik menyusiga"
    assert items[0]["distance_m"] is not None

    r = await client.get("/student/discounts", params={"lang": "ru"})
    items = r.json()
    assert [i["id"] for i in items] == [far.id, near.id]  # bigger discount first without location
    assert items[1]["extra"] == "на бизнес-ланч"

    r = await client.get("/student/discounts", params={"city": "xiva"})
    assert r.json() == []
