from __future__ import annotations

from datetime import timedelta

import pytest
from sqlalchemy import select

from app.hours import local_now
from app.models import Favorite, PriceUnit, ShowKind, VenueEvent, VenueEventType, VenueKind, VenuePhoto
from conftest import LAT, LNG, auth

# ~111 195 m per degree of latitude.
M = 1 / 111195.0
NEVER = [None] * 7


def soon(minutes: int = 30):
    now = local_now()
    t = now + timedelta(minutes=minutes)
    if (t + timedelta(minutes=30)).date() != now.date():
        pytest.skip("too close to midnight for a 'today' session")
    return t


def tomorrow_at(hour: int, minute: int = 0):
    return (local_now() + timedelta(days=1)).replace(hour=hour, minute=minute, second=0, microsecond=0)


async def cafe_category(factory, sort: int = 2):
    return await factory.category("cafe", VenueKind.food, name={"uz": "Kafe", "ru": "Кафе", "en": "Cafe"}, sort=sort)


async def cinema_category(factory, sort: int = 4):
    return await factory.category(
        "cinema", VenueKind.cinema, name={"uz": "Kinoteatr", "ru": "Кинотеатр", "en": "Cinema"}, sort=sort
    )


# --------------------------------------------------------------------------- cities / categories


async def test_cities(client, factory):
    await factory.city()
    r = await client.get("/cities")
    assert r.status_code == 200
    assert r.json() == [{"id": 1, "slug": "urganch", "name": "Urganch", "lat": LAT, "lng": LNG}]
    r = await client.get("/cities", params={"lang": "ru"})
    assert r.json()[0]["name"] == "Ургенч"


async def test_categories_with_counts(client, factory):
    city = await factory.city()
    other = await factory.city("xiva", name={"uz": "Xiva"})
    cafe = await cafe_category(factory, sort=2)
    cinema = await cinema_category(factory, sort=1)
    await factory.venue(city, cafe, "Lola kafesi")
    await factory.venue(city, cafe, "Sohil kafesi")
    await factory.venue(city, cafe, "Yopiq kafe", is_active=False)
    await factory.venue(other, cafe, "Xiva kafesi")
    await factory.venue(city, cinema, "Yulduz kinoteatri")

    r = await client.get("/categories", params={"city": "urganch"})
    assert r.status_code == 200
    data = r.json()
    assert [c["slug"] for c in data] == ["cinema", "cafe"]  # by sort
    assert {c["slug"]: c["venue_count"] for c in data} == {"cinema": 1, "cafe": 2}
    assert data[1]["name"] == "Kafe" and data[1]["kind"] == "food"

    r = await client.get("/categories")
    assert {c["slug"]: c["venue_count"] for c in r.json()} == {"cinema": 1, "cafe": 3}

    r = await client.get("/categories", params={"city": "nowhere"})
    assert r.status_code == 404


# --------------------------------------------------------------------------- home


async def test_home(client, factory):
    city = await factory.city()
    cafe = await cafe_category(factory)
    cinema = await cinema_category(factory)
    far = await factory.venue(city, cafe, "Uzoq kafe", dlat=900 * M, rating_avg=4.9)
    near = await factory.venue(city, cafe, "Lola kafesi", dlat=350 * M, rating_avg=4.1, student_discount_percent=10)
    kino = await factory.venue(city, cinema, "Yulduz kinoteatri", dlat=850 * M, student_discount_percent=20)

    t = soon(30)
    movie = await factory.show("Sahro yulduzlari", poster_url="shows/1.jpg")
    play = await factory.show("Tohir va Zuhra", kind=ShowKind.play)
    await factory.session(kino, movie, starts_at=t, price=25000)
    await factory.session(kino, movie, starts_at=t + timedelta(minutes=10), price=25000)  # same show: skipped
    await factory.session(kino, play, starts_at=t + timedelta(minutes=5), price=30000)
    await factory.session(kino, play, starts_at=tomorrow_at(19))  # not today

    r = await client.get("/home", params={"lat": LAT, "lng": LNG})
    assert r.status_code == 200
    data = r.json()
    assert data["city"]["slug"] == "urganch"
    assert {c["slug"]: c["venue_count"] for c in data["categories"]} == {"cafe": 2, "cinema": 1}

    afisha = data["afisha"]
    assert [a["title"] for a in afisha] == ["Sahro yulduzlari", "Tohir va Zuhra"]
    first = afisha[0]
    assert first["kind_label"] == "Kino"
    assert afisha[1]["kind_label"] == "Teatr"
    assert first["time"] == f"{t:%H:%M}"
    assert first["venue_name"] == "Yulduz kinoteatri"
    assert first["venue_id"] == kino.id
    assert first["price"] == 25000
    assert first["discounted_price"] == 20000
    assert first["poster_url"].endswith("/shows/1.jpg")

    nearby = data["nearby"]
    assert [v["id"] for v in nearby] == [near.id, kino.id, far.id]
    assert nearby[0]["distance_text"] == "350 m"
    assert nearby[0]["badge"] == "Talaba −10%"

    # Without location: by rating.
    r = await client.get("/home")
    assert [v["id"] for v in r.json()["nearby"]][0] == far.id
    assert r.json()["nearby"][0]["distance_m"] is None


