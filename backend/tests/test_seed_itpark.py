"""IT Park demo seed (app.seed_itpark): runs on an empty DB and on top of app.seed, and
the app endpoints show sensible content afterwards."""

from __future__ import annotations

import io
from datetime import timedelta
from pathlib import Path

import pytest
from PIL import Image
from sqlalchemy import func, select

from app import seed_itpark as si
from app.config import get_settings
from app.hours import local_now
from app.models import Review, SearchLog, Show, StudentProfile, StudentStatus, User, UserRole, Venue
from app.seed import seed as base_seed
from conftest import auth

LAT, LNG = 41.5584, 60.6218
_FILES = ["cafe_interior_1", "osh", "lagmon", "it_classroom_1", "poster_tohir_zuhra", "urgench_ogahiy_theatre"]


@pytest.fixture
def demo_media(tmp_path) -> Path:
    src = tmp_path / "demo_media"
    src.mkdir()
    buf = io.BytesIO()
    Image.new("RGB", (8, 8), (200, 120, 40)).save(buf, "JPEG")
    for name in _FILES:
        (src / f"{name}.jpg").write_bytes(buf.getvalue())
    return src


async def _venue(db, name: str) -> Venue:
    return (await db.execute(select(Venue).where(Venue.name["uz"].astext == name))).scalar_one()


async def _count(db, model, *where) -> int:
    return (await db.execute(select(func.count()).select_from(model).where(*where))).scalar_one()


