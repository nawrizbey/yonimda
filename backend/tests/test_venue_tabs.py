"""Venue tabs: menu, sessions, courses + enroll, reviews."""

from __future__ import annotations

import io
from datetime import datetime, time, timedelta
from pathlib import Path

from PIL import Image
from sqlalchemy import select

from app.config import get_settings
from app.hours import local_now
from app.i18n import WEEKDAYS_SHORT
from app.models import Enrollment, MenuItem, MenuSection, ShowKind, VenueKind
from conftest import auth


def _today_start() -> datetime:
    now = local_now()
    return datetime.combine(now.date(), time(0), tzinfo=now.tzinfo)


def _png(size: tuple[int, int] = (2400, 1200)) -> bytes:
    buf = io.BytesIO()
    Image.new("RGBA", size, (200, 30, 30, 128)).save(buf, "PNG")
    return buf.getvalue()


def _media_file(url: str) -> Path:
    s = get_settings()
    rel = url.split(s.media_url + "/", 1)[1]
    return Path(s.media_dir) / rel


# --------------------------------------------------------------------------- menu


async def test_menu_grouping_and_discount(client, factory, db):
    city = await factory.city()
    cat = await factory.category("cafe", VenueKind.food)
    v = await factory.venue(
        city, cat, student_discount_percent=10, listing_updated_at=local_now() - timedelta(days=2)
    )
    food = await factory.menu(v, [("Lagʻmon", 32000, ["lunch"]), ("Osh", 35000, ["lunch"])], section="Taomlar")
    drinks = await factory.menu(v, [("Kofe", 15000, ["coffee"])], section="Ichimliklar")
    db.add(MenuItem(section_id=drinks.id, name={"uz": "Kompot"}, price=12000, discount_eligible=False, sort=5))
    db.add(MenuItem(section_id=drinks.id, name={"uz": "Sharbat"}, price=9000, is_available=False, sort=6))
    db.add(MenuSection(venue_id=v.id, name={"uz": "Salatlar"}, sort=9))  # empty -> hidden
    await db.commit()

    r = await client.get(f"/venues/{v.id}/menu")
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["discount_percent"] == 10
    assert body["updated_text"] == "Menyu yangilandi: 2 kun oldin"
    assert [s["name"] for s in body["sections"]] == ["Taomlar", "Ichimliklar"]
    assert body["sections"][0]["id"] == food.id

    lagmon = body["sections"][0]["items"][0]
    assert lagmon["name"] == "Lagʻmon"
    assert lagmon["price"] == 32000
    assert lagmon["price_text"] == "32 000"
    assert lagmon["discounted_price"] == 28800
    assert lagmon["discounted_text"] == "\u221210% · 28 800"

    drink_names = [i["name"] for i in body["sections"][1]["items"]]
    assert drink_names == ["Kofe", "Kompot"]  # unavailable item hidden
    kompot = body["sections"][1]["items"][1]
    assert kompot["discounted_price"] is None
    assert kompot["discounted_text"] is None


async def test_menu_updated_fallback_and_404(client, factory):
    city = await factory.city()
    cat = await factory.category("cafe", VenueKind.food)
    v = await factory.venue(city, cat)
    await factory.menu(v, [("Choy", 5000, ["tea"])])

    r = await client.get(f"/venues/{v.id}/menu")
    assert r.status_code == 200
    body = r.json()
    assert body["discount_percent"] is None
    assert body["updated_text"].startswith("Menyu yangilandi: bugun, ")
    assert body["sections"][0]["items"][0]["discounted_price"] is None

    assert (await client.get("/venues/9999/menu")).status_code == 404


# ----------------------------------------------------------------------- sessions