# --------------------------------------------------------------------------- category list


async def test_list_food_sorting_and_header(client, factory):
    city = await factory.city()
    cafe = await cafe_category(factory)
    a = await factory.venue(city, cafe, "Lola kafesi", dlat=350 * M, rating_avg=4.7, rating_count=128,
                            price_from=35000, price_unit=PriceUnit.check)
    b = await factory.venue(city, cafe, "Sohil kafesi", dlat=600 * M, rating_avg=4.5,
                            price_from=25000, price_unit=PriceUnit.check)
    c = await factory.venue(city, cafe, "Nur kafesi", dlat=900 * M, rating_avg=4.8)

    r = await client.get("/venues", params={"category": "cafe", "lat": LAT, "lng": LNG})
    assert r.status_code == 200
    data = r.json()
    assert data["total"] == 3
    assert [v["id"] for v in data["items"]] == [a.id, b.id, c.id]
    assert data["header"]["title"] == "Kafe"
    assert data["header"]["subtitle"] == "3 ta joy"
    first = data["items"][0]
    assert first["price_text"] == "~35 000 soʻm"
    assert first["distance_text"] == "350 m"
    assert first["rating"] == 4.7 and first["rating_count"] == 128
    assert first["category"]["slug"] == "cafe"

    r = await client.get("/venues", params={"category": "cafe", "sort": "rating", "lat": LAT, "lng": LNG})
    assert [v["id"] for v in r.json()["items"]] == [c.id, a.id, b.id]

    # distance without a location falls back to rating
    r = await client.get("/venues", params={"category": "cafe"})
    assert [v["id"] for v in r.json()["items"]] == [c.id, a.id, b.id]
    assert r.json()["items"][0]["distance_m"] is None

    r = await client.get("/venues", params={"category": "cafe", "sort": "price", "lat": LAT, "lng": LNG})
    data = r.json()
    assert [v["id"] for v in data["items"]] == [b.id, a.id, c.id]  # no price -> last
    assert data["header"]["subtitle"] == "3 ta joy · arzonroq birinchi"

    r = await client.get("/venues", params={"category": "cafe", "lang": "ru"})
    assert r.json()["header"]["subtitle"] == "3 места"
    assert r.json()["header"]["title"] == "Кафе"

    r = await client.get("/venues", params={"category": "cafe", "limit": 1, "offset": 1, "lat": LAT, "lng": LNG})
    data = r.json()
    assert data["total"] == 3
    assert [v["id"] for v in data["items"]] == [b.id]

    r = await client.get("/venues", params={"category": "nope"})
    assert r.status_code == 404


