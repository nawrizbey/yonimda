"""Search: venues/categories by name, and budget search over menu items
("tushlik 20 000 soʻmgacha")."""

from __future__ import annotations

from datetime import datetime
from typing import Annotated

from fastapi import APIRouter, Query
from pydantic import BaseModel
from sqlalchemy import and_, func, or_, select

from app.budget import (
    DEFAULT_RADIUS_M,
    BudgetQuery,
    demand_key,
    max_price_text,
    parse_budget,
    radius_text,
    what_text,
)
from app.cards import VenueCard, offer_text, price_is_stale, student_deal_filter
from app.deps import DB, LangDep, OptionalUser, PageDep, PointDep
from app.geo import discounted, distance_expr, format_price
from app.hours import local_now, open_status
from app.i18n import tr
from app.listing import (
    CategoryCount,
    build_card,
    categories_with_counts,
    favorite_ids,
    get_city,
    i18n_ilike,
    like_pattern,
    listing_info,
    venue_load_options,
)
from app.models import Category, City, MenuItem, MenuSection, SearchLog, User, Venue
from app.texts import relative_day_text

router = APIRouter(tags=["search"])

MINUS = "\u2212"
_MAX_BUDGET_ROWS = 500

_T: dict[str, dict[str, str]] = {
    "no_discount": {"uz": "Talaba chegirmasi yoʻq", "ru": "Без студенческой скидки", "en": "No student discount"},
    "price_updated": {"uz": "Narx: {t}", "ru": "Цена: {t}", "en": "Price: {t}"},
}

BUDGET_EXAMPLES: dict[str, list[str]] = {
    "uz": ["Tushlik 20 000 soʻmgacha", "Kofe 15 000 gacha", "Talaba chegirmasi bor", "Hozir ochiq"],
    "ru": ["Обед до 20 000 сум", "Кофе до 15 000", "Есть студенческая скидка", "Открыто сейчас"],
    "en": ["Lunch under 20 000 UZS", "Coffee under 15 000", "Student discount", "Open now"],
}


def _t(key: str, lang: str, **kw: object) -> str:
    table = _T[key]
    s = table.get(lang) or table["uz"]
    return s.format(**kw) if kw else s


# --------------------------------------------------------------------------- schemas


class Understood(BaseModel):
    what: str | None
    tags: list[str]
    max_price: int | None
    max_price_text: str | None
    radius_m: int
    radius_text: str


class BudgetItem(BaseModel):
    venue: VenueCard
    item_id: int
    item_name: str
    item_description: str | None
    price: int
    price_text: str
    discounted_price: int | None
    discounted_text: str | None
    no_discount_text: str | None
    price_updated_text: str | None
    price_stale: bool = False  # price_updated_at older than price_stale_days (14)


class BudgetResult(BaseModel):
    understood: Understood
    items: list[BudgetItem]
    total: int


class SearchOut(BaseModel):
    categories: list[CategoryCount]
    venues: list[VenueCard]
    total_venues: int
    budget: BudgetResult | None


class SuggestionsOut(BaseModel):
    budget_examples: list[str]
    recent: list[str]


# --------------------------------------------------------------------------- budget


