import time
from datetime import UTC, datetime, timedelta

from sqlalchemy import func, select

from app.config import get_settings
from app.hours import local_now
from app.models import (
    BusinessRequest,
    SearchLog,
    StudentStatus,
    UserRole,
    VenueEvent,
    VenueEventType,
)
from app.qr import make_qr
from conftest import auth


async def _setup(factory, **venue_kw):
    city = await factory.city()
    cat = await factory.category("cafe", name={"uz": "Kafe", "ru": "Кафе", "en": "Cafe"})
    owner = await factory.user("+998901000001", role=UserRole.owner)
    venue = await factory.venue(city, cat, owner_id=owner.id, **venue_kw)
    return city, cat, owner, venue


async def test_owner_access_rules(client, factory):
    city, cat, owner, venue = await _setup(factory)
    plain = await factory.user("+998901000002")
    other_owner = await factory.user("+998901000003", role=UserRole.owner)
    admin = await factory.user("+998901000004", role=UserRole.admin)

    r = await client.get(f"/business/venues/{venue.id}/stats", headers=auth(plain))
    assert r.status_code == 403
    assert r.json()["detail"] == "owner_required"

    r = await client.get(f"/business/venues/{venue.id}/stats", headers=auth(other_owner))
    assert r.status_code == 403
    assert r.json()["detail"] == "not_owner"

    assert (await client.get(f"/business/venues/{venue.id}/stats", headers=auth(admin))).status_code == 200
    assert (await client.get(f"/business/venues/{venue.id}/stats", headers=auth(owner))).status_code == 200
    assert (await client.get("/business/venues/99999/stats", headers=auth(owner))).status_code == 404
    assert (await client.get(f"/business/venues/{venue.id}/stats")).status_code == 401

    r = await client.get("/business/venues", headers=auth(other_owner))
    assert r.json() == []


async def test_business_venues_subscription(client, factory):
    until = local_now() + timedelta(days=12) - timedelta(hours=1)
    _, _, owner, venue = await _setup(factory, subscription_plan="start", subscription_until=until,
                                      is_verified=True)
    r = await client.get("/business/venues", headers=auth(owner))
    assert r.status_code == 200
    [item] = r.json()
    assert item["venue"]["id"] == venue.id
    assert item["venue"]["is_verified"] is True
    sub = item["subscription"]
    assert sub["plan"] == "start"
    assert sub["days_left"] == 12
    assert sub["is_active"] is True
    assert sub["plan_name"] == "Start obunasi"
    assert sub["text"] == "Start obunasi · bepul oy, 12 kun qoldi"


async def test_subscription_expired_and_missing(client, factory):
    city, cat, owner, venue = await _setup(factory, subscription_plan="start",
                                           subscription_until=datetime.now(UTC) - timedelta(days=1))
    await factory.venue(city, cat, "Ikkinchi", owner_id=owner.id)
    r = await client.get("/business/venues", headers=auth(owner))
    first, second = r.json()
    assert first["subscription"]["is_active"] is False
    assert first["subscription"]["days_left"] == 0
    assert first["subscription"]["text"] == "Start obunasi · muddati tugagan"
    assert second["subscription"]["plan"] is None
    assert second["subscription"]["text"] == "Obuna yoʻq"