async def test_sessions_dates_filter_and_past_flag(client, factory):
    now = local_now()
    if now.hour == 23 and now.minute >= 57:
        now = None  # too close to midnight for stable "today" assertions
    city = await factory.city()
    cat = await factory.category("cinema", VenueKind.cinema)
    v = await factory.venue(city, cat, "Yulduz kinoteatri", student_discount_percent=30,
                            listing_updated_at=local_now())
    s1 = await factory.show("Sahro yulduzlari", genre={"uz": "Drama"}, duration_min=105, age_rating="12+")
    s2 = await factory.show("Kichik sayyoh", duration_min=80, age_rating="0+")
    t0 = _today_start()
    past = await factory.session(v, s1, t0, price=30000)
    late = await factory.session(v, s1, t0 + timedelta(hours=23, minutes=59), price=25000)
    await factory.session(v, s2, t0 + timedelta(days=1, hours=10), price=20000)
    await factory.session(v, s1, t0 + timedelta(days=3, hours=12))
    await factory.session(v, s2, t0 + timedelta(days=10, hours=12))  # beyond the week

    r = await client.get(f"/venues/{v.id}/sessions")
    assert r.status_code == 200, r.text
    body = r.json()
    d0 = t0.date()
    d3 = d0 + timedelta(days=3)
    assert [d["date"] for d in body["dates"]] == [d0.isoformat(), (d0 + timedelta(days=1)).isoformat(), d3.isoformat()]
    assert [d["label"] for d in body["dates"]] == [
        "Bugun",
        "Ertaga",
        f"{WEEKDAYS_SHORT['uz'][d3.weekday()]} {d3.day}",
    ]
    assert body["date"] == d0.isoformat()
    assert body["updated_text"].startswith("Seanslar yangilandi: bugun, ")

    assert len(body["shows"]) == 1
    show = body["shows"][0]
    assert show["show_id"] == s1.id
    assert show["title"] == "Sahro yulduzlari"
    assert show["kind"] == "movie"
    assert show["duration_text"] == "1 soat 45 daq"
    assert show["meta_text"] == "Drama · 1 soat 45 daq · 12+"
    assert show["price"] == 25000  # cheapest of the day
    assert show["price_text"] == "25 000"
    assert show["discounted_price"] == 17500
    assert show["discounted_text"] == "\u221230% · 17 500"
    times = show["times"]
    assert [t["session_id"] for t in times] == [past.id, late.id]
    assert [t["time"] for t in times] == ["00:00", "23:59"]
    assert times[0]["is_past"] is True
    if now is not None:
        assert times[1]["is_past"] is False
    assert times[1]["starts_at"].endswith("+05:00")

    tomorrow = (d0 + timedelta(days=1)).isoformat()
    r = await client.get(f"/venues/{v.id}/sessions", params={"date": tomorrow})
    body = r.json()
    assert body["date"] == tomorrow
    assert [s["title"] for s in body["shows"]] == ["Kichik sayyoh"]
    assert body["shows"][0]["duration_text"] == "1 soat 20 daq"
    assert body["shows"][0]["times"][0]["time"] == "10:00"
    assert body["shows"][0]["times"][0]["is_past"] is False
    assert len(body["dates"]) == 3  # chips do not depend on the selected date

    r = await client.get(f"/venues/{v.id}/sessions", params={"date": "not-a-date"})
    assert r.status_code == 422


async def test_theatre_sessions_discount(client, factory):
    city = await factory.city()
    cat = await factory.category("theatre", VenueKind.theatre)
    v = await factory.venue(city, cat, "Drama teatri", student_discount_percent=30,
                            listing_updated_at=local_now() - timedelta(days=3))
    play = await factory.show("Tohir va Zuhra", kind=ShowKind.play, duration_min=130)
    await factory.session(v, play, _today_start() + timedelta(days=1, hours=18), price=30000)

    tomorrow = (_today_start().date() + timedelta(days=1)).isoformat()
    body = (await client.get(f"/venues/{v.id}/sessions", params={"date": tomorrow})).json()
    assert body["updated_text"] == "Afisha va narxlar yangilandi: 3 kun oldin"
    show = body["shows"][0]
    assert show["kind"] == "play"
    assert show["duration_text"] == "2 soat 10 daq"
    assert show["discounted_text"] == "\u221230% · 21 000"

    # Today has no sessions but is always listed.
    body = (await client.get(f"/venues/{v.id}/sessions")).json()
    assert [d["label"] for d in body["dates"]] == ["Bugun", "Ertaga"]
    assert body["shows"] == []


# ------------------------------------------------------------------------ courses


