from __future__ import annotations

from datetime import datetime, timedelta, timezone
from zoneinfo import ZoneInfo

import pytest
from sqlalchemy import select, update

from app.budget import demand_key, max_price_text, parse_budget, radius_text, what_text
from app.hours import local_now
from app.models import MenuItem, SearchLog, VenueKind
from app.texts import count_text, relative_day_text
from conftest import LAT, LNG, auth

M = 1 / 111195.0


# --------------------------------------------------------------------------- parser (pure)


@pytest.mark.parametrize(
    "q, tags, price, radius",
    [
        ("Tushlik 20 000 soʻmgacha", ["lunch"], 20000, None),
        ("tushlik 20000 so'mgacha", ["lunch"], 20000, None),
        ("tushlik 20k", ["lunch"], 20000, None),
        ("tushlik 20 ming", ["lunch"], 20000, None),
        ("tushlik 20 mingacha", ["lunch"], 20000, None),
        ("tushlik 20 gacha", ["lunch"], 20000, None),
        ("обед до 20 тыс", ["lunch"], 20000, None),
        ("обед до 20 000 сум", ["lunch"], 20000, None),
        ("обед до 20", ["lunch"], 20000, None),
        ("lunch under 20k", ["lunch"], 20000, None),
        ("lunch under 20,000 UZS within 500 m", ["lunch"], 20000, 500),
        ("nonushta 15 000 1,5 km", ["breakfast"], 15000, 1500),
        ("завтрак 15000 в 1.5 км", ["breakfast"], 15000, 1500),
        ("breakfast 12000 2km", ["breakfast"], 12000, 2000),
        ("kechki ovqat 50 000 so'm", ["dinner"], 50000, None),
        ("ужин 30 тысяч", ["dinner"], 30000, None),
        ("dinner 40k", ["dinner"], 40000, None),
        ("Kofe 15 000 gacha", ["coffee"], 15000, None),
        ("кофе до 15000", ["coffee"], 15000, None),
        ("coffee 15k", ["coffee"], 15000, None),
        ("choy 5000", ["tea"], 5000, None),
        ("чай 5 000", ["tea"], 5000, None),
        ("tea 5k", ["tea"], 5000, None),
        ("shirinlik 10 000 dan arzon", ["dessert"], 10000, None),
        ("десерт 10000", ["dessert"], 10000, None),
        ("dessert under 10k", ["dessert"], 10000, None),
        ("vegetarian 40000", ["vegetarian"], 40000, None),
        ("fast food 30k", ["fast_food"], 30000, None),
        ("fastfud 30 ming", ["fast_food"], 30000, None),
        ("фастфуд до 30000", ["fast_food"], 30000, None),
        ("kofe va shirinlik 25 000", ["coffee", "dessert"], 25000, None),
        ("20000so'm", [], 20000, None),
        ("Lola kafesi", [], None, None),
        ("tushlik", ["lunch"], None, None),
        ("500 m ichida tushlik", ["lunch"], None, 500),
    ],
)
def test_parse_budget(q, tags, price, radius):
    bq = parse_budget(q)
    assert bq.tags == tags
    assert bq.max_price == price
    assert bq.radius_m == radius
    assert bq.has_price is (price is not None)


def test_parse_flags_and_text():
    bq = parse_budget("Talaba chegirmasi bor")
    assert bq.student_discount and not bq.open_now and bq.max_price is None and bq.text is None
    bq = parse_budget("Hozir ochiq")
    assert bq.open_now and bq.text is None
    bq = parse_budget("open now coffee")
    assert bq.open_now and bq.tags == ["coffee"]
    bq = parse_budget("shashlik 25000")
    assert bq.tags == [] and bq.text == "shashlik" and bq.max_price == 25000
    # "choyxona" is a place, not tea
    assert parse_budget("choyxona").tags == []
    # small numbers without a currency/limit word are not prices
    assert parse_budget("2 kishi tushlik").max_price is None


def test_budget_texts():
    bq = parse_budget("Tushlik 20 000 soʻmgacha")
    assert demand_key(bq) == "Tushlik 20 000 soʻmgacha"
    assert demand_key(parse_budget("обед до 20 тыс")) == "Tushlik 20 000 soʻmgacha"
    assert demand_key(parse_budget("shashlik 25000")) == "Shashlik 25 000 soʻmgacha"
    assert what_text(bq, "uz") == "tushlik"
    assert what_text(bq, "ru") == "обед"
    assert what_text(bq, "en") == "lunch"
    assert max_price_text(20000, "uz") == "≤ 20 000 soʻm"
    assert max_price_text(None, "uz") is None
    assert radius_text(1500, "uz") == "1,5 km gacha"
    assert radius_text(1000, "uz") == "1 km gacha"
    assert radius_text(500, "ru") == "до 500 m"
    assert radius_text(1500, "en") == "within 1.5 km"