async def run_budget(
    db: DB,
    bq: BudgetQuery,
    lang: str,
    city: City,
    point,
    user: User | None,
    *,
    radius_m: int | None = None,
    limit: int = 20,
    offset: int = 0,
    now: datetime | None = None,
) -> BudgetResult:
    """Menu items matching the parsed query, cheapest first."""
    now = now or local_now()
    radius = radius_m or bq.radius_m or DEFAULT_RADIUS_M

    dist = distance_expr(point.lat, point.lng) if point.known else None
    cols = [MenuItem, MenuSection.venue_id]
    if dist is not None:
        cols.append(dist.label("distance_m"))
    stmt = (
        select(*cols)
        .join(MenuSection, MenuItem.section_id == MenuSection.id)
        .join(Venue, MenuSection.venue_id == Venue.id)
        .join(Category, Venue.category_id == Category.id)
        .where(
            Venue.city_id == city.id,
            Venue.is_active.is_(True),
            Category.is_active.is_(True),
            MenuItem.is_available.is_(True),
        )
    )
    if bq.max_price is not None:
        stmt = stmt.where(MenuItem.price <= bq.max_price)
    if bq.tags:
        stmt = stmt.where(MenuItem.tags.overlap(bq.tags))
    elif bq.text:
        p = like_pattern(bq.text)
        stmt = stmt.where(or_(i18n_ilike(MenuItem.name, p), i18n_ilike(Venue.name, p)))
    if bq.student_discount:
        stmt = stmt.where(
            or_(
                and_(Venue.student_discount_percent > 0, MenuItem.discount_eligible.is_(True)),
                and_(or_(Venue.student_discount_percent.is_(None), Venue.student_discount_percent <= 0),
                     student_deal_filter()),
            )
        )
    if dist is not None:
        stmt = stmt.where(dist <= radius).order_by(MenuItem.price, dist, MenuItem.id)
    else:
        stmt = stmt.order_by(MenuItem.price, MenuItem.id)
    rows = (await db.execute(stmt.limit(_MAX_BUDGET_ROWS))).all()

    venue_ids = {r[1] for r in rows}
    venues: dict[int, Venue] = {}
    if venue_ids:
        loaded = await db.scalars(select(Venue).where(Venue.id.in_(venue_ids)).options(*venue_load_options()))
        venues = {v.id: v for v in loaded.all()}

    matched: list[tuple[MenuItem, Venue, float | None]] = []
    for r in rows:
        v = venues.get(r[1])
        if v is None:
            continue
        if bq.open_now:
            st = open_status(v.hours, v.always_open, lang, now)
            if not (st and st.is_open):
                continue
        matched.append((r[0], v, float(r[2]) if dist is not None and r[2] is not None else None))

    fav = await favorite_ids(db, user)
    cards: dict[int, VenueCard] = {}
    items: list[BudgetItem] = []
    for item, v, d in matched[offset : offset + limit]:
        if v.id not in cards:
            cards[v.id] = build_card(v, lang, lat=point.lat, lng=point.lng, distance_m=d, now=now, fav=fav)
        pct = v.student_discount_percent if item.discount_eligible else None
        dp = discounted(item.price, pct)
        items.append(
            BudgetItem(
                venue=cards[v.id],
                item_id=item.id,
                item_name=tr(item.name, lang) or "",
                item_description=tr(item.description, lang),
                price=item.price,
                price_text=format_price(item.price) or "",
                discounted_price=dp,
                discounted_text=f"{MINUS}{pct}% · {format_price(dp)}" if dp is not None else None,
                # Venues with a free-form offer ("Choy bepul") show it in the card badge instead.
                no_discount_text=_t("no_discount", lang) if dp is None and not (not v.student_discount_percent and offer_text(v)) else None,
                price_updated_text=(
                    _t("price_updated", lang, t=relative_day_text(item.price_updated_at, lang, now))
                    if item.price_updated_at
                    else None
                ),
                price_stale=price_is_stale(item.price_updated_at, now),
            )
        )

    understood = Understood(
        what=what_text(bq, lang),
        tags=list(bq.tags),
        max_price=bq.max_price,
        max_price_text=max_price_text(bq.max_price, lang),
        radius_m=radius,
        radius_text=radius_text(radius, lang),
    )
    return BudgetResult(understood=understood, items=items, total=len(matched))


def _log(
    db: DB,
    q: str,
    city: City,
    point,
    user: User | None,
    *,
    bq: BudgetQuery | None,
    radius_m: int | None,
    results: int,
) -> None:
    parsed = None
    key = None
    if bq is not None:
        parsed = {**bq.to_dict(), "radius_m": radius_m}
        key = demand_key(bq)
    db.add(
        SearchLog(
            user_id=user.id if user else None,
            city_id=city.id,
            query=q[:256],
            parsed=parsed,
            demand_key=key,
            results_count=results,
            lat=point.lat,
            lng=point.lng,
        )
    )


# --------------------------------------------------------------------------- endpoints