async def test_list_filters(client, factory):
    city = await factory.city()
    cafe = await cafe_category(factory)
    fun = await factory.category("fun", VenueKind.general, name={"uz": "Koʻngilochar"})
    open_ = await factory.venue(city, cafe, "Nur kafesi", dlat=300 * M, always_open=True,
                                student_discount_percent=10, tags=["vegetarian"])
    closed = await factory.venue(city, cafe, "Tong kafesi", dlat=2000 * M, hours=None)
    park = await factory.venue(city, fun, "Istirohat bogʻi", dlat=2800 * M, is_free=True, always_open=True)

    async def ids(**params):
        r = await client.get("/venues", params=params)
        assert r.status_code == 200, r.text
        return [v["id"] for v in r.json()["items"]]

    assert await ids(category="cafe", open_now="true") == [open_.id]
    assert await ids(category="cafe", discount="true") == [open_.id]
    assert await ids(category="cafe", tag="vegetarian") == [open_.id]
    assert await ids(category="cafe", lat=LAT, lng=LNG, max_distance_m=1000) == [open_.id]
    assert await ids(free="true") == [park.id]
    assert set(await ids()) == {open_.id, closed.id, park.id}

    r = await client.get("/venues", params={"category": "fun"})
    item = r.json()["items"][0]
    assert item["price_text"] == "kirish bepul"
    assert item["open"]["text"] == "kecha-kunduz"
    assert r.json()["header"]["hint"] == "Kechki 22:00 dan keyin ochiq joylar: 1 ta"

    r = await client.get("/venues", params={"category": "cafe"})
    assert r.json()["header"]["hint"] == "Talaba chegirmasi bor joylar: 1 ta"


async def test_list_favorites_flag(client, factory, db):
    city = await factory.city()
    cafe = await cafe_category(factory)
    a = await factory.venue(city, cafe, "Lola kafesi")
    b = await factory.venue(city, cafe, "Sohil kafesi")
    user = await factory.user()
    db.add(Favorite(user_id=user.id, venue_id=b.id))
    await db.commit()

    r = await client.get("/venues", params={"category": "cafe"}, headers=auth(user))
    fav = {v["id"]: v["is_favorite"] for v in r.json()["items"]}
    assert fav == {a.id: False, b.id: True}

    r = await client.get("/venues", params={"category": "cafe"})
    assert not any(v["is_favorite"] for v in r.json()["items"])


async def test_list_cinema_sessions(client, factory):
    city = await factory.city()
    cinema = await cinema_category(factory)
    yulduz = await factory.venue(city, cinema, "Yulduz kinoteatri", dlat=850 * M, student_discount_percent=20)
    navruz = await factory.venue(city, cinema, "Navroʻz kinoteatri", dlat=1500 * M, student_discount_percent=30)
    movie = await factory.show()
    t = soon(60)
    await factory.session(yulduz, movie, starts_at=t, price=25000)
    await factory.session(yulduz, movie, starts_at=t + timedelta(minutes=1), price=20000)
    await factory.session(yulduz, movie, starts_at=local_now() - timedelta(hours=1), price=5000)  # past
    tm = tomorrow_at(20, 10)
    await factory.session(navruz, movie, starts_at=tm, price=30000)

    r = await client.get("/venues", params={"category": "cinema", "lat": LAT, "lng": LNG})
    assert r.status_code == 200
    data = r.json()
    assert data["total"] == 2
    items = {v["id"]: v for v in data["items"]}
    assert items[yulduz.id]["extra"] == f"seans {t:%H:%M}"
    assert items[yulduz.id]["price_text"] == "20 000 soʻm"  # cheapest upcoming ticket
    assert items[navruz.id]["extra"] == "ertaga 20:10"
    assert items[navruz.id]["price_text"] == "30 000 soʻm"
    assert data["header"]["subtitle"] == "2 ta kinoteatr · bugun 2 seans"
    assert data["header"]["hint"] == "Talabalik QR-kodi bilan chiptalar 20–30% arzonroq"

    r = await client.get("/venues", params={"category": "cinema", "day": "today"})
    assert [v["id"] for v in r.json()["items"]] == [yulduz.id]

    r = await client.get("/venues", params={"category": "cinema", "day": "tomorrow"})
    data = r.json()
    assert [v["id"] for v in data["items"]] == [navruz.id]
    assert data["header"]["subtitle"] == "1 ta kinoteatr · ertaga 1 seans"

    r = await client.get("/venues", params={"category": "cinema", "sort": "price"})
    assert [v["id"] for v in r.json()["items"]] == [yulduz.id, navruz.id]


