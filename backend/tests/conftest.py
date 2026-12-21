"""Test fixtures. Tests run against a real PostgreSQL+PostGIS database (docker compose
service ``db-test``), with ``ENV=test`` and ``DATABASE_URL`` set by the compose file.

Every test starts from empty tables. Use the ``factory`` fixture to create rows.
"""

from __future__ import annotations

import os
from collections.abc import AsyncIterator
from datetime import datetime, timedelta

os.environ.setdefault("ENV", "test")
os.environ.setdefault("MEDIA_DIR", "/tmp/yonimda-test-media")

import httpx
import pytest
import pytest_asyncio
from sqlalchemy import text

from app.db import Base, SessionLocal, engine
from app.hours import local_now
from app.main import app
from app.models import (
    Category,
    City,
    Course,
    CourseSection,
    MenuItem,
    MenuSection,
    PriceUnit,
    Session,
    Show,
    ShowKind,
    StudentProfile,
    StudentStatus,
    User,
    UserRole,
    Venue,
    VenueKind,
)
from app.security import make_token

# Urganch centre.
LAT, LNG = 41.5500, 60.6310

_schema_ready = False


@pytest_asyncio.fixture(autouse=True)
async def clean_db() -> AsyncIterator[None]:
    global _schema_ready
    async with engine.begin() as conn:
        if not _schema_ready:
            await conn.execute(text("CREATE EXTENSION IF NOT EXISTS postgis"))
            await conn.run_sync(Base.metadata.drop_all)
            await conn.run_sync(Base.metadata.create_all)
            _schema_ready = True
        else:
            names = ", ".join(f'"{t.name}"' for t in Base.metadata.sorted_tables)
            await conn.execute(text(f"TRUNCATE {names} RESTART IDENTITY CASCADE"))
    yield


@pytest_asyncio.fixture
async def client() -> AsyncIterator[httpx.AsyncClient]:
    transport = httpx.ASGITransport(app=app)
    async with httpx.AsyncClient(transport=transport, base_url="http://test/api/v1") as c:
        yield c


@pytest_asyncio.fixture
async def db():
    async with SessionLocal() as s:
        yield s


def auth(user: User) -> dict[str, str]:
    return {"Authorization": f"Bearer {make_token(user.id)}"}


EVERY_DAY_9_23 = [[["09:00", "23:00"]]] * 7


class Factory:
    """Small helpers that commit and return ORM rows."""

    def __init__(self, session):
        self.s = session

    async def _add(self, obj):
        self.s.add(obj)
        await self.s.commit()
        await self.s.refresh(obj)
        return obj

    async def city(self, slug: str = "urganch", **kw) -> City:
        return await self._add(
            City(slug=slug, name=kw.pop("name", {"uz": "Urganch", "ru": "Ургенч", "en": "Urgench"}),
                 lat=kw.pop("lat", LAT), lng=kw.pop("lng", LNG), **kw)
        )

    async def category(self, slug: str = "cafe", kind: VenueKind = VenueKind.food, **kw) -> Category:
        name = kw.pop("name", {"uz": slug.capitalize(), "ru": slug, "en": slug})
        return await self._add(Category(slug=slug, kind=kind, name=name, **kw))

    async def venue(self, city: City, category: Category, name: str = "Lola kafesi", *,
                    dlat: float = 0.0, dlng: float = 0.0, **kw) -> Venue:
        kw.setdefault("hours", EVERY_DAY_9_23)
        kw.setdefault("address", {"uz": "Xonqa koʻchasi, 12"})
        return await self._add(
            Venue(city_id=city.id, category_id=category.id, name={"uz": name, "ru": name, "en": name},
                  lat=LAT + dlat, lng=LNG + dlng, **kw)
        )

    async def menu(self, venue: Venue, items: list[tuple[str, int, list[str]]], section: str = "Taomlar") -> MenuSection:
        sec = MenuSection(venue_id=venue.id, name={"uz": section})
        sec.items = [MenuItem(name={"uz": n}, price=p, tags=t, sort=i) for i, (n, p, t) in enumerate(items)]
        return await self._add(sec)

    async def show(self, title: str = "Sahro yulduzlari", kind: ShowKind = ShowKind.movie, **kw) -> Show:
        return await self._add(Show(title={"uz": title}, kind=kind, **kw))

    async def session(self, venue: Venue, show: Show, starts_at: datetime | None = None, price: int = 25000) -> Session:
        starts_at = starts_at or (local_now() + timedelta(hours=2))
        return await self._add(Session(venue_id=venue.id, show_id=show.id, starts_at=starts_at, price=price))

    async def course(self, venue: Venue, title: str = "Ingliz tili", price: int = 450000,
                     section: str | None = "Tillar", **kw) -> Course:
        sec_id = None
        if section:
            sec = await self._add(CourseSection(venue_id=venue.id, name={"uz": section}))
            sec_id = sec.id
        return await self._add(Course(venue_id=venue.id, section_id=sec_id, title={"uz": title},
                                      price_monthly=price, **kw))

    async def user(self, phone: str = "+998901234567", role: UserRole = UserRole.user, **kw) -> User:
        return await self._add(User(phone=phone, role=role, **kw))

    async def student(self, user: User, status: StudentStatus = StudentStatus.verified) -> StudentProfile:
        return await self._add(StudentProfile(user_id=user.id, full_name="Dilnoza R.", university="UrDU",
                                              course_year=1, status=status))


@pytest_asyncio.fixture
async def factory(db) -> Factory:
    return Factory(db)


__all__ = ["LAT", "LNG", "auth", "PriceUnit", "pytest"]