async def test_seed_itpark_on_empty_db(db, client, demo_media):
    summary = await si.seed_itpark(db, media_src=demo_media)
    assert summary["removed_venues"] == 0
    assert summary["venues"] == len(si.VENUES) >= 35
    assert set(summary["by_category"]) == {"restoran", "kafe", "teatr", "kinoteatr", "oquv-markazi", "kongilochar"}
    assert (Path(get_settings().media_dir) / "demo" / "osh.jpg").is_file()

    # Home: nearest venue is IT Park itself, all categories have venues.
    r = await client.get("/home", params={"lat": LAT, "lng": LNG})
    assert r.status_code == 200, r.text
    home = r.json()
    assert len(home["nearby"]) == 10
    assert home["nearby"][0]["distance_m"] <= 300
    assert all(c["venue_count"] > 0 for c in home["categories"])

    r = await client.get("/categories")
    assert {c["slug"]: c["venue_count"] for c in r.json()}["kafe"] >= 8

    r = await client.get("/map/venues", params={"lat": LAT, "lng": LNG})
    assert len(r.json()) == len(si.VENUES)

    # Owner's cafe: photos, discount, menu with dish photos.
    sabo = await _venue(db, "SABO")
    r = await client.get(f"/venues/{sabo.id}", params={"lat": LAT, "lng": LNG})
    d = r.json()
    assert d["photos"][0].endswith("/media/demo/cafe_interior_1.jpg")
    assert any(p.endswith("demo/osh.jpg") for p in d["photos"])
    assert d["discount"]["percent"] == 15 and d["discount"]["hours"] == "11:00-16:00"
    assert d["landmark"] and d["description"] and d["phone"].startswith("+998 62 000 0")
    assert d["transit"]["routes"] and d["distance_m"] < 300
    assert 4 <= d["rating_count"] <= 12 and 3.0 <= d["rating"] <= 5.0

    menu = (await client.get(f"/venues/{sabo.id}/menu")).json()
    assert 3 <= len(menu["sections"]) <= 4
    assert all(4 <= len(s["items"]) <= 8 for s in menu["sections"])
    items = [i for s in menu["sections"] for i in s["items"]]
    osh = next(i for i in items if i["name"] == "Osh")
    assert osh["photo_url"].endswith("demo/osh.jpg") and osh["discounted_price"] is not None
    tea = next(i for i in items if i["name"] == "Koʻk choy")
    assert tea["discounted_price"] is None  # lunch-menu discount only

    reviews = (await client.get(f"/venues/{sabo.id}/reviews")).json()
    assert reviews["total"] == 12 and all(x["text"] for x in reviews["items"])

    # IT Park courses.
    itpark = await _venue(db, "IT Park Urganch")
    r = await client.get(f"/venues/{itpark.id}", params={"lat": LAT, "lng": LNG})
    assert r.json()["photos"][0].endswith("demo/it_classroom_1.jpg")
    courses = (await client.get(f"/venues/{itpark.id}/courses")).json()
    assert {s["name"] for s in courses["sections"]} == {"IT", "Tillar"}
    assert len(courses["items"]) >= 6
    assert all(350000 <= c["price_monthly"] <= 900000 for c in courses["items"])
    assert courses["items"][0]["discounted_price"] == courses["items"][0]["price_monthly"] * 80 // 100
    r = await client.get("/venues", params={"category": "oquv-markazi", "section": "IT", "lat": LAT, "lng": LNG})
    assert r.json()["total"] >= 2

    # Theatre: posters, no Monday shows; cinema: 4 films today.
    theatre = await _venue(db, "Ogahiy nomidagi Xorazm viloyat musiqali drama teatri")
    r = await client.get(f"/venues/{theatre.id}")
    assert r.json()["photos"][0].endswith("demo/urgench_ogahiy_theatre.jpg")
    sess = (await client.get(f"/venues/{theatre.id}/sessions")).json()
    assert len(sess["dates"]) >= 4
    assert all(x["date"] and _weekday(x["date"]) != 0 for x in sess["dates"][1:])
    tohir = (await db.execute(select(Show).where(Show.title["uz"].astext == "Tohir va Zuhra"))).scalar_one()
    assert tohir.poster_url == "demo/poster_tohir_zuhra.jpg"
    cinema = await _venue(db, "Iqbol kinoteatri")
    sess = (await client.get(f"/venues/{cinema.id}/sessions")).json()
    assert len(sess["shows"]) == 4
    assert all(25000 <= s["price"] <= 45000 for s in sess["shows"])

    # Budget search near IT Park.
    r = await client.get("/search", params={"q": "tushlik 30000", "lat": LAT, "lng": LNG})
    budget = r.json()["budget"]
    assert budget["total"] >= 15
    assert all(i["price"] <= 30000 for i in budget["items"])
    assert len({i["venue"]["id"] for i in budget["items"]}) >= 5
    r = await client.get("/search/budget", params={"q": "kofe 15000", "lat": LAT, "lng": LNG})
    assert r.json()["total"] >= 3
    # The "unmet demand" queries really have no results.
    for q in ("tushlik 15000", "kofe 10000", "nonushta 10000", "pitsa 40000"):
        r = await client.get("/search/budget", params={"q": q, "lat": LAT, "lng": LNG})
        assert r.json()["total"] == 0, q

    # Business panel.
    owner = (await db.execute(select(User).where(User.phone == si.OWNER_PHONE))).scalar_one()
    assert owner.role == UserRole.owner and owner.name == "Biznes demo"
    r = await client.get("/business/venues", headers=auth(owner))
    mine = r.json()
    assert len(mine) == 3
    assert {m["venue"]["id"] for m in mine} == {sabo.id, itpark.id, theatre.id}
    assert next(m for m in mine if m["venue"]["id"] == sabo.id)["subscription"]["is_active"]
    for period in ("week", "month"):
        stats = (await client.get(f"/business/venues/{sabo.id}/stats", headers=auth(owner),
                                  params={"period": period})).json()
        values = {m["key"]: m for m in stats["metrics"]}
        assert values["view"]["value"] > 300 and values["qr_visit"]["value"] > 20
        assert values["view"]["change_percent"] is not None
    demand = (await client.get(f"/business/venues/{sabo.id}/demand", headers=auth(owner))).json()
    assert demand[0]["label"] == "Tushlik 15 000 soʻmgacha" and demand[0]["count"] >= 30
    compare = (await client.get(f"/business/venues/{sabo.id}/price-compare", headers=auth(owner))).json()
    assert {c["item_name"] for c in compare} >= {"Lavash", "Gamburger"}

    # Student demo.
    student = (await db.execute(select(User).where(User.phone == si.STUDENT_PHONE))).scalar_one()
    profile = await db.get(StudentProfile, student.id)
    assert profile.status == StudentStatus.verified and profile.course_year == 2
    assert (await client.get("/student/qr", headers=auth(student))).status_code == 200
    favs = (await client.get("/me/favorites", headers=auth(student))).json()
    assert len(favs["items"]) >= 5
    sugg = (await client.get("/search/suggestions", headers=auth(student))).json()
    assert "tushlik 30000" in sugg["recent"]


