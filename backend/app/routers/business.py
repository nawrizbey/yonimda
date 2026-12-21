"""Business panel for venue owners: subscription, stats, unmet demand, price
comparison, student QR scanning, and "Maskan qoʻshish" requests."""

from __future__ import annotations

import math
from datetime import datetime, timedelta
from typing import Literal

from fastapi import APIRouter, HTTPException, Query, status
from pydantic import BaseModel, Field
from sqlalchemy import and_, func, or_, select
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.orm import selectinload

from app.cards import VenueCard, offer_text, venue_card
from app.deps import DB, CurrentUser, LangDep, OwnerUser
from app.geo import distance_expr, format_price
from app.hours import local_now
from app.i18n import tr
from app.models import (
    BusinessRequest,
    Category,
    MenuItem,
    MenuSection,
    QrRedemption,
    SearchLog,
    StudentProfile,
    StudentStatus,
    User,
    UserRole,
    Venue,
    VenueEvent,
    VenueEventType,
)
from app.qr import QrError, verify_qr_claims
from app.security import normalize_phone

router = APIRouter(tags=["business"])

Period = Literal["today", "week", "month"]

DEMAND_RADIUS_M = 3000
PRICE_COMPARE_RADIUS_M = 1000

METRIC_KEYS = [VenueEventType.qr_visit, VenueEventType.view, VenueEventType.direction, VenueEventType.call]
METRIC_LABELS: dict[VenueEventType, dict[str, str]] = {
    VenueEventType.qr_visit: {
        "uz": "Tasdiqlangan chegirmalar",
        "ru": "Подтверждённые скидки",
        "en": "Verified discount redemptions",
    },
    VenueEventType.view: {"uz": "Koʻrishlar", "ru": "Просмотры", "en": "Views"},
    VenueEventType.direction: {"uz": "Yoʻnalish soʻrovi", "ru": "Запросы маршрута", "en": "Direction requests"},
    VenueEventType.call: {"uz": "Qoʻngʻiroqlar", "ru": "Звонки", "en": "Calls"},
}

PLAN_NAMES = {
    "start": {"uz": "Start obunasi", "ru": "Подписка Start", "en": "Start plan"},
}
SUB_TEXT = {
    "trial_left": {"uz": "bepul oy, {n} kun qoldi", "ru": "бесплатный месяц, осталось {n} дн.", "en": "free month, {n} days left"},
    "left": {"uz": "{n} kun qoldi", "ru": "осталось {n} дн.", "en": "{n} days left"},
    "expired": {"uz": "muddati tugagan", "ru": "срок истёк", "en": "expired"},
    "none": {"uz": "Obuna yoʻq", "ru": "Нет подписки", "en": "No subscription"},
    "plan": {"uz": "{p} obunasi", "ru": "Подписка {p}", "en": "{p} plan"},
}
COUNT_TEXT = {"uz": "{n} ta", "ru": "{n}", "en": "{n}"}
PRICE_COMPARE_TEXT = {
    "uz": "1 km ichidagi {n} {cat}da oʻrtacha {p} soʻm",
    "ru": "В среднем {p} сум в {n} заведениях в радиусе 1 км",
    "en": "Average {p} UZS at {n} places within 1 km",
}


def _t(table: dict[str, str], lang: str, **kw: object) -> str:
    return (table.get(lang) or table["uz"]).format(**kw)


# --------------------------------------------------------------------------- helpers


async def _owned_venue(db: DB, venue_id: int, user: User, *, load: bool = False) -> Venue:
    stmt = select(Venue).where(Venue.id == venue_id)
    if load:
        stmt = stmt.options(selectinload(Venue.category), selectinload(Venue.photos))
    venue = await db.scalar(stmt)
    if venue is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "not_found")
    if venue.owner_id != user.id and user.role != UserRole.admin:
        raise HTTPException(status.HTTP_403_FORBIDDEN, "not_owner")
    return venue


def _period_bounds(period: str, now: datetime) -> tuple[datetime, datetime, datetime, datetime]:
    """(start, end, prev_start, prev_end). "today" is since local midnight and is
    compared with yesterday's same span; week/month are the last 7/30 days."""
    if period == "today":
        start = now.replace(hour=0, minute=0, second=0, microsecond=0)
        return start, now, start - timedelta(days=1), now - timedelta(days=1)
    days = 7 if period == "week" else 30
    start = now - timedelta(days=days)
    return start, now, start - timedelta(days=days), start


