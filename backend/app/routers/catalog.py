"""Catalog: cities, categories, home, category lists, venue page, map, afisha."""

from __future__ import annotations

from datetime import date as date_type
from datetime import datetime, time, timedelta
from typing import Annotated, Literal

from fastapi import APIRouter, HTTPException, Query, Response, status
from pydantic import BaseModel
from sqlalchemy import func, select
from sqlalchemy.orm import selectinload

from app.cards import HIDDEN_TAGS, VenueCard, has_student_deal, media, offer_text, student_deal_filter
from app.deps import DB, LangDep, OptionalUser, PageDep, PointDep
from app.geo import discounted, distance_expr, format_distance, walk_minutes
from app.hours import hours_summary, local_now, open_status
from app.i18n import tr
from app.listing import (
    SESSION_KINDS,
    CategoryCount,
    ListingInfo,
    build_card,
    categories_with_counts,
    day_window,
    day_word,
    effective_price,
    favorite_ids,
    get_city,
    listing_info,
    section_venue_ids,
    venue_load_options,
)
from app.models import (
    Category,
    City,
    Session as ShowSession,
    ShowKind,
    Venue,
    VenueEvent,
    VenueEventType,
    VenueKind,
)
from app.texts import count_text

router = APIRouter(tags=["catalog"])


# --------------------------------------------------------------------------- texts

_T: dict[str, dict[str, str]] = {
    "all": {"uz": "Barcha joylar", "ru": "Все места", "en": "All places"},
    "cheapest_first": {"uz": "arzonroq birinchi", "ru": "сначала дешевле", "en": "cheapest first"},
    "per_month": {"uz": "narx oyiga", "ru": "цена за месяц", "en": "price per month"},
    "hint_food": {
        "uz": "Talaba chegirmasi bor joylar: {n} ta",
        "ru": "Со студенческой скидкой: {n}",
        "en": "With a student discount: {n}",
    },
    "hint_tickets": {
        "uz": "Talabalik QR-kodi bilan chiptalar {r}% arzonroq",
        "ru": "По студенческому QR-коду билеты дешевле на {r}%",
        "en": "Tickets {r}% cheaper with the student QR code",
    },
    "hint_education": {
        "uz": "Birinchi dars bepul boʻlgan markazlar: {n} ta",
        "ru": "Центров с бесплатным первым уроком: {n}",
        "en": "Centres with a free first lesson: {n}",
    },
    "hint_late": {
        "uz": "Kechki 22:00 dan keyin ochiq joylar: {n} ta",
        "ru": "Открыто после 22:00: {n}",
        "en": "Open after 22:00: {n}",
    },
}

_KIND_LABEL = {
    ShowKind.movie: {"uz": "Kino", "ru": "Кино", "en": "Movie"},
    ShowKind.play: {"uz": "Teatr", "ru": "Театр", "en": "Theatre"},
    ShowKind.concert: {"uz": "Konsert", "ru": "Концерт", "en": "Concert"},
    ShowKind.other: {"uz": "Tadbir", "ru": "Событие", "en": "Event"},
}

_TABS = {
    VenueKind.food: "menu",
    VenueKind.cinema: "sessions",
    VenueKind.theatre: "sessions",
    VenueKind.education: "courses",
}


def _t(key: str, lang: str, **kw: object) -> str:
    table = _T[key]
    s = table.get(lang) or table["uz"]
    return s.format(**kw) if kw else s


# --------------------------------------------------------------------------- schemas


class CityOut(BaseModel):
    id: int
    slug: str
    name: str
    lat: float
    lng: float


class AfishaItem(BaseModel):
    session_id: int
    show_id: int
    venue_id: int
    venue_name: str
    title: str
    kind_label: str
    starts_at: datetime
    time: str
    poster_url: str | None
    price: int | None
    discounted_price: int | None


class HomeOut(BaseModel):
    city: CityOut
    categories: list[CategoryCount]
    afisha: list[AfishaItem]
    nearby: list[VenueCard]


class ListHeader(BaseModel):
    title: str
    subtitle: str
    hint: str | None