# --------------------------------------------------------------------------- texts (pure)


def test_relative_day_text():
    tz = ZoneInfo("Asia/Tashkent")
    now = datetime(2026, 12, 20, 12, 0, tzinfo=tz)
    cases = {
        0: ("bugun", "сегодня", "today"),
        1: ("kecha", "вчера", "yesterday"),
        3: ("3 kun oldin", "3 дн. назад", "3 days ago"),
        8: ("1 hafta oldin", "1 нед. назад", "1 week ago"),
        15: ("2 hafta oldin", "2 нед. назад", "2 weeks ago"),
        45: ("1 oy oldin", "1 мес. назад", "1 month ago"),
        400: ("1 yil oldin", "1 г. назад", "1 year ago"),
    }
    for days, (uz, ru, en) in cases.items():
        dt = now - timedelta(days=days)
        assert relative_day_text(dt, "uz", now) == uz
        assert relative_day_text(dt, "ru", now) == ru
        assert relative_day_text(dt, "en", now) == en
    # 20:00 UTC on the 19th is 01:00 local on the 20th -> today
    assert relative_day_text(datetime(2026, 12, 19, 20, 0, tzinfo=timezone.utc), "uz", now) == "bugun"
    # calendar days, not 24h periods
    assert relative_day_text(datetime(2026, 12, 19, 23, 0, tzinfo=tz), "uz", now) == "kecha"
    assert relative_day_text(now + timedelta(hours=3), "uz", now) == "bugun"


def test_count_text():
    assert count_text(24, "place", "uz") == "24 ta joy"
    assert count_text(21, "place", "ru") == "21 место"
    assert count_text(3, "cinema", "ru") == "3 кинотеатра"
    assert count_text(11, "cinema", "ru") == "11 кинотеатров"
    assert count_text(1, "place", "en") == "1 place"
    assert count_text(2, "centre", "en") == "2 centres"
    assert count_text(21, "session", "uz") == "21 seans"


# --------------------------------------------------------------------------- name search


async def _seed_names(factory):
    city = await factory.city()
    cafe = await factory.category("cafe", VenueKind.food, name={"uz": "Kafe", "ru": "Кафе", "en": "Cafe"})
    edu = await factory.category("education", VenueKind.education, name={"uz": "Oʻquv markazi"})
    lola = await factory.venue(city, cafe, "Lola kafesi", dlat=350 * M, rating_avg=4.7)
    sohil = await factory.venue(city, cafe, "Sohil kafesi", dlat=600 * M, rating_avg=4.9,
                                address={"uz": "Al-Xorazmiy koʻchasi, 30", "ru": "ул. Аль-Хорезми, 30"})
    kafedra = await factory.venue(city, edu, "Kafedra oʻquv markazi", dlat=1400 * M)
    await factory.venue(city, cafe, "Yopiq kafe", is_active=False)
    return city, lola, sohil, kafedra


async def test_search_names_and_categories(client, factory):
    _, lola, sohil, kafedra = await _seed_names(factory)

    r = await client.get("/search", params={"q": "Kaf", "lat": LAT, "lng": LNG})
    assert r.status_code == 200
    data = r.json()
    assert [c["slug"] for c in data["categories"]] == ["cafe"]
    assert data["categories"][0]["venue_count"] == 2
    assert [v["id"] for v in data["venues"]] == [lola.id, sohil.id, kafedra.id]
    assert data["total_venues"] == 3
    assert data["venues"][0]["distance_text"] == "350 m"
    assert data["budget"] is None

    # case-insensitive, no location -> by rating
    r = await client.get("/search", params={"q": "KAFESI"})
    assert [v["id"] for v in r.json()["venues"]] == [sohil.id, lola.id]

    # address, apostrophe variants and other languages
    r = await client.get("/search", params={"q": "Al-Xorazmiy ko'chasi"})
    assert [v["id"] for v in r.json()["venues"]] == [sohil.id]
    r = await client.get("/search", params={"q": "Хорезми"})
    assert [v["id"] for v in r.json()["venues"]] == [sohil.id]
    r = await client.get("/search", params={"q": "кафе"})
    assert [c["slug"] for c in r.json()["categories"]] == ["cafe"]
    r = await client.get("/search", params={"q": "oʻquv"})
    assert [c["slug"] for c in r.json()["categories"]] == ["education"]

    # LIKE wildcards are literal
    r = await client.get("/search", params={"q": "%"})
    assert r.json()["total_venues"] == 0

    r = await client.get("/search", params={"q": "  "})
    assert r.json() == {"categories": [], "venues": [], "total_venues": 0, "budget": None}


