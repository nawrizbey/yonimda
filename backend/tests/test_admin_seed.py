"""Demo seed + admin panel (auth, pages, upload, student verification, editing)."""

from __future__ import annotations

import io
from collections.abc import AsyncIterator
from datetime import timedelta
from pathlib import Path

import httpx
import pytest_asyncio
from PIL import Image
from sqlalchemy import func, select

from app.admin import VIEWS, private_dir
from app.config import get_settings
from app.hours import local_now
from app.main import app
from app.models import (
    Category,
    City,
    Course,
    MenuItem,
    Review,
    SearchLog,
    Session,
    Show,
    StudentProfile,
    StudentStatus,
    User,
    UserRole,
    Venue,
    VenueEvent,
    VenuePhoto,
)
from app.seed import seed


@pytest_asyncio.fixture
async def admin_client() -> AsyncIterator[httpx.AsyncClient]:
    transport = httpx.ASGITransport(app=app)
    async with httpx.AsyncClient(transport=transport, base_url="http://test") as c:
        yield c


async def _login(c: httpx.AsyncClient) -> None:
    s = get_settings()
    r = await c.post("/admin/login", data={"username": s.admin_username, "password": s.admin_password})
    assert r.status_code == 302, r.text


async def _count(db, model) -> int:
    return (await db.execute(select(func.count()).select_from(model))).scalar_one()


def _jpeg(size=(2400, 1200), color=(200, 30, 30)) -> bytes:
    buf = io.BytesIO()
    Image.new("RGB", size, color).save(buf, "JPEG")
    return buf.getvalue()


# ----------------------------------------------------------------------------- seed


async def test_seed_demo_data(db):
    assert await seed(db) is True

    assert await _count(db, City) == 1
    cats = (await db.execute(select(Category).order_by(Category.sort))).scalars().all()
    assert [c.slug for c in cats] == ["restoran", "kafe", "teatr", "kinoteatr", "oquv-markazi", "kongilochar"]
    assert {c.slug: c.kind.value for c in cats}["kinoteatr"] == "cinema"
    assert await _count(db, Venue) >= 26

    lola = (await db.execute(select(Venue).where(Venue.name["uz"].astext == "Lola kafesi"))).scalar_one()
    assert lola.transit_stop["uz"] == "Markaziy bozor bekati"
    assert lola.transit_stop_distance_m == 150
    assert lola.transit_routes == ["5", "12", "27"]
    assert lola.landmark["uz"] == "Markaziy bozor roʻparasida"
    assert lola.phone == "+998 62 000 00 00"
    assert lola.student_discount_percent == 10
    assert lola.rating_count == 128 and round(lola.rating_avg, 1) == 4.7
    assert lola.subscription_plan == "start"
    days_left = (lola.subscription_until - local_now()).days
    assert 11 <= days_left <= 12

    owner = (await db.execute(select(User).where(User.phone == "+998900000001"))).scalar_one()
    assert owner.role == UserRole.owner and lola.owner_id == owner.id
    admin = (await db.execute(select(User).where(User.phone == "+998900000000"))).scalar_one()
    assert admin.role == UserRole.admin

    # Rating counts follow the designs everywhere.
    drama = (await db.execute(select(Venue).where(Venue.name["uz"].astext == "Drama teatri"))).scalar_one()
    assert drama.rating_count == 310 and round(drama.rating_avg, 1) == 4.9
    written = (
        await db.execute(select(Review).where(Review.venue_id == lola.id, Review.text.is_not(None)))
    ).scalars().all()
    assert {r.author_name for r in written} == {"Aziza M.", "Timur K.", "Dilnoza R."}

    # Menu (Menyu.dc.html) + budget item.
    shashlik = (
        await db.execute(select(MenuItem).where(MenuItem.name["uz"].astext == "Shashlik", MenuItem.price == 18000))
    ).scalar_one()
    assert "lunch" in shashlik.tags

    # Sessions: next 7 days, today included.
    now = local_now()
    start = now.replace(hour=0, minute=0, second=0, microsecond=0)
    times = (await db.execute(select(Session.starts_at))).scalars().all()
    assert len(times) > 100
    assert all(start <= t < start + timedelta(days=7, hours=1) for t in times)
    assert {s.title["uz"] for s in (await db.execute(select(Show))).scalars()} >= {
        "Sahro yulduzlari", "Oxirgi bekat", "Kichik sayyoh", "Tohir va Zuhra", "Kelinlar qoʻzgʻoloni", "Oltin baliqcha",
    }
    assert await _count(db, Course) >= 13

    demand = (
        await db.execute(
            select(func.count()).where(SearchLog.demand_key == "Tushlik 15 000 soʻmgacha", SearchLog.results_count == 0)
        )
    ).scalar_one()
    assert demand == 42
    qr = (
        await db.execute(
            select(func.count()).where(
                VenueEvent.venue_id == lola.id,
                VenueEvent.type == "qr_visit",
                VenueEvent.created_at >= now - timedelta(days=7),
            )
        )
    ).scalar_one()
    assert qr == 64

    # Idempotent.
    venues_before = await _count(db, Venue)
    assert await seed(db) is False
    assert await _count(db, Venue) == venues_before