async def test_courses_and_section_filter(client, factory):
    city = await factory.city()
    cat = await factory.category("education", VenueKind.education)
    v = await factory.venue(city, cat, "Ziyo oʻquv markazi", student_discount_percent=10,
                            listing_updated_at=local_now() - timedelta(days=7))
    c1 = await factory.course(v, "Ingliz tili · IELTS", 450000, "Tillar", days=[1, 3, 5],
                              start_time=time(15, 0), duration_months=6, max_group=12)
    c2 = await factory.course(v, "Rus tili", 300000, "Tillar", days=[5, 1, 3],
                              start_time=time(17, 0), duration_months=3, max_group=12)
    c3 = await factory.course(v, "Dasturlash · Python", 500000, "IT", days=[6, 7],
                              start_time=time(10, 0), duration_months=4, max_group=10)
    await factory.course(v, "Eski kurs", 100000, "Eski", is_active=False)
    c5 = await factory.course(v, "Matematika", 350000, None)

    r = await client.get(f"/venues/{v.id}/courses")
    assert r.status_code == 200, r.text
    body = r.json()
    assert [s["name"] for s in body["sections"]] == ["Tillar", "IT"]
    assert body["updated_text"] == "Narxlar yangilandi: 1 hafta oldin"
    assert [i["id"] for i in body["items"]] == [c1.id, c2.id, c3.id, c5.id]

    ielts = body["items"][0]
    assert ielts["title"] == "Ingliz tili · IELTS"
    assert ielts["section"] == "Tillar"
    assert ielts["days_text"] == "Du, Chor, Ju"
    assert ielts["start_time"] == "15:00"
    assert ielts["schedule_text"] == "Du, Chor, Ju · 15:00"
    assert ielts["duration_text"] == "6 oy"
    assert ielts["group_text"] == "12 kishigacha guruh"
    assert ielts["price_monthly"] == 450000
    assert ielts["price_text"] == "450 000"
    assert ielts["price_unit_text"] == "soʻm/oy"
    assert ielts["discounted_price"] == 405000
    assert body["items"][1]["days_text"] == "Du, Chor, Ju"
    assert body["items"][2]["days_text"] == "Sha, Ya"
    assert body["items"][3]["section"] is None
    assert body["items"][3]["days_text"] is None

    async def ids(section: str) -> list[int]:
        res = await client.get(f"/venues/{v.id}/courses", params={"section": section})
        assert res.status_code == 200
        return [i["id"] for i in res.json()["items"]]

    assert await ids("Tillar") == [c1.id, c2.id]
    assert await ids("tillar") == [c1.id, c2.id]
    assert await ids(str(c3.section_id)) == [c3.id]
    assert await ids(str(c2.section_id)) == [c1.id, c2.id]  # same-named sections match together
    assert await ids("Yoʻq") == []

    ru = (await client.get(f"/venues/{v.id}/courses", params={"lang": "ru"})).json()
    assert ru["items"][0]["days_text"] == "Пн, Ср, Пт"


async def test_enroll(client, factory, db):
    city = await factory.city()
    cat = await factory.category("education", VenueKind.education)
    v = await factory.venue(city, cat, "Ziyo")
    course = await factory.course(v)
    closed = await factory.course(v, "Yopiq", is_active=False)
    user = await factory.user(name="Ali Valiyev")

    r = await client.post(f"/courses/{course.id}/enroll", json={"name": " Ali ", "phone": "90 123 45 67"})
    assert r.status_code == 201, r.text
    assert r.json()["status"] == "new"
    first_id = r.json()["id"]

    r = await client.post(f"/courses/{course.id}/enroll",
                          json={"name": "Ali", "phone": "+998 90 765 43 21", "note": "kechki guruh"},
                          headers=auth(user))
    assert r.status_code == 201

    rows = (await db.execute(select(Enrollment).order_by(Enrollment.id))).scalars().all()
    assert [e.id for e in rows][0] == first_id
    assert rows[0].phone == "+998901234567"
    assert rows[0].name == "Ali"
    assert rows[0].user_id is None
    assert rows[1].user_id == user.id
    assert rows[1].note == "kechki guruh"

    r = await client.post(f"/courses/{course.id}/enroll", json={"name": "Ali", "phone": "12345"})
    assert r.status_code == 422
    assert r.json()["detail"] == "invalid_phone"

    r = await client.post(f"/courses/{course.id}/enroll", json={"phone": "901234567"})
    assert r.status_code == 422

    r = await client.post(f"/courses/{closed.id}/enroll", json={"name": "Ali", "phone": "901234567"})
    assert r.status_code == 404
    r = await client.post("/courses/9999/enroll", json={"name": "Ali", "phone": "901234567"})
    assert r.status_code == 404


# ------------------------------------------------------------------------ reviews