async def test_search_limit_five(client, factory):
    city = await factory.city()
    cafe = await factory.category("cafe", VenueKind.food)
    for i in range(7):
        await factory.venue(city, cafe, f"Kafe {i}")
    data = (await client.get("/search", params={"q": "kafe"})).json()
    assert len(data["venues"]) == 5
    assert data["total_venues"] == 7


async def test_search_log_param(client, factory, db):
    await _seed_names(factory)
    await client.get("/search", params={"q": "lola"})
    assert (await db.scalars(select(SearchLog))).all() == []
    await client.get("/search", params={"q": "lola", "log": "true"})
    logs = (await db.scalars(select(SearchLog))).all()
    assert len(logs) == 1
    assert logs[0].query == "lola" and logs[0].results_count == 1 and logs[0].demand_key is None


# --------------------------------------------------------------------------- budget


async def _seed_menu(factory):
    city = await factory.city()
    cafe = await factory.category("cafe", VenueKind.food, name={"uz": "Kafe"})
    sohil = await factory.venue(city, cafe, "Sohil kafesi", dlat=600 * M, student_discount_percent=10)
    nur = await factory.venue(city, cafe, "Nur kafesi", dlat=900 * M, student_discount_percent=10)
    lola = await factory.venue(city, cafe, "Lola kafesi", dlat=350 * M, student_discount_percent=10)
    bahor = await factory.venue(city, cafe, "Bahor kafesi", dlat=1300 * M)
    far = await factory.venue(city, cafe, "Uzoq kafe", dlat=3000 * M)
    await factory.menu(sohil, [("Shashlik, 1 six", 15000, ["lunch"]), ("Kofe", 8000, ["coffee"])])
    await factory.menu(nur, [("Somsa 2 dona", 12000, ["lunch"])])
    await factory.menu(lola, [("Shashlik, qoʻy goʻshti", 18000, ["lunch"]), ("Palov", 25000, ["lunch"])])
    await factory.menu(bahor, [("Lagʻmon, yarim porsiya", 19000, ["lunch"])])
    await factory.menu(far, [("Osh", 10000, ["lunch"])])
    return city, {"sohil": sohil, "nur": nur, "lola": lola, "bahor": bahor, "far": far}


async def test_budget_search(client, factory, db):
    _, v = await _seed_menu(factory)
    lola_item_id = await db.scalar(select(MenuItem.id).where(MenuItem.price == 18000))
    await db.execute(
        update(MenuItem).where(MenuItem.id == lola_item_id).values(price_updated_at=local_now() - timedelta(days=2))
    )
    await db.commit()
    user = await factory.user()

    r = await client.get(
        "/search/budget", params={"q": "Tushlik 20 000 soʻmgacha", "lat": LAT, "lng": LNG}, headers=auth(user)
    )
    assert r.status_code == 200, r.text
    data = r.json()
    u = data["understood"]
    assert u == {"what": "tushlik", "tags": ["lunch"], "max_price": 20000, "max_price_text": "≤ 20 000 soʻm",
                 "radius_m": 1500, "radius_text": "1,5 km gacha"}
    assert data["total"] == 4
    items = data["items"]
    assert [i["price"] for i in items] == [12000, 15000, 18000, 19000]
    assert [i["venue"]["id"] for i in items] == [v["nur"].id, v["sohil"].id, v["lola"].id, v["bahor"].id]

    sohil = items[1]
    assert sohil["item_name"] == "Shashlik, 1 six"
    assert sohil["price_text"] == "15 000"
    assert sohil["discounted_price"] == 13500
    assert sohil["discounted_text"] == "−10% · 13 500"
    assert sohil["no_discount_text"] is None
    assert sohil["price_updated_text"] == "Narx: bugun"
    assert sohil["venue"]["distance_text"] == "600 m"

    assert items[2]["price_updated_text"] == "Narx: 2 kun oldin"
    bahor = items[3]
    assert bahor["discounted_price"] is None and bahor["discounted_text"] is None
    assert bahor["no_discount_text"] == "Talaba chegirmasi yoʻq"

    logs = (await db.scalars(select(SearchLog))).all()
    assert len(logs) == 1
    log = logs[0]
    assert log.demand_key == "Tushlik 20 000 soʻmgacha"
    assert log.results_count == 4
    assert log.user_id == user.id
    assert log.parsed["max_price"] == 20000 and log.parsed["tags"] == ["lunch"] and log.parsed["radius_m"] == 1500
    assert log.lat == pytest.approx(LAT)

    # wider radius from the query text includes the far venue
    r = await client.get("/search/budget", params={"q": "tushlik 20000 3,5 km", "lat": LAT, "lng": LNG})
    assert r.json()["total"] == 5
    assert r.json()["items"][0]["item_name"] == "Osh"
    # explicit radius_m parameter wins
    r = await client.get("/search/budget", params={"q": "tushlik 20000 3,5 km", "radius_m": 700, "lat": LAT, "lng": LNG})
    assert [i["venue"]["id"] for i in r.json()["items"]] == [v["sohil"].id, v["lola"].id]
    # no location -> no radius filter
    r = await client.get("/search/budget", params={"q": "tushlik 20000"})
    assert r.json()["total"] == 5

    # tag filter + paging
    r = await client.get("/search/budget", params={"q": "kofe 10 000 gacha", "lat": LAT, "lng": LNG})
    assert [i["item_name"] for i in r.json()["items"]] == ["Kofe"]
    r = await client.get("/search/budget", params={"q": "tushlik 20000", "lat": LAT, "lng": LNG, "limit": 2, "offset": 1})
    assert r.json()["total"] == 4
    assert [i["price"] for i in r.json()["items"]] == [15000, 18000]

    # student discount only
    r = await client.get("/search/budget", params={"q": "tushlik 20000 talaba chegirmasi", "lat": LAT, "lng": LNG})
    assert [i["price"] for i in r.json()["items"]] == [12000, 15000, 18000]

    # free-text item name
    r = await client.get("/search/budget", params={"q": "shashlik 20000", "lat": LAT, "lng": LNG})
    assert [i["item_name"] for i in r.json()["items"]] == ["Shashlik, 1 six", "Shashlik, qoʻy goʻshti"]