def _subscription(v: Venue, lang: str, now: datetime) -> dict:
    plan = v.subscription_plan
    until = v.subscription_until
    if not plan:
        return {"plan": None, "plan_name": None, "until": until, "days_left": None, "is_active": False,
                "text": _t(SUB_TEXT["none"], lang)}
    plan_name = _t(PLAN_NAMES[plan], lang) if plan in PLAN_NAMES else _t(SUB_TEXT["plan"], lang, p=plan.capitalize())
    if until is None:
        return {"plan": plan, "plan_name": plan_name, "until": None, "days_left": None, "is_active": True,
                "text": plan_name}
    left_s = (until - now).total_seconds()
    days_left = max(0, math.ceil(left_s / 86400))
    if left_s <= 0:
        detail = _t(SUB_TEXT["expired"], lang)
    elif plan == "start":
        detail = _t(SUB_TEXT["trial_left"], lang, n=days_left)
    else:
        detail = _t(SUB_TEXT["left"], lang, n=days_left)
    return {"plan": plan, "plan_name": plan_name, "until": until, "days_left": days_left, "is_active": left_s > 0,
            "detail_text": detail, "text": f"{plan_name} · {detail}"}


# --------------------------------------------------------------------------- schemas


class SubscriptionOut(BaseModel):
    plan: str | None
    plan_name: str | None  # "Start obunasi"
    until: datetime | None
    days_left: int | None
    is_active: bool
    detail_text: str | None = None  # "bepul oy, 12 kun qoldi"
    text: str  # "Start obunasi · bepul oy, 12 kun qoldi"


class BusinessVenueOut(BaseModel):
    venue: VenueCard
    subscription: SubscriptionOut


class MetricOut(BaseModel):
    key: str
    label: str
    value: int
    value_text: str  # "1 240"
    change_percent: int | None
    change_text: str | None  # "+18%"


class StatsOut(BaseModel):
    period: str
    metrics: list[MetricOut]


class DemandOut(BaseModel):
    label: str
    count: int
    count_text: str  # "42 ta"


class PriceCompareOut(BaseModel):
    item_id: int
    item_name: str
    price: int
    price_text: str  # "32 000"
    avg_price: int
    avg_price_text: str  # "28 500"
    venues_compared: int
    text: str


class ScanIn(BaseModel):
    token: str = Field(min_length=1, max_length=256)


class ScanStudentOut(BaseModel):
    full_name: str
    university: str
    course_year: int | None


class ScanOut(BaseModel):
    valid: bool
    student: ScanStudentOut
    discount_percent: int | None
    # Venue's discount note; for offer-only venues (percent null) the offer text ("Choy bepul").
    discount_note: str | None
    discount_hours: str | None
    student_offer: str | None = None


class BusinessRequestIn(BaseModel):
    venue_name: str = Field(min_length=1, max_length=256)
    category_id: int | None = None
    landmark: str | None = Field(default=None, max_length=256)
    address: str = Field(min_length=1, max_length=512)
    lat: float | None = Field(default=None, ge=-90, le=90)
    lng: float | None = Field(default=None, ge=-180, le=180)
    contact_name: str | None = Field(default=None, max_length=128)
    phone: str | None = Field(default=None, max_length=32)
    note: str | None = Field(default=None, max_length=4000)


class BusinessRequestOut(BaseModel):
    id: int
    status: str


# --------------------------------------------------------------------------- endpoints


@router.post("/business/requests", response_model=BusinessRequestOut, status_code=status.HTTP_201_CREATED)
async def create_request(body: BusinessRequestIn, user: CurrentUser, db: DB) -> BusinessRequestOut:
    if body.phone and body.phone.strip():
        phone = normalize_phone(body.phone)
        if phone is None:
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "invalid_phone")
    else:
        phone = user.phone
    if body.category_id is not None and await db.get(Category, body.category_id) is None:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "invalid_category")
    req = BusinessRequest(
        user_id=user.id,
        venue_name=body.venue_name.strip(),
        category_id=body.category_id,
        address=body.address.strip(),
        landmark=(body.landmark or "").strip() or None,
        contact_name=(body.contact_name or "").strip() or user.name or user.phone,
        phone=phone,
        lat=body.lat,
        lng=body.lng,
        note=(body.note or "").strip() or None,
    )
    db.add(req)
    await db.commit()
    await db.refresh(req)
    return BusinessRequestOut(id=req.id, status=req.status.value)


