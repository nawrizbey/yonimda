"""Pilot-readiness fixes: one-time QR redemption, demo flag, price freshness, verified
badge not tied to subscriptions, free-form student offers, KPI page/JSON, business labels."""

from __future__ import annotations

import time
from collections.abc import AsyncIterator
from datetime import timedelta

import httpx
import pytest_asyncio
from sqlalchemy import func, select, text, update

from app.cards import price_is_stale
from app.config import get_settings
from app.hours import local_now
from app.main import app, init_db
from app.models import (
    BusinessRequest,
    MenuItem,
    QrRedemption,
    SearchLog,
    UserRole,
    Venue,
    VenueEvent,
    VenueEventType,
)
from app.qr import make_qr, verify_qr_claims
from conftest import LAT, LNG, auth


async def _setup(factory, **venue_kw):
    city = await factory.city()
    cat = await factory.category("cafe", name={"uz": "Kafe", "ru": "Кафе", "en": "Cafe"})
    owner = await factory.user("+998901000001", role=UserRole.owner)
    venue = await factory.venue(city, cat, owner_id=owner.id, **venue_kw)
    return city, cat, owner, venue


async def _scan(client, owner, venue_id, token):
    return await client.post(f"/business/venues/{venue_id}/scan", headers=auth(owner), json={"token": token})


# --------------------------------------------------------------------------- 1. QR


async def test_qr_one_time_redemption(client, factory, db):
    _, _, owner, venue = await _setup(factory, student_discount_percent=10)
    venue_id, owner_id = venue.id, owner.id
    student = await factory.user("+998907777777")
    await factory.student(student)
    student_id = student.id

    r = await client.get("/student/qr", headers=auth(student))
    assert r.status_code == 200
    q1 = r.json()
    assert 0 < q1["refresh_in_seconds"] <= 60
    q2 = (await client.get("/student/qr", headers=auth(student))).json()
    assert q1["token"] != q2["token"]  # unique per issue, same window

    # Both tokens of the same window are redeemable, each exactly once.
    assert (await _scan(client, owner, venue_id, q1["token"])).status_code == 200
    assert (await _scan(client, owner, venue_id, q2["token"])).status_code == 200
    for tok in (q1["token"], q2["token"]):
        r = await _scan(client, owner, venue_id, tok)
        assert r.status_code == 409 and r.json()["detail"] == "token_used"

    # Audit rows.
    rows = (await db.scalars(select(QrRedemption).order_by(QrRedemption.id))).all()
    assert len(rows) == 2
    assert {r.token_hash for r in rows} == {verify_qr_claims(q1["token"]).token_hash,
                                             verify_qr_claims(q2["token"]).token_hash}
    assert all(r.user_id == student_id and r.venue_id == venue_id and r.scanned_by == owner_id for r in rows)
    assert all(len(r.token_hash) == 64 for r in rows)
    events = await db.scalar(select(func.count()).select_from(VenueEvent)
                             .where(VenueEvent.type == VenueEventType.qr_visit))
    assert events == 2  # replays are not counted


async def test_qr_expired_and_tampered(client, factory):
    _, _, owner, venue = await _setup(factory, student_discount_percent=10)
    student = await factory.user("+998907777777")
    await factory.student(student)
    w = get_settings().qr_window_seconds

    # Previous window is still accepted (clock skew / slow network) ...
    prev = make_qr(student.id, time.time() - w)
    assert (await _scan(client, owner, venue.id, prev.token)).status_code == 200
    # ... anything older is expired.
    old = make_qr(student.id, time.time() - 2 * w - 1)
    r = await _scan(client, owner, venue.id, old.token)
    assert r.status_code == 400 and r.json()["detail"] == "token_expired"

    import base64

    tok = make_qr(student.id).token
    raw = base64.urlsafe_b64decode(tok + "=" * (-len(tok) % 4)).decode()
    uid, win, nonce, sig = raw.split(".")
    other = await factory.user("+998906666666")
    await factory.student(other)
    forged = base64.urlsafe_b64encode(f"{other.id}.{win}.{nonce}.{sig}".encode()).decode().rstrip("=")
    for bad in (forged, tok[:-3], "garbage"):
        r = await _scan(client, owner, venue.id, bad)
        assert r.status_code == 400 and r.json()["detail"] == "invalid_token", bad
    # A failed scan doesn't burn the real token.
    assert (await _scan(client, owner, venue.id, tok)).status_code == 200


