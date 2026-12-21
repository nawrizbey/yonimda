"""Pilot KPIs for the admin panel (``/admin/kpi``) and ``GET /api/v1/admin/kpi``.

Counts are computed for the last 7 days and for all time. "Active users" = distinct
signed-in users who did anything we log (venue events, searches, reviews, QR
redemptions as the student or as the scanning owner); guests are not counted because
their events carry no user id.
"""

from __future__ import annotations

from datetime import datetime, timedelta

from sqlalchemy import func, select, union
from sqlalchemy.ext.asyncio import AsyncSession

from app.cards import DEMO_TAG
from app.config import get_settings
from app.hours import local_now
from app.models import MenuItem, QrRedemption, Review, SearchLog, User, Venue, VenueEvent, VenueEventType

PERIOD_DAYS = 7

# key -> (uz label, en label); order is the order of the admin table.
LABELS: dict[str, tuple[str, str]] = {
    "registered_users": ("Roʻyxatdan oʻtganlar", "Registered users"),
    "active_users": ("Faol foydalanuvchilar", "Active users"),
    "searches": ("Qidiruvlar", "Searches"),
    "successful_searches": ("Natijali qidiruvlar (≥1)", "Searches with ≥1 result"),
    "search_success_rate": ("Search Success Rate, %", "Search success rate, %"),
    "budget_searches": ("Byudjet qidiruvlari", "Budget searches"),
    "venue_views": ("Maskan sahifasi koʻrishlari", "Venue detail views"),
    "direction_requests": ("Yoʻnalish soʻrovlari", "Direction requests"),
    "calls": ("Qoʻngʻiroqlar", "Calls"),
    "qr_redemptions": ("Tasdiqlangan chegirmalar (QR)", "Verified discount redemptions (QR)"),
}

SNAPSHOT_LABELS: dict[str, tuple[str, str]] = {
    "venues_total": ("Maskanlar (jami)", "Venues total"),
    "venues_active": ("Faol maskanlar", "Active venues"),
    "venues_demo": ("Demo maskanlar", "Demo venues"),
    "venues_verified": ("Tasdiqlangan maskanlar", "Verified venues"),
    "menu_items": ("Menyu taomlari", "Menu items"),
    "menu_items_fresh": ("Narxi yangi taomlar", "Menu items with fresh prices"),
    "price_freshness": ("Price Freshness, %", "Price freshness, %"),
}


def _pct(part: int, whole: int) -> float | None:
    return round(part * 100.0 / whole, 1) if whole else None


async def _period(db: AsyncSession, since: datetime | None) -> dict:
    def w(col):
        return [col >= since] if since is not None else []

    async def count(model, *where) -> int:
        return int(await db.scalar(select(func.count()).select_from(model).where(*where)) or 0)

    events = dict(
        (t, int(n))
        for t, n in (
            await db.execute(
                select(VenueEvent.type, func.count()).where(*w(VenueEvent.created_at)).group_by(VenueEvent.type)
            )
        ).all()
    )
    searches = await count(SearchLog, *w(SearchLog.created_at))
    ok = await count(SearchLog, SearchLog.results_count >= 1, *w(SearchLog.created_at))

    actors = union(
        select(VenueEvent.user_id.label("uid")).where(VenueEvent.user_id.is_not(None), *w(VenueEvent.created_at)),
        select(SearchLog.user_id).where(SearchLog.user_id.is_not(None), *w(SearchLog.created_at)),
        select(Review.user_id).where(Review.user_id.is_not(None), *w(Review.created_at)),
        select(QrRedemption.user_id).where(QrRedemption.user_id.is_not(None), *w(QrRedemption.created_at)),
        select(QrRedemption.scanned_by).where(QrRedemption.scanned_by.is_not(None), *w(QrRedemption.created_at)),
    ).subquery()
    active = int(await db.scalar(select(func.count()).select_from(actors)) or 0)

    return {
        "registered_users": await count(User, *w(User.created_at)),
        "active_users": active,
        "searches": searches,
        "successful_searches": ok,
        "search_success_rate": _pct(ok, searches),
        # ``parsed`` is a JSON object for budget searches (None is stored as JSON null).
        "budget_searches": await count(
            SearchLog, func.jsonb_typeof(SearchLog.parsed) == "object", *w(SearchLog.created_at)
        ),
        "venue_views": events.get(VenueEventType.view, 0),
        "direction_requests": events.get(VenueEventType.direction, 0),
        "calls": events.get(VenueEventType.call, 0),
        "qr_redemptions": await count(QrRedemption, *w(QrRedemption.created_at)),
    }


async def compute_kpi(db: AsyncSession, now: datetime | None = None) -> dict:
    now = now or local_now()
    stale_before = now - timedelta(days=get_settings().price_stale_days)

    async def count(model, *where) -> int:
        return int(await db.scalar(select(func.count()).select_from(model).where(*where)) or 0)

    items = await count(MenuItem, MenuItem.is_available.is_(True))
    fresh = await count(
        MenuItem,
        MenuItem.is_available.is_(True),
        (MenuItem.price_updated_at.is_(None)) | (MenuItem.price_updated_at >= stale_before),
    )
    return {
        "generated_at": now.isoformat(),
        "period_days": PERIOD_DAYS,
        "last_7_days": await _period(db, now - timedelta(days=PERIOD_DAYS)),
        "all_time": await _period(db, None),
        "snapshot": {
            "venues_total": await count(Venue),
            "venues_active": await count(Venue, Venue.is_active.is_(True)),
            "venues_demo": await count(Venue, Venue.tags.contains([DEMO_TAG])),
            "venues_verified": await count(Venue, Venue.is_verified.is_(True)),
            "menu_items": items,
            "menu_items_fresh": fresh,
            "price_freshness": _pct(fresh, items),
        },
    }