@router.get("/business/venues", response_model=list[BusinessVenueOut])
async def my_venues(user: OwnerUser, db: DB, lang: LangDep) -> list[BusinessVenueOut]:
    stmt = select(Venue).options(selectinload(Venue.category), selectinload(Venue.photos)).order_by(Venue.id)
    if user.role != UserRole.admin:
        stmt = stmt.where(Venue.owner_id == user.id)
    venues = (await db.scalars(stmt)).all()
    now = local_now()
    return [
        BusinessVenueOut(venue=venue_card(v, lang, now=now), subscription=SubscriptionOut(**_subscription(v, lang, now)))
        for v in venues
    ]


async def _event_counts(db: DB, venue_id: int, start: datetime, end: datetime) -> dict[VenueEventType, int]:
    rows = await db.execute(
        select(VenueEvent.type, func.count())
        .where(VenueEvent.venue_id == venue_id, VenueEvent.created_at >= start, VenueEvent.created_at < end)
        .group_by(VenueEvent.type)
    )
    return {VenueEventType(t): int(n) for t, n in rows.all()}


@router.get("/business/venues/{venue_id}/stats", response_model=StatsOut)
async def venue_stats(
    venue_id: int, user: OwnerUser, db: DB, lang: LangDep, period: Period = Query(default="week")
) -> StatsOut:
    venue = await _owned_venue(db, venue_id, user)
    now = local_now()
    start, end, prev_start, prev_end = _period_bounds(period, now)
    # Include events written in the same instant as the request.
    cur = await _event_counts(db, venue.id, start, end + timedelta(seconds=1))
    prev = await _event_counts(db, venue.id, prev_start, prev_end)
    metrics = []
    for key in METRIC_KEYS:
        value, before = cur.get(key, 0), prev.get(key, 0)
        change = round((value - before) * 100 / before) if before else None
        metrics.append(
            MetricOut(
                key=key.value,
                label=_t(METRIC_LABELS[key], lang),
                value=value,
                value_text=format_price(value) or "0",
                change_percent=change,
                change_text=None if change is None else f"{change:+d}%",
            )
        )
    return StatsOut(period=period, metrics=metrics)


@router.get("/business/venues/{venue_id}/demand", response_model=list[DemandOut])
async def venue_demand(
    venue_id: int, user: OwnerUser, db: DB, lang: LangDep, period: Period = Query(default="week")
) -> list[DemandOut]:
    venue = await _owned_venue(db, venue_id, user)
    now = local_now()
    start, _, _, _ = _period_bounds(period, now)
    near = func.ST_DistanceSphere(
        func.ST_MakePoint(SearchLog.lng, SearchLog.lat), func.ST_MakePoint(venue.lng, venue.lat)
    )
    count = func.count().label("n")
    rows = await db.execute(
        select(SearchLog.demand_key, count)
        .where(
            SearchLog.results_count == 0,
            SearchLog.demand_key.is_not(None),
            SearchLog.created_at >= start,
            or_(
                and_(SearchLog.lat.is_not(None), SearchLog.lng.is_not(None), near <= DEMAND_RADIUS_M),
                and_(or_(SearchLog.lat.is_(None), SearchLog.lng.is_(None)), SearchLog.city_id == venue.city_id),
            ),
        )
        .group_by(SearchLog.demand_key)
        .order_by(count.desc(), SearchLog.demand_key)
        .limit(10)
    )
    return [DemandOut(label=k, count=int(n), count_text=_t(COUNT_TEXT, lang, n=format_price(int(n)))) for k, n in rows.all()]


def _name_key(name: dict | None) -> str:
    return " ".join(((name or {}).get("uz") or "").split()).casefold()