async def test_budget_unmet_demand_logged(client, factory, db):
    await _seed_menu(factory)
    r = await client.get("/search/budget", params={"q": "nonushta 5 000", "lat": LAT, "lng": LNG})
    assert r.status_code == 200
    assert r.json()["total"] == 0 and r.json()["items"] == []
    log = (await db.scalars(select(SearchLog))).one()
    assert log.results_count == 0
    assert log.demand_key == "Nonushta 5 000 soʻmgacha"


async def test_search_detects_budget(client, factory, db):
    await _seed_menu(factory)
    r = await client.get("/search", params={"q": "tushlik 20 000 soʻmgacha", "lat": LAT, "lng": LNG})
    data = r.json()
    assert data["budget"] is not None
    assert data["budget"]["understood"]["max_price"] == 20000
    assert data["budget"]["total"] == 4
    # type-ahead requests are not logged
    assert (await db.scalars(select(SearchLog))).all() == []

    r = await client.get("/search", params={"q": "tushlik 20 000", "log": "true", "lat": LAT, "lng": LNG})
    log = (await db.scalars(select(SearchLog))).one()
    assert log.demand_key == "Tushlik 20 000 soʻmgacha" and log.results_count == 4

    r = await client.get("/search", params={"q": "Lola"})
    assert r.json()["budget"] is None


async def test_budget_lang_ru(client, factory):
    await _seed_menu(factory)
    r = await client.get("/search/budget", params={"q": "обед до 20 тыс", "lang": "ru", "lat": LAT, "lng": LNG})
    data = r.json()
    assert data["understood"]["what"] == "обед"
    assert data["understood"]["radius_text"] == "до 1,5 km"
    assert data["items"][0]["price_updated_text"] == "Цена: сегодня"
    assert data["items"][-1]["no_discount_text"] == "Без студенческой скидки"


async def test_suggestions(client, factory):
    await _seed_menu(factory)
    r = await client.get("/search/suggestions")
    assert r.json() == {
        "budget_examples": ["Tushlik 20 000 soʻmgacha", "Kofe 15 000 gacha", "Talaba chegirmasi bor", "Hozir ochiq"],
        "recent": [],
    }
    user = await factory.user()
    await client.get("/search/budget", params={"q": "kofe 15 000"}, headers=auth(user))
    await client.get("/search/budget", params={"q": "tushlik 20 000"}, headers=auth(user))
    await client.get("/search/budget", params={"q": "kofe 15 000"}, headers=auth(user))
    r = await client.get("/search/suggestions", params={"lang": "ru"}, headers=auth(user))
    data = r.json()
    assert data["budget_examples"][0] == "Обед до 20 000 сум"
    assert data["recent"] == ["kofe 15 000", "tushlik 20 000"]