async def test_list_theatre(client, factory):
    city = await factory.city()
    theatre = await factory.category("theatre", VenueKind.theatre, name={"uz": "Teatr"})
    drama = await factory.venue(city, theatre, "Drama teatri")
    play = await factory.show("Tohir va Zuhra", kind=ShowKind.play)
    t = soon(45)
    await factory.session(drama, play, starts_at=t, price=30000)

    r = await client.get("/venues", params={"category": "theatre"})
    data = r.json()
    assert data["items"][0]["extra"] == f"bugun {t:%H:%M}"
    assert data["header"]["subtitle"] == "1 ta teatr · bugun 1 ta spektakl"


async def test_list_education(client, factory):
    city = await factory.city()
    edu = await factory.category("education", VenueKind.education, name={"uz": "Oʻquv markazi"})
    ziyo = await factory.venue(city, edu, "Ziyo oʻquv markazi", tags=["first_lesson_free"])
    kelajak = await factory.venue(city, edu, "Kelajak IT maktabi")
    await factory.course(ziyo, "Ingliz tili", 300000, section="Tillar")
    await factory.course(ziyo, "Rus tili", 350000, section="Tillar")
    await factory.course(kelajak, "Python", 500000, section="IT")

    r = await client.get("/venues", params={"category": "education", "sort": "price"})
    data = r.json()
    assert [v["id"] for v in data["items"]] == [ziyo.id, kelajak.id]
    assert data["items"][0]["price_text"] == "300 000/oy"
    assert data["items"][0]["badge"] == "1-dars bepul"
    assert data["items"][1]["price_text"] == "500 000/oy"
    assert data["header"]["subtitle"] == "2 ta markaz · narx oyiga"
    assert data["header"]["hint"] == "Birinchi dars bepul boʻlgan markazlar: 1 ta"

    r = await client.get("/venues", params={"category": "education", "section": "it"})
    assert [v["id"] for v in r.json()["items"]] == [kelajak.id]
    r = await client.get("/venues", params={"category": "education", "section": "Tillar"})
    assert [v["id"] for v in r.json()["items"]] == [ziyo.id]


# --------------------------------------------------------------------------- detail / events


async def test_venue_detail(client, factory, db):
    city = await factory.city()
    cafe = await cafe_category(factory)
    v = await factory.venue(
        city,
        cafe,
        "Lola kafesi",
        dlat=600 * M,
        description={"uz": "Oilaviy kafe"},
        landmark={"uz": "Markaziy bozor roʻparasida"},
        phone="+998620000000",
        transit_stop={"uz": "Markaziy bozor bekati"},
        transit_stop_distance_m=150,
        transit_routes=["5", "12", "27"],
        student_discount_percent=10,
        discount_note={"uz": "tushlik menyusiga"},
        discount_hours="11:00-16:00",
        price_from=35000,
        price_unit=PriceUnit.check,
    )
    db.add_all([VenuePhoto(venue_id=v.id, url="venues/1/b.jpg", sort=1),
                VenuePhoto(venue_id=v.id, url="venues/1/a.jpg", sort=0)])
    await db.commit()
    user = await factory.user()
    db.add(Favorite(user_id=user.id, venue_id=v.id))
    await db.commit()

    r = await client.get(f"/venues/{v.id}", params={"lat": LAT, "lng": LNG}, headers=auth(user))
    assert r.status_code == 200, r.text
    d = r.json()
    assert d["id"] == v.id and d["name"] == "Lola kafesi"
    assert d["description"] == "Oilaviy kafe"
    assert d["landmark"] == "Markaziy bozor roʻparasida"
    assert d["phone"] == "+998620000000"
    assert d["hours_lines"] == ["Har kuni · 09:00–23:00"]
    assert d["photo_count"] == 2
    assert d["photos"][0].endswith("venues/1/a.jpg")
    assert d["photo_url"].endswith("venues/1/a.jpg")
    assert d["transit"] == {"stop": "Markaziy bozor bekati", "distance_m": 150, "distance_text": "150 m",
                            "routes": ["5", "12", "27"]}
    assert d["walk"] == {"distance_text": "600 m", "minutes": 8}
    assert d["tabs"] == ["overview", "menu", "reviews"]
    assert d["discount"] == {"percent": 10, "note": "tushlik menyusiga", "hours": "11:00-16:00", "offer": None}
    assert d["is_favorite"] is True
    assert d["price_text"] == "~35 000 soʻm"
    assert d["listing_updated_at"] is None

    events = (await db.scalars(select(VenueEvent))).all()
    assert len(events) == 1
    assert events[0].type == VenueEventType.view and events[0].user_id == user.id

    # Guest, no location.
    r = await client.get(f"/venues/{v.id}")
    d = r.json()
    assert d["walk"] is None and d["distance_m"] is None and d["is_favorite"] is False
    assert len((await db.scalars(select(VenueEvent))).all()) == 2

    assert (await client.get("/venues/9999")).status_code == 404