# --------------------------------------------------------------------------- 2. demo flag


async def test_is_demo_flag_everywhere(client, factory, db):
    city = await factory.city()
    cat = await factory.category("cafe", name={"uz": "Kafe"})
    demo = await factory.venue(city, cat, "Demo kafe", tags=["demo", "wifi"])
    real = await factory.venue(city, cat, "Haqiqiy kafe", dlat=0.001, tags=["wifi"])
    await factory.menu(demo, [("Osh", 18000, ["lunch"])])
    await factory.menu(real, [("Lagmon", 19000, ["lunch"])])
    user = await factory.user()

    def flags(cards):
        return {c["id"]: c["is_demo"] for c in cards}

    expected = {demo.id: True, real.id: False}
    r = await client.get("/venues", params={"category": "cafe"})
    assert flags(r.json()["items"]) == expected
    assert flags((await client.get("/map/venues")).json()) == expected
    assert flags((await client.get("/home", params={"lat": LAT, "lng": LNG})).json()["nearby"]) == expected
    assert flags((await client.get("/search", params={"q": "kafe"})).json()["venues"]) == expected
    budget = (await client.get("/search/budget", params={"q": "tushlik 20000", "lat": LAT, "lng": LNG})).json()
    assert {i["venue"]["id"]: i["venue"]["is_demo"] for i in budget["items"]} == expected
    assert (await client.get(f"/venues/{demo.id}")).json()["is_demo"] is True
    assert (await client.get(f"/venues/{real.id}")).json()["is_demo"] is False
    await client.put(f"/me/favorites/{demo.id}", headers=auth(user))
    favs = (await client.get("/me/favorites", headers=auth(user))).json()["items"]
    assert flags(favs) == {demo.id: True}

    # The hidden tag is not a public filter; other tags still are.
    assert (await client.get("/venues", params={"tag": "demo"})).json()["total"] == 2
    assert (await client.get("/venues", params={"tag": "wifi"})).json()["total"] == 2
    # Venue tags (incl. the hidden "demo") are never part of the API output.
    detail = (await client.get(f"/venues/{demo.id}")).json()
    assert "tags" not in detail


async def test_admin_demo_actions(factory, db):
    city = await factory.city()
    cat = await factory.category("cafe")
    v = await factory.venue(city, cat, tags=["demo", "wifi"])
    s = get_settings()
    transport = httpx.ASGITransport(app=app)
    async with httpx.AsyncClient(transport=transport, base_url="http://test") as c:
        r = await c.post("/admin/login", data={"username": s.admin_username, "password": s.admin_password})
        assert r.status_code == 302
        r = await c.get(f"/admin/venue/action/unmark-demo?pks={v.id}")
        assert r.status_code == 302
        await db.refresh(v)
        assert v.tags == ["wifi"]
        r = await c.get(f"/admin/venue/action/mark-demo?pks={v.id}")
        await db.refresh(v)
        assert v.tags == ["demo", "wifi"]
        assert "demo" in (await c.get("/admin/venue/list")).text


# --------------------------------------------------------------------------- 3. price freshness


async def test_price_stale(client, factory, db):
    city = await factory.city()
    cat = await factory.category("cafe")
    v = await factory.venue(city, cat, student_discount_percent=10)
    await factory.menu(v, [("Osh", 18000, ["lunch"]), ("Lagmon", 19000, ["lunch"]), ("Somsa", 8000, ["lunch"])])
    now = local_now()
    await db.execute(update(MenuItem).where(MenuItem.name["uz"].astext == "Osh")
                     .values(price_updated_at=now - timedelta(days=20)))
    await db.execute(update(MenuItem).where(MenuItem.name["uz"].astext == "Somsa")
                     .values(price_updated_at=now - timedelta(days=13)))
    await db.commit()

    menu = (await client.get(f"/venues/{v.id}/menu")).json()
    items = {i["name"]: i for s in menu["sections"] for i in s["items"]}
    assert items["Osh"]["price_stale"] is True
    assert items["Lagmon"]["price_stale"] is False
    assert items["Somsa"]["price_stale"] is False
    assert items["Osh"]["price_updated_at"]
    assert menu["updated_text"]  # existing text kept

    budget = (await client.get("/search/budget", params={"q": "tushlik 20000"})).json()
    by_name = {i["item_name"]: i for i in budget["items"]}
    assert by_name["Osh"]["price_stale"] is True
    assert by_name["Lagmon"]["price_stale"] is False
    assert by_name["Osh"]["price_updated_text"].startswith("Narx:")

    assert price_is_stale(None, now) is False
    assert price_is_stale(now - timedelta(days=14, hours=1), now) is True
    assert price_is_stale(now - timedelta(days=13, hours=23), now) is False