class VenueListOut(BaseModel):
    items: list[VenueCard]
    total: int
    header: ListHeader


class TransitOut(BaseModel):
    stop: str
    distance_m: int | None
    distance_text: str | None
    routes: list[str]


class WalkOut(BaseModel):
    distance_text: str
    minutes: int


class DiscountOut(BaseModel):
    # null when the venue has only a free-form offer (then ``note`` carries the offer text).
    percent: int | None
    note: str | None
    hours: str | None
    offer: str | None = None  # free-form student offer ("Choy bepul"), also in ``note`` when percent is null


def discount_out(v: Venue, lang: str) -> DiscountOut | None:
    """The venue page's yellow discount banner, or None."""
    note = tr(v.discount_note, lang)
    offer = offer_text(v)
    if v.student_discount_percent:
        return DiscountOut(percent=v.student_discount_percent, note=note, hours=v.discount_hours, offer=offer)
    if offer:
        return DiscountOut(percent=None, note=f"{offer} · {note}" if note else offer, hours=v.discount_hours,
                           offer=offer)
    return None


class VenueDetail(VenueCard):
    description: str | None
    landmark: str | None
    phone: str | None
    hours_lines: list[str]
    photos: list[str]
    photo_count: int
    transit: TransitOut | None
    walk: WalkOut | None
    tabs: list[str]
    discount: DiscountOut | None
    listing_updated_at: datetime | None


class EventIn(BaseModel):
    type: Literal["direction", "call"]


def city_out(c: City, lang: str) -> CityOut:
    return CityOut(id=c.id, slug=c.slug, name=tr(c.name, lang) or c.slug, lat=c.lat, lng=c.lng)


# --------------------------------------------------------------------------- helpers


async def afisha_items(
    db: DB,
    city_id: int,
    lang: str,
    start: datetime,
    end: datetime,
    *,
    one_per_show: bool,
    limit: int,
) -> list[AfishaItem]:
    """Sessions in [start, end) in the city, earliest first; one per show (home) or
    one per show and venue (afisha page)."""
    stmt = (
        select(ShowSession)
        .join(Venue, ShowSession.venue_id == Venue.id)
        .where(
            Venue.city_id == city_id,
            Venue.is_active.is_(True),
            ShowSession.starts_at >= start,
            ShowSession.starts_at < end,
        )
        .order_by(ShowSession.starts_at, ShowSession.id)
        .options(selectinload(ShowSession.show), selectinload(ShowSession.venue))
    )
    tz = start.tzinfo
    seen: set = set()
    out: list[AfishaItem] = []
    for s in (await db.scalars(stmt)).all():
        key = s.show_id if one_per_show else (s.show_id, s.venue_id)
        if key in seen:
            continue
        seen.add(key)
        local = s.starts_at.astimezone(tz)
        label = _KIND_LABEL.get(s.show.kind, _KIND_LABEL[ShowKind.other])
        out.append(
            AfishaItem(
                session_id=s.id,
                show_id=s.show_id,
                venue_id=s.venue_id,
                venue_name=tr(s.venue.name, lang) or "",
                title=tr(s.show.title, lang) or "",
                kind_label=label.get(lang) or label["uz"],
                starts_at=local,
                time=f"{local:%H:%M}",
                poster_url=media(s.show.poster_url),
                price=s.price,
                discounted_price=discounted(s.price, s.venue.student_discount_percent) if s.price else None,
            )
        )
        if len(out) >= limit:
            break
    return out


def _is_open(v: Venue, lang: str, now: datetime) -> bool:
    st = open_status(v.hours, v.always_open, lang, now)
    return bool(st and st.is_open)


def _late_night(v: Venue, now: datetime) -> bool:
    """Open after 22:00 today."""
    if v.always_open:
        return True
    hours = v.hours or []
    entry = hours[now.weekday()] if len(hours) > now.weekday() else None
    return any(close <= open_ or close > "22:00" for open_, close in (entry or []))