async def test_venue_detail_tabs(client, factory):
    city = await factory.city()
    cinema = await cinema_category(factory)
    edu = await factory.category("education", VenueKind.education)
    park = await factory.category("park", VenueKind.general)
    k = await factory.venue(city, cinema, "Yulduz")
    e = await factory.venue(city, edu, "Ziyo")
    p = await factory.venue(city, park, "Bogʻ")
    assert (await client.get(f"/venues/{k.id}")).json()["tabs"] == ["overview", "sessions", "reviews"]
    assert (await client.get(f"/venues/{e.id}")).json()["tabs"] == ["overview", "courses", "reviews"]
    assert (await client.get(f"/venues/{p.id}")).json()["tabs"] == ["overview", "reviews"]


async def test_venue_events(client, factory, db):
    city = await factory.city()
    cafe = await cafe_category(factory)
    v = await factory.venue(city, cafe)
    user = await factory.user()

    r = await client.post(f"/venues/{v.id}/events", json={"type": "direction"})
    assert r.status_code == 204
    r = await client.post(f"/venues/{v.id}/events", json={"type": "call"}, headers=auth(user))
    assert r.status_code == 204
    r = await client.post(f"/venues/{v.id}/events", json={"type": "view"})
    assert r.status_code == 422
    r = await client.post("/venues/9999/events", json={"type": "call"})
    assert r.status_code == 404

    events = (await db.scalars(select(VenueEvent).order_by(VenueEvent.id))).all()
    assert [(e.type, e.user_id) for e in events] == [(VenueEventType.direction, None), (VenueEventType.call, user.id)]


# --------------------------------------------------------------------------- map / afisha


async def test_map_venues(client, factory):
    city = await factory.city()
    cafe = await cafe_category(factory)
    cinema = await cinema_category(factory)
    a = await factory.venue(city, cafe, "Lola kafesi", dlat=350 * M)
    b = await factory.venue(city, cinema, "Yulduz", dlat=100 * M)
    await factory.venue(city, cafe, "Yopiq", is_active=False)

    r = await client.get("/map/venues", params={"lat": LAT, "lng": LNG})
    assert r.status_code == 200
    assert [v["id"] for v in r.json()] == [b.id, a.id]
    assert r.json()[0]["lat"] == pytest.approx(LAT + 100 * M)

    r = await client.get("/map/venues", params={"category": "cafe"})
    assert [v["id"] for v in r.json()] == [a.id]


async def test_afisha_by_date(client, factory):
    city = await factory.city()
    cinema = await cinema_category(factory)
    v1 = await factory.venue(city, cinema, "Yulduz")
    v2 = await factory.venue(city, cinema, "Navroʻz")
    movie = await factory.show("Sahro yulduzlari")
    t1 = tomorrow_at(18)
    await factory.session(v1, movie, starts_at=t1, price=25000)
    await factory.session(v1, movie, starts_at=tomorrow_at(21), price=25000)  # same show+venue: skipped
    await factory.session(v2, movie, starts_at=tomorrow_at(19), price=30000)

    r = await client.get("/afisha", params={"date": t1.date().isoformat()})
    assert r.status_code == 200
    data = r.json()
    assert [(a["venue_id"], a["time"]) for a in data] == [(v1.id, "18:00"), (v2.id, "19:00")]
    assert data[0]["starts_at"].endswith("+05:00")

    r = await client.get("/afisha")
    assert r.json() == []