# ----------------------------------------------------------------------------- admin


async def test_admin_requires_login(admin_client):
    r = await admin_client.get("/admin/")
    assert r.status_code == 302 and r.headers["location"].endswith("/admin/login")
    r = await admin_client.get("/admin/venue/list")
    assert r.status_code == 302
    r = await admin_client.get("/admin/upload")
    assert r.status_code == 302
    r = await admin_client.get("/admin/login")
    assert r.status_code == 200 and 'name="username"' in r.text
    r = await admin_client.post("/admin/login", data={"username": "admin", "password": "definitely-wrong"})
    assert r.status_code == 400


async def test_admin_pages_render(admin_client, db):
    await seed(db)
    await _login(admin_client)
    assert (await admin_client.get("/admin/")).status_code == 200
    for view in VIEWS:
        if not getattr(view, "is_model", False):
            continue
        r = await admin_client.get(f"/admin/{view.identity}/list")
        assert r.status_code == 200, (view.identity, r.text[:500])
        if view.can_create:
            r = await admin_client.get(f"/admin/{view.identity}/create")
            assert r.status_code == 200, (view.identity, r.text[:500])
    lola_id = (await db.execute(select(Venue.id).order_by(Venue.id).limit(1))).scalar_one()
    for path in (f"/admin/venue/details/{lola_id}", f"/admin/venue/edit/{lola_id}", "/admin/upload",
                 "/admin/venue/list?search=Lola", "/admin/session/list?search=Sahro"):
        r = await admin_client.get(path)
        assert r.status_code == 200, (path, r.text[:500])
    assert "Lola kafesi" in (await admin_client.get("/admin/venue/list?search=Lola")).text


async def test_admin_edit_venue_i18n(admin_client, factory, db):
    city = await factory.city()
    cat = await factory.category("kafe")
    venue = await factory.venue(city, cat)
    await _login(admin_client)
    form = {
        "city": str(city.id),
        "category": str(cat.id),
        "name": "uz: Yangi nom\nru: Новое имя",
        "description": "",
        "landmark": "Bozor yonida",
        "address": "Xonqa koʻchasi, 1",
        "lat": "41.55",
        "lng": "60.63",
        "phone": "",
        "hours": "10:00-22:00",
        "transit_stop": "",
        "transit_stop_distance_m": "",
        "transit_routes": "5, 12",
        "student_discount_percent": "15",
        "discount_note": "",
        "discount_hours": "",
        "price_from": "",
        "price_unit": "__None",
        "tags": "kids, late_night",
        "is_active": "y",
        "subscription_plan": "",
        "subscription_until": "2030-01-01 10:00:00",
        "listing_updated_at": "",
        "owner_id": "",
        "save": "Save",
    }
    r = await admin_client.post(f"/admin/venue/edit/{venue.id}", data=form)
    assert r.status_code == 302, r.text[:2000]
    await db.refresh(venue)
    assert venue.name == {"uz": "Yangi nom", "ru": "Новое имя"}
    assert venue.landmark == {"uz": "Bozor yonida"}
    assert venue.hours == [[["10:00", "22:00"]]] * 7
    assert venue.transit_routes == ["5", "12"]
    assert venue.tags == ["kids", "late_night"]
    assert venue.student_discount_percent == 15
    assert venue.phone is None and venue.price_unit is None
    assert venue.subscription_until.utcoffset() is not None
    assert venue.subscription_until.astimezone(local_now().tzinfo).hour == 10