async def test_stats(client, factory, db):
    _, _, owner, venue = await _setup(factory)
    now = datetime.now(UTC)

    def ev(t: VenueEventType, ago: timedelta) -> VenueEvent:
        return VenueEvent(venue_id=venue.id, type=t, created_at=now - ago)

    db.add_all(
        [ev(VenueEventType.view, timedelta(days=d)) for d in (1, 2, 3)]  # this week
        + [ev(VenueEventType.view, timedelta(days=d)) for d in (8, 9)]  # previous week
        + [ev(VenueEventType.qr_visit, timedelta(hours=1))]  # no previous -> null change
        + [ev(VenueEventType.call, timedelta(days=10))]  # only previous -> -100%
        + [ev(VenueEventType.view, timedelta(days=40))]  # outside both
    )
    await db.commit()

    r = await client.get(f"/business/venues/{venue.id}/stats", headers=auth(owner))
    assert r.status_code == 200
    body = r.json()
    assert body["period"] == "week"
    m = {x["key"]: x for x in body["metrics"]}
    assert [x["key"] for x in body["metrics"]] == ["qr_visit", "view", "direction", "call"]
    assert m["view"]["value"] == 3
    assert m["view"]["change_percent"] == 50
    assert m["view"]["change_text"] == "+50%"
    assert m["view"]["label"] == "Koʻrishlar"
    assert m["qr_visit"]["value"] == 1
    assert m["qr_visit"]["change_percent"] is None
    assert m["qr_visit"]["label"] == "Tasdiqlangan chegirmalar"
    assert m["direction"]["value"] == 0
    assert m["direction"]["label"] == "Yoʻnalish soʻrovi"
    assert m["call"]["value"] == 0
    assert m["call"]["change_percent"] == -100
    assert m["call"]["label"] == "Qoʻngʻiroqlar"

    r = await client.get(f"/business/venues/{venue.id}/stats", headers=auth(owner),
                         params={"period": "month", "lang": "ru"})
    m = {x["key"]: x for x in r.json()["metrics"]}
    assert m["view"]["value"] == 5
    assert m["call"]["value"] == 1
    assert m["view"]["label"] == "Просмотры"
    assert m["qr_visit"]["label"] == "Подтверждённые скидки"

    r = await client.get(f"/business/venues/{venue.id}/stats", headers=auth(owner), params={"period": "today"})
    m = {x["key"]: x for x in r.json()["metrics"]}
    # The qr visit 1 hour ago counts only if it is after local midnight.
    expected = 1 if (local_now() - timedelta(hours=1)).date() == local_now().date() else 0
    assert m["qr_visit"]["value"] == expected

    r = await client.get(f"/business/venues/{venue.id}/stats", headers=auth(owner), params={"period": "year"})
    assert r.status_code == 422


async def test_demand(client, factory, db):
    city, _, owner, venue = await _setup(factory)
    other_city = await factory.city("xiva", name={"uz": "Xiva"})
    lat, lng = venue.lat, venue.lng

    def log(key, results=0, dlat=0.0, with_point=True, city_id=None, ago=timedelta(hours=2)):
        return SearchLog(
            query=key or "q", demand_key=key, results_count=results, city_id=city_id or city.id,
            lat=lat + dlat if with_point else None, lng=lng if with_point else None,
            created_at=datetime.now(UTC) - ago,
        )

    db.add_all(
        [log("Tushlik 15 000 soʻmgacha") for _ in range(3)]
        + [log("Tushlik 15 000 soʻmgacha", with_point=False)]  # no point, same city -> counted
        + [log("23:00 dan keyin ochiq kafe", dlat=0.02) for _ in range(2)]  # ~2.2 km
        + [log("Vegetarian taom", dlat=0.05)]  # ~5.5 km -> excluded
        + [log("Vegetarian taom", results=4)]  # had results -> excluded
        + [log("Vegetarian taom", with_point=False, city_id=other_city.id)]  # other city -> excluded
        + [log("Vegetarian taom")]
        + [log("Pizza", ago=timedelta(days=20))]  # older than a week
        + [log(None)]  # not a budget search
    )
    await db.commit()

    r = await client.get(f"/business/venues/{venue.id}/demand", headers=auth(owner))
    assert r.status_code == 200
    assert r.json() == [
        {"label": "Tushlik 15 000 soʻmgacha", "count": 4, "count_text": "4 ta"},
        {"label": "23:00 dan keyin ochiq kafe", "count": 2, "count_text": "2 ta"},
        {"label": "Vegetarian taom", "count": 1, "count_text": "1 ta"},
    ]

    r = await client.get(f"/business/venues/{venue.id}/demand", headers=auth(owner), params={"period": "month"})
    labels = [x["label"] for x in r.json()]
    assert "Pizza" in labels


async def test_price_compare(client, factory):
    city, cafe, owner, venue = await _setup(factory)
    restaurant = await factory.category("restaurant", name={"uz": "Restoran"})
    await factory.menu(venue, [("Lagʻmon", 32000, ["lunch"]), ("Choy", 5000, ["tea"]), ("Somsa", 7000, [])])
    n1 = await factory.venue(city, cafe, "Qoʻshni 1", dlat=0.003)
    n2 = await factory.venue(city, cafe, "Qoʻshni 2", dlng=0.004)
    far = await factory.venue(city, cafe, "Uzoq", dlat=0.05)
    rest = await factory.venue(city, restaurant, "Restoran", dlat=0.001)
    await factory.menu(n1, [("lagʻmon ", 28000, []), ("Choy", 4000, [])])
    await factory.menu(n2, [("LAGʻMON", 29000, [])])
    await factory.menu(far, [("Lagʻmon", 10000, [])])
    await factory.menu(rest, [("Lagʻmon", 60000, [])])

    r = await client.get(f"/business/venues/{venue.id}/price-compare", headers=auth(owner))
    assert r.status_code == 200, r.text
    rows = {x["item_name"]: x for x in r.json()}
    assert set(rows) == {"Lagʻmon", "Choy"}
    lagmon = rows["Lagʻmon"]
    assert lagmon["price"] == 32000
    assert lagmon["price_text"] == "32 000"
    assert lagmon["avg_price"] == 28500
    assert lagmon["venues_compared"] == 2
    assert lagmon["text"] == "1 km ichidagi 2 kafeda oʻrtacha 28 500 soʻm"
    assert rows["Choy"]["avg_price"] == 4000
    assert rows["Choy"]["venues_compared"] == 1