@router.get("/search", response_model=SearchOut)
async def search(
    db: DB,
    lang: LangDep,
    point: PointDep,
    user: OptionalUser,
    q: Annotated[str, Query(max_length=256)] = "",
    city: str | None = None,
    log: bool = False,
) -> SearchOut:
    """Type-ahead search. Pass ``log=true`` when the user submits the query, so it is
    recorded in the search log (keystroke requests are not logged)."""
    q = q.strip()
    if not q:
        return SearchOut(categories=[], venues=[], total_venues=0, budget=None)
    c = await get_city(db, city)
    now = local_now()
    p = like_pattern(q)

    cat_ids = set(
        (
            await db.scalars(
                select(Category.id).where(
                    Category.is_active.is_(True),
                    or_(i18n_ilike(Category.name, p), Category.slug.ilike(p, escape="\\")),
                )
            )
        ).all()
    )
    cats = [x for x in await categories_with_counts(db, lang, c.id) if x.id in cat_ids] if cat_ids else []

    conds = (
        Venue.city_id == c.id,
        Venue.is_active.is_(True),
        Category.is_active.is_(True),
        or_(i18n_ilike(Venue.name, p), i18n_ilike(Venue.address, p)),
    )
    total = (
        await db.scalar(
            select(func.count()).select_from(Venue).join(Category, Venue.category_id == Category.id).where(*conds)
        )
    ) or 0
    stmt = (
        select(Venue)
        .join(Category, Venue.category_id == Category.id)
        .where(*conds)
        .options(*venue_load_options())
        .limit(5)
    )
    if point.known:
        dist = distance_expr(point.lat, point.lng)
        stmt = stmt.add_columns(dist.label("distance_m")).order_by(dist, Venue.id)
        pairs = [(r[0], float(r[1]) if r[1] is not None else None) for r in (await db.execute(stmt)).all()]
    else:
        stmt = stmt.order_by(Venue.rating_avg.desc(), Venue.rating_count.desc(), Venue.id)
        pairs = [(v, None) for v in (await db.scalars(stmt)).all()]
    info = await listing_info(db, [v for v, _ in pairs], lang, now)
    fav = await favorite_ids(db, user)
    venues = [
        build_card(v, lang, lat=point.lat, lng=point.lng, distance_m=d, now=now, fav=fav, li=info.get(v.id))
        for v, d in pairs
    ]

    budget = None
    bq = parse_budget(q)
    if bq.has_price:
        budget = await run_budget(db, bq, lang, c, point, user, now=now)
    if log:
        _log(
            db,
            q,
            c,
            point,
            user,
            bq=bq if budget is not None else None,
            radius_m=budget.understood.radius_m if budget is not None else None,
            results=budget.total if budget is not None else total,
        )
        await db.commit()
    return SearchOut(categories=cats, venues=venues, total_venues=total, budget=budget)


@router.get("/search/budget", response_model=BudgetResult)
async def search_budget(
    db: DB,
    lang: LangDep,
    point: PointDep,
    page: PageDep,
    user: OptionalUser,
    q: Annotated[str, Query(max_length=256)] = "",
    city: str | None = None,
    radius_m: Annotated[int | None, Query(ge=50, le=50000)] = None,
) -> BudgetResult:
    c = await get_city(db, city)
    bq = parse_budget(q)
    result = await run_budget(db, bq, lang, c, point, user, radius_m=radius_m, limit=page.limit, offset=page.offset)
    if q.strip():
        _log(db, q.strip(), c, point, user, bq=bq, radius_m=result.understood.radius_m, results=result.total)
        await db.commit()
    return result


@router.get("/search/suggestions", response_model=SuggestionsOut)
async def suggestions(db: DB, lang: LangDep, user: OptionalUser, city: str | None = None) -> SuggestionsOut:
    recent: list[str] = []
    if user is not None:
        last = func.max(SearchLog.created_at).label("last")
        rows = await db.execute(
            select(SearchLog.query, last)
            .where(SearchLog.user_id == user.id)
            .group_by(SearchLog.query)
            .order_by(last.desc())
            .limit(5)
        )
        recent = [r[0] for r in rows.all()]
    return SuggestionsOut(budget_examples=BUDGET_EXAMPLES.get(lang) or BUDGET_EXAMPLES["uz"], recent=recent)