@router.get("/business/venues/{venue_id}/price-compare", response_model=list[PriceCompareOut])
async def price_compare(venue_id: int, user: OwnerUser, db: DB, lang: LangDep) -> list[PriceCompareOut]:
    venue = await _owned_venue(db, venue_id, user, load=True)
    own = (
        await db.execute(
            select(MenuItem)
            .join(MenuSection, MenuSection.id == MenuItem.section_id)
            .where(MenuSection.venue_id == venue.id, MenuItem.is_available.is_(True))
            .order_by(MenuSection.sort, MenuSection.id, MenuItem.sort, MenuItem.id)
        )
    ).scalars().all()
    if not own:
        return []

    others = await db.execute(
        select(MenuSection.venue_id, MenuItem.name, MenuItem.price)
        .join(MenuSection, MenuSection.id == MenuItem.section_id)
        .join(Venue, Venue.id == MenuSection.venue_id)
        .where(
            Venue.id != venue.id,
            Venue.is_active.is_(True),
            Venue.category_id == venue.category_id,
            distance_expr(venue.lat, venue.lng) <= PRICE_COMPARE_RADIUS_M,
            MenuItem.is_available.is_(True),
        )
    )
    by_key: dict[str, dict[int, list[int]]] = {}
    for other_venue_id, name, price in others.all():
        by_key.setdefault(_name_key(name), {}).setdefault(other_venue_id, []).append(price)

    cat_name = (tr(venue.category.name, lang) or venue.category.slug).casefold()
    out: list[PriceCompareOut] = []
    seen: set[str] = set()
    for item in own:
        key = _name_key(item.name)
        if not key or key in seen or key not in by_key:
            continue
        seen.add(key)
        per_venue = by_key[key]
        # Average of each venue's price (a venue listing the dish twice counts once).
        venue_prices = [sum(p) / len(p) for p in per_venue.values()]
        avg = int(round(sum(venue_prices) / len(venue_prices) / 100.0) * 100)
        n = len(venue_prices)
        out.append(
            PriceCompareOut(
                item_id=item.id,
                item_name=tr(item.name, lang) or "",
                price=item.price,
                price_text=format_price(item.price) or "0",
                avg_price=avg,
                avg_price_text=format_price(avg) or "0",
                venues_compared=n,
                text=_t(PRICE_COMPARE_TEXT, lang, n=n, cat=cat_name, p=format_price(avg)),
            )
        )
    return out


@router.post("/business/venues/{venue_id}/scan", response_model=ScanOut)
async def scan_student_qr(venue_id: int, body: ScanIn, user: OwnerUser, db: DB, lang: LangDep) -> ScanOut:
    venue = await _owned_venue(db, venue_id, user)
    try:
        claims = verify_qr_claims(body.token)
    except QrError as e:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, e.code) from None
    student_id = claims.user_id
    profile = await db.get(StudentProfile, student_id)
    if profile is None or profile.status != StudentStatus.verified:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "student_not_verified")
    student_user = await db.get(User, student_id)
    if student_user is None or not student_user.is_active:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, "student_not_verified")

    # One-time use: the token hash is unique in qr_redemptions (also the audit log).
    redemption_id = await db.scalar(
        pg_insert(QrRedemption)
        .values(token_hash=claims.token_hash, user_id=student_id, venue_id=venue.id, scanned_by=user.id)
        .on_conflict_do_nothing(index_elements=[QrRedemption.token_hash])
        .returning(QrRedemption.id)
    )
    if redemption_id is None:
        await db.rollback()
        raise HTTPException(status.HTTP_409_CONFLICT, "token_used")
    db.add(VenueEvent(venue_id=venue.id, type=VenueEventType.qr_visit, user_id=student_id))
    await db.commit()
    note = tr(venue.discount_note, lang)
    offer = offer_text(venue)
    if not venue.student_discount_percent and offer:
        note = f"{offer} · {note}" if note else offer
    return ScanOut(
        valid=True,
        student=ScanStudentOut(full_name=profile.full_name, university=profile.university,
                               course_year=profile.course_year),
        discount_percent=venue.student_discount_percent,
        discount_note=note,
        discount_hours=venue.discount_hours,
        student_offer=offer,
    )