def _hint(kind: VenueKind | None, venues: list[Venue], now: datetime, lang: str) -> str | None:
    if kind in SESSION_KINDS:
        pcts = sorted({v.student_discount_percent for v in venues if v.student_discount_percent})
        if not pcts:
            return None
        r = str(pcts[0]) if len(pcts) == 1 else f"{pcts[0]}–{pcts[-1]}"
        return _t("hint_tickets", lang, r=r)
    if kind == VenueKind.education:
        n = sum(1 for v in venues if "first_lesson_free" in (v.tags or []))
        return _t("hint_education", lang, n=n) if n else None
    if kind == VenueKind.food:
        n = sum(1 for v in venues if has_student_deal(v))
        return _t("hint_food", lang, n=n) if n else None
    n = sum(1 for v in venues if _late_night(v, now))
    return _t("hint_late", lang, n=n) if n else None


def _sort_key(sort: str, known: bool, prices: dict[int, int | None]):
    def by_rating(item):
        v, d = item
        return (-(v.rating_avg or 0.0), -(v.rating_count or 0), d if d is not None else 0.0, v.id)

    def by_distance(item):
        v, d = item
        return (d if d is not None else float("inf"), v.id)

    def by_price(item):
        v, d = item
        p = prices.get(v.id)
        return (p is None, p or 0, d if d is not None else 0.0, -(v.rating_avg or 0.0), v.id)

    if sort == "price":
        return by_price
    if sort == "distance" and known:
        return by_distance
    return by_rating


async def _category_by_slug(db: DB, slug: str) -> Category:
    cat = await db.scalar(select(Category).where(Category.slug == slug, Category.is_active.is_(True)))
    if cat is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "category_not_found")
    return cat


async def _venues_with_distance(db: DB, stmt, point) -> list[tuple[Venue, float | None]]:
    """Run a ``select(Venue)`` statement, adding the SQL distance when the point is known."""
    if point.known:
        dist = distance_expr(point.lat, point.lng)
        rows = (await db.execute(stmt.add_columns(dist.label("distance_m")))).all()
        return [(r[0], float(r[1]) if r[1] is not None else None) for r in rows]
    return [(v, None) for v in (await db.scalars(stmt)).all()]


# --------------------------------------------------------------------------- endpoints


@router.get("/cities", response_model=list[CityOut])
async def cities(db: DB, lang: LangDep) -> list[CityOut]:
    rows = await db.scalars(select(City).where(City.is_active.is_(True)).order_by(City.sort, City.id))
    return [city_out(c, lang) for c in rows.all()]


@router.get("/categories", response_model=list[CategoryCount])
async def categories(db: DB, lang: LangDep, city: str | None = None) -> list[CategoryCount]:
    city_id = (await get_city(db, city)).id if city else None
    return await categories_with_counts(db, lang, city_id)


@router.get("/home", response_model=HomeOut)
async def home(db: DB, lang: LangDep, point: PointDep, user: OptionalUser, city: str | None = None) -> HomeOut:
    c = await get_city(db, city)
    now = local_now()
    cats = await categories_with_counts(db, lang, c.id)
    end_of_today = day_window(now, "today")[1]
    afisha = await afisha_items(db, c.id, lang, now, end_of_today, one_per_show=True, limit=10)

    stmt = (
        select(Venue)
        .join(Category, Venue.category_id == Category.id)
        .where(Venue.city_id == c.id, Venue.is_active.is_(True), Category.is_active.is_(True))
        .options(*venue_load_options())
        .limit(10)
    )
    if point.known:
        stmt = stmt.order_by(distance_expr(point.lat, point.lng), Venue.id)
    else:
        stmt = stmt.order_by(Venue.rating_avg.desc(), Venue.rating_count.desc(), Venue.id)
    pairs = await _venues_with_distance(db, stmt, point)
    venues = [v for v, _ in pairs]
    info = await listing_info(db, venues, lang, now)
    fav = await favorite_ids(db, user)
    nearby = [
        build_card(v, lang, lat=point.lat, lng=point.lng, distance_m=d, now=now, fav=fav, li=info.get(v.id))
        for v, d in pairs
    ]
    return HomeOut(city=city_out(c, lang), categories=cats, afisha=afisha, nearby=nearby)