async def test_admin_upload_venue_photo(admin_client, factory, db):
    city = await factory.city()
    cat = await factory.category("kafe")
    venue = await factory.venue(city, cat)
    show = await factory.show()
    await _login(admin_client)

    r = await admin_client.post(
        "/admin/upload",
        data={"target": "venue", "venue_id": str(venue.id)},
        files=[("files", ("a.jpg", _jpeg(), "image/jpeg")), ("files", ("b.png", _jpeg((300, 300)), "image/jpeg"))],
    )
    assert r.status_code == 200, r.text[:1000]
    photos = (await db.execute(select(VenuePhoto).where(VenuePhoto.venue_id == venue.id).order_by(VenuePhoto.sort))).scalars().all()
    assert len(photos) == 2
    path = Path(get_settings().media_dir) / photos[0].url
    assert photos[0].url.startswith(f"venues/{venue.id}/") and path.is_file()
    with Image.open(path) as im:
        assert max(im.size) == 1600 and im.format == "JPEG"

    r = await admin_client.post(
        "/admin/upload", data={"target": "show", "show_id": str(show.id)},
        files=[("files", ("p.jpg", _jpeg((800, 1200)), "image/jpeg"))],
    )
    assert r.status_code == 200
    await db.refresh(show)
    assert show.poster_url and show.poster_url.startswith(f"shows/{show.id}/")

    r = await admin_client.post(
        "/admin/upload", data={"target": "venue", "venue_id": str(venue.id)},
        files=[("files", ("x.jpg", b"not an image", "image/jpeg"))],
    )
    assert r.status_code == 400


async def test_admin_student_verification(admin_client, factory, db):
    user = await factory.user("+998901112233")
    profile = await factory.student(user, status=StudentStatus.pending)
    card_rel = f"students/{user.id}/card.jpg"
    card_path = private_dir() / card_rel
    card_path.parent.mkdir(parents=True, exist_ok=True)
    card_path.write_bytes(_jpeg((100, 60)))
    profile.card_photo_url = card_rel
    await db.commit()

    # Private photo is admin-only.
    r = await admin_client.get(f"/admin/student-card/{user.id}")
    assert r.status_code == 302

    await _login(admin_client)
    r = await admin_client.get(f"/admin/student-card/{user.id}")
    assert r.status_code == 200 and r.content[:2] == b"\xff\xd8"
    assert (await admin_client.get("/admin/student-card/999999")).status_code == 404
    assert (await admin_client.get(f"/admin/student-profile/details/{user.id}")).status_code == 200

    uid = user.id
    r = await admin_client.get(f"/admin/student-profile/action/approve?pks={uid}")
    assert r.status_code == 302
    db.expire_all()
    p = await db.get(StudentProfile, uid)
    assert p.status == StudentStatus.verified and p.verified_at is not None

    r = await admin_client.get(f"/admin/student-profile/action/reject?pks={uid}")
    assert r.status_code == 302
    db.expire_all()
    p = await db.get(StudentProfile, uid)
    assert p.status == StudentStatus.rejected and p.verified_at is None and p.reject_reason