async def test_reviews_flow(client, factory):
    city = await factory.city()
    cat = await factory.category("cafe", VenueKind.food)
    v = await factory.venue(city, cat)
    aziza = await factory.user(name="Aziza Matyoqubova")
    anon = await factory.user(phone="+998901112233")
    other = await factory.user(phone="+998907778899", name="Timur")
    url = f"/venues/{v.id}/reviews"

    # Guests cannot write.
    r = await client.post(url, data={"rating": "5"})
    assert r.status_code == 401

    # Create with a photo.
    r = await client.post(
        url,
        data={"rating": "5", "text": "Taomlari mazali, xizmat tez."},
        files=[("photos", ("a.png", _png(), "image/png"))],
        headers=auth(aziza),
    )
    assert r.status_code == 201, r.text
    mine = r.json()
    assert mine["author_name"] == "Aziza M."
    assert mine["initial"] == "A"
    assert mine["rating"] == 5
    assert mine["text"] == "Taomlari mazali, xizmat tez."
    assert mine["is_mine"] is True
    assert mine["created_text"]
    assert len(mine["photos"]) == 1
    assert "/reviews/" in mine["photos"][0] and mine["photos"][0].endswith(".jpg")
    photo_file = _media_file(mine["photos"][0])
    assert photo_file.is_file()
    with Image.open(photo_file) as im:
        assert im.format == "JPEG"
        assert max(im.size) == 1600

    # One review per user per venue.
    r = await client.post(url, data={"rating": "4"}, headers=auth(aziza))
    assert r.status_code == 409
    assert r.json()["detail"] == "already_reviewed"

    # Bad uploads are rejected without creating a review.
    r = await client.post(url, data={"rating": "4"}, files=[("photos", ("a.txt", b"hello", "text/plain"))],
                          headers=auth(other))
    assert r.status_code == 422
    assert r.json()["detail"] == "invalid_photo"
    r = await client.post(url, data={"rating": "4"}, files=[("photos", ("a.png", b"not an image", "image/png"))],
                          headers=auth(other))
    assert r.status_code == 422
    assert r.json()["detail"] == "invalid_photo"
    small = _png((10, 10))
    r = await client.post(url, data={"rating": "4"},
                          files=[("photos", (f"{i}.png", small, "image/png")) for i in range(6)],
                          headers=auth(other))
    assert r.status_code == 422
    assert r.json()["detail"] == "too_many_photos"
    r = await client.post(url, data={"rating": "6"}, headers=auth(other))
    assert r.status_code == 422

    # Second review: no name, no photos.
    r = await client.post(url, data={"rating": "3"}, headers=auth(anon))
    assert r.status_code == 201, r.text
    assert r.json()["author_name"] == "Foydalanuvchi"
    assert r.json()["photos"] == []

    r = await client.get(url, headers=auth(aziza))
    assert r.status_code == 200
    body = r.json()
    assert body["rating"] == 4.0
    assert body["rating_count"] == 2
    assert body["total"] == 2
    assert body["distribution"] == {"5": 1, "4": 0, "3": 1, "2": 0, "1": 0}
    assert body["photo_count"] == 1
    assert body["photos"] == mine["photos"]
    assert [i["rating"] for i in body["items"]] == [3, 5]  # newest first
    assert [i["is_mine"] for i in body["items"]] == [False, True]
    assert body["my_review"]["id"] == mine["id"]

    # Guests see the same list, nothing is "mine".
    body = (await client.get(url, params={"limit": 1})).json()
    assert len(body["items"]) == 1 and body["total"] == 2
    assert body["my_review"] is None
    assert body["items"][0]["is_mine"] is False

    # Edit: rating only, photos kept.
    r = await client.put(f"{url}/mine", data={"rating": "4"}, headers=auth(aziza))
    assert r.status_code == 200, r.text
    assert r.json()["rating"] == 4
    assert r.json()["text"] == "Taomlari mazali, xizmat tez."
    assert len(r.json()["photos"]) == 1
    body = (await client.get(url)).json()
    assert body["rating"] == 3.5
    assert body["distribution"] == {"5": 0, "4": 1, "3": 1, "2": 0, "1": 0}

    # Edit: clear text and photos.
    r = await client.put(f"{url}/mine", data={"text": "", "clear_photos": "true"}, headers=auth(aziza))
    assert r.status_code == 200, r.text
    assert r.json()["text"] is None
    assert r.json()["photos"] == []
    assert not photo_file.exists()
    assert (await client.get(url)).json()["photo_count"] == 0

    # Edit by someone without a review.
    r = await client.put(f"{url}/mine", data={"rating": "2"}, headers=auth(other))
    assert r.status_code == 404

    # Delete.
    r = await client.delete(f"{url}/mine", headers=auth(anon))
    assert r.status_code == 204
    body = (await client.get(url)).json()
    assert body["rating"] == 4.0
    assert body["rating_count"] == 1
    assert body["distribution"]["3"] == 0
    r = await client.delete(f"{url}/mine", headers=auth(anon))
    assert r.status_code == 404

    # Deleting the last review resets the rating; the user may review again.
    assert (await client.delete(f"{url}/mine", headers=auth(aziza))).status_code == 204
    body = (await client.get(url)).json()
    assert body["rating"] == 0.0
    assert body["rating_count"] == 0
    assert body["items"] == []
    r = await client.post(url, data={"rating": "5"}, headers=auth(aziza))
    assert r.status_code == 201


async def test_reviews_unknown_venue(client, factory):
    user = await factory.user()
    assert (await client.get("/venues/9999/reviews")).status_code == 404
    r = await client.post("/venues/9999/reviews", data={"rating": "5"}, headers=auth(user))
    assert r.status_code == 404