@router.get("/venues", response_model=VenueListOut)
async def list_venues(
    db: DB,
    lang: LangDep,
    point: PointDep,
    page: PageDep,
    user: OptionalUser,
    category: str | None = None,
    city: str | None = None,
    sort: Literal["distance", "rating", "price"] = "distance",
    open_now: bool = False,
    discount: bool = False,
    free: bool = False,
    max_distance_m: Annotated[int | None, Query(ge=1)] = None,
    tag: str | None = None,
    section: str | None = None,
    day: Literal["today", "tomorrow"] | None = None,
) -> VenueListOut:
    c = await get_city(db, city)
    cat = await _category_by_slug(db, category) if category else None
    now = local_now()

    stmt = (
        select(Venue)
        .join(Category, Venue.category_id == Category.id)
        .where(Venue.city_id == c.id, Venue.is_active.is_(True), Category.is_active.is_(True))
        .options(*venue_load_options())
    )
    if cat is not None:
        stmt = stmt.where(Venue.category_id == cat.id)
    if discount:
        stmt = stmt.where(student_deal_filter())
    if free:
        stmt = stmt.where(Venue.is_free.is_(True))
    if tag and tag not in HIDDEN_TAGS:
        stmt = stmt.where(Venue.tags.contains([tag]))
    if section:
        stmt = stmt.where(Venue.id.in_(section_venue_ids(section)))
    if max_distance_m is not None and point.known:
        stmt = stmt.where(distance_expr(point.lat, point.lng) <= max_distance_m)

    pairs = await _venues_with_distance(db, stmt, point)
    info = await listing_info(db, [v for v, _ in pairs], lang, now, day=day, section=section)

    if day:
        pairs = [(v, d) for v, d in pairs if v.category.kind not in SESSION_KINDS or info[v.id].sessions > 0]
    if open_now:
        pairs = [(v, d) for v, d in pairs if _is_open(v, lang, now)]

    prices = {v.id: effective_price(v, info.get(v.id)) for v, _ in pairs}
    pairs.sort(key=_sort_key(sort, point.known, prices))
    total = len(pairs)
    venues = [v for v, _ in pairs]

    # Header.
    kind = cat.kind if cat is not None else None
    title = (tr(cat.name, lang) or cat.slug) if cat is not None else _t("all", lang)
    if kind in SESSION_KINDS:
        start, end = day_window(now, day or "today")
        ids = [v.id for v in venues]
        n_sessions = 0
        if ids:
            n_sessions = (
                await db.scalar(
                    select(func.count())
                    .select_from(ShowSession)
                    .where(ShowSession.venue_id.in_(ids), ShowSession.starts_at >= start, ShowSession.starts_at < end)
                )
            ) or 0
        noun, per = ("cinema", "session") if kind == VenueKind.cinema else ("theatre", "play")
        subtitle = f"{count_text(total, noun, lang)} · {day_word(day or 'today', lang)} {count_text(n_sessions, per, lang)}"
    elif kind == VenueKind.education:
        subtitle = f"{count_text(total, 'centre', lang)} · {_t('per_month', lang)}"
    else:
        subtitle = count_text(total, "place", lang)
        if sort == "price":
            subtitle += f" · {_t('cheapest_first', lang)}"
    header = ListHeader(title=title, subtitle=subtitle, hint=_hint(kind, venues, now, lang))

    fav = await favorite_ids(db, user)
    items = [
        build_card(v, lang, lat=point.lat, lng=point.lng, distance_m=d, now=now, fav=fav, li=info.get(v.id))
        for v, d in pairs[page.offset : page.offset + page.limit]
    ]
    return VenueListOut(items=items, total=total, header=header)