def _weekday(iso: str) -> int:
    from datetime import date

    return date.fromisoformat(iso).weekday()


async def test_seed_itpark_replaces_old_demo(db, demo_media):
    assert await base_seed(db) is True
    old = await _count(db, Venue)
    summary = await si.seed_itpark(db, media_src=demo_media)
    assert summary["removed_venues"] == old
    assert await _count(db, Venue) == len(si.VENUES)
    assert await _count(db, Venue, Venue.name["uz"].astext == "Lola kafesi") == 0
    assert await _count(db, Show, Show.title["uz"].astext == "Sahro yulduzlari") == 0
    old_logs = await _count(db, SearchLog, SearchLog.query == "tushlik 15 000 soʻmgacha")
    assert old_logs == 0
    # Old users are kept and renamed.
    owner = (await db.execute(select(User).where(User.phone == si.OWNER_PHONE))).scalar_one()
    assert owner.name == "Biznes demo"
    admin = (await db.execute(select(User).where(User.phone == "+998900000000"))).scalar_one()
    assert admin.role == UserRole.admin

    # Re-running replaces its own data (idempotent).
    reviews = await _count(db, Review)
    logs = await _count(db, SearchLog)
    db.expire_all()
    summary = await si.seed_itpark(db, media_src=demo_media, now=local_now() + timedelta(minutes=1))
    assert summary["removed_venues"] == len(si.VENUES)
    assert await _count(db, Venue) == len(si.VENUES)
    assert await _count(db, Review) == reviews
    assert await _count(db, SearchLog) == logs


async def test_seed_itpark_pilot_flags(db, client, demo_media):
    await si.seed_itpark(db, media_src=demo_media)
    venues = (await db.execute(select(Venue))).scalars().all()

    # Every seeded venue is demo content.
    cards = (await client.get("/map/venues", params={"lat": LAT, "lng": LNG})).json()
    assert cards and all(c["is_demo"] for c in cards)

    # Verified is not "all subscribed ones".
    assert any(v.subscription_plan and not v.is_verified for v in venues)
    assert any(v.is_verified and not v.subscription_plan for v in venues)

    # Free-form offers instead of a percent.
    offers = {v.name["uz"]: v.student_offer for v in venues if v.student_offer}
    assert 3 <= len(offers) <= 4
    assert offers["Jasmin"] == "Choy bepul"
    assert offers["Talabalar oshxonasi"] == "Talaba kombo 22 000"
    jasmin = await _venue(db, "Jasmin")
    assert jasmin.student_discount_percent is None
    card = next(c for c in cards if c["id"] == jasmin.id)
    assert card["badge"] == "Choy bepul"
    d = (await client.get(f"/venues/{jasmin.id}")).json()
    assert d["discount"]["percent"] is None and d["discount"]["note"] == "Choy bepul"

    # A few venues with stale prices, most fresh.
    stale_venues = set()
    fresh_venues = set()
    from app.models import Category, VenueKind

    food = (await db.execute(select(Venue).join(Category, Category.id == Venue.category_id)
                             .where(Category.kind == VenueKind.food))).scalars().all()
    for v in food:
        menu = (await client.get(f"/venues/{v.id}/menu")).json()
        items = [i for s in menu["sections"] for i in s["items"]]
        if not items:
            continue
        (stale_venues if any(i["price_stale"] for i in items) else fresh_venues).add(v.name["uz"])
    assert 2 <= len(stale_venues) <= 3, stale_venues
    assert len(fresh_venues) >= 3 * len(stale_venues)
    assert "SABO" in fresh_venues