async def test_scan(client, factory, db):
    _, _, owner, venue = await _setup(factory, student_discount_percent=10,
                                      discount_note={"uz": "tushlik menyusiga"}, discount_hours="11:00-16:00")
    venue_id = venue.id
    student = await factory.user("+998907777777")
    await factory.student(student)
    student_id = student.id

    qr = (await client.get("/student/qr", headers=auth(student))).json()
    r = await client.post(f"/business/venues/{venue_id}/scan", headers=auth(owner), json={"token": qr["token"]})
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["valid"] is True
    assert body["student"] == {"full_name": "Dilnoza R.", "university": "UrDU", "course_year": 1}
    assert body["discount_percent"] == 10
    assert body["discount_note"] == "tushlik menyusiga"
    assert body["discount_hours"] == "11:00-16:00"
    assert body["student_offer"] is None

    # The same token can't be redeemed twice.
    r = await client.post(f"/business/venues/{venue_id}/scan", headers=auth(owner), json={"token": qr["token"]})
    assert r.status_code == 409
    assert r.json()["detail"] == "token_used"

    n = await db.scalar(
        select(func.count()).select_from(VenueEvent)
        .where(VenueEvent.venue_id == venue_id, VenueEvent.type == VenueEventType.qr_visit,
               VenueEvent.user_id == student_id)
    )
    assert n == 1

    r = await client.post(f"/business/venues/{venue_id}/scan", headers=auth(owner), json={"token": "garbage"})
    assert r.status_code == 400
    assert r.json()["detail"] == "invalid_token"

    old = make_qr(student_id, time.time() - 3 * get_settings().qr_window_seconds)
    r = await client.post(f"/business/venues/{venue_id}/scan", headers=auth(owner), json={"token": old.token})
    assert r.status_code == 400
    assert r.json()["detail"] == "token_expired"

    pending = await factory.user("+998908888888")
    await factory.student(pending, StudentStatus.pending)
    r = await client.post(f"/business/venues/{venue_id}/scan", headers=auth(owner),
                          json={"token": make_qr(pending.id).token})
    assert r.status_code == 400
    assert r.json()["detail"] == "student_not_verified"

    # A student can't scan for a venue they don't own.
    r = await client.post(f"/business/venues/{venue_id}/scan", headers=auth(student), json={"token": qr["token"]})
    assert r.status_code == 403


async def test_business_request(client, factory, db):
    _, cat, _, _ = await _setup(factory)
    payload = {"venue_name": "Navbahor kafesi", "category_id": cat.id, "landmark": "Bozor yonida",
               "address": "Al-Xorazmiy koʻchasi, 5", "lat": 41.55, "lng": 60.63}
    r = await client.post("/business/requests", json=payload)
    assert r.status_code == 401

    user = await factory.user("+998905555555", name="Bekzod")
    user_id = user.id
    r = await client.post("/business/requests", headers=auth(user), json=payload)
    assert r.status_code == 201, r.text
    assert r.json()["status"] == "new"
    req = (await db.execute(select(BusinessRequest).where(BusinessRequest.id == r.json()["id"]))).scalar_one()
    assert req.user_id == user_id
    assert req.phone == "+998905555555"
    assert req.contact_name == "Bekzod"
    assert req.landmark == "Bozor yonida"

    r = await client.post("/business/requests", headers=auth(user),
                          json={**payload, "phone": "93 123 45 67", "contact_name": "Ali"})
    assert r.status_code == 201
    req = (await db.execute(select(BusinessRequest).where(BusinessRequest.id == r.json()["id"]))).scalar_one()
    assert req.phone == "+998931234567"

    r = await client.post("/business/requests", headers=auth(user), json={**payload, "phone": "123"})
    assert r.status_code == 422
    assert r.json()["detail"] == "invalid_phone"

    r = await client.post("/business/requests", headers=auth(user), json={**payload, "category_id": 9999})
    assert r.status_code == 422
    assert r.json()["detail"] == "invalid_category"


async def test_business_venues_requires_owner(client, factory):
    user = await factory.user()
    r = await client.get("/business/venues", headers=auth(user))
    assert r.status_code == 403