@router.get("/venues/{venue_id}", response_model=VenueDetail)
async def venue_detail(venue_id: int, db: DB, lang: LangDep, point: PointDep, user: OptionalUser) -> VenueDetail:
    v = await db.scalar(
        select(Venue).where(Venue.id == venue_id, Venue.is_active.is_(True)).options(*venue_load_options())
    )
    if v is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "not_found")
    now = local_now()
    info: ListingInfo = (await listing_info(db, [v], lang, now))[v.id]
    fav = await favorite_ids(db, user)
    card = build_card(v, lang, lat=point.lat, lng=point.lng, distance_m=None, now=now, fav=fav, li=info)

    # Venue's own photos first, then photos attached to reviews.
    photos = sorted(v.photos, key=lambda p: (p.review_id is not None, p.sort, p.id))
    transit = None
    stop = tr(v.transit_stop, lang)
    if stop:
        transit = TransitOut(
            stop=stop,
            distance_m=v.transit_stop_distance_m,
            distance_text=format_distance(v.transit_stop_distance_m, lang),
            routes=list(v.transit_routes or []),
        )
    walk = None
    if card.distance_m is not None:
        walk = WalkOut(distance_text=card.distance_text or "", minutes=walk_minutes(card.distance_m))
    tabs = ["overview"]
    if v.category.kind in _TABS:
        tabs.append(_TABS[v.category.kind])
    tabs.append("reviews")
    disc = discount_out(v, lang)

    out = VenueDetail(
        **card.model_dump(),
        description=tr(v.description, lang),
        landmark=tr(v.landmark, lang),
        phone=v.phone,
        hours_lines=hours_summary(v.hours, v.always_open, lang),
        photos=[u for u in (media(p.url) for p in photos) if u],
        photo_count=len(photos),
        transit=transit,
        walk=walk,
        tabs=tabs,
        discount=disc,
        listing_updated_at=v.listing_updated_at,
    )
    db.add(VenueEvent(venue_id=v.id, type=VenueEventType.view, user_id=user.id if user else None))
    await db.commit()
    return out


@router.post("/venues/{venue_id}/events", status_code=status.HTTP_204_NO_CONTENT, response_class=Response)
async def venue_event(venue_id: int, body: EventIn, db: DB, user: OptionalUser) -> Response:
    v = await db.get(Venue, venue_id)
    if v is None or not v.is_active:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "not_found")
    db.add(VenueEvent(venue_id=venue_id, type=VenueEventType(body.type), user_id=user.id if user else None))
    await db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.get("/map/venues", response_model=list[VenueCard])
async def map_venues(
    db: DB,
    lang: LangDep,
    point: PointDep,
    user: OptionalUser,
    city: str | None = None,
    category: str | None = None,
) -> list[VenueCard]:
    c = await get_city(db, city)
    now = local_now()
    stmt = (
        select(Venue)
        .join(Category, Venue.category_id == Category.id)
        .where(Venue.city_id == c.id, Venue.is_active.is_(True), Category.is_active.is_(True))
        .options(*venue_load_options())
        .limit(500)
    )
    if category:
        cat = await _category_by_slug(db, category)
        stmt = stmt.where(Venue.category_id == cat.id)
    if point.known:
        stmt = stmt.order_by(distance_expr(point.lat, point.lng), Venue.id)
    else:
        stmt = stmt.order_by(Venue.rating_avg.desc(), Venue.id)
    pairs = await _venues_with_distance(db, stmt, point)
    info = await listing_info(db, [v for v, _ in pairs], lang, now)
    fav = await favorite_ids(db, user)
    return [
        build_card(v, lang, lat=point.lat, lng=point.lng, distance_m=d, now=now, fav=fav, li=info.get(v.id))
        for v, d in pairs
    ]


@router.get("/afisha", response_model=list[AfishaItem])
async def afisha(
    db: DB,
    lang: LangDep,
    city: str | None = None,
    date: Annotated[date_type | None, Query()] = None,
) -> list[AfishaItem]:
    c = await get_city(db, city)
    now = local_now()
    d = date or now.date()
    day_start = datetime.combine(d, time.min, tzinfo=now.tzinfo)
    start = max(day_start, now) if d == now.date() else day_start
    end = day_start + timedelta(days=1)
    return await afisha_items(db, c.id, lang, start, end, one_per_show=False, limit=100)