# --------------------------------------------------------------------------- 4. verified


async def test_verified_not_from_subscription(factory, db):
    city = await factory.city()
    cat = await factory.category("cafe")
    owner = await factory.user("+998901000009")
    br = BusinessRequest(user_id=owner.id, venue_name="Yangi kafe", category_id=cat.id, address="Xonqa 1",
                         contact_name="Ali", phone="+998901000009")
    db.add(br)
    await db.commit()
    s = get_settings()
    transport = httpx.ASGITransport(app=app)
    async with httpx.AsyncClient(transport=transport, base_url="http://test") as c:
        await c.post("/admin/login", data={"username": s.admin_username, "password": s.admin_password})
        r = await c.get(f"/admin/business-request/action/create-venue?pks={br.id}")
        assert r.status_code == 302
    v = (await db.execute(select(Venue).where(Venue.name["uz"].astext == "Yangi kafe"))).scalar_one()
    assert v.subscription_plan == "start" and v.is_verified is False
    assert city.id == v.city_id


# --------------------------------------------------------------------------- 5. student offer


async def test_student_offer(client, factory, db):
    city, cat, owner, venue = await _setup(factory, student_offer="Choy bepul", discount_hours="08:00-12:00")
    pct_venue = await factory.venue(city, cat, "Foizli kafe", dlat=0.001, student_discount_percent=10,
                                    student_offer="Choy bepul")
    plain = await factory.venue(city, cat, "Oddiy kafe", dlat=0.002, student_offer="   ")
    await factory.menu(venue, [("Osh", 18000, ["lunch"])])

    cards = {c["id"]: c for c in (await client.get("/venues", params={"category": "cafe"})).json()["items"]}
    assert cards[venue.id]["badge"] == "Choy bepul"
    assert cards[venue.id]["discount_percent"] is None
    assert cards[venue.id]["student_offer"] == "Choy bepul"
    assert cards[pct_venue.id]["badge"] == "Talaba −10%"  # percent wins
    assert cards[plain.id]["badge"] is None and cards[plain.id]["student_offer"] is None

    d = (await client.get(f"/venues/{venue.id}")).json()
    assert d["discount"] == {"percent": None, "note": "Choy bepul", "hours": "08:00-12:00", "offer": "Choy bepul"}
    d = (await client.get(f"/venues/{pct_venue.id}")).json()
    assert d["discount"]["percent"] == 10
    assert (await client.get(f"/venues/{plain.id}")).json()["discount"] is None

    # Discount filters include offer venues.
    ids = {c["id"] for c in (await client.get("/venues", params={"discount": True})).json()["items"]}
    assert ids == {venue.id, pct_venue.id}
    ids = {c["id"] for c in (await client.get("/student/discounts")).json()}
    assert ids == {venue.id, pct_venue.id}

    # Budget search: no "no discount" line for offer venues; "talaba" filter keeps them.
    b = (await client.get("/search/budget", params={"q": "tushlik 20000"})).json()
    item = b["items"][0]
    assert item["venue"]["badge"] == "Choy bepul" and item["no_discount_text"] is None
    b = (await client.get("/search/budget", params={"q": "tushlik 20000 talaba"})).json()
    assert [i["venue"]["id"] for i in b["items"]] == [venue.id]

    # QR scan at an offer venue.
    student = await factory.user("+998907777777")
    await factory.student(student)
    qr = (await client.get("/student/qr", headers=auth(student))).json()
    r = await _scan(client, owner, venue.id, qr["token"])
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["discount_percent"] is None
    assert body["discount_note"] == "Choy bepul"
    assert body["student_offer"] == "Choy bepul"
    assert body["discount_hours"] == "08:00-12:00"


async def test_schema_upgrade_adds_student_offer(db):
    async def has_column() -> bool:
        return bool(await db.scalar(text(
            "SELECT count(*) FROM information_schema.columns "
            "WHERE table_name = 'venues' AND column_name = 'student_offer'"
        )))

    await db.execute(text("ALTER TABLE venues DROP COLUMN student_offer"))
    await db.commit()
    assert not await has_column()
    await init_db()
    await init_db()  # idempotent
    assert await has_column()


# --------------------------------------------------------------------------- 6. KPI


