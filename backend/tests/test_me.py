from sqlalchemy import func, select

from app.models import Favorite, Feedback, UserRole, VenueEvent, VenueEventType, VenueKind
from conftest import LAT, LNG, auth


async def test_me_full(client, factory):
    city = await factory.city()
    cat = await factory.category()
    owner = await factory.user(role=UserRole.owner, name="Aziz", city_id=city.id)
    v = await factory.venue(city, cat, owner_id=owner.id)
    await factory.student(owner)

    r = await client.get("/me", headers=auth(owner))
    assert r.status_code == 200
    body = r.json()
    assert body["name"] == "Aziz"
    assert body["role"] == "owner"
    assert body["city"] == {"slug": "urganch", "name": "Urganch"}
    assert body["owned_venue_ids"] == [v.id]
    assert body["student"]["status"] == "verified"
    assert body["student"]["university"] == "UrDU"


async def test_patch_me(client, factory):
    await factory.city()
    await factory.city("xiva", name={"uz": "Xiva", "ru": "Хива", "en": "Khiva"})
    user = await factory.user()
    r = await client.patch("/me", headers=auth(user), json={"name": "  Dilnoza  ", "lang": "en", "city": "xiva"})
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["name"] == "Dilnoza"
    assert body["lang"] == "en"
    assert body["city"]["slug"] == "xiva"

    # Partial update keeps other fields.
    r = await client.patch("/me", headers=auth(user), json={"lang": "ru"}, params={"lang": "ru"})
    body = r.json()
    assert body["name"] == "Dilnoza"
    assert body["city"] == {"slug": "xiva", "name": "Хива"}

    r = await client.patch("/me", headers=auth(user), json={"city": "nowhere"})
    assert r.status_code == 422
    assert r.json()["detail"] == "invalid_city"

    r = await client.patch("/me", headers=auth(user), json={"lang": "de"})
    assert r.status_code == 422


async def test_favorites(client, factory, db):
    city = await factory.city()
    cafe = await factory.category("cafe", name={"uz": "Kafe"})
    cinema = await factory.category("cinema", kind=VenueKind.cinema, name={"uz": "Kinoteatr"})
    v1 = await factory.venue(city, cafe, "Lola kafesi", dlat=0.003)
    v2 = await factory.venue(city, cinema, "Yulduz kinoteatri", dlat=0.008)
    v3 = await factory.venue(city, cafe, "Sahro")
    user = await factory.user()
    h = auth(user)
    v1_id, v2_id, v3_id, user_id = v1.id, v2.id, v3.id, user.id

    assert (await client.put(f"/me/favorites/{v1_id}", headers=h)).status_code == 204
    assert (await client.put(f"/me/favorites/{v1_id}", headers=h)).status_code == 204  # idempotent
    assert (await client.put(f"/me/favorites/{v2_id}", headers=h)).status_code == 204
    assert (await client.put("/me/favorites/999999", headers=h)).status_code == 404

    r = await client.get("/me/favorites", headers=h, params={"lat": LAT, "lng": LNG})
    assert r.status_code == 200
    body = r.json()
    assert body["total"] == 2
    ids = {i["id"] for i in body["items"]}
    assert ids == {v1_id, v2_id}
    assert all(i["is_favorite"] for i in body["items"])
    assert all(i["distance_m"] is not None for i in body["items"])
    cats = {c["slug"]: c["count"] for c in body["categories"]}
    assert cats == {"cafe": 1, "cinema": 1}

    r = await client.get("/me/favorites", headers=h, params={"category": "cinema"})
    body = r.json()
    assert [i["id"] for i in body["items"]] == [v2_id]
    assert body["total"] == 1
    assert len(body["categories"]) == 2  # counts are over all favorites

    # Favorite event recorded once per user/venue, even after remove + add.
    assert (await client.delete(f"/me/favorites/{v1_id}", headers=h)).status_code == 204
    assert (await client.delete(f"/me/favorites/{v1_id}", headers=h)).status_code == 204
    assert (await client.put(f"/me/favorites/{v1_id}", headers=h)).status_code == 204
    n_events = await db.scalar(
        select(func.count()).select_from(VenueEvent)
        .where(VenueEvent.venue_id == v1_id, VenueEvent.type == VenueEventType.favorite)
    )
    assert n_events == 1
    assert await db.scalar(select(func.count()).select_from(Favorite).where(Favorite.user_id == user_id)) == 2
    assert v3_id not in {i["id"] for i in (await client.get("/me/favorites", headers=h)).json()["items"]}

    assert (await client.get("/me/favorites")).status_code == 401


async def test_feedback(client, factory, db):
    r = await client.post("/feedback", json={"message": "Ilova zoʻr!", "contact": "@aziz"})
    assert r.status_code == 201
    assert r.json()["status"] == "new"

    user = await factory.user()
    user_id = user.id
    r = await client.post("/feedback", headers=auth(user), json={"message": "Xarita sekin"})
    assert r.status_code == 201

    r = await client.post("/feedback", json={"message": ""})
    assert r.status_code == 422
    r = await client.post("/feedback", json={"message": "   "})
    assert r.status_code == 422

    assert await db.scalar(select(func.count()).select_from(Feedback)) == 2
    assert await db.scalar(select(func.count()).select_from(Feedback).where(Feedback.user_id == user_id)) == 1
