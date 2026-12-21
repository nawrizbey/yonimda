"""Helpers for building venue lists (catalog, map, search): city lookup, the user's
favorites, and category-specific card fields (next session / cheapest ticket for
cinemas and theatres, cheapest course for education centres)."""

from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timedelta

from fastapi import HTTPException, status
from sqlalchemy import func, or_, select
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.cards import CategoryOut, VenueCard, category_out, venue_card
from app.config import get_settings
from app.i18n import LANGS, WEEKDAYS_SHORT
from app.models import (
    Category,
    City,
    Course,
    CourseSection,
    Favorite,
    PriceUnit,
    Session as ShowSession,
    User,
    Venue,
    VenueKind,
)

SESSION_KINDS = (VenueKind.cinema, VenueKind.theatre)

_DAY_WORD = {
    "today": {"uz": "bugun", "ru": "сегодня", "en": "today"},
    "tomorrow": {"uz": "ertaga", "ru": "завтра", "en": "tomorrow"},
    "session": {"uz": "seans", "ru": "сеанс", "en": "show"},
}


def day_word(key: str, lang: str) -> str:
    t = _DAY_WORD[key]
    return t.get(lang) or t["uz"]


def venue_load_options():
    return (selectinload(Venue.category), selectinload(Venue.photos))


async def get_city(db: AsyncSession, slug: str | None) -> City:
    slug = slug or get_settings().default_city
    city = await db.scalar(select(City).where(City.slug == slug))
    if city is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "city_not_found")
    return city


async def favorite_ids(db: AsyncSession, user: User | None) -> set[int]:
    if user is None:
        return set()
    rows = await db.scalars(select(Favorite.venue_id).where(Favorite.user_id == user.id))
    return set(rows.all())


def like_pattern(q: str, *, contains: bool = True) -> str:
    """User text -> ILIKE pattern (escape '\\', '%', '_'; any apostrophe variant matches
    any single character so "ko'cha" finds "koʻcha")."""
    s = q.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    for ch in "ʻʼ’‘`´'":
        s = s.replace(ch, "_")
    return f"%{s}%" if contains else s


def i18n_ilike(column, pattern: str):
    """Case-insensitive match against any language value of a localized JSONB column."""
    return or_(*(column[lang].astext.ilike(pattern, escape="\\") for lang in LANGS))


def day_window(now: datetime, day: str | None) -> tuple[datetime, datetime]:
    """Session window: today = now..midnight, tomorrow = whole next day,
    None = the next 7 days from now."""
    midnight = (now + timedelta(days=1)).replace(hour=0, minute=0, second=0, microsecond=0)
    if day == "today":
        return now, midnight
    if day == "tomorrow":
        return midnight, midnight + timedelta(days=1)
    return now, now + timedelta(days=7)


@dataclass
class ListingInfo:
    extra: str | None = None
    price: int | None = None  # computed price (cheapest ticket / course)
    unit: PriceUnit | None = None
    next_at: datetime | None = None
    sessions: int = 0  # sessions in the window


def session_label(kind: VenueKind, starts_at: datetime, now: datetime, lang: str) -> str:
    """Cinema today -> "seans 19:30"; theatre today -> "bugun 20:00";
    tomorrow -> "ertaga 19:00"; later -> "Sha 19:00"."""
    local = starts_at.astimezone(now.tzinfo)
    hhmm = f"{local:%H:%M}"
    delta = (local.date() - now.date()).days
    if delta <= 0:
        word = day_word("session" if kind == VenueKind.cinema else "today", lang)
    elif delta == 1:
        word = day_word("tomorrow", lang)
    else:
        word = (WEEKDAYS_SHORT.get(lang) or WEEKDAYS_SHORT["uz"])[local.weekday()]
    return f"{word} {hhmm}"


async def listing_info(
    db: AsyncSession,
    venues: list[Venue],
    lang: str,
    now: datetime,
    *,
    day: str | None = None,
    section: str | None = None,
) -> dict[int, ListingInfo]:
    """Category-specific card data for each venue (``v.category`` must be loaded)."""
    info: dict[int, ListingInfo] = {v.id: ListingInfo() for v in venues}
    kinds = {v.id: v.category.kind for v in venues}

    sess_ids = [vid for vid, k in kinds.items() if k in SESSION_KINDS]
    if sess_ids:
        start, end = day_window(now, day)
        rows = (
            await db.execute(
                select(ShowSession.venue_id, ShowSession.starts_at, ShowSession.price)
                .where(
                    ShowSession.venue_id.in_(sess_ids),
                    ShowSession.starts_at >= start,
                    ShowSession.starts_at < end,
                )
                .order_by(ShowSession.starts_at)
            )
        ).all()
        for vid, starts_at, price in rows:
            li = info[vid]
            li.sessions += 1
            if li.next_at is None:
                li.next_at = starts_at
                li.extra = session_label(kinds[vid], starts_at, now, lang)
            if price is not None and (li.price is None or price < li.price):
                li.price = price
                li.unit = PriceUnit.ticket

    edu_ids = [vid for vid, k in kinds.items() if k == VenueKind.education]
    if edu_ids:
        stmt = (
            select(Course.venue_id, func.min(Course.price_monthly))
            .where(Course.venue_id.in_(edu_ids), Course.is_active.is_(True))
            .group_by(Course.venue_id)
        )
        if section:
            stmt = stmt.join(CourseSection, Course.section_id == CourseSection.id).where(
                i18n_ilike(CourseSection.name, like_pattern(section, contains=False))
            )
        for vid, price in (await db.execute(stmt)).all():
            if price is not None:
                info[vid].price = price
                info[vid].unit = PriceUnit.month
    return info


def effective_price(v: Venue, li: ListingInfo | None) -> int | None:
    """Price used for "cheapest first" sorting."""
    if v.is_free:
        return 0
    if li and li.price is not None:
        return li.price
    return v.price_from


def build_card(
    v: Venue,
    lang: str,
    *,
    lat: float | None,
    lng: float | None,
    distance_m: float | None,
    now: datetime,
    fav: set[int],
    li: ListingInfo | None = None,
) -> VenueCard:
    return venue_card(
        v,
        lang,
        lat=lat,
        lng=lng,
        distance_m=distance_m,
        now=now,
        favorite_ids=fav,
        extra=li.extra if li else None,
        price_from=li.price if li else None,
        price_unit=li.unit if li and li.price is not None else None,
    )


def section_venue_ids(section: str):
    """Subquery: venues having an active course in a section with this name (any language)."""
    return (
        select(Course.venue_id)
        .join(CourseSection, Course.section_id == CourseSection.id)
        .where(Course.is_active.is_(True), i18n_ilike(CourseSection.name, like_pattern(section, contains=False)))
    )


class CategoryCount(CategoryOut):
    venue_count: int


async def categories_with_counts(db: AsyncSession, lang: str, city_id: int | None) -> list[CategoryCount]:
    """Active categories sorted by ``sort`` with the number of active venues (in the city)."""
    count_stmt = select(Venue.category_id, func.count()).where(Venue.is_active.is_(True)).group_by(Venue.category_id)
    if city_id is not None:
        count_stmt = count_stmt.where(Venue.city_id == city_id)
    counts = {cid: n for cid, n in (await db.execute(count_stmt)).all()}
    cats = (
        await db.scalars(select(Category).where(Category.is_active.is_(True)).order_by(Category.sort, Category.id))
    ).all()
    return [CategoryCount(**category_out(c, lang).model_dump(), venue_count=counts.get(c.id, 0)) for c in cats]