@pytest_asyncio.fixture
async def root_client() -> AsyncIterator[httpx.AsyncClient]:
    transport = httpx.ASGITransport(app=app)
    async with httpx.AsyncClient(transport=transport, base_url="http://test") as c:
        yield c


async def test_kpi(client, root_client, factory, db):
    city, cat, owner, venue = await _setup(factory, student_discount_percent=10, tags=["demo"], is_verified=True)
    await factory.venue(city, cat, "Boshqa", dlat=0.001)
    await factory.menu(venue, [("Osh", 18000, ["lunch"]), ("Lagmon", 19000, ["lunch"])])
    now = local_now()
    await db.execute(update(MenuItem).where(MenuItem.name["uz"].astext == "Osh")
                     .values(price_updated_at=now - timedelta(days=30)))
    student = await factory.user("+998907777777")
    await factory.student(student)
    old_user = await factory.user("+998905555555", created_at=now - timedelta(days=40))
    db.add_all([
        SearchLog(query="tushlik 20000", parsed={"tags": ["lunch"]}, results_count=2, user_id=student.id),
        SearchLog(query="pitsa 40000", parsed={"tags": []}, results_count=0),
        SearchLog(query="lola", parsed=None, results_count=1),  # JSON null, not a budget search
        SearchLog(query="eski", results_count=0, user_id=old_user.id, created_at=now - timedelta(days=20)),
        VenueEvent(venue_id=venue.id, type=VenueEventType.view, user_id=student.id),
        VenueEvent(venue_id=venue.id, type=VenueEventType.view),
        VenueEvent(venue_id=venue.id, type=VenueEventType.direction),
        VenueEvent(venue_id=venue.id, type=VenueEventType.call, created_at=now - timedelta(days=10)),
    ])
    await db.commit()
    qr = (await client.get("/student/qr", headers=auth(student))).json()
    assert (await _scan(client, owner, venue.id, qr["token"])).status_code == 200

    admin = await factory.user("+998900000000", role=UserRole.admin)
    r = await client.get("/admin/kpi")
    assert r.status_code == 401 and r.json()["detail"] == "auth_required"
    r = await client.get("/admin/kpi", headers=auth(student))
    assert r.status_code == 403 and r.json()["detail"] == "admin_required"
    r = await client.get("/admin/kpi", headers=auth(admin))
    assert r.status_code == 200, r.text
    k = r.json()
    week, total, snap = k["last_7_days"], k["all_time"], k["snapshot"]
    assert week["registered_users"] == 3  # owner, student, admin (old_user is 40 days old)
    assert total["registered_users"] == 4
    assert week["active_users"] == 2  # student (search/view/QR) + owner (scanned)
    assert total["active_users"] == 3  # + old_user's old search
    assert week["searches"] == 3 and total["searches"] == 4
    assert week["successful_searches"] == 2
    assert week["search_success_rate"] == 66.7
    assert total["search_success_rate"] == 50.0
    assert week["budget_searches"] == 2
    assert week["venue_views"] == 2 and week["direction_requests"] == 1
    assert week["calls"] == 0 and total["calls"] == 1
    assert week["qr_redemptions"] == 1 and total["qr_redemptions"] == 1
    assert snap["venues_total"] == 2 and snap["venues_demo"] == 1 and snap["venues_verified"] == 1
    assert snap["menu_items"] == 2 and snap["menu_items_fresh"] == 1 and snap["price_freshness"] == 50.0

    # Admin panel: HTML page, and the JSON endpoint with the admin session cookie.
    s = get_settings()
    assert (await root_client.get("/api/v1/admin/kpi")).status_code == 401
    r = await root_client.post("/admin/login", data={"username": s.admin_username, "password": s.admin_password})
    assert r.status_code == 302
    r = await root_client.get("/admin/kpi")
    assert r.status_code == 200
    assert "Search Success Rate" in r.text and "Price Freshness" in r.text and "66.7" in r.text
    r = await root_client.get("/api/v1/admin/kpi")
    assert r.status_code == 200 and r.json()["all_time"]["qr_redemptions"] == 1
    assert (await root_client.get("/admin/qr-redemption/list")).status_code == 200


async def test_kpi_empty_db(client, factory):
    admin = await factory.user("+998900000000", role=UserRole.admin)
    k = (await client.get("/admin/kpi", headers=auth(admin))).json()
    assert k["last_7_days"]["search_success_rate"] is None
    assert k["snapshot"]["price_freshness"] is None
