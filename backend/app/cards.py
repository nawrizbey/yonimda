"""Shared response pieces: the venue card used by every list (home, category, map,
search, saved), and media URLs. Every router builds venue lists with ``venue_card``
so the Android app can use one ``VenueCard`` model everywhere."""

from __future__ import annotations

from datetime import datetime, timedelta

from pydantic import BaseModel
from sqlalchemy import func, or_

from app.config import get_settings
from app.geo import format_distance, format_price, haversine_m
from app.hours import open_status
from app.i18n import tr
from app.models import Category, PriceUnit, Venue


def media(path: str | None) -> str | None:
    """Stored media path -> URL the app can load."""
    if not path:
        return None
    if path.startswith(("http://", "https://")):
        return path
    s = get_settings()
    return f"{s.public_base_url}{s.media_url}/{path.lstrip('/')}"


class CategoryOut(BaseModel):
    id: int
    slug: str
    name: str
    icon: str
    kind: str


def category_out(c: Category, lang: str) -> CategoryOut:
    return CategoryOut(id=c.id, slug=c.slug, name=tr(c.name, lang) or c.slug, icon=c.icon, kind=c.kind.value)


class OpenOut(BaseModel):
    is_open: bool
    label: str  # "Ochiq" / "Yopiq"
    text: str  # "23:00 gacha" / "11:00 da ochiladi"


class VenueCard(BaseModel):
    id: int
    name: str
    category: CategoryOut
    address: str | None
    lat: float
    lng: float
    rating: float
    rating_count: int
    distance_m: int | None
    distance_text: str | None  # "350 m", "1,4 km"
    open: OpenOut | None
    discount_percent: int | None
    badge: str | None  # "Talaba −10%", "1-dars bepul"
    price_text: str | None  # "~35 000 so'm", "300 000/oy", "10 000/soat", "kirish bepul"
    extra: str | None = None  # context line set by the endpoint, e.g. "seans 19:30"
    photo_url: str | None
    is_verified: bool
    is_favorite: bool = False
    # Invented demo content (hidden "demo" tag); the app labels it "Demo maʼlumot".
    is_demo: bool = False
    # Free-form student deal when there is no percent ("Choy bepul"); also used as ``badge``.
    student_offer: str | None = None


DEMO_TAG = "demo"
# Tags that are internal and never shown to (or filterable by) app users.
HIDDEN_TAGS = frozenset({DEMO_TAG})


def is_demo(v: Venue) -> bool:
    return DEMO_TAG in (v.tags or [])


def offer_text(v: Venue) -> str | None:
    """The venue's free-form student offer, or None."""
    return (v.student_offer or "").strip() or None


def has_student_deal(v: Venue) -> bool:
    """A percent discount or a free-form student offer."""
    return bool(v.student_discount_percent) or offer_text(v) is not None


def student_deal_filter():
    """SQL condition matching ``has_student_deal``."""
    return or_(Venue.student_discount_percent > 0, func.length(func.trim(Venue.student_offer)) > 0)


def price_is_stale(updated_at: datetime | None, now: datetime) -> bool:
    """True when a price was last updated more than ``price_stale_days`` ago."""
    if updated_at is None:
        return False
    return now - updated_at > timedelta(days=get_settings().price_stale_days)


_BADGE = {
    "student": {"uz": "Talaba −{p}%", "ru": "Студентам −{p}%", "en": "Students −{p}%"},
    "first_lesson_free": {"uz": "1-dars bepul", "ru": "1-й урок бесплатно", "en": "First lesson free"},
}

_UNIT = {
    PriceUnit.check: {"uz": "~{p} soʻm", "ru": "~{p} сум", "en": "~{p} UZS"},
    PriceUnit.ticket: {"uz": "{p} soʻm", "ru": "{p} сум", "en": "{p} UZS"},
    PriceUnit.entry: {"uz": "{p} soʻm", "ru": "{p} сум", "en": "{p} UZS"},
    PriceUnit.hour: {"uz": "{p}/soat", "ru": "{p}/час", "en": "{p}/hour"},
    PriceUnit.month: {"uz": "{p}/oy", "ru": "{p}/мес", "en": "{p}/month"},
}
_FREE = {"uz": "kirish bepul", "ru": "вход бесплатный", "en": "free entry"}


def badge_text(v: Venue, lang: str) -> str | None:
    if v.student_discount_percent:
        t = _BADGE["student"]
        return (t.get(lang) or t["uz"]).format(p=v.student_discount_percent)
    offer = offer_text(v)
    if offer:
        return offer
    if "first_lesson_free" in (v.tags or []):
        t = _BADGE["first_lesson_free"]
        return t.get(lang) or t["uz"]
    return None


def price_text(v: Venue, lang: str, price_from: int | None = None, unit: PriceUnit | None = None) -> str | None:
    """Price line. ``price_from``/``unit`` override the venue's stored values (e.g. a
    cinema's cheapest ticket today)."""
    if v.is_free:
        return _FREE.get(lang) or _FREE["uz"]
    price = price_from if price_from is not None else v.price_from
    unit = unit or v.price_unit
    if price is None or unit is None:
        return None
    t = _UNIT[unit]
    return (t.get(lang) or t["uz"]).format(p=format_price(price))


def venue_card(
    v: Venue,
    lang: str,
    *,
    lat: float | None = None,
    lng: float | None = None,
    distance_m: float | None = None,
    now: datetime | None = None,
    favorite_ids: set[int] | None = None,
    extra: str | None = None,
    price_from: int | None = None,
    price_unit: PriceUnit | None = None,
) -> VenueCard:
    """``v.category`` and ``v.photos`` must be loaded (selectinload)."""
    if distance_m is None and lat is not None and lng is not None:
        distance_m = haversine_m(lat, lng, v.lat, v.lng)
    st = open_status(v.hours, v.always_open, lang, now)
    photo = v.photos[0].url if v.photos else None
    return VenueCard(
        id=v.id,
        name=tr(v.name, lang) or "",
        category=category_out(v.category, lang),
        address=tr(v.address, lang),
        lat=v.lat,
        lng=v.lng,
        rating=round(v.rating_avg or 0.0, 1),
        rating_count=v.rating_count or 0,
        distance_m=int(distance_m) if distance_m is not None else None,
        distance_text=format_distance(distance_m, lang),
        open=OpenOut(is_open=st.is_open, label=st.label, text=st.text) if st else None,
        discount_percent=v.student_discount_percent,
        badge=badge_text(v, lang),
        price_text=price_text(v, lang, price_from, price_unit),
        extra=extra,
        photo_url=media(photo),
        is_verified=v.is_verified,
        is_favorite=bool(favorite_ids and v.id in favorite_ids),
        is_demo=is_demo(v),
        student_offer=offer_text(v),
    )
